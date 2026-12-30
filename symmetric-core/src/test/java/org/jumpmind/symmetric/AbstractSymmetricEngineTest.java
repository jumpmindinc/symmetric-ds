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
package org.jumpmind.symmetric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
<<<<<<< HEAD
=======
import java.util.Date;
>>>>>>> 98941067ef (SYM-8454: Probe aged cluster peers before adding them to JCS communication pool (#1506))
import java.util.Map;
import java.util.Properties;

import org.jumpmind.symmetric.service.IClusterService;
import org.jumpmind.symmetric.model.NodeHost;
import org.jumpmind.symmetric.common.ServerConstants;
import org.jumpmind.db.sql.SqlException;
import org.jumpmind.properties.DefaultParameterParser.ParameterMetaData;
import org.jumpmind.symmetric.cache.IClusteredCacheManager;
import org.jumpmind.symmetric.common.ContextConstants;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.model.DbHealthCheckResult;
import org.jumpmind.symmetric.model.StartupParameter.Source;
import org.jumpmind.symmetric.service.IContextService;
import org.jumpmind.symmetric.service.INodeService;
import org.jumpmind.symmetric.service.impl.ParameterService;
import org.jumpmind.symmetric.util.IDatabaseHealthTracker;
import org.jumpmind.symmetric.util.TypedPropertiesFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

class AbstractSymmetricEngineTest {
    private AbstractSymmetricEngine engine;

    @BeforeEach
    public void setup() {
        engine = mock(AbstractSymmetricEngine.class, Mockito.CALLS_REAL_METHODS);
    }

    private void setField(String fieldName, Object value) throws Exception {
        Field field = AbstractSymmetricEngine.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(engine, value);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Source> callFindKnownEnginePropertiesFileSources() throws Exception {
        Method method = AbstractSymmetricEngine.class.getDeclaredMethod("findKnownEnginePropertiesFileSources");
        method.setAccessible(true);
        return (Map<String, Source>) method.invoke(engine);
    }

    @Test
    void testRefreshClusterPeers_clusterLockingDisabledAtStartup_skipsPeerRefresh() throws Exception {
        IClusteredCacheManager clusteredCacheManager = mock(IClusteredCacheManager.class);
        INodeService nodeService = mock(INodeService.class);
        when(clusteredCacheManager.isClusterLockingEnabled()).thenReturn(false);
        setField("clusteredCacheManager", clusteredCacheManager);
        setField("nodeService", nodeService);
        assertEquals(0, engine.refreshClusterPeers("00000"));
        verify(nodeService, never()).findNodeHosts(anyString());
        verify(clusteredCacheManager, never()).addPeer(anyString(), any(), any());
    }

    @Test
    void testRefreshClusterPeers_ignoresHostsOlderThanObsoleteParameter() throws Exception {
        IClusteredCacheManager clusteredCacheManager = mock(IClusteredCacheManager.class);
        INodeService nodeService = mock(INodeService.class);
        IClusterService clusterService = mock(IClusterService.class);
        ParameterService parameterService = mock(ParameterService.class);
        NodeHost recentHost = nodeHost("recent", 30_000L);
        NodeHost obsoleteHost = nodeHost("obsolete", 120_000L);
        when(clusteredCacheManager.isClusterLockingEnabled()).thenReturn(true);
        when(clusterService.getServerId()).thenReturn("self");
        when(nodeService.findNodeHosts("00000")).thenReturn(List.of(recentHost, obsoleteHost));
        when(parameterService.getLong(ParameterConstants.CLUSTER_PEER_OBSOLETE_MS, ServerConstants.CLUSTER_PEER_OBSOLETE_DEFAULT_MS))
                .thenReturn(60_000L);
        when(parameterService.getLong(ParameterConstants.CLUSTER_PEER_STALE_MS, ServerConstants.CLUSTER_PEER_STALE_DEFAULT_MS))
                .thenReturn(9_000L);
        setField("clusteredCacheManager", clusteredCacheManager);
        setField("nodeService", nodeService);
        setField("clusterService", clusterService);
        setField("parameterService", parameterService);
        engine.refreshClusterPeers("00000");
        verify(clusteredCacheManager).announceDiscoveredPeer("recent", "10.0.0.2", Instant.ofEpochMilli(recentHost.getHeartbeatTime().getTime()), 9_000L);
        verify(clusteredCacheManager, never()).addPeer(Mockito.eq("obsolete"), any(), any());
        verify(clusteredCacheManager, never()).announceDiscoveredPeer(Mockito.eq("obsolete"), any(), any(), Mockito.anyLong());
    }

    private static NodeHost nodeHost(String hostName, long heartbeatAgeMs) {
        NodeHost host = new NodeHost();
        host.setHostName(hostName);
        host.setIpAddress("10.0.0.2");
        host.setHeartbeatTime(new Date(System.currentTimeMillis() - heartbeatAgeMs));
        return host;
    }

    @Test
    void testFindKnownEnginePropertiesFileSources_typedPropertiesFactoryWithFile_tagsFileKeysAsEnginePropertiesFile(@TempDir File tempDir)
            throws Exception {
        File enginePropertiesFile = new File(tempDir, "engine.properties");
        Properties fileContents = new Properties();
        fileContents.setProperty("engine.name", "myengine");
        try (FileOutputStream out = new FileOutputStream(enginePropertiesFile)) {
            fileContents.store(out, null);
        }
        TypedPropertiesFactory propertiesFactory = new TypedPropertiesFactory();
        propertiesFactory.init(enginePropertiesFile, null);
        setField("propertiesFactory", propertiesFactory);
        Map<String, Source> knownFileSources = callFindKnownEnginePropertiesFileSources();
        assertEquals(Source.ENGINE_PROPERTIES_FILE, knownFileSources.get("engine.name"));
    }

    @Test
    void testFindKnownEnginePropertiesFileSources_typedPropertiesFactoryNoFile_returnsEmptyMap() throws Exception {
        TypedPropertiesFactory propertiesFactory = new TypedPropertiesFactory();
        propertiesFactory.init(null, null);
        setField("propertiesFactory", propertiesFactory);
        assertTrue(callFindKnownEnginePropertiesFileSources().isEmpty());
    }

    @Test
    void testFindKnownEnginePropertiesFileSources_typedPropertiesFactoryFileDoesNotExist_returnsEmptyMap(@TempDir File tempDir) throws Exception {
        TypedPropertiesFactory propertiesFactory = new TypedPropertiesFactory();
        propertiesFactory.init(new File(tempDir, "does-not-exist.properties"), null);
        setField("propertiesFactory", propertiesFactory);
        assertTrue(callFindKnownEnginePropertiesFileSources().isEmpty());
    }

    @Test
    void testFindKnownEnginePropertiesFileSources_nonTypedPropertiesFactoryImplementation_returnsEmptyMap() throws Exception {
        ITypedPropertiesFactory propertiesFactory = mock(ITypedPropertiesFactory.class);
        setField("propertiesFactory", propertiesFactory);
        assertTrue(callFindKnownEnginePropertiesFileSources().isEmpty());
    }

    @SuppressWarnings("unchecked")
    @Test
    void testGetSupplementalStartupParameterMetaData_noProviderRegistered_returnsEmptyMap() throws Exception {
        Method method = AbstractSymmetricEngine.class.getDeclaredMethod("getSupplementalStartupParameterMetaData");
        method.setAccessible(true);
        Map<String, ParameterMetaData> metaData = (Map<String, ParameterMetaData>) method.invoke(engine);
        assertTrue(metaData.isEmpty());
    }

    @Test
    void testDetectStartupDbParametersDifferentFromLastStart_hashMatchesReturnsFalseAndDoesNotSave() throws Exception {
        IContextService contextService = mock(IContextService.class);
        ParameterService parameterService = mock(ParameterService.class);
        when(parameterService.hashParameterValues(any(String[].class))).thenReturn(0x9250fa82);
        when(contextService.getString(ContextConstants.STARTUP_DB_OBJECTS_SETUP_HASH)).thenReturn("0x9250fa82");
        setField("contextService", contextService);
        setField("parameterService", parameterService);
        setField("symmetricDialect", mock(ISymmetricDialect.class));
        assertFalse(engine.detectStartupDbParametersDifferentFromLastStart());
        verify(contextService, never()).save(Mockito.anyString(), Mockito.anyString());
    }

    @Test
    void testDetectStartupDbParametersDifferentFromLastStart_hashDiffersReturnsTrueAndSaves() throws Exception {
        IContextService contextService = mock(IContextService.class);
        ParameterService parameterService = mock(ParameterService.class);
        when(parameterService.hashParameterValues(any(String[].class))).thenReturn(0x9250fa82);
        when(contextService.getString(ContextConstants.STARTUP_DB_OBJECTS_SETUP_HASH)).thenReturn("0xdeadbeef");
        setField("contextService", contextService);
        setField("parameterService", parameterService);
        setField("symmetricDialect", mock(ISymmetricDialect.class));
        assertTrue(engine.detectStartupDbParametersDifferentFromLastStart());
        verify(contextService).save(ContextConstants.STARTUP_DB_OBJECTS_SETUP_HASH, "0x9250fa82");
    }

    @Test
    void testDetectStartupDbParametersDifferentFromLastStart_hashMissingReturnsTrueAndSaves() throws Exception {
        IContextService contextService = mock(IContextService.class);
        ParameterService parameterService = mock(ParameterService.class);
        when(parameterService.hashParameterValues(any(String[].class))).thenReturn(0x9250fa82);
        when(contextService.getString(ContextConstants.STARTUP_DB_OBJECTS_SETUP_HASH)).thenReturn(null);
        setField("contextService", contextService);
        setField("parameterService", parameterService);
        setField("symmetricDialect", mock(ISymmetricDialect.class));
        assertTrue(engine.detectStartupDbParametersDifferentFromLastStart());
        verify(contextService).save(ContextConstants.STARTUP_DB_OBJECTS_SETUP_HASH, "0x9250fa82");
    }

    @Test
    void testDetectStartupDbParametersDifferentFromLastStart_sqlExceptionReturnsTrueAndDoesNotSave() throws Exception {
        IContextService contextService = mock(IContextService.class);
        ParameterService parameterService = mock(ParameterService.class);
        when(parameterService.hashParameterValues(any(String[].class))).thenReturn(0x9250fa82);
        when(contextService.getString(ContextConstants.STARTUP_DB_OBJECTS_SETUP_HASH))
                .thenThrow(new SqlException("relation does not exist"));
        setField("contextService", contextService);
        setField("parameterService", parameterService);
        setField("symmetricDialect", mock(ISymmetricDialect.class));
        assertTrue(engine.detectStartupDbParametersDifferentFromLastStart());
        verify(contextService, never()).save(Mockito.anyString(), Mockito.anyString());
    }

    @Test
    void testComputeCurrentDbParamsHash_returnsHexFormattedString() throws Exception {
        ParameterService parameterService = mock(ParameterService.class);
        when(parameterService.hashParameterValues(any(String[].class))).thenReturn(0xec461721);
        setField("parameterService", parameterService);
        setField("symmetricDialect", mock(ISymmetricDialect.class));
        assertEquals("0xec461721", engine.computeCurrentDbParamsHash());
    }

    @Test
    void testIsRuntimeDbHealthy_noTracker_returnsTrue() {
        assertTrue(engine.isRuntimeDbHealthy());
        assertNull(engine.getLastDbHealthCheckResult());
    }

    @Test
    void testIsRuntimeDbHealthy_delegatesToTracker() throws Exception {
        IDatabaseHealthTracker databaseHealthTracker = mock(IDatabaseHealthTracker.class);
        when(databaseHealthTracker.isRuntimeDbHealthy()).thenReturn(false);
        setField("databaseHealthTracker", databaseHealthTracker);
        assertFalse(engine.isRuntimeDbHealthy());
    }

    @Test
    void testGetLastDbHealthCheckResult_delegatesToTracker() throws Exception {
        IDatabaseHealthTracker databaseHealthTracker = mock(IDatabaseHealthTracker.class);
        DbHealthCheckResult result = new DbHealthCheckResult(Instant.now(), true, "OK");
        when(databaseHealthTracker.getLastResult()).thenReturn(result);
        setField("databaseHealthTracker", databaseHealthTracker);
        assertEquals(result, engine.getLastDbHealthCheckResult());
    }

    @Test
    void testComputeCurrentDbParamsHash_includesEachSchemaParameterOnce() throws Exception {
        ParameterService parameterService = mock(ParameterService.class);
        ISymmetricDialect symmetricDialect = mock(ISymmetricDialect.class);
        String listedName = ParameterConstants.STARTUP_DB_OBJECTS_SETUP_PARAMS[0];
        when(symmetricDialect.getSchemaParameterNames()).thenReturn(List.of("schema.parameter", listedName));
        setField("parameterService", parameterService);
        setField("symmetricDialect", symmetricDialect);
        ArgumentCaptor<String[]> parameterNames = ArgumentCaptor.forClass(String[].class);
        engine.computeCurrentDbParamsHash();
        verify(parameterService).hashParameterValues(parameterNames.capture());
        assertEquals(ParameterConstants.STARTUP_DB_OBJECTS_SETUP_PARAMS.length + 1, parameterNames.getValue().length);
    }
}
