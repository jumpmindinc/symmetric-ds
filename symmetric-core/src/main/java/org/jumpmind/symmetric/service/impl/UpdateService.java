/**
 * Licensed to JumpMind Inc under one or more contributor
 * license agreements.  See the NOTICE file distributed
 * with this work for additional information regarding
 * copyright ownership.  JumpMind Inc licenses this file
 * to you under the GNU Affero General Public License, version 3.0 (AGPLv3)
 * (the "License"); you may not use this file except in compliance
 * with the License.
 *
 * You should have received a copy of the GNU Affero General Public License,
 * version 3.0 (AGPLv3) along with this library; if not, see
 * <http://www.gnu.org/licenses/>.
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.jumpmind.symmetric.service.impl;

import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.Version;
import org.jumpmind.symmetric.common.Constants;
import org.jumpmind.symmetric.common.ContextConstants;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.model.Channel;
import org.jumpmind.symmetric.model.Node;
import org.jumpmind.symmetric.model.NodeHost;
import org.jumpmind.symmetric.model.Router;
import org.jumpmind.symmetric.model.TriggerHistory;
import org.jumpmind.symmetric.service.IContextService;
import org.jumpmind.symmetric.service.IUpdateService;
import org.jumpmind.symmetric.update.CheckInEnvSection;
import org.jumpmind.symmetric.update.CheckInHealthGenerator;
import org.jumpmind.symmetric.update.CheckInHealthSection;
import org.jumpmind.symmetric.update.CheckInRequest;
import org.jumpmind.symmetric.update.ICheckInSection;
import org.jumpmind.symmetric.update.CheckInAnswerLatestRelease;
import org.jumpmind.symmetric.update.UpdateCheckClient;
import org.jumpmind.util.AppUtils;
import org.slf4j.MDC;

public class UpdateService extends AbstractService implements IUpdateService {
    public static final String EDITION_COMMUNITY = "community";
    protected static final String UPDATE_URL_PREFIX = "https://status.jumpmind.com/api/public/v1/getlatest/symmetricds/";
    protected static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    protected static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    protected static final Duration CHECK_INTERVAL = Duration.ofHours(24);
    protected static final Duration MIN_FIRST_CHECK_DELAY = CHECK_INTERVAL.dividedBy(4);
    private static final Pattern TRAILING_UUID = Pattern.compile("\\p{XDigit}{8}-\\p{XDigit}{4}-\\p{XDigit}{4}-\\p{XDigit}{4}-\\p{XDigit}{12}$");
    private static final Set<String> SYSTEM_CHANNEL_IDS = Set.of(Constants.CHANNEL_CONFIG, Constants.CHANNEL_DYNAMIC, Constants.CHANNEL_FILESYNC,
            Constants.CHANNEL_FILESYNC_RELOAD, Constants.CHANNEL_HEARTBEAT, Constants.CHANNEL_RELOAD);
    protected final long MILLIS_AFTER_NODE_OFFLINE = 86400000l;
    protected ISymmetricEngine engine;
    protected boolean sendUsage;
    protected boolean checkUpdates;
    protected String latestVersion;
    protected String downloadUrl;
    protected Thread sleepThread;
    protected boolean stopped = false;
    private UpdateCheckClient updateCheckClient;

    public UpdateService(ISymmetricEngine engine) {
        super(engine.getParameterService(), engine.getSymmetricDialect());
        this.engine = engine;
        setSqlMap(new UpdateServiceSqlMap(symmetricDialect.getPlatform(), createSqlReplacementTokens()));
    }

    public void init() {
        sendUsage = parameterService.is(ParameterConstants.SEND_USAGE_STATS, true);
        checkUpdates = parameterService.is(ParameterConstants.CHECK_SOFTWARE_UPDATES, true);
        if (sendUsage || checkUpdates) {
            sleepThread = new Thread(this::checkForUpdatesPeriodically);
            sleepThread.setDaemon(true);
            sleepThread.start();
        }
    }

    private void checkForUpdatesPeriodically() {
        MDC.put("engineName", engine.getEngineName());
        Duration delayNextCheck = randomDelayToSpreadCheckIns();
        log.debug("Starting thread to check for updates, first in {}, then every {}", delayNextCheck, getCheckInterval());
        while (!stopped) {
            try {
                Thread.sleep(delayNextCheck.toMillis());
                delayNextCheck = getCheckInterval();
                checkForUpdates();
            } catch (InterruptedException e) {
                log.debug("Stopping check update thread");
            } catch (Exception e) {
                log.debug("Failed to check updates", e);
            }
        }
    }

    protected Duration randomDelayToSpreadCheckIns() {
        return Duration.ofMillis(ThreadLocalRandom.current().nextLong(MIN_FIRST_CHECK_DELAY.toMillis(), CHECK_INTERVAL.toMillis() + 1));
    }

    protected Duration getCheckInterval() {
        return CHECK_INTERVAL;
    }

    public void checkForUpdates() {
        try {
            log.debug("Starting check for updates");
            Optional<CheckInAnswerLatestRelease> answer = getUpdateCheckClient().postCheckIn(getUpdateUri(), buildCheckIn());
            answer.ifPresent(this::acceptAnswer);
            if (checkUpdates && isNewVersionAvailable()) {
                log.warn("New version of SymmetricDS (" + latestVersion + ") is available for download from " + downloadUrl);
            }
        } catch (InterruptedException e) {
            log.debug("Interrupted while checking for updates");
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.debug("Failed to communicate for checking updates", e);
        } finally {
            log.debug("Ending check for updates");
        }
    }

    protected void acceptAnswer(CheckInAnswerLatestRelease answer) {
        latestVersion = answer.getVersion();
        downloadUrl = answer.getLink().orElse(null);
    }

    protected CheckInRequest buildCheckIn() {
        CheckInRequest checkIn = CheckInRequest.of(getVersionNo(), getInstanceId(), getLegacyGuid(), getEdition(), getRunningVersion(), AppUtils
                .getTimezoneOffset());
        if (sendUsage) {
            CheckInEnvSection envSection = new CheckInEnvSection();
            addEnvSection(envSection);
            addSection(checkIn, envSection);
            addSection(checkIn, generateHealthSection());
        }
        getCheckInSections().forEach(section -> addSection(checkIn, section));
        return checkIn;
    }

    private static void addSection(CheckInRequest checkIn, ICheckInSection section) {
        if (section != null && section.toJsonObject().size() > 0) {
            checkIn.withSection(section);
        }
    }

    protected CheckInHealthSection generateHealthSection() {
        try {
            return getHealthGenerator().generate(new Date(CheckInHealthSection.toHourStart(new Date())));
        } catch (Exception e) {
            log.debug("Leaving out the health section of the check-in", e);
            return null;
        }
    }

    protected CheckInHealthGenerator getHealthGenerator() {
        return new CheckInHealthGenerator(engine, sqlTemplateDirty, new CheckInHealthGenerator.HealthQueries(getSql("selectHealthIntervalsInt64"),
                getSql("selectHealthIntervalsFloat64"), getSql("selectHealthOutgoingBatchIntervals")));
    }

    protected String getRunningVersion() {
        return Version.version();
    }

    protected String getInstanceId() {
        return toCheckInInstanceId(engine.getClusterService().getInstanceId());
    }

    /**
     * The cluster instance id starts with the host name, which is sent only in the usage section. The check-in carries the trailing UUID instead, or a
     * name-based UUID of a custom id from an IClusterInstanceGenerator.
     */
    static String toCheckInInstanceId(String clusterInstanceId) {
        Matcher matcher = TRAILING_UUID.matcher(clusterInstanceId);
        if (matcher.find()) {
            return matcher.group().toLowerCase(Locale.ROOT);
        }
        return UUID.nameUUIDFromBytes(clusterInstanceId.getBytes(StandardCharsets.UTF_8)).toString();
    }

    protected String getLegacyGuid() {
        IContextService contextService = engine.getContextService();
        String guid = contextService.getString(ContextConstants.GUID);
        if (guid == null) {
            guid = UUID.randomUUID().toString();
            contextService.save(ContextConstants.GUID, guid);
        }
        return guid.replace("-", "");
    }

    protected int getVersionNo() {
        return CheckInRequest.COMMUNITY_VERSION_NO;
    }

    protected String getEdition() {
        return EDITION_COMMUNITY;
    }

    protected URI getUpdateUri() {
        return URI.create(UPDATE_URL_PREFIX + getEdition());
    }

    protected List<ICheckInSection> getCheckInSections() {
        return Collections.emptyList();
    }

    protected synchronized UpdateCheckClient getUpdateCheckClient() {
        if (updateCheckClient == null) {
            updateCheckClient = new UpdateCheckClient(getConnectTimeout(), getRequestTimeout());
        }
        return updateCheckClient;
    }

    protected Duration getConnectTimeout() {
        return CONNECT_TIMEOUT;
    }

    protected Duration getRequestTimeout() {
        return REQUEST_TIMEOUT;
    }

    protected void addEnvSection(CheckInEnvSection envSection) {
        addHostFacts(envSection);
        addConfigurationCounts(envSection);
        addDatabaseFacts(envSection);
        addTrafficCounts(envSection);
    }

    private void addHostFacts(CheckInEnvSection envSection) {
        Node node = engine.getNodeService().findIdentity();
        OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
        envSection.set("nodeId", node.getNodeId()).set("nodeGroupId", node.getNodeGroupId()).set("hostname", AppUtils.getHostName())
                .set("ipAddress", AppUtils.getIpAddress()).set("osProcessors", osBean.getAvailableProcessors())
                .set("osName", System.getProperty("os.name")).set("osArch", System.getProperty("os.arch"))
                .set("osVersion", System.getProperty("os.version")).set("jvmTitle", System.getProperty("java.runtime.name"))
                .set("jvmVendor", System.getProperty("java.vendor"))
                .set("jvmVersion", System.getProperty("java.version")).set("jvmMemory", Runtime.getRuntime().maxMemory())
                .set("nodes", engine.getNodeService().findAllNodeSecurity(true).size());
        addClusterFacts(envSection, node);
    }

    private void addClusterFacts(CheckInEnvSection envSection, Node node) {
        int clusterNodeCount = 0;
        Date nodeCreateDate = null;
        boolean isClustered = parameterService.is(ParameterConstants.CLUSTER_LOCKING_ENABLED);
        long offlineTime = System.currentTimeMillis() - MILLIS_AFTER_NODE_OFFLINE;
        for (NodeHost host : engine.getNodeService().findNodeHosts(node.getNodeId())) {
            if (isClustered && host.getHeartbeatTime() != null && host.getHeartbeatTime().getTime() >= offlineTime) {
                clusterNodeCount++;
            }
            if (host.getCreateTime() != null && (nodeCreateDate == null || host.getCreateTime().before(nodeCreateDate))) {
                nodeCreateDate = host.getCreateTime();
            }
        }
        envSection.set("clusterNodes", clusterNodeCount).setDate("nodeCreateDate", nodeCreateDate);
    }

    private void addConfigurationCounts(CheckInEnvSection envSection) {
        int channelCount = 0;
        int advancedChannelCount = 0;
        for (Map.Entry<String, Channel> entry : engine.getConfigurationService().getChannels(false).entrySet()) {
            if (!SYSTEM_CHANNEL_IDS.contains(entry.getKey())) {
                channelCount++;
            }
            if (!entry.getValue().getDataLoaderType().equals("default")) {
                advancedChannelCount++;
            }
        }
        List<Router> routers = engine.getTriggerRouterService().getRouters(false);
        int advancedRouterCount = 0;
        for (Router router : routers) {
            if (!router.getRouterType().equals("default")) {
                advancedRouterCount++;
            }
        }
        int tableCount = 0;
        int columnCount = 0;
        for (TriggerHistory hist : engine.getTriggerRouterService().getActiveTriggerHistoriesFromCache()) {
            if (!hist.getSourceTableName().startsWith(parameterService.getTablePrefix())) {
                tableCount++;
                columnCount += hist.getParsedColumnNames().length;
            }
        }
        envSection.set("nodeGroups", engine.getConfigurationService().getNodeGroups().size()).set("channels", channelCount)
                .set("channelsAdvanced", advancedChannelCount).set("routers", routers.size()).set("routersAdvanced", advancedRouterCount)
                .set("triggers", engine.getTriggerRouterService().getTriggers().size())
                .set("triggerRouters", engine.getTriggerRouterService().getTriggerRouters(false).size()).set("tables", tableCount)
                .set("tableColumns", columnCount).set("fileTriggers", engine.getFileSyncService().getFileTriggers().size())
                .set("conflicts", engine.getDataLoaderService().getConflictSettingsNodeGroupLinks().size())
                .set("transforms", engine.getTransformService().getTransformTables(false).size())
                .set("loadFilters", engine.getLoadFilterService().getLoadFilterNodeGroupLinks().size())
                .set("extensions", engine.getExtensionService().getExtensions().size());
    }

    private void addDatabaseFacts(CheckInEnvSection envSection) {
        int mobileNodeCount = 0;
        for (Node clientNode : engine.getNodeService().findAllNodes()) {
            envSection.addClientDatabase(clientNode.getDatabaseType(), clientNode.getDatabaseVersion());
            String deployType = clientNode.getDeploymentType();
            if ("android".equals(deployType) || Constants.DEPLOYMENT_TYPE_CCLIENT.equals(deployType)) {
                mobileNodeCount++;
            }
        }
        envSection.set("dbType", symmetricDialect.getName()).set("dbVersion", symmetricDialect.getVersion()).set("mobileNodes", mobileNodeCount);
    }

    private void addTrafficCounts(CheckInEnvSection envSection) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DATE, -1);
        Map<String, Object> outMap = queryTrafficCounts("countOutgoing", cal.getTime());
        Map<String, Object> inMap = queryTrafficCounts("countIncoming", cal.getTime());
        envSection.set("outBatches", toLong(outMap.get("batch_count"))).set("outBytes", toLong(outMap.get("byte_count")))
                .set("outRows", toLong(outMap.get("rows_count"))).set("inBatches", toLong(inMap.get("batch_count")))
                .set("inBytes", toLong(inMap.get("byte_count"))).set("inRows", toLong(inMap.get("rows_count")));
    }

    private Map<String, Object> queryTrafficCounts(String sqlKey, Date since) {
        Map<String, Object> counts = sqlTemplateDirty.queryForMap(getSql(sqlKey), since);
        return counts != null ? counts : Collections.emptyMap();
    }

    private static long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    public boolean isNewVersionAvailable() {
        return latestVersion != null && Version.isOlderThanVersion(getRunningVersion(), latestVersion);
    }

    public String getLatestVersion() {
        return latestVersion;
    }

    public String getDownloadUrl() {
        return downloadUrl;
    }

    public void stop() {
        stopped = true;
        if (sleepThread != null) {
            sleepThread.interrupt();
        }
    }
}
