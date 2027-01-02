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
package org.jumpmind.symmetric.cache;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.ThreadLocalRandom;

import org.jumpmind.security.ISecurityService;
import org.jumpmind.symmetric.cache.IClusterCacheCoordinator.CacheCoordinatorNetworkSettings;
import org.jumpmind.symmetric.ApplicationHealthTracker;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.Version;
import org.jumpmind.symmetric.common.LoggingConstants;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.common.ServerConstants;
import org.jumpmind.symmetric.model.NodeHost;
import org.jumpmind.symmetric.service.IStartupParameterService;
import org.jumpmind.util.AppUtils;
import org.jumpmind.util.FormatUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;

/**
 * JVM-level singleton that coordinates cluster peer communication and state tracking. Network transport is delegated to an IClusterCacheCoordinator (
 * JcsTcpCacheCoordinator ).
 */
public class ClusteredCacheManager implements IClusteredCacheManager {
    private static final IClusteredCacheManager GLOBAL_INSTANCE = AppUtils.newInstance(IClusteredCacheManager.class, ClusteredCacheManager.class);
    protected static final Logger log = LoggerFactory.getLogger(((ClusteredCacheManager) GLOBAL_INSTANCE).getLoggerName());
    private volatile boolean isInitializationComplete = false;
    private volatile boolean isClusterLockingEnabled = false;
    private volatile boolean isHeartbeatLoopRunning = false;
    private volatile boolean isClusterPeerListenerStarted = false;
    private String myServerId;
    private String myClusterPartitionId;
    private volatile int jcsPort = DEFAULT_JCS_PORT;
    private long myStartTimeMs;
    protected volatile Object symmetricEngineHolder;
    private volatile IClusterCacheCoordinator peerNetworkCoordinator;
    private volatile ClusterMessageConverter converter;
    private volatile ICachePeerServerDiscovery peerDiscovery;
    private final AtomicReference<ClusterPeerProbe> peerProbe = new AtomicReference<>(new ClusterPeerProbe(DEFAULT_JCS_PORT, AppUtils.getIpAddress()));
    private final Map<String, ISymmetricEngine> registeredEngines = new ConcurrentHashMap<>();
    private final EngineAndPeerStateMap engineAndPeerStateMap = new EngineAndPeerStateMap();
    private final Map<String, IClusteredCacheManager.PeerState> lastPeerStateMap = new ConcurrentHashMap<>();
    private final Map<String, Boolean> peerWasPreviouslyAlive = new ConcurrentHashMap<>();
    private final SilentPeerTracker silentPeerTracker = new SilentPeerTracker();
    private final LogThrottle logThrottle = new LogThrottle();
    private Thread heartbeatThread;
    private volatile long currentHeartbeatMs = ServerConstants.CLUSTER_PEER_HEARTBEAT_DEFAULT_MS;
    private volatile long currentStaleThresholdMs = ServerConstants.CLUSTER_PEER_STALE_DEFAULT_MS;
    private volatile long lastHeartbeatSummaryLogMs;
    private volatile String lastBroadcastEventType = ClusterServerStatusMessage.EVENT_PEER_HEARTBEAT;
    private static final String THREAD_ID_CLUSTER_HEARTBEAT = "sym-cluster-heartbeat";
    private static final String CLUSTERED_CACHE_LOG_CONTEXT = "sym_clustered_cache";
    private static final int DEFAULT_JCS_PORT = 1101;
    private static final int MIN_HEARTBEATS_PER_STALE_THRESHOLD = 2;
    private static final long HEARTBEAT_MIN_SLEEP_DELAY_MS = 20L; // Skip sleeping (Thread.sleep) and loop again when remaining delay is below this
    Runnable exitProcessAction = () -> new Thread(this::exitProcess, "sym-cluster-exit").start(); // Separate thread prevents deadlocks

    protected ClusteredCacheManager() {
    }

    /**
     * Overridden by editions/subclasses (e.g. PRO)
     */
    protected String getLoggerName() {
        return getClass().getName();
    }

    @Override
    public boolean isInitialized() {
        return isInitializationComplete;
    }

    public static IClusteredCacheManager getInstance() {
        return GLOBAL_INSTANCE;
    }

    @Override
    public synchronized void registerEngine(ISymmetricEngine engine, ClusteredEngineState initialEngineState) {
        String engineName = engine.getEngineName();
        registeredEngines.put(engineName, engine);
        engineAndPeerStateMap.put(getEngineStateMapKey(myServerId, engineName), initialEngineState);
    }

    @Override
    public synchronized void unregisterEngine(ISymmetricEngine engine, ClusteredEngineState finalEngineState) {
        if (engine == null || engine.getParameterService() == null) {
            return;
        }
        String engineName = engine.getEngineName();
        registeredEngines.remove(engineName);
        engineAndPeerStateMap.put(getEngineStateMapKey(myServerId, engineName), finalEngineState);
    }

    @Override
    public synchronized boolean addPeer(String serverId, Instant historicalHeartbeat, String peerClusterPartitionId) {
        if (!isPeerCommunicationStarted() || serverId == null || isOwnServerId(serverId)) {
            return false;
        }
        if (peerClusterPartitionId != null && !peerClusterPartitionId.equals(myClusterPartitionId)) {
            log.atLevel(logThrottle.getLevel("partition:" + serverId, Level.WARN, Instant.now())).log(
                    "Rejecting cluster peer due to partition ID mismatch! Its locks are kept until they expire. ServerId={}, peerClusterPartitionId={}, myClusterPartitionId={}",
                    serverId, peerClusterPartitionId, myClusterPartitionId);
            return false;
        }
        boolean peerIsRejected = converter.getRejectedServers().containsKey(serverId);
        if (peerIsRejected) {
            log.debug("Rejecting new peer due to blacklist. ServerId={}, ClusterPartitionId={}, rejectionReason={}",
                    serverId, myClusterPartitionId, converter.getRejectedServers().get(serverId).getReason());
            return false;
        }
        boolean isNewPeer = peerNetworkCoordinator.addPeer(serverId);
        if (!isNewPeer) {
            logKnownPeer(serverId, historicalHeartbeat);
            return false;
        }
        boolean isHeartbeatStale = historicalHeartbeat != null
                ? (System.currentTimeMillis() - historicalHeartbeat.toEpochMilli() > this.currentStaleThresholdMs)
                : peerNetworkCoordinator.detectIfPeerIsStale(serverId, this.currentStaleThresholdMs);
        long observedHeartbeatMs = historicalHeartbeat != null ? historicalHeartbeat.toEpochMilli() : System.currentTimeMillis();
        lastPeerStateMap.put(serverId, new IClusteredCacheManager.PeerState(!isHeartbeatStale, observedHeartbeatMs));
        if (!isHeartbeatStale) {
            log.debug("Added cluster peer. ServerId={}, Last known heartbeat={}, ClusterPartitionId={}",
                    serverId, historicalHeartbeat, myClusterPartitionId);
            if (isAnyEngineWithoutClustering()) {
                enforceClusterLockingOrExit(serverId, observedHeartbeatMs);
            }
        } else {
            log.debug("Added cluster peer as stale. ServerId={}, Last known heartbeat={}, ClusterPartitionId={}",
                    serverId, historicalHeartbeat, myClusterPartitionId);
        }
        return isNewPeer;
    }

    private void logKnownPeer(String serverId, Instant historicalHeartbeat) {
        ClusterServerStatusMessage peerStatusMessage = peerNetworkCoordinator.getPeerStatusMessage(serverId);
        if (peerStatusMessage == null) {
            log.atLevel(logThrottle.getLevel("undetected:" + serverId, Level.INFO, Instant.now())).log(
                    "This cluster peer is not new and was never detected by JCS (likely offline). ServerId={}, Last known heartbeat={}, ClusterPartitionId={}",
                    serverId, historicalHeartbeat, myClusterPartitionId);
        } else {
            log.debug("This cluster peer is not new. ServerId={}, Last known heartbeat={}, JCS heartbeat={}, ClusterPartitionId={}",
                    serverId, historicalHeartbeat, peerStatusMessage.getTimestampAsString(), myClusterPartitionId);
        }
    }

    private boolean isAnyEngineWithoutClustering() {
        return registeredEngines.values().stream().anyMatch(engine -> !engine.getClusterService().isClusteringEnabled());
    }

    @Override
    public synchronized boolean removePeer(String serverId) {
        if (serverId == null || isOwnServerId(serverId)) {
            return false;
        }
        return peerNetworkCoordinator != null && peerNetworkCoordinator.removePeer(serverId);
    }

    @Override
    public boolean announceDiscoveredPeer(String serverId, String address, Instant heartbeatTime, long staleThresholdMs) {
        IClusterCacheCoordinator coordinator = peerNetworkCoordinator;
        if (coordinator == null || !isPeerCommunicationStarted() || serverId == null || isOwnServerId(serverId)
                || coordinator.isPeerConnected(serverId, address)) {
            return false;
        }
        boolean isReachable = peerProbe.get().isReachable(serverId, address, heartbeatTime, staleThresholdMs);
        synchronized (this) {
            // shutdown() or another engine's probe can finish during this probe, which stays outside the lock because it blocks on the network
            if (!isPeerCommunicationStarted() || peerNetworkCoordinator.isPeerConnected(serverId, address)) {
                return false;
            }
            if (isReachable) {
                return peerNetworkCoordinator.announceDiscoveredPeer(serverId, address);
            }
            peerNetworkCoordinator.retractDiscoveredPeer(serverId);
            return false;
        }
    }

    @Override
    public void releaseLocksOfSilentPeer(String engineName, NodeHost peer, boolean isAddressReused) {
        releaseLocksOfSilentPeer(engineName, peer, isAddressReused, Instant.now());
    }

    void releaseLocksOfSilentPeer(String engineName, NodeHost peer, boolean isAddressReused, Instant now) {
        String serverId = peer.getHostName();
        if (!isPeerCommunicationStarted() || serverId == null || isOwnServerId(serverId)) {
            return;
        }
        if (!isInMyClusterPartition(peer)) {
            log.debug("Skipping silent peer detection because the cluster partition ID is missing or different. Peer={}, engine={}, version={}, "
                    + "peerClusterPartitionId={}, myClusterPartitionId={}", serverId, engineName, peer.getSymmetricVersion(), peer.getClusterPartitionId(),
                    myClusterPartitionId);
            return;
        }
        Instant heartbeatTime = Instant.ofEpochMilli(peer.getHeartbeatTime().getTime());
        Duration staleThreshold = Duration.ofMillis(this.currentStaleThresholdMs);
        Duration unchangedTime = silentPeerTracker.observe(engineName, serverId, heartbeatTime, now, staleThreshold);
        log.debug("Checked database heartbeat of cluster peer. Peer={}, engine={}, lastHeartbeat={}, unchangedMs={}, staleThresholdMs={}, isAddressReused={}",
                serverId, engineName, heartbeatTime, unchangedTime.toMillis(), staleThreshold.toMillis(), isAddressReused);
        if (unchangedTime.compareTo(staleThreshold) < 0) {
            boolean isActive = unchangedTime.multipliedBy(2).compareTo(staleThreshold) < 0
                    && silentPeerTracker.getActiveTime(engineName, serverId, now).compareTo(staleThreshold) >= 0;
            if (isActive) {
                logCommunicationProblemWithActivePeer(peer, heartbeatTime, now, staleThreshold);
            }
            return;
        }
        if (silentPeerTracker.isHandled(engineName, serverId)) {
            return;
        }
        if (isPeerOnClusterNetwork(serverId, peer.getIpAddress(), isAddressReused, staleThreshold)) {
            log.atLevel(logThrottle.getLevel("silent:" + engineName + ":" + serverId, Level.INFO, now)).log(
                    "Keeping the locks of a cluster peer, because it is still connected although its database heartbeat stopped. Peer={}, engine={}, address={}, lastHeartbeat={}, unchangedMs={}",
                    serverId, engineName, peer.getIpAddress(), heartbeatTime, unchangedTime.toMillis());
            return;
        }
        if (isLocalEngineStarted(engineName)) {
            log.info(
                    "Database heartbeat of cluster peer stopped. Peer={}, engine={}, address={}, isAddressReused={}, lastHeartbeat={}, unchangedMs={}, staleThresholdMs={}",
                    serverId, engineName, peer.getIpAddress(), isAddressReused, heartbeatTime, unchangedTime.toMillis(), staleThreshold.toMillis());
        }
        onPeerEngineCrashed(serverId, engineName);
        markPeerStateOffline(serverId);
    }

    private boolean isLocalEngineStarted(String engineName) {
        ISymmetricEngine localEngine = registeredEngines.get(engineName);
        return localEngine != null && localEngine.isStarted();
    }

    /**
     * Explains why a running peer is missing from the cluster. The peer writes its database heartbeat and its cluster messages with the same clock, so when
     * both agree with each other but differ from the local time, the messages arrive and the clocks are different.
     */
    private void logCommunicationProblemWithActivePeer(NodeHost peer, Instant heartbeatTime, Instant now, Duration staleThreshold) {
        String serverId = peer.getHostName();
        IClusterCacheCoordinator coordinator = peerNetworkCoordinator;
        if (coordinator == null || isRejectedServer(serverId)) {
            return;
        }
        String clockCondition = "clock:" + serverId;
        String networkCondition = "network:" + serverId;
        ClusterServerStatusMessage message = coordinator.getPeerStatusMessage(serverId);
        long messageAgeMs = message != null ? message.getAgeMs(now.toEpochMilli()) : Long.MAX_VALUE;
        long staleThresholdMs = staleThreshold.toMillis();
        if (message != null && Math.abs(messageAgeMs) <= staleThresholdMs) {
            boolean isClockProblemEnded = logThrottle.reset(clockCondition);
            boolean isNetworkProblemEnded = logThrottle.reset(networkCondition);
            if (isClockProblemEnded || isNetworkProblemEnded) {
                log.info("Cluster messages from peer {} arrive on time again. address={}", serverId, peer.getIpAddress());
            }
        } else if (message != null && Math.abs(message.getAgeMs(heartbeatTime.toEpochMilli())) <= staleThresholdMs) {
            log.atLevel(logThrottle.getLevel(clockCondition, Level.WARN, now)).log(
                    "The clock of cluster peer {} differs from the clock of this server by about {} ms, which is more than {}={}. "
                            + "A running peer can be mistaken for a stopped one. Synchronize the clocks of all cluster members.",
                    serverId, messageAgeMs, ParameterConstants.CLUSTER_PEER_STALE_MS, staleThresholdMs);
        } else {
            log.atLevel(logThrottle.getLevel(networkCondition, Level.WARN, now)).log(
                    "Cluster peer {} is running and updates its database heartbeat, but its cluster messages do not arrive. "
                            + "Allow TCP port {} in both directions between address {} and this server. lastHeartbeat={}, lastClusterMessage={}, myServerId={}",
                    serverId, jcsPort, peer.getIpAddress(), heartbeatTime, message != null ? message.getTimestampAsString() : "none", myServerId);
        }
    }

    private boolean isRejectedServer(String serverId) {
        ClusterMessageConverter messageConverter = converter;
        return messageConverter != null && messageConverter.getRejectedServers().containsKey(serverId);
    }

    /**
     * Versions before 3.18 have no cluster partition ID and refresh their heartbeat only every few minutes, so an unchanged heartbeat says nothing about them.
     */
    private boolean isInMyClusterPartition(NodeHost peer) {
        return myClusterPartitionId != null && myClusterPartitionId.equals(peer.getClusterPartitionId());
    }

    private boolean isPeerOnClusterNetwork(String serverId, String address, boolean isAddressReused, Duration staleThreshold) {
        IClusterCacheCoordinator coordinator = peerNetworkCoordinator;
        if (coordinator == null || !coordinator.detectIfPeerIsStale(serverId, staleThreshold.toMillis())) {
            return true;
        }
        return !isAddressReused && address != null && coordinator.isPeerConnected(serverId, address);
    }

    @Override
    public boolean recordPeerOffline(String serverId) {
        if (serverId == null || isOwnServerId(serverId)) {
            return false;
        }
        return true;
    }

    @Override
    public boolean isPeerOfflineLongEnough(String serverId, long staleThresholdMs) {
        if (peerNetworkCoordinator == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        ClusterServerStatusMessage msg = peerNetworkCoordinator.getPeerStatusMessage(serverId);
        if (msg != null && !isPeerAlive(serverId, msg, now, staleThresholdMs)) {
            return msg.isStale(now, staleThresholdMs);
        }
        return false;
    }

    @Override
    public Set<String> getActiveServerIds() {
        Set<String> active = new HashSet<>();
        if (!isInitialized() || peerNetworkCoordinator == null) {
            return active;
        }
        long staleThresholdMs = ServerConstants.CLUSTER_PEER_STALE_DEFAULT_MS;
        long now = System.currentTimeMillis();
        for (String peerId : peerNetworkCoordinator.getPeerIds()) {
            ClusterServerStatusMessage msg = peerNetworkCoordinator.getPeerStatusMessage(peerId);
            if (isPeerAlive(peerId, msg, now, staleThresholdMs)) {
                active.add(peerId);
            }
        }
        return active;
    }

    private boolean isPeerCommunicationStarted() {
        return isInitialized() && isClusterLockingEnabled && peerNetworkCoordinator != null;
    }

    /**
     * Checks {@code myServerId} (this JVM's own announced identity, valid for its whole lifetime) before falling back to scanning registered engines. Relying
     * on registered engines alone is unsafe: once the last engine unregisters (e.g. after a crash), this JVM's own lingering heartbeat message could be
     * misclassified as belonging to a genuinely new external peer, since there would be no registered engine left to recognize it as "self".
     */
    private boolean isOwnServerId(String serverId) {
        if (serverId.equals(myServerId)) {
            return true;
        }
        for (ISymmetricEngine engine : registeredEngines.values()) {
            if (serverId.equals(engine.getClusterService().getServerId())) {
                return true;
            }
        }
        return false;
    }

    private String getEngineStateMapKey(String peerId, String engineName) {
        return EngineAndPeerStateMap.generateKey(peerId, engineName);
    }

    @Override
    public boolean isClusterPeerListenerStarted() {
        return isClusterPeerListenerStarted;
    }

    /**
     * Initial entry point (without nodes started yet): brings up JCS peer announcement/discovery with no database dependency, so this node is visible to peers
     * quickly. The cluster partition ID and server ID should be resolved as start up parameters.
     */
    @Override
    public synchronized void initialize(ISecurityService securityService, String clusterPartitionId, String serverId, boolean isClusterLockingEnabled,
            Object engineHolder, IStartupParameterService startupParameterService) {
        this.symmetricEngineHolder = engineHolder;
        this.isClusterLockingEnabled = isClusterLockingEnabled;
        myClusterPartitionId = clusterPartitionId;
        myServerId = serverId;
        if (this.isClusterLockingEnabled) {
            initializeClusterCommunicationAndDiscovery(securityService, startupParameterService);
            startClusterHeartbeatThread();
        } else {
            log.info("Clustering is turned off, because {}=false. ServerId={}", ParameterConstants.CLUSTER_LOCKING_ENABLED, serverId);
        }
        this.isInitializationComplete = true;
    }

    private void initializeClusterCommunicationAndDiscovery(ISecurityService securityService, IStartupParameterService startupParameterService) {
        if (!securityService.isInitialized()) {
            securityService.init();
        }
        if (converter == null) {
            converter = new ClusterMessageConverter(securityService, myClusterPartitionId);
        }
        if (peerNetworkCoordinator == null) {
            peerNetworkCoordinator = AppUtils.newInstance(IClusterCacheCoordinator.class, JcsTcpCacheCoordinator.class);
        }
        jcsPort = startupParameterService.getGlobalInt(ServerConstants.CLUSTER_JCS_PORT, DEFAULT_JCS_PORT);
        peerProbe.set(new ClusterPeerProbe(jcsPort, AppUtils.getIpAddress()));
        String discoveryMode = startupParameterService.getGlobalString(ServerConstants.CLUSTER_PEER_DISCOVERY, ServerConstants.CLUSTER_PEER_DISCOVERY_DB);
        if (peerDiscovery == null) {
            ICachePeerServerDiscoveryFactory discoveryFactory = AppUtils.newInstance(ICachePeerServerDiscoveryFactory.class,
                    CachePeerServerDiscoveryFactory.class);
            peerDiscovery = discoveryFactory.create(discoveryMode);
        }
        if (isClusterLockingEnabled) {
            myStartTimeMs = System.currentTimeMillis();
            CacheCoordinatorNetworkSettings networkSettings = new CacheCoordinatorNetworkSettings(myServerId,
                    myClusterPartitionId, jcsPort, discoveryMode, currentHeartbeatMs);
            startClusterPeerListener(networkSettings);
        }
    }

    private synchronized void startClusterPeerListener(CacheCoordinatorNetworkSettings networkSettings) {
        if (isClusterPeerListenerStarted) {
            log.debug("Skipping redundant JCS cluster peer listener start on {}", myServerId);
            return;
        }
        String serverInfo = String.format("serverId=%s, clusterPartitionId=%s, port=%d, discoveryMode=%s, address=%s, version=%s",
                networkSettings.serverId(), networkSettings.clusterPartitionId(), networkSettings.port(), networkSettings.discoveryMode(),
                AppUtils.getIpAddress(), Version.version());
        try {
            log.debug("Starting JCS cluster peer listener on {}", serverInfo);
            peerNetworkCoordinator.start(networkSettings, Collections.emptySet(), converter, peerDiscovery);
            isClusterPeerListenerStarted = true;
            log.info("Started JCS cluster peer listener on {}", serverInfo);
        } catch (Exception ex) {
            log.debug("Failed to start JCS cluster peer listener on " + serverInfo, ex);
            throw new RuntimeException("Failed to start JCS cluster peer listener on " + serverInfo, ex);
        }
    }

    @Override
    public boolean isClusterLockingEnabled() {
        return isClusterLockingEnabled;
    }

    @Override
    public String getClusterPartitionId() {
        return myClusterPartitionId;
    }

    @Override
    public String getServerId() {
        return myServerId;
    }

    @Override
    public long getHeartbeatIntervalMs() {
        return currentHeartbeatMs;
    }

    @Override
    public long getStaleIntervalMs() {
        return currentStaleThresholdMs;
    }

    @Override
    public boolean isAnyPeerInState(String eventType) {
        if (!isInitialized() || peerNetworkCoordinator == null) {
            return false;
        }
        for (String peerId : peerNetworkCoordinator.getPeerIds()) {
            ClusterServerStatusMessage msg = peerNetworkCoordinator.getPeerStatusMessage(peerId);
            if (msg != null && eventType.equals(msg.getEventType())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isAnyPeerOnline() {
        if (!isInitialized() || peerNetworkCoordinator == null) {
            return false;
        }
        long staleThresholdMs = ServerConstants.CLUSTER_PEER_STALE_DEFAULT_MS;
        long now = System.currentTimeMillis();
        for (String peerId : peerNetworkCoordinator.getPeerIds()) {
            if (isPeerAlive(peerId, peerNetworkCoordinator.getPeerStatusMessage(peerId), now, staleThresholdMs)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void broadcastStateToPeers(ClusterPeerServerState state) {
        if (isClusterPeerListenerStarted) {
            sendMessageToPeers(state.getValue());
        }
    }

    @Override
    public void broadcastEngineState(String engineName, ClusteredEngineState engineState) {
        if (!isInitialized()) {
            log.debug("Service was not yet initialized! Skipped broadcastEngineState. engineName={}, engineState={}", engineName, engineState);
            return;
        }
        engineAndPeerStateMap.put(getEngineStateMapKey(myServerId, engineName), engineState);
        if (isClusterPeerListenerStarted) {
            broadcastCurrentEngineStates();
        }
    }

    @Override
    public void rebroadcastCurrentState() {
        if (!isInitialized()) {
            log.warn("Service was not yet initialized! Skipped rebroadcastCurrentState.");
            return;
        }
        if (isClusterPeerListenerStarted) {
            broadcastCurrentStateAndEngines();
        }
    }

    @Override
    public boolean isAnyPeerWithEngineInState(String engineName, ClusteredEngineState engineState) {
        if (!isInitialized() || peerNetworkCoordinator == null) {
            return false;
        }
        long staleThresholdMs = ServerConstants.CLUSTER_PEER_STALE_DEFAULT_MS;
        long now = System.currentTimeMillis();
        String stateValue = engineState.getValue();
        for (String peerId : peerNetworkCoordinator.getPeerIds()) {
            ClusterServerStatusMessage peerStatusMsg = peerNetworkCoordinator.getPeerStatusMessage(peerId);
            if (peerStatusMsg == null || peerStatusMsg.isStale(now, staleThresholdMs)) {
                continue;
            }
            ClusterEngineStateMessage engineStateMsg = peerNetworkCoordinator.getEngineStateMessage(peerId);
            if (engineStateMsg != null && !engineStateMsg.isStale(now, staleThresholdMs)) {
                String engineStateValue = engineStateMsg.getEngineState(engineName);
                if (stateValue.equals(engineStateValue)) {
                    return true;
                }
            }
        }
        return false;
    }

    protected synchronized void startClusterHeartbeatThread() {
        if (this.isHeartbeatLoopRunning || !isClusterPeerListenerStarted) {
            log.debug("Skipping start of cluster peer heartbeat thread because isHeartbeatLoopRunning={} or isClusterPeerListenerStarted={}",
                    this.isHeartbeatLoopRunning, isClusterPeerListenerStarted);
            return;
        }
        this.isHeartbeatLoopRunning = true;
        heartbeatThread = new Thread(() -> runClusterHeartbeatLoop(), THREAD_ID_CLUSTER_HEARTBEAT);
        heartbeatThread.setDaemon(true);
        heartbeatThread.setUncaughtExceptionHandler(this::logFatalHeartbeatError);
        log.debug("Starting cluster peer heartbeat thread = {}", THREAD_ID_CLUSTER_HEARTBEAT);
        heartbeatThread.start();
    }

    @Override
    public synchronized void shutdown() {
        this.isInitializationComplete = false;
        this.isHeartbeatLoopRunning = false;
        if (heartbeatThread != null) {
            try {
                heartbeatThread.interrupt();
            } catch (Exception ex) {
                log.warn("Problem interrupting cluster network heartbeat thread! ", ex);
            }
        }
        engineAndPeerStateMap.setStateForAllEnginesAtServer(myServerId, ClusteredEngineState.OFFLINE);
        if (peerDiscovery != null) {
            peerDiscovery.stop();
            peerDiscovery = null;
        }
        if (peerNetworkCoordinator != null && peerNetworkCoordinator.isInitialized()) {
            try {
                if (isClusterPeerListenerStarted) {
                    broadcastCurrentEngineStates();
                }
                peerNetworkCoordinator.stop();
            } catch (Exception ex) {
                log.warn("Problem stopping network peer coordinator! ", ex);
            }
        }
        peerNetworkCoordinator = null;
        heartbeatThread = null;
        isClusterPeerListenerStarted = false;
    }

    @Override
    public synchronized void announceLeaving() {
        engineAndPeerStateMap.setStateForAllEnginesAtServer(myServerId, ClusteredEngineState.OFFLINE);
        if (peerNetworkCoordinator != null && peerNetworkCoordinator.isInitialized() && isClusterPeerListenerStarted) {
            try {
                sendMessageToPeers(ClusterServerStatusMessage.EVENT_PEER_LEAVING);
                broadcastCurrentEngineStates();
                log.info("Told cluster peers that this server is leaving. myServerId={}, Known peers={}", myServerId,
                        peerNetworkCoordinator.getPeerIds().size());
            } catch (Exception ex) {
                log.warn("Problem announcing departure to cluster peers! ", ex);
            }
        }
    }

    private void broadcastCurrentStateAndEngines() {
        sendMessageToPeers(lastBroadcastEventType);
        broadcastCurrentEngineStates();
    }

    private void broadcastCurrentEngineStates() {
        ClusterEngineStateMessage msg = ClusterEngineStateMessage.fromEngineStates(
                engineAndPeerStateMap, myServerId, myClusterPartitionId);
        peerNetworkCoordinator.sendEngineStates(msg);
    }

    /**
     * Merges the external SymmetricEngineHolder's own engine-state snapshot (Pro edition's multi-engine host process) into engineAndPeerStateMap. Reflection is
     * required because symmetric-core cannot depend on symmetric-server's ISymmetricEngineHolder type.
     */
    private void importCurrentEngineStatesFromHolder() {
        if (symmetricEngineHolder == null) {
            return;
        }
        try {
            engineAndPeerStateMap.importStatesFrom(invokeBuildCurrentEngineStateSnapshot());
        } catch (Exception ex) {
            log.warn("Failed to get engine state snapshot from SymmetricEngineHolder", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private EngineAndPeerStateMap invokeBuildCurrentEngineStateSnapshot() throws Exception {
        return (EngineAndPeerStateMap) symmetricEngineHolder.getClass()
                .getMethod("buildCurrentEngineStateSnapshot", String.class)
                .invoke(symmetricEngineHolder, myServerId);
    }

    private void sendMessageToPeers(String eventType) {
        lastBroadcastEventType = eventType;
        ClusterServerStatusMessage msg = new ClusterServerStatusMessage(eventType, myServerId, myClusterPartitionId, myStartTimeMs);
        peerNetworkCoordinator.sendServerStatus(msg);
    }

    private void runClusterHeartbeatLoop() {
        log.debug("Started cluster peer heartbeat thread={}", THREAD_ID_CLUSTER_HEARTBEAT);
        while (this.isHeartbeatLoopRunning) {
            // Each cycle can switch the context to an engine while it clears locks
            MDC.put(LoggingConstants.CONTEXT_ENGINE, CLUSTERED_CACHE_LOG_CONTEXT);
            try {
                executeClusterHeartbeatAndDiscoveryTick();
            } catch (InterruptedException ex) {
                log.info("Cluster peer heartbeat thread interrupted, shutting down. " + ex.getMessage());
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("Error in cluster peer heartbeat", e);
                pauseAfterFailedHeartbeat();
            }
        }
        log.debug("Ended cluster peer heartbeat thread={}", THREAD_ID_CLUSTER_HEARTBEAT);
    }

    private void logFatalHeartbeatError(Thread thread, Throwable error) {
        log.error("The cluster peer heartbeat thread ended because of a fatal error. Peers will treat this server as stopped and clear its locks. "
                + "Restart this server. myServerId={}", myServerId, error);
    }

    /** Prevents a lasting failure from repeating without a delay and filling the log files. */
    private void pauseAfterFailedHeartbeat() {
        try {
            Thread.sleep(this.currentHeartbeatMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static String elapsedSince(long startTimeMs) {
        return FormatUtils.formatDurationShort(System.currentTimeMillis() - startTimeMs);
    }

    protected void executeClusterHeartbeatAndDiscoveryTick() throws InterruptedException {
        long startTime = System.currentTimeMillis();
        long staleThresholdMs = refreshStaleThreshold();
        long sleepBetweenHeartbeatsMs = refreshSleepBetweenHeartbeats();
        logShortStaleThreshold(sleepBetweenHeartbeatsMs, staleThresholdMs);
        if (this.isClusterLockingEnabled()) {
            log.debug("Proceeding with cluster peer heartbeat processing because isClusterLockingEnabled=true");
            importCurrentEngineStatesFromHolder();
            log.debug("Cluster peer heartbeat loop step 1 (importCurrentEngineStatesFromHolder) done. Elapsed={}", elapsedSince(startTime));
            discoverPeersFromNodeHostTable();
            log.debug("Cluster peer heartbeat loop step 2 (discoverPeersFromNodeHostTable) done. Elapsed={}", elapsedSince(startTime));
            discoverPeersIncomingHeartbeats();
            log.debug("Cluster peer heartbeat loop step 3 (discoverPeersIncomingHeartbeats) done. Elapsed={}", elapsedSince(startTime));
            broadcastCurrentStateAndEngines();
            if (log.isDebugEnabled()) {
                log.debug("Cluster peer heartbeat loop step 4 (broadcastCurrentStateAndEngines) done. Elapsed={}", elapsedSince(startTime));
                logEngineStates();
                logPeerStates();
                logMessageMetrics();
            }
        } else {
            log.debug("Skipped cluster peer heartbeat processing because isClusterLockingEnabled=false");
        }
        updateOwnNodeHostHeartbeat();
        log.debug("Cluster peer heartbeat loop step 5 (updateOwnNodeHostHeartbeat) done. Elapsed={}", elapsedSince(startTime));
        long obsoleteThresholdMs = getObsoleteMs(getAnyEngine());
        purgeObsoletePeers(startTime, obsoleteThresholdMs);
        purgePeerStates(startTime, obsoleteThresholdMs);
        silentPeerTracker.removeNotSeenSince(Instant.ofEpochMilli(startTime - obsoleteThresholdMs));
        if (this.isHeartbeatLoopRunning) {
            sleepUntilNextHeartbeat(startTime, sleepBetweenHeartbeatsMs, staleThresholdMs);
        } else {
            log.debug("Cluster peer heartbeat loop is no longer active, skipping sleep.");
        }
    }

    private void sleepUntilNextHeartbeat(long startTime, long sleepBetweenHeartbeatsMs, long staleThresholdMs) throws InterruptedException {
        // These counts only track remote peers; the current server is also an active member of the cluster, noted separately in the log message below.
        int activeMembersCount = countActivePeers(staleThresholdMs);
        int knownPeersCount = peerNetworkCoordinator.getPeerIds().size();
        long now = System.currentTimeMillis();
        long durationMs = now - startTime;
        long adjustedSleepMs = sleepBetweenHeartbeatsMs - durationMs;
        if (adjustedSleepMs < HEARTBEAT_MIN_SLEEP_DELAY_MS) {
            if (adjustedSleepMs < 0) {
                log.warn(
                        "Cluster peer heartbeat completed, but system is slow - processing took so long that the next cycle is overdue! Active peers={} (plus myself), Known peers={}, myServerId={}, ClusterPartitionId={}, staleThresholdMs={}, Tick duration={} ms, sleepMs={}",
                        activeMembersCount, knownPeersCount, myServerId, myClusterPartitionId, staleThresholdMs, durationMs, adjustedSleepMs);
            } else {
                log.info(
                        "Cluster peer heartbeat completed, but processing took so long that the next cycle is due. Active peers={} (plus myself), Known peers={}, myServerId={}, ClusterPartitionId={}, staleThresholdMs={}, Tick duration={} ms, sleepMs={}",
                        activeMembersCount, knownPeersCount, myServerId, myClusterPartitionId, staleThresholdMs, durationMs, adjustedSleepMs);
            }
            return; // No sleep!
        }
        if (staleThresholdMs > 0 && now - lastHeartbeatSummaryLogMs >= staleThresholdMs) {
            lastHeartbeatSummaryLogMs = now;
            log.info(
                    "Cluster peer heartbeat completed: Active peers={} (plus myself), Known peers={}, myServerId={}, ClusterPartitionId={}, staleThresholdMs={}, Tick duration={} ms, sleepMs={}",
                    activeMembersCount, knownPeersCount, myServerId, myClusterPartitionId, staleThresholdMs, durationMs, adjustedSleepMs);
        } else {
            log.debug(
                    "Cluster peer heartbeat completed: Active peers={} (plus myself), Known peers={}, myServerId={}, ClusterPartitionId={}, staleThresholdMs={}, Tick duration={} ms, sleepMs={}",
                    activeMembersCount, knownPeersCount, myServerId, myClusterPartitionId, staleThresholdMs, durationMs, adjustedSleepMs);
        }
        Thread.sleep(adjustedSleepMs);
    }

    private void logShortStaleThreshold(long heartbeatMs, long staleThresholdMs) {
        if (staleThresholdMs < MIN_HEARTBEATS_PER_STALE_THRESHOLD * heartbeatMs) {
            log.atLevel(logThrottle.getLevel("threshold", Level.WARN, Instant.now())).log(
                    "{}={} is too short for {}={}. One late heartbeat is enough to treat a running peer as stopped and clear its locks. Use a value at least {} times as long.",
                    ParameterConstants.CLUSTER_PEER_STALE_MS, staleThresholdMs, ParameterConstants.CLUSTER_PEER_HEARTBEAT_MS, heartbeatMs,
                    MIN_HEARTBEATS_PER_STALE_THRESHOLD);
        }
    }

    private long refreshSleepBetweenHeartbeats() {
        long sleepBetweenHeartbeatsMs = this.currentHeartbeatMs;
        ISymmetricEngine engine = getAnyEngine();
        if (engine != null) {
            sleepBetweenHeartbeatsMs = engine.getParameterService().getLong(ParameterConstants.CLUSTER_PEER_HEARTBEAT_MS,
                    sleepBetweenHeartbeatsMs);
            if (this.currentHeartbeatMs != sleepBetweenHeartbeatsMs) {
                log.info("Cluster heartbeat interval changed from {} ms to {} ms based on parameters for engine={}",
                        this.currentHeartbeatMs, sleepBetweenHeartbeatsMs, engine.getEngineName());
                this.currentHeartbeatMs = sleepBetweenHeartbeatsMs;
            }
        }
        return sleepBetweenHeartbeatsMs;
    }

    private long refreshStaleThreshold() {
        long staleThresholdMs = this.currentStaleThresholdMs;
        ISymmetricEngine engine = getAnyEngine();
        if (engine != null) {
            staleThresholdMs = engine.getParameterService().getLong(ParameterConstants.CLUSTER_PEER_STALE_MS, staleThresholdMs);
            if (this.currentStaleThresholdMs != staleThresholdMs) {
                log.info("Cluster stale threshold changed from {} ms to {} ms based on parameters for engine={}",
                        this.currentStaleThresholdMs, staleThresholdMs, engine.getEngineName());
                this.currentStaleThresholdMs = staleThresholdMs;
            }
        }
        return staleThresholdMs;
    }

    private long getObsoleteMs(ISymmetricEngine engine) {
        long defaultMs = ServerConstants.CLUSTER_PEER_OBSOLETE_DEFAULT_MS;
        if (engine == null) {
            return defaultMs;
        }
        return engine.getParameterService().getLong(ParameterConstants.CLUSTER_PEER_OBSOLETE_MS, defaultMs);
    }

    /**
     * Stops tracking a peer that has been offline for so long that even staleness check is irrelevant.
     */
    private void purgeObsoletePeers(long now, long obsoleteThresholdMs) {
        for (String peerId : new HashSet<>(peerNetworkCoordinator.getPeerIds())) {
            ClusterServerStatusMessage msg = peerNetworkCoordinator.getPeerStatusMessage(peerId);
            if (msg != null && msg.isStale(now, obsoleteThresholdMs)) {
                peerNetworkCoordinator.removePeer(peerId);
                log.debug("Purged obsolete peer. ServerId={}, LastHeartbeat={}, ObsoleteThresholdMs={}",
                        peerId, msg.getTimestampAsString(), obsoleteThresholdMs);
            }
        }
    }

    /**
     * Peers already removed from the coordinator (e.g. via onPeerLeft/onPeerCrashed) no longer appear in getPeerIds(), so purgeObsoletePeers() can't reach
     * their retained logical state. This sweeps lastPeerStateMap directly, dropping any OFFLINE entry old enough that we no longer need to remember it.
     */
    private void purgePeerStates(long now, long obsoleteThresholdMs) {
        for (Map.Entry<String, IClusteredCacheManager.PeerState> entry : new HashMap<>(lastPeerStateMap).entrySet()) {
            IClusteredCacheManager.PeerState state = entry.getValue();
            if (!state.alive() && (now - state.lastAliveMs()) > obsoleteThresholdMs) {
                lastPeerStateMap.remove(entry.getKey());
                log.debug("Purged obsolete logical peer state. ServerId={}, LastAliveMs={}, ObsoleteThresholdMs={}",
                        entry.getKey(), state.lastAliveMs(), obsoleteThresholdMs);
            }
        }
    }

    /**
     * Refreshes SYM_NODE_HOST.heartbeat_time for every registered engine, local-only (does not sync to other nodes). Skips engines that aren't started yet so
     * avoid race conditions with DB upgrade or startup-related SYM_NODE_HOST updates.
     */
    void updateOwnNodeHostHeartbeat() {
        String engineName = "";
        for (ISymmetricEngine engine : registeredEngines.values()) {
            try {
                engineName = engine.getEngineName();
                if (!engine.isStarted()) {
                    log.debug("Skipped heartbeat_time update for (not started) engine={}", engineName);
                    continue;
                }
                engine.getDataService().updateNodeHostForCurrentNode(true);
            } catch (Exception ex) {
                log.warn("Failed to refresh heartbeat_time for engine=" + engineName, ex);
            }
        }
    }

    /**
     * Adds recently observed server ID (sent us a heartbeat message) to the set of known peers. Rejects peers from different cluster partitions for security.
     */
    private int discoverPeersIncomingHeartbeats() {
        int newPeersCount = 0;
        for (ClusterServerStatusMessage msg : peerNetworkCoordinator.getObservedPeers()) {
            if (addPeer(msg.getServerId(), Instant.ofEpochMilli(msg.getTimestamp()), msg.getClusterPartitionId())) {
                newPeersCount++;
            }
        }
        if (newPeersCount > 0) {
            log.info("Discovered {} new peers from incoming heartbeat messages. My serverId={}, ClusterPartitionId={}",
                    newPeersCount, myServerId, myClusterPartitionId);
        } else {
            log.debug("Discovered {} new peers from incoming heartbeat messages. My serverId={}, ClusterPartitionId={}",
                    newPeersCount, myServerId, myClusterPartitionId);
        }
        return newPeersCount;
    }

    private int discoverPeersFromNodeHostTable() {
        String engineName = "";
        int newPeersCount = 0;
        for (ISymmetricEngine engine : registeredEngines.values()) {
            try {
                engineName = engine.getEngineName();
                if (!engine.isInitialized()) {
                    log.debug("Skipped peer discovery via NODE_HOST for engine={}", engineName);
                    continue;
                }
                newPeersCount += engine.refreshClusterPeersFromNodeHost();
            } catch (Exception ex) {
                log.warn("Failed to complete peer discovery via NODE_HOST for engine=" + engineName, ex);
            }
        }
        if (newPeersCount > 0) {
            log.info("Discovered {} new peers from NODE_HOST.heartbeat_time. My serverId={}, ClusterPartitionId={}",
                    newPeersCount, myServerId, myClusterPartitionId);
        } else {
            log.debug("Discovered {} new peers from NODE_HOST.heartbeat_time. My serverId={}, ClusterPartitionId={}",
                    newPeersCount, myServerId, myClusterPartitionId);
        }
        return newPeersCount;
    }

    private int countActivePeers(long staleThresholdMs) {
        long now = System.currentTimeMillis();
        int activeMembersCount = 0;
        for (String peerId : peerNetworkCoordinator.getPeerIds()) {
            ClusterServerStatusMessage messageFromPeer = peerNetworkCoordinator.getPeerStatusMessage(peerId);
            if (isMessageSourceServerActive(peerId, messageFromPeer, now, staleThresholdMs)) {
                activeMembersCount++;
            }
            ClusterEngineStateMessage engineStateMsg = peerNetworkCoordinator.getEngineStateMessage(peerId);
            for (String engineName : registeredEngines.keySet()) {
                detectEngineStateAndFireEvents(peerId, engineName, engineStateMsg, now, staleThresholdMs);
            }
        }
        return activeMembersCount;
    }

    private void detectEngineStateAndFireEvents(String peerId, String engineName,
            ClusterEngineStateMessage msg, long now, long staleThresholdMs) {
        String key = getEngineStateMapKey(peerId, engineName);
        String engineStateValue = msg != null ? msg.getEngineState(engineName) : null;
        boolean isActive = engineStateValue != null
                && !ClusteredEngineState.OFFLINE.getValue().equals(engineStateValue)
                && !msg.isStale(now, staleThresholdMs);
        boolean wasActive = engineAndPeerStateMap.getOrDefault(key, ClusteredEngineState.OFFLINE) != ClusteredEngineState.OFFLINE;
        if (isActive) {
            try {
                engineAndPeerStateMap.put(key, ClusteredEngineState.fromValue(engineStateValue));
            } catch (IllegalArgumentException ex) {
                log.warn("Received unparseable engine state from peer={}, engine={}, state={}", peerId, engineName, engineStateValue);
            }
        } else if (wasActive) {
            if (msg == null && !isClusterPeerListenerActive()) {
                log.debug(
                        "Skipping detected peer-engine crash, because the local cluster peer communication is not (currently) initialized. Peer={}, engine={}",
                        peerId, engineName);
            } else {
                engineAndPeerStateMap.put(key, ClusteredEngineState.OFFLINE);
                onPeerEngineCrashed(peerId, engineName);
            }
        }
    }

    private boolean isPeerAlive(String peerId, ClusterServerStatusMessage messageFromPeer, long now, long staleThresholdMs) {
        if (messageFromPeer == null) {
            log.debug("Skipping null message from cluster peer={}", peerId);
            return false;
        }
        String eventType = messageFromPeer.getEventType();
        String lastHeartbeatInfo = messageFromPeer.getTimestampAsString();
        if (ClusterServerStatusMessage.EVENT_PEER_LEAVING.equals(eventType)) {
            log.info("Cluster peer sent message about leaving the cluster. Peer={}, Last heartbeat={}, EventType={}",
                    peerId, lastHeartbeatInfo, eventType);
            return false;
        }
        if (messageFromPeer.isStale(now, staleThresholdMs)) {
            if (messageFromPeer.isStale(now, 2 * staleThresholdMs)) {
                log.debug("Last message from cluster peer is very stale! Considering peer inactive. Peer={}, Last heartbeat={}, EventType={}",
                        peerId, lastHeartbeatInfo, eventType);
            } else {
                log.warn("Last message from cluster peer is stale! Considering peer inactive. Peer={}, Last heartbeat={}, EventType={}",
                        peerId, lastHeartbeatInfo, eventType);
            }
            return false;
        }
        if (ClusterServerStatusMessage.EVENT_PEER_JOINING.equals(eventType)
                || ClusterServerStatusMessage.EVENT_PEER_INITIALIZING.equals(eventType)) {
            log.info("Cluster peer is starting up. Peer={}, Last heartbeat={}, EventType={}",
                    peerId, lastHeartbeatInfo, eventType);
            return true;
        }
        if (ClusterServerStatusMessage.EVENT_PEER_DISCOVERY.equals(eventType)) {
            log.info("Cluster peer was discovered via database table and is presumed alive - for now. Peer={}, Last DB heartbeat={}, EventType={}",
                    peerId, lastHeartbeatInfo, eventType);
            return true;
        }
        if (log.isDebugEnabled()) {
            logDebugPeerHeartbeat(peerId, messageFromPeer, now, staleThresholdMs);
        }
        return true;
    }

    private void logDebugPeerHeartbeat(String peerId, ClusterServerStatusMessage messageFromPeer, long now, long staleThresholdMs) {
        String eventType = messageFromPeer.getEventType();
        String lastHeartbeatInfo = messageFromPeer.getTimestampAsString();
        long ageMs = messageFromPeer.getAgeMs(now);
        long heartbeatMs = currentHeartbeatMs;
        if (heartbeatMs > 0) {
            long ageIntervals = ageMs / heartbeatMs;
            if (ageIntervals > 0 && ageIntervals % 20 == 0) {
                log.debug("Cluster peer heartbeat appears to be delayed. Heartbeat.age={} ms, Peer={}, Heartbeat={}",
                        ageMs, peerId, lastHeartbeatInfo);
            } else {
                log.debug("Cluster peer heartbeat. Peer={}, Last heartbeat={}, EventType={}, now={}, staleThresholdMs={}",
                        peerId, lastHeartbeatInfo, eventType, now, staleThresholdMs);
            }
        } else {
            log.debug("Cluster peer heartbeat. Peer={}, Last heartbeat={}, EventType={}, now={}, staleThresholdMs={}",
                    peerId, lastHeartbeatInfo, eventType, now, staleThresholdMs);
        }
    }

    private boolean isMessageSourceServerActive(String peerId, ClusterServerStatusMessage message, long now, long staleThresholdMs) {
        // Future: route to type-specific handlers based on message.getEventType() or the cache region it arrived from.
        // Additional coordinator regions (e.g. cache invalidation) would add branches here without changing the state machine.
        return detectPeerStateAndFireEvents(peerId, message, now, staleThresholdMs);
    }

    private boolean detectPeerStateAndFireEvents(String peerId, ClusterServerStatusMessage messageFromPeer, long now, long staleThresholdMs) {
        boolean peerIsActive = isPeerAlive(peerId, messageFromPeer, now, staleThresholdMs);
        boolean wasAlive = Boolean.TRUE.equals(peerWasPreviouslyAlive.get(peerId));
        if (peerIsActive) {
            peerWasPreviouslyAlive.put(peerId, Boolean.TRUE);
            lastPeerStateMap.put(peerId, new IClusteredCacheManager.PeerState(true, now));
            if (!wasAlive) {
                onPeerJoined(messageFromPeer);
            }
        } else if (wasAlive) {
            if (messageFromPeer == null && !isClusterPeerListenerActive()) {
                log.debug("Skipping peer crash/leave detection for peer={} because the local cluster communication layer is not currently initialized "
                        + "- a null peer read cannot be trusted while our own communication layer is down", peerId);
            } else {
                peerWasPreviouslyAlive.put(peerId, Boolean.FALSE);
                if (messageFromPeer == null || messageFromPeer.isStale(now, staleThresholdMs)) {
                    onPeerCrashed(peerId);
                } else {
                    onPeerLeft(peerId);
                }
            }
        }
        return peerIsActive;
    }

    /**
     * Required to catch disconnect in peer communication due to pending JVM shutdown.
     */
    private boolean isClusterPeerListenerActive() {
        if (!this.isClusterPeerListenerStarted) {
            return false;
        }
        IClusterCacheCoordinator coordinator = peerNetworkCoordinator;
        return coordinator != null && coordinator.isInitialized();
    }

    protected void onPeerJoined(ClusterServerStatusMessage msg) {
        log.debug("Processing peer joined notification. Peer={}, version={}", msg.getServerId(), msg.getVersion());
        long peerStartTimeMs = msg.getStartTimeMs();
        for (ISymmetricEngine engine : registeredEngines.values()) {
            MDC.put(LoggingConstants.CONTEXT_ENGINE, engine.getEngineName());
            if (!authenticateAndJoinClusterPartition(engine, msg)) {
                log.error("Aborting peer joined processing for peer={} because cluster partition authentication failed", msg.getServerId());
                return;
            }
            if (!engine.getClusterService().isClusteringEnabled()) {
                enforceClusterLockingOrExit(msg.getServerId(), peerStartTimeMs);
                return;
            }
        }
        log.info("Cluster peer joined: serverId={} version={}", msg.getServerId(), msg.getVersion());
    }

    /**
     * Decides which side is the "duplicate" instance when a peer is detected but clustering isn't supported.
     */
    private void enforceClusterLockingOrExit(String peerServerId, long peerStartTimeMs) {
        boolean amINewer = myStartTimeMs > peerStartTimeMs
                || (myStartTimeMs == peerStartTimeMs && myServerId.compareTo(peerServerId) > 0);
        if (amINewer) {
            log.error("Detected an existing cluster peer {} while cluster locking is not enforced "
                    + "({}=false, and/or this edition does not support clustering). "
                    + "This node started later, so it is shutting down to avoid data corruption from "
                    + "multiple unclustered instances sharing the same database.",
                    peerServerId, ParameterConstants.CLUSTER_LOCKING_ENABLED);
            exitProcessAction.run();
        } else {
            log.warn("Detected a newer cluster peer {} while cluster locking is not enforced "
                    + "({}=false, and/or this edition does not support clustering). "
                    + "This node started first and will continue running; the newer peer is expected to shut itself down.",
                    peerServerId, ParameterConstants.CLUSTER_LOCKING_ENABLED);
        }
    }

    /**
     * Verifies that a peer claiming to share this engine's cluster partition ID also shares the same keystore contents.
     *
     * @return false if this engine detected the mismatch and initiated shutdown; true to continue processing other engines
     */
    protected boolean authenticateAndJoinClusterPartition(ISymmetricEngine engine, ClusterServerStatusMessage msg) {
        String peerClusterPartitionId = msg.getClusterPartitionId();
        log.debug("Authenticating cluster peer={} for engine={}. peerClusterPartitionId={}, ClusterPartitionId={}",
                msg.getServerId(), engine.getEngineName(), peerClusterPartitionId, myClusterPartitionId);
        if (peerClusterPartitionId == null) {
            log.debug("Peer={} sent no clusterPartitionId — skipping keystore authentication", msg.getServerId());
            return true;
        }
        if (!peerClusterPartitionId.equals(myClusterPartitionId)) {
            log.warn("Rejecting cluster peer={} — clusterPartitionId mismatch indicates different cluster or environment. "
                    + "peerClusterPartitionId={}, ClusterPartitionId={}",
                    msg.getServerId(), peerClusterPartitionId, myClusterPartitionId);
            return true;
        }
        log.debug("Cluster peer shares same clusterPartitionId={}. Peer={}", myClusterPartitionId, msg.getServerId());
        if (Version.isOlderThanVersion(Version.version(), msg.getVersion())) {
            log.debug("Skipping cluster keystore authentication for peer={} — peer version {} is newer than this version {}",
                    msg.getServerId(), msg.getVersion(), Version.version());
            return true;
        }
        if (!isClusterLockingEnabled) {
            log.debug("Skipping cluster keystore authentication for peer={} — {}=false",
                    msg.getServerId(), ParameterConstants.CLUSTER_LOCKING_ENABLED);
            return true;
        }
        log.debug("Cluster keystore authentication succeeded for peer={}", msg.getServerId());
        return true;
    }

    /**
     * Announces departure to cluster peers, stops all registered engines, and reports this JVM as shutting down to the application health tracker, before
     * terminating. Announcing the departure here (rather than relying solely on the JVM shutdown hook that normally drives this) means peers clear this node's
     * locks immediately via {@code onPeerLeft} instead of waiting out the full stale-peer timeout and treating it as a crash.
     */
    private void exitProcess() {
        ApplicationHealthTracker.getTracker().onShutdown();
        shutdown();
        stopRegisteredEngines();
        ApplicationHealthTracker.getTracker().setAlive(false);
        System.exit(1);
    }

    private void stopRegisteredEngines() {
        for (ISymmetricEngine engine : registeredEngines.values()) {
            MDC.put(LoggingConstants.CONTEXT_ENGINE, engine.getEngineName());
            engine.stop();
        }
    }

    protected void onPeerCrashed(String serverId) {
        IClusteredCacheManager.PeerState lastState = lastPeerStateMap.get(serverId);
        log.warn("Cluster peer JVM {} stopped sending heartbeats. Clearing its orphaned locks. Last seen {} ago, staleThresholdMs={}", serverId,
                lastState != null ? elapsedSince(lastState.lastAliveMs()) : "(unknown)", this.currentStaleThresholdMs);
        engineAndPeerStateMap.setStateForAllEnginesAtServer(serverId, ClusteredEngineState.OFFLINE);
        clearLocksForPeer(serverId);
        markPeerStateOffline(serverId);
    }

    protected void onPeerEngineCrashed(String peerId, String engineName) {
        ISymmetricEngine localEngine = registeredEngines.get(engineName);
        if (localEngine == null || !localEngine.isStarted()) {
            log.debug("Skipping orphaned lock clearing for peer={}, engine={} because the local engine is not currently started", peerId, engineName);
            return;
        }
        silentPeerTracker.markHandled(engineName, peerId);
        log.warn("Engine {} on peer {} stopped sending cluster heartbeats! Clearing its orphaned locks.", engineName, peerId);
        MDC.put(LoggingConstants.CONTEXT_ENGINE, engineName);
        localEngine.getClusterService().clearLocksForServer(peerId);
        localEngine.getNodeCommunicationService().clearLocksForServer(peerId);
    }

    protected void onPeerLeft(String serverId) {
        log.info("Cluster peer {} left the cluster. Clearing its locks.", serverId);
        engineAndPeerStateMap.setStateForAllEnginesAtServer(serverId, ClusteredEngineState.OFFLINE);
        clearLocksForPeer(serverId);
        removePeer(serverId);
        markPeerStateOffline(serverId);
    }

    /** Preserves the existing lastAliveMs (when the peer was last confirmed alive) rather than resetting it to now. */
    private void markPeerStateOffline(String serverId) {
        IClusteredCacheManager.PeerState existing = lastPeerStateMap.get(serverId);
        long lastAliveMs = existing != null ? existing.lastAliveMs() : System.currentTimeMillis();
        lastPeerStateMap.put(serverId, new IClusteredCacheManager.PeerState(false, lastAliveMs));
    }

    private void clearLocksForPeer(String serverId) {
        for (ISymmetricEngine engine : registeredEngines.values()) {
            if (!engine.isStarted()) {
                log.debug("Skipping orphaned lock clearing for peer={} on engine={} because the local engine is not currently started",
                        serverId, engine.getEngineName());
                continue;
            }
            MDC.put(LoggingConstants.CONTEXT_ENGINE, engine.getEngineName());
            silentPeerTracker.markHandled(engine.getEngineName(), serverId);
            engine.getClusterService().clearLocksForServer(serverId);
            engine.getNodeCommunicationService().clearLocksForServer(serverId);
        }
    }

    private ISymmetricEngine getAnyEngine() {
        if (registeredEngines.isEmpty()) {
            log.debug("No registered engines available yet.");
            return null;
        }
        return registeredEngines.values().stream().findFirst().orElse(null);
    }

    @Override
    public long generatePeerCoordinationDelay() {
        return pickDelay(this.currentHeartbeatMs, this.currentStaleThresholdMs);
    }

    /**
     * Non-cryptographic jitter to minimize race conditions during simultaneous startups, not security-sensitive.
     */
    public static long pickDelay(long min, long max) {
        if (min > max) {
            throw new IllegalArgumentException("Min must be less than or equal to max");
        }
        if (min == max) {
            log.warn("Min and max are equal, defeating the purpose of minimizing race conditions. Delay={} ms", min);
            return min;
        }
        return ThreadLocalRandom.current().nextLong(max - min + 1) + min;
    }

    private void logMessageMetrics() {
        ClusterMessageConverter messageConverter = converter;
        if (messageConverter != null) {
            messageConverter.logMetrics();
        }
    }

    private void logEngineStates() {
        if (engineAndPeerStateMap.isEmpty()) {
            log.debug("No engine state information available");
        } else {
            engineAndPeerStateMap.forEach((key, state) -> log.debug("Engine state: peerId/engineName={}, state={}", key, state));
        }
    }

    private void logPeerStates() {
        // Union with lastPeerStateMap.keySet(): a peer already removed from the coordinator (onPeerLeft/onPeerCrashed) no longer
        // appears in getPeerIds(), but its retained OFFLINE entry should still be visible until purgePeerStates() ages it out.
        Set<String> peerIds = new HashSet<>(peerNetworkCoordinator.getPeerIds());
        peerIds.addAll(lastPeerStateMap.keySet());
        if (peerIds.isEmpty()) {
            log.debug("No peer information available");
        } else {
            peerIds.forEach(peerId -> {
                IClusteredCacheManager.PeerState peerState = lastPeerStateMap.get(peerId);
                if (peerState != null) {
                    long ageMs = System.currentTimeMillis() - peerState.lastAliveMs();
                    String state = peerState.alive() ? "ALIVE" : "OFFLINE";
                    log.debug("Peer state: peerId={}, state={}, lastAliveMs={}, ageMs={}", peerId, state, peerState.lastAliveMs(), ageMs);
                } else {
                    log.debug("Peer state: peerId={}, state=UNKNOWN", peerId);
                }
            });
        }
    }
}
