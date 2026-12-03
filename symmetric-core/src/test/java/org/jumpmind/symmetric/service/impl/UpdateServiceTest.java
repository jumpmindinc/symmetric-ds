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
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import org.jumpmind.db.sql.ISqlRowMapper;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.Version;
import org.jumpmind.symmetric.common.ContextConstants;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.model.Node;
import org.jumpmind.symmetric.service.IParameterService;
import org.jumpmind.symmetric.update.CheckInAnswerLatestRelease;
import org.jumpmind.symmetric.update.CheckInHealthMetric;
import org.jumpmind.symmetric.update.CheckInHealthSection;
import org.jumpmind.symmetric.update.ICheckInSection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;

class UpdateServiceTest {
    private static final Duration SHORT_TIMEOUT = Duration.ofMillis(300);
    private static final Duration RESPONSIVE_SERVER_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration HANG_GUARD = Duration.ofSeconds(3);
    private static final String UPDATE_PATH = "/api/public/v1/getlatest/symmetricds/community";
    private static final String INSTANCE_ID = "testhost-0b5e1c52-6f0e-4bd4-a1f6-3f3c1d7e9a10";
    private ISymmetricEngine engine;
    private ISqlTemplate sqlTemplateDirty;
    private UpdateService updateService;
    private HttpServer httpServer;
    private URI updateUri;
    private String receivedBody;
    private Duration requestTimeout = RESPONSIVE_SERVER_TIMEOUT;

    @BeforeEach
    void setUp() {
        engine = mock(ISymmetricEngine.class, RETURNS_DEEP_STUBS);
        IParameterService parameterService = mock(IParameterService.class);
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
    void testBuildCheckInWithoutUsage() {
        JsonObject checkIn = updateService.buildCheckIn().toJsonObject();
        assertEquals(1, checkIn.get("payloadVersion").getAsInt());
        assertEquals(INSTANCE_ID, checkIn.get("instanceId").getAsString());
        assertEquals("0b5e1c526f0e4bd4a1f63f3c1d7e9a10", checkIn.get("guid").getAsString());
        assertEquals("community", checkIn.get("edition").getAsString());
        assertEquals(Version.version(), checkIn.get("version").getAsString());
        assertFalse(checkIn.has("usage"));
        assertFalse(checkIn.has("license"));
    }

    @Test
    void testBuildCheckInSavesANewGuidWhenNoneIsStored() {
        when(engine.getContextService().getString(ContextConstants.GUID)).thenReturn(null);
        String guid = updateService.buildCheckIn().toJsonObject().get("guid").getAsString();
        assertEquals(32, guid.length());
    }

    @Test
    void testBuildCheckInWithUsage() {
        Map<String, Object> outgoing = new HashMap<>();
        outgoing.put("batch_count", 11L);
        outgoing.put("byte_count", 2048);
        Map<String, Object> incoming = new HashMap<>();
        incoming.put("batch_count", 22L);
        when(sqlTemplateDirty.queryForMap(anyString(), any(Object[].class))).thenReturn(outgoing).thenReturn(incoming);
        updateService.sendUsage = true;
        JsonObject usage = updateService.buildCheckIn().toJsonObject().getAsJsonObject("usage");
        assertEquals("server", usage.get("nodeId").getAsString());
        assertEquals("server", usage.get("nodeGroupId").getAsString());
        assertEquals("PostgreSQL", usage.get("dbType").getAsString());
        assertEquals("17.2", usage.get("dbVersion").getAsString());
        assertEquals(11L, usage.get("outBatches").getAsLong());
        assertEquals(2048L, usage.get("outBytes").getAsLong());
        assertEquals(0L, usage.get("outRows").getAsLong());
        assertEquals(22L, usage.get("inBatches").getAsLong());
        assertEquals(0, usage.get("clusterNodes").getAsInt());
        assertFalse(usage.has("node_id"));
    }

    @Test
    void testBuildCheckInListsClientDatabasesAndCountsMobileNodes() {
        when(engine.getNodeService().findAllNodes()).thenReturn(Arrays.asList(newClientNode("PostgreSQL", "17.2", "server"),
                newClientNode("PostgreSQL", "17.2", "server"), newClientNode("SQLite", "3.46", "android")));
        updateService.sendUsage = true;
        JsonObject usage = updateService.buildCheckIn().toJsonObject().getAsJsonObject("usage");
        JsonArray clientDatabases = usage.getAsJsonArray("clientDatabases");
        assertEquals(2, clientDatabases.size());
        assertEquals("SQLite", clientDatabases.get(1).getAsJsonObject().get("type").getAsString());
        assertEquals(1, usage.get("mobileNodes").getAsInt());
    }

    @Test
    void testBuildCheckInCountsZeroTrafficWhenTheCountQueryReturnsNoRow() {
        when(sqlTemplateDirty.queryForMap(anyString(), any(Object[].class))).thenReturn(null);
        updateService.sendUsage = true;
        JsonObject usage = updateService.buildCheckIn().toJsonObject().getAsJsonObject("usage");
        assertEquals(0L, usage.get("outBatches").getAsLong());
        assertEquals(0L, usage.get("inRows").getAsLong());
    }

    @Test
    void testBuildCheckInAddsTheSectionsOfASubclass() {
        JsonObject extra = new JsonObject();
        extra.addProperty("holder", "Example Corp");
        UpdateService proLikeService = new UpdateService(engine) {
            @Override
            protected List<ICheckInSection> getCheckInSections() {
                return List.of(newSection("license", extra));
            }
        };
        JsonObject checkIn = proLikeService.buildCheckIn().toJsonObject();
        assertEquals("Example Corp", checkIn.getAsJsonObject("license").get("holder").getAsString());
    }

    @Test
    void testBuildCheckInLeavesOutHealthOnAClientNode() {
        updateService.sendUsage = true;
        JsonObject checkIn = updateService.buildCheckIn().toJsonObject();
        assertTrue(checkIn.has("usage"));
        assertFalse(checkIn.has("health"));
    }

    @Test
    void testBuildCheckInLeavesOutAnEmptyHealthSection() {
        when(engine.isRegistrationNode()).thenReturn(true);
        updateService.sendUsage = true;
        assertFalse(updateService.buildCheckIn().toJsonObject().has("health"));
    }

    @Test
    void testBuildCheckInLeavesOutHealthWhenTheMetricsQueryFails() {
        when(engine.isRegistrationNode()).thenReturn(true);
        when(sqlTemplateDirty.query(anyString(), any(ISqlRowMapper.class), any(Object[].class))).thenThrow(new IllegalStateException("no metric tables"));
        updateService.sendUsage = true;
        JsonObject checkIn = updateService.buildCheckIn().toJsonObject();
        assertTrue(checkIn.has("usage"));
        assertFalse(checkIn.has("health"));
    }

    @Test
    void testBuildCheckInAddsTheHealthSectionWithData() {
        UpdateService registrationService = new UpdateService(engine) {
            @Override
            protected CheckInHealthSection generateHealthSection() {
                return new CheckInHealthSection().addInterval(CheckInHealthMetric.ENGINE_RESTARTS, new Date(), 0, 1, 1);
            }
        };
        registrationService.sendUsage = true;
        JsonObject health = registrationService.buildCheckIn().toJsonObject().getAsJsonObject("health");
        assertEquals(1, health.getAsJsonArray("hours").get(0).getAsJsonObject().get("engineRestarts").getAsLong());
    }

    @Test
    void testBuildCheckInSkipsEmptySectionsOfASubclass() {
        UpdateService proLikeService = new UpdateService(engine) {
            @Override
            protected List<ICheckInSection> getCheckInSections() {
                return List.of(newSection("license", new JsonObject()));
            }
        };
        assertFalse(proLikeService.buildCheckIn().toJsonObject().has("license"));
    }

    private static ICheckInSection newSection(String name, JsonObject body) {
        return new ICheckInSection() {
            @Override
            public String getName() {
                return name;
            }

            @Override
            public JsonObject toJsonObject() {
                return body;
            }
        };
    }

    @Test
    void testCheckForUpdatesPostsTheCheckInAndKeepsTheAnswer() throws IOException {
        startServer("{\"version\":\"99.0.0\",\"link\":\"https://example.com/d\"}");
        updateService.checkForUpdates();
        JsonObject sent = JsonParser.parseString(receivedBody).getAsJsonObject();
        assertEquals("community", sent.get("edition").getAsString());
        assertEquals(INSTANCE_ID, sent.get("instanceId").getAsString());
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

    private Node newClientNode(String databaseType, String databaseVersion, String deploymentType) {
        Node node = new Node("client", "client");
        node.setDatabaseType(databaseType);
        node.setDatabaseVersion(databaseVersion);
        node.setDeploymentType(deploymentType);
        return node;
    }

    private void startServer(String body) throws IOException {
        httpServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        httpServer.createContext(UPDATE_PATH, exchange -> {
            try (GZIPInputStream gzipStream = new GZIPInputStream(exchange.getRequestBody())) {
                receivedBody = new String(gzipStream.readAllBytes(), StandardCharsets.UTF_8);
            }
            byte[] responseBytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, responseBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(responseBytes);
            }
        });
        httpServer.start();
        updateUri = URI.create("http://127.0.0.1:" + httpServer.getAddress().getPort() + UPDATE_PATH);
    }
}
