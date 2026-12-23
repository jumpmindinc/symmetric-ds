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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;

import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.common.ContextConstants;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.model.Node;
import org.jumpmind.symmetric.service.IParameterService;
import org.jumpmind.symmetric.update.CheckInAnswerLatestRelease;
import org.jumpmind.symmetric.update.CheckInEnvSection;
import org.jumpmind.symmetric.update.CheckInHealthMetric;
import org.jumpmind.symmetric.update.CheckInHealthSection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;

/**
 * Covers the answer side of the update check: the latest release and its download link. The check-in body is covered by the PRO test suite.
 */
class UpdateServiceTest {
    private static final Duration SHORT_TIMEOUT = Duration.ofMillis(300);
    private static final Duration RESPONSIVE_SERVER_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration HANG_GUARD = Duration.ofSeconds(3);
    private static final String RUNNING_VERSION = "3.19.4";
    private static final String UPDATE_PATH = "/api/public/v1/getlatest/symmetricds/community";
    private static final String INSTANCE_ID = "testhost-0b5e1c52-6f0e-4bd4-a1f6-3f3c1d7e9a10";
    private ISymmetricEngine engine;
    private ISqlTemplate sqlTemplateDirty;
    private IParameterService parameterService;
    private UpdateService updateService;
    private HttpServer httpServer;
    private URI updateUri;
    private Duration requestTimeout = RESPONSIVE_SERVER_TIMEOUT;

    @BeforeEach
    void setUp() {
        engine = mock(ISymmetricEngine.class, RETURNS_DEEP_STUBS);
        parameterService = mock(IParameterService.class);
        when(parameterService.getTablePrefix()).thenReturn("sym");
        ISymmetricDialect symmetricDialect = mock(ISymmetricDialect.class, RETURNS_DEEP_STUBS);
        sqlTemplateDirty = mock(ISqlTemplate.class);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplateDirty);
        when(symmetricDialect.getName()).thenReturn("PostgreSQL");
        when(symmetricDialect.getVersion()).thenReturn("17.2");
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(engine.getClusterService().getInstanceId()).thenReturn(INSTANCE_ID);
        when(engine.getContextService().getString(ContextConstants.GUID)).thenReturn("0b5e1c52-6f0e-4bd4-a1f6-3f3c1d7e9a10");
        when(engine.getNodeService().findIdentity()).thenReturn(new Node("server", "server"));
        when(sqlTemplateDirty.queryForMap(anyString(), any(Object[].class))).thenReturn(new HashMap<>());
        updateService = new UpdateService(engine) {
            @Override
            protected Duration getRequestTimeout() {
                return requestTimeout;
            }

            @Override
            protected URI getUpdateUri() {
                return updateUri;
            }

            @Override
            protected String getRunningVersion() {
                return RUNNING_VERSION;
            }
        };
    }

    @AfterEach
    void tearDown() {
        if (httpServer != null) {
            httpServer.stop(0);
        }
    }

    @Test
    void testGetUpdateUriPointsAtTheCommunityEdition() {
        assertEquals("https://status.jumpmind.com/api/public/v1/getlatest/symmetricds/community", new UpdateService(engine).getUpdateUri().toString());
    }

    @Test
    void testCheckForUpdatesKeepsTheAnswer() throws IOException {
        startServer("{\"version\":\"99.0.0\",\"link\":\"https://example.com/d\"}");
        updateService.checkForUpdates();
        assertEquals("99.0.0", updateService.getLatestVersion());
        assertEquals("https://example.com/d", updateService.getDownloadUrl());
    }

    @Test
    void testCheckForUpdatesHandsAnswerSectionsToASubclass() throws IOException {
        startServer("{\"version\":\"99.0.0\",\"notice\":{\"level\":\"info\"}}");
        List<JsonObject> notices = new ArrayList<>();
        UpdateService proLikeService = new UpdateService(engine) {
            @Override
            protected URI getUpdateUri() {
                return updateUri;
            }

            @Override
            protected void acceptAnswer(CheckInAnswerLatestRelease answer) {
                super.acceptAnswer(answer);
                answer.getSection("notice").ifPresent(notices::add);
            }
        };
        proLikeService.checkForUpdates();
        assertEquals("99.0.0", proLikeService.getLatestVersion());
        assertEquals(1, notices.size());
        assertEquals("info", notices.get(0).get("level").getAsString());
    }

    @Test
    void testCheckForUpdatesReturnsAfterTimeout() throws IOException {
        requestTimeout = SHORT_TIMEOUT;
        try (ServerSocket silentServer = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            updateUri = URI.create("http://127.0.0.1:" + silentServer.getLocalPort() + UPDATE_PATH);
            assertTimeoutPreemptively(HANG_GUARD, () -> updateService.checkForUpdates());
        }
        assertNull(updateService.getLatestVersion());
        assertFalse(updateService.isNewVersionAvailable());
    }

    @Test
    void testCheckForUpdatesKeepsNoLinkThatIsMissing() throws IOException {
        startServer("{\"version\":\"99.0.0\"}");
        updateService.checkForUpdates();
        assertEquals("99.0.0", updateService.getLatestVersion());
        assertNull(updateService.getDownloadUrl());
    }

    @Test
    void testCheckForUpdatesKeepsThePreviousAnswerWhenTheServerFails() throws IOException {
        startServer("{\"version\":\"99.0.0\",\"link\":\"https://example.com/d\"}");
        updateService.checkForUpdates();
        httpServer.stop(0);
        startServer(503, "{\"version\":\"98.0.0\"}");
        updateService.checkForUpdates();
        assertEquals("99.0.0", updateService.getLatestVersion());
        assertEquals("https://example.com/d", updateService.getDownloadUrl());
    }

    @Test
    void testIsNewVersionAvailableWhenTheLatestReleaseIsNewer() throws IOException {
        startServer("{\"version\":\"3.19.5\"}");
        updateService.checkForUpdates();
        assertTrue(updateService.isNewVersionAvailable());
    }

    @Test
    void testIsNewVersionAvailableIsFalseForTheRunningVersion() throws IOException {
        startServer("{\"version\":\"" + RUNNING_VERSION + "\"}");
        updateService.checkForUpdates();
        assertFalse(updateService.isNewVersionAvailable());
    }

    @Test
    void testIsNewVersionAvailableIsFalseForAnOlderRelease() throws IOException {
        startServer("{\"version\":\"3.19.3\"}");
        updateService.checkForUpdates();
        assertFalse(updateService.isNewVersionAvailable());
    }

    @Test
    void testSendUsageStatsFalseLeavesOutUsageAndHealth() {
        UpdateService registrationService = startWithUsageStatsOff(new UpdateService(engine) {
            @Override
            protected CheckInHealthSection generateHealthSection() {
                return new CheckInHealthSection().addInterval(CheckInHealthMetric.ENGINE_RESTARTS, new Date(), 0, 1, 1);
            }
        });
        JsonObject checkIn = registrationService.buildCheckIn().toJsonObject();
        assertFalse(checkIn.has(CheckInEnvSection.SECTION_NAME));
        assertFalse(checkIn.has(CheckInHealthSection.SECTION_NAME));
    }

    @Test
    void testCheckSoftwareUpdatesFindsTheLatestVersionWithUsageStatsOff() throws IOException {
        startServer("{\"version\":\"3.19.5\",\"link\":\"https://example.com/d\"}");
        startWithUsageStatsOff(updateService).checkForUpdates();
        assertEquals("3.19.5", updateService.getLatestVersion());
        assertTrue(updateService.isNewVersionAvailable());
    }

    @Test
    void testIsNewVersionAvailableIsFalseBeforeAnyAnswer() {
        assertFalse(updateService.isNewVersionAvailable());
    }

    private void startServer(String body) throws IOException {
        startServer(200, body);
    }

    private void startServer(int responseCode, String body) throws IOException {
        httpServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        httpServer.createContext(UPDATE_PATH, exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] responseBytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(responseCode, responseBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(responseBytes);
            }
        });
        httpServer.start();
        updateUri = URI.create("http://127.0.0.1:" + httpServer.getAddress().getPort() + UPDATE_PATH);
    }

    private UpdateService startWithUsageStatsOff(UpdateService service) {
        when(parameterService.is(ParameterConstants.SEND_USAGE_STATS, true)).thenReturn(false);
        when(parameterService.is(ParameterConstants.CHECK_SOFTWARE_UPDATES, true)).thenReturn(true);
        when(engine.isRegistrationNode()).thenReturn(true);
        service.init();
        service.stop();
        return service;
    }
}
