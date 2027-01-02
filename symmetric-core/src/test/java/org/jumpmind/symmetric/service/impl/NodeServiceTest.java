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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.ISqlTransaction;
import org.jumpmind.db.sql.SqlException;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.cache.IClusteredCacheManager;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.model.Node;
import org.jumpmind.symmetric.model.NodeHost;
import org.jumpmind.symmetric.model.NodeSecurity;
import org.jumpmind.symmetric.model.ProcessInfo;
import org.jumpmind.symmetric.model.ProcessInfoKey;
import org.jumpmind.symmetric.model.ProcessType;
import org.jumpmind.symmetric.service.FilterCriterion.FilterOption;
import org.jumpmind.symmetric.service.FilterCriterion;
import org.jumpmind.symmetric.service.IClusterService;
import org.jumpmind.symmetric.service.IExtensionService;
import org.jumpmind.symmetric.service.INodeService.AuthenticationStatus;
import org.jumpmind.symmetric.service.IParameterService;
import org.jumpmind.symmetric.statistic.IStatisticManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class NodeServiceTest {
    private static final String DELETED_NODE_ID = "deleted";
    private static final String OTHER_NODE_ID = "other";
    private static final String NODE_ID = "node-1";
    private static final String CLIENT_NODE_ID = "client-1";
    private static final String SERVER_NODE_ID = "server-1";
    private static final String PASSWORD = "correct-password";
    private static final String WRONG_PASSWORD = "wrong-password";
    private static final int MAX_FAILED_LOGINS = 5;
    private final List<ProcessInfo> processInfos = new ArrayList<>();
    private final Map<String, NodeSecurity> cachedSecurities = new HashMap<>();
    private IParameterService parameterService;
    private ISymmetricDialect symmetricDialect;
    private ISqlTemplate sqlTemplate;
    private ISqlTransaction transaction;
    private IClusteredCacheManager clusteredCacheManager;
    private NodeService nodeService;

    @BeforeEach
    void setUp() {
        ISymmetricEngine engine = mock(ISymmetricEngine.class);
        parameterService = mock(IParameterService.class);
        symmetricDialect = mock(ISymmetricDialect.class);
        IDatabasePlatform platform = mock(IDatabasePlatform.class);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        IExtensionService extensionService = mock(IExtensionService.class);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(parameterService.getTablePrefix()).thenReturn("sym");
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(platform.getDatabaseInfo()).thenReturn(new DatabaseInfo());
        IStatisticManager statisticManager = mock(IStatisticManager.class);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(statisticManager.getProcessInfos()).thenReturn(processInfos);
        when(parameterService.getInt(ParameterConstants.NODE_PASSWORD_FAILED_ATTEMPTS)).thenReturn(MAX_FAILED_LOGINS);
        setUpSqlTemplate(platform);
        setUpCluster(engine);
        nodeService = spy(new NodeService(engine));
        setUpClientNode();
    }

    private void setUpSqlTemplate(IDatabasePlatform platform) {
        sqlTemplate = mock(ISqlTemplate.class);
        transaction = mock(ISqlTransaction.class);
        when(platform.getSqlTemplate()).thenReturn(sqlTemplate);
        when(platform.scrubSql(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(sqlTemplate.startSqlTransaction()).thenReturn(transaction);
    }

    private void setUpCluster(ISymmetricEngine engine) {
        IClusterService clusterService = mock(IClusterService.class);
        clusteredCacheManager = mock(IClusteredCacheManager.class);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getClusteredCacheManager()).thenReturn(clusteredCacheManager);
        when(clusterService.getInstanceId()).thenReturn("instance-1");
        when(clusterService.getServerId()).thenReturn("server-1");
        when(clusteredCacheManager.getClusterPartitionId()).thenReturn("partition-1");
    }

    private void setUpClientNode() {
        doReturn(SERVER_NODE_ID).when(nodeService).findIdentityNodeId();
        doReturn(cachedSecurities).when(nodeService).findAllNodeSecurity(true);
        doReturn(null).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        givenNode(true);
    }

    @AfterEach
    void tearDown() {
        Thread.interrupted();
    }

    @Test
    void testInterruptThreadsSkipsCallingThread() {
        processInfos.add(new ProcessInfo(new ProcessInfoKey("import", DELETED_NODE_ID, ProcessType.MANUAL_LOAD)));
        nodeService.interruptThreads(DELETED_NODE_ID);
        assertEquals(false, Thread.currentThread().isInterrupted());
    }

    @Test
    void testInterruptThreadsInterruptsOtherThreadOfTargetNode() {
        Thread worker = addProcessOnOtherThread(new ProcessInfoKey("source", DELETED_NODE_ID, ProcessType.PUSH_JOB_EXTRACT));
        nodeService.interruptThreads(DELETED_NODE_ID);
        verify(worker).interrupt();
    }

    @Test
    void testInterruptThreadsInterruptsOtherThreadOfSourceNode() {
        Thread worker = addProcessOnOtherThread(new ProcessInfoKey(DELETED_NODE_ID, "target", ProcessType.PULL_HANDLER_EXTRACT));
        nodeService.interruptThreads(DELETED_NODE_ID);
        verify(worker).interrupt();
    }

    @Test
    void testInterruptThreadsLeavesOtherNodesAlone() {
        Thread worker = addProcessOnOtherThread(new ProcessInfoKey("source", OTHER_NODE_ID, ProcessType.PUSH_JOB_EXTRACT));
        nodeService.interruptThreads(DELETED_NODE_ID);
        verify(worker, never()).interrupt();
    }

    private Thread addProcessOnOtherThread(ProcessInfoKey key) {
        Thread worker = mock(Thread.class);
        ProcessInfo info = new ProcessInfo(key);
        info.setThread(worker);
        processInfos.add(info);
        return worker;
    }

    @Test
    void toColumnName_convertsCamelCasePropertyId() {
        assertEquals("node_group_id", NodeService.toColumnName("nodeGroupId"));
    }

    @Test
    void toColumnName_keepsSingleWordPropertyId() {
        assertEquals("status", NodeService.toColumnName("status"));
    }

    @Test
    void toColumnName_rejectsPropertyIdWithSqlCharacters() {
        assertThrows(IllegalArgumentException.class, () -> NodeService.toColumnName("nodeId = nodeId or 1=1 --"));
    }

    @Test
    void toColumnName_rejectsPropertyIdWithQuote() {
        assertThrows(IllegalArgumentException.class, () -> NodeService.toColumnName("node'Id"));
    }

    @Test
    void buildWhere_convertsPropertyIdsToColumnNames() {
        List<FilterCriterion> filter = List.of(new FilterCriterion("nodeGroupId", "corp", FilterOption.EQUALS),
                new FilterCriterion("symmetricVersion", "3.18", FilterOption.NOT_EQUALS));
        assertEquals(" where node_group_id = :0 and symmetric_version <> :1", nodeService.buildWhere(filter));
    }

    @Test
    void buildWhere_returnsEmptyForEmptyFilter() {
        assertEquals("", nodeService.buildWhere(List.of()));
    }

    @Test
    void buildWhere_rejectsPropertyIdWithSqlCharacters() {
        List<FilterCriterion> filter = List.of(new FilterCriterion("nodeId = nodeId or 1=1 --", "x", FilterOption.EQUALS));
        assertThrows(IllegalArgumentException.class, () -> nodeService.buildWhere(filter));
    }

    @Test
    void buildOrderBy_sortsByNodeIdDescendingWithoutColumn() {
        assertEquals(" order by node_id desc", nodeService.buildOrderBy(null, null));
    }

    @Test
    void buildOrderBy_convertsColumnAscending() {
        assertEquals(" order by database_type", nodeService.buildOrderBy("databaseType", "ASCENDING"));
    }

    @Test
    void buildOrderBy_convertsColumnDescending() {
        assertEquals(" order by database_type desc", nodeService.buildOrderBy("databaseType", "DESCENDING"));
    }

    @Test
    void buildOrderBy_rejectsColumnWithSqlCharacters() {
        assertThrows(IllegalArgumentException.class, () -> nodeService.buildOrderBy("nodeId; drop table sym_node", "ASCENDING"));
    }

    @Test
    void updateNodeHostForCurrentNode_skipsWriteWhileIdentityIsNotSet() {
        doReturn(null).when(nodeService).findIdentityNodeId();
        nodeService.updateNodeHostForCurrentNode();
        verify(nodeService, never()).updateNodeHost(any(NodeHost.class));
    }

    @Test
    void updateNodeHostForCurrentNode_writesWithRegisteredNodeIdAfterIdentityIsSet() {
        doReturn(null).doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        doNothing().when(nodeService).updateNodeHost(any(NodeHost.class));
        nodeService.updateNodeHostForCurrentNode();
        nodeService.updateNodeHostForCurrentNode();
        ArgumentCaptor<NodeHost> captor = ArgumentCaptor.forClass(NodeHost.class);
        verify(nodeService).updateNodeHost(captor.capture());
        assertEquals(NODE_ID, captor.getValue().getNodeId());
    }

    @Test
    void updateNodeHostForCurrentNode_rebuildsNodeHostWhenIdentityChanges() {
        doReturn(NODE_ID).doReturn(OTHER_NODE_ID).when(nodeService).findIdentityNodeId();
        doNothing().when(nodeService).updateNodeHost(any(NodeHost.class));
        nodeService.updateNodeHostForCurrentNode();
        nodeService.updateNodeHostForCurrentNode();
        ArgumentCaptor<NodeHost> captor = ArgumentCaptor.forClass(NodeHost.class);
        verify(nodeService, times(2)).updateNodeHost(captor.capture());
        List<NodeHost> written = captor.getAllValues();
        assertEquals(NODE_ID, written.get(0).getNodeId());
        assertEquals(OTHER_NODE_ID, written.get(1).getNodeId());
        assertNotSame(written.get(0), written.get(1));
    }

    @Test
    void updateNodeHostForCurrentNode_keepsNodeHostWhenIdentityIsUnchanged() {
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        doNothing().when(nodeService).updateNodeHost(any(NodeHost.class));
        nodeService.updateNodeHostForCurrentNode();
        nodeService.updateNodeHostForCurrentNode();
        ArgumentCaptor<NodeHost> captor = ArgumentCaptor.forClass(NodeHost.class);
        verify(nodeService, times(2)).updateNodeHost(captor.capture());
        List<NodeHost> written = captor.getAllValues();
        assertSame(written.get(0), written.get(1));
    }

    @Test
    void updateNodeHostForCurrentNode_transactionVariantSkipsWriteWhileIdentityIsNotSet() {
        doReturn(null).when(nodeService).findIdentityNodeId();
        nodeService.updateNodeHostForCurrentNode(transaction);
        verify(nodeService, never()).updateNodeHost(any(ISqlTransaction.class), any(NodeHost.class));
    }

    @Test
    void updateNodeHostForCurrentNode_bypassTriggerSkipsTransactionWhileIdentityIsNotSet() {
        doReturn(null).when(nodeService).findIdentityNodeId();
        nodeService.updateNodeHostForCurrentNode(true);
        verify(sqlTemplate, never()).startSqlTransaction();
        verify(symmetricDialect, never()).disableAllSyncTriggers(any(ISqlTransaction.class), any(String.class));
    }

    @Test
    void updateNodeHostForCurrentNode_refreshesHostDataOnEveryHeartbeat() {
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        List<String> writtenPartitionIds = new ArrayList<>();
        doAnswer(invocation -> {
            NodeHost written = invocation.getArgument(0);
            writtenPartitionIds.add(written.getClusterPartitionId());
            return null;
        }).when(nodeService).updateNodeHost(any(NodeHost.class));
        when(clusteredCacheManager.getClusterPartitionId()).thenReturn("partition-1", "partition-2");
        nodeService.updateNodeHostForCurrentNode();
        nodeService.updateNodeHostForCurrentNode();
        assertEquals(List.of("partition-1", "partition-2"), writtenPartitionIds);
        ArgumentCaptor<NodeHost> captor = ArgumentCaptor.forClass(NodeHost.class);
        verify(nodeService, times(2)).updateNodeHost(captor.capture());
        NodeHost lastWritten = captor.getValue();
        assertEquals("instance-1", lastWritten.getInstanceId());
        assertEquals("server-1", lastWritten.getHostName());
        assertNotNull(lastWritten.getHeartbeatTime());
    }

    @Test
    void updateNodeHostForCurrentNode_transactionVariantWritesInGivenTransaction() {
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        doNothing().when(nodeService).updateNodeHost(any(ISqlTransaction.class), any(NodeHost.class));
        nodeService.updateNodeHostForCurrentNode(transaction);
        ArgumentCaptor<NodeHost> captor = ArgumentCaptor.forClass(NodeHost.class);
        verify(nodeService).updateNodeHost(same(transaction), captor.capture());
        assertEquals(NODE_ID, captor.getValue().getNodeId());
        assertEquals("partition-1", captor.getValue().getClusterPartitionId());
    }

    @Test
    void updateNodeHostForCurrentNode_withoutBypassTriggerUsesPlainUpdate() {
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        doNothing().when(nodeService).updateNodeHost(any(NodeHost.class));
        nodeService.updateNodeHostForCurrentNode(false);
        verify(nodeService).updateNodeHost(any(NodeHost.class));
        verify(symmetricDialect, never()).disableAllSyncTriggers(any(ISqlTransaction.class), any(String.class));
    }

    @Test
    void updateNodeHostForCurrentNode_bypassTriggerUpdatesWhileAllTriggersAreDisabledThenCommits() {
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        when(transaction.prepareAndExecute(eq(nodeService.getSql("updateNodeHostSql")), any(Object[].class))).thenReturn(1);
        nodeService.updateNodeHostForCurrentNode(true);
        InOrder inOrder = inOrder(symmetricDialect, transaction);
        inOrder.verify(symmetricDialect).disableAllSyncTriggers(transaction, NODE_ID);
        inOrder.verify(transaction).prepareAndExecute(eq(nodeService.getSql("updateNodeHostSql")), any(Object[].class));
        inOrder.verify(symmetricDialect).enableSyncTriggers(transaction);
        inOrder.verify(transaction).commit();
        inOrder.verify(transaction).close();
        verify(transaction, never()).prepareAndExecute(eq(nodeService.getSql("insertNodeHostSql")), any(Object[].class));
        verify(transaction, never()).rollback();
    }

    @Test
    void updateNodeHostForCurrentNode_bypassTriggerInsertsNewHostAfterTriggersAreEnabled() {
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        when(transaction.prepareAndExecute(eq(nodeService.getSql("updateNodeHostSql")), any(Object[].class))).thenReturn(0);
        nodeService.updateNodeHostForCurrentNode(true);
        InOrder inOrder = inOrder(symmetricDialect, transaction);
        inOrder.verify(symmetricDialect).disableAllSyncTriggers(transaction, NODE_ID);
        inOrder.verify(symmetricDialect).enableSyncTriggers(transaction);
        inOrder.verify(transaction).prepareAndExecute(eq(nodeService.getSql("insertNodeHostSql")), any(Object[].class));
        inOrder.verify(transaction).commit();
    }

    @Test
    void updateNodeHostForCurrentNode_bypassTriggerEnablesTriggersBeforeRollbackAndRethrowsWhenWriteFails() {
        SqlException writeFailure = new SqlException("write failed");
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        when(transaction.prepareAndExecute(eq(nodeService.getSql("updateNodeHostSql")), any(Object[].class))).thenThrow(writeFailure);
        SqlException thrown = assertThrows(SqlException.class, () -> nodeService.updateNodeHostForCurrentNode(true));
        assertSame(writeFailure, thrown);
        InOrder inOrder = inOrder(symmetricDialect, transaction);
        inOrder.verify(symmetricDialect).enableSyncTriggers(transaction);
        inOrder.verify(transaction).rollback();
        inOrder.verify(transaction).close();
        verify(transaction, never()).commit();
    }

    @Test
    void updateNodeHostForCurrentNode_bypassTriggerRethrowsWriteFailureWhenTriggersCannotBeEnabled() {
        SqlException writeFailure = new SqlException("write failed");
        SqlException enableFailure = new SqlException("connection closed");
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        when(transaction.prepareAndExecute(eq(nodeService.getSql("updateNodeHostSql")), any(Object[].class))).thenThrow(writeFailure);
        doThrow(enableFailure).when(symmetricDialect).enableSyncTriggers(transaction);
        SqlException thrown = assertThrows(SqlException.class, () -> nodeService.updateNodeHostForCurrentNode(true));
        assertSame(writeFailure, thrown);
        assertSame(enableFailure, thrown.getSuppressed()[0]);
        verify(transaction).rollback();
        verify(transaction).close();
    }

    @Test
    void updateNodeHostForCurrentNode_bypassTriggerRethrowsWriteFailureWhenRollbackFails() {
        SqlException writeFailure = new SqlException("write failed");
        SqlException rollbackFailure = new SqlException("no connection available");
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        when(transaction.prepareAndExecute(eq(nodeService.getSql("updateNodeHostSql")), any(Object[].class))).thenThrow(writeFailure);
        doThrow(rollbackFailure).when(transaction).rollback();
        SqlException thrown = assertThrows(SqlException.class, () -> nodeService.updateNodeHostForCurrentNode(true));
        assertSame(writeFailure, thrown);
        assertSame(rollbackFailure, thrown.getSuppressed()[0]);
        verify(symmetricDialect).enableSyncTriggers(transaction);
        verify(transaction).close();
    }

    @Test
    void updateNodeHostForCurrentNode_bypassTriggerRethrowsWhenTransactionCannotStart() {
        SqlException connectFailure = new SqlException("no connection");
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        when(sqlTemplate.startSqlTransaction()).thenThrow(connectFailure);
        SqlException thrown = assertThrows(SqlException.class, () -> nodeService.updateNodeHostForCurrentNode(true));
        assertSame(connectFailure, thrown);
    }

    @Test
    void deleteNode_withoutSyncChangeEnablesTriggersBeforeCommit() {
        nodeService.deleteNode(DELETED_NODE_ID, false);
        InOrder inOrder = inOrder(symmetricDialect, transaction);
        inOrder.verify(symmetricDialect).disableSyncTriggers(transaction, DELETED_NODE_ID);
        inOrder.verify(transaction).prepareAndExecute(nodeService.getSql("deleteNodeSql"), DELETED_NODE_ID);
        inOrder.verify(symmetricDialect).enableSyncTriggers(transaction);
        inOrder.verify(transaction).commit();
        inOrder.verify(transaction).close();
        verify(transaction, never()).rollback();
    }

    @Test
    void deleteNode_withoutSyncChangeEnablesTriggersBeforeRollbackAndRethrowsWhenDeleteAndRollbackFail() {
        SqlException deleteFailure = new SqlException("delete failed");
        SqlException rollbackFailure = new SqlException("no connection available");
        when(transaction.prepareAndExecute(nodeService.getSql("deleteNodeSql"), DELETED_NODE_ID)).thenThrow(deleteFailure);
        doThrow(rollbackFailure).when(transaction).rollback();
        SqlException thrown = assertThrows(SqlException.class, () -> nodeService.deleteNode(DELETED_NODE_ID, false));
        assertSame(deleteFailure, thrown);
        assertSame(rollbackFailure, thrown.getSuppressed()[0]);
        InOrder inOrder = inOrder(symmetricDialect, transaction);
        inOrder.verify(symmetricDialect).enableSyncTriggers(transaction);
        inOrder.verify(transaction).rollback();
        inOrder.verify(transaction).close();
        verify(transaction, never()).commit();
    }

    @Test
    void deleteNode_withSyncChangeLeavesTriggersUnchangedWhenDeleteFails() {
        when(transaction.prepareAndExecute(nodeService.getSql("deleteNodeSql"), DELETED_NODE_ID)).thenThrow(new SqlException("delete failed"));
        assertThrows(SqlException.class, () -> nodeService.deleteNode(DELETED_NODE_ID, true));
        verify(symmetricDialect, never()).disableSyncTriggers(any(ISqlTransaction.class), anyString());
        verify(symmetricDialect, never()).enableSyncTriggers(any(ISqlTransaction.class));
        verify(transaction).rollback();
        verify(transaction).close();
    }

    @Test
    void updateNodeHost_insertsRowWhenUpdateFindsNone() {
        when(transaction.prepareAndExecute(eq(nodeService.getSql("updateNodeHostSql")), any(Object[].class))).thenReturn(0);
        nodeService.updateNodeHost(transaction, new NodeHost(NODE_ID, "instance-1"));
        verify(transaction).prepareAndExecute(eq(nodeService.getSql("insertNodeHostSql")), any(Object[].class));
    }

    @Test
    void updateNodeHost_keepsExistingRowWhenUpdateFindsIt() {
        when(transaction.prepareAndExecute(eq(nodeService.getSql("updateNodeHostSql")), any(Object[].class))).thenReturn(1);
        nodeService.updateNodeHost(transaction, new NodeHost(NODE_ID, "instance-1"));
        verify(transaction, never()).prepareAndExecute(eq(nodeService.getSql("insertNodeHostSql")), any(Object[].class));
    }

    @Test
    void isNodeAuthorized_acceptsMatchingPasswordFromCache() {
        givenCachedSecurity(createSecurity(CLIENT_NODE_ID, PASSWORD));
        assertEquals(true, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
        verify(nodeService, never()).findNodeSecurity(CLIENT_NODE_ID);
    }

    @Test
    void isNodeAuthorized_refusesWrongPassword() {
        givenCachedSecurity(createSecurity(CLIENT_NODE_ID, PASSWORD));
        assertEquals(false, nodeService.isNodeAuthorized(CLIENT_NODE_ID, WRONG_PASSWORD));
    }

    @Test
    void isNodeAuthorized_refusesBlankStoredPassword() {
        givenCachedSecurity(createSecurity(CLIENT_NODE_ID, ""));
        assertEquals(false, nodeService.isNodeAuthorized(CLIENT_NODE_ID, ""));
    }

    @Test
    void isNodeAuthorized_refusesOwnNodeId() {
        givenCachedSecurity(createSecurity(SERVER_NODE_ID, PASSWORD));
        assertEquals(false, nodeService.isNodeAuthorized(SERVER_NODE_ID, PASSWORD));
    }

    @Test
    void isNodeAuthorized_acceptsAnyPasswordWhileRegistrationIsEnabled() {
        NodeSecurity security = createSecurity(CLIENT_NODE_ID, PASSWORD);
        security.setRegistrationEnabled(true);
        givenCachedSecurity(security);
        assertEquals(true, nodeService.isNodeAuthorized(CLIENT_NODE_ID, WRONG_PASSWORD));
    }

    @Test
    void isNodeAuthorized_readsDatabaseWhenCacheHasNoRow() {
        doReturn(createSecurity(CLIENT_NODE_ID, PASSWORD)).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertEquals(true, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
        assertEquals(false, nodeService.isNodeAuthorized(CLIENT_NODE_ID, WRONG_PASSWORD));
    }

    @Test
    void isNodeAuthorized_refusesNodeWithoutSecurityRow() {
        assertEquals(false, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
    }

    @Test
    void isNodeAuthorized_acceptsLastAttemptBelowFailedLoginLimit() {
        givenCachedSecurity(createSecurityWithFailedLogins(MAX_FAILED_LOGINS - 1));
        assertEquals(true, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
    }

    @Test
    void isNodeAuthorized_refusesAtFailedLoginLimit() {
        givenCachedSecurity(createSecurityWithFailedLogins(MAX_FAILED_LOGINS));
        assertEquals(false, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
    }

    @Test
    void isNodeAuthorized_ignoresFailedLoginsWhenLimitIsDisabled() {
        when(parameterService.getInt(ParameterConstants.NODE_PASSWORD_FAILED_ATTEMPTS)).thenReturn(0);
        givenCachedSecurity(createSecurityWithFailedLogins(MAX_FAILED_LOGINS));
        assertEquals(true, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
        assertStatus(AuthenticationStatus.FORBIDDEN, WRONG_PASSWORD);
    }

    @Test
    void getAuthenticationStatus_requiresRegistrationForUnknownNode() {
        doReturn(null).when(nodeService).findNode(CLIENT_NODE_ID, true);
        doReturn(null).when(nodeService).findNode(CLIENT_NODE_ID, false);
        assertStatus(AuthenticationStatus.REGISTRATION_REQUIRED, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_acceptsNodeRegisteredThroughAnotherClusterMember() {
        Node node = new Node(CLIENT_NODE_ID, "client");
        node.setSyncEnabled(true);
        doReturn(null).when(nodeService).findNode(CLIENT_NODE_ID, true);
        doReturn(node).when(nodeService).findNode(CLIENT_NODE_ID, false);
        doReturn(createSecurity(CLIENT_NODE_ID, PASSWORD)).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.ACCEPTED, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_reportsSyncDisabled() {
        givenNode(false);
        doReturn(createSecurity(CLIENT_NODE_ID, PASSWORD)).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.SYNC_DISABLED, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_requiresRegistrationWhenDisabledNodeHasOpenRegistration() {
        givenNode(false);
        NodeSecurity security = createSecurity(CLIENT_NODE_ID, PASSWORD);
        security.setRegistrationEnabled(true);
        doReturn(security).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.REGISTRATION_REQUIRED, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_forbidsWrongPassword() {
        givenCachedSecurity(createSecurity(CLIENT_NODE_ID, PASSWORD));
        assertStatus(AuthenticationStatus.FORBIDDEN, WRONG_PASSWORD);
    }

    @Test
    void getAuthenticationStatus_forbidsNodeWithoutSecurityRow() {
        assertStatus(AuthenticationStatus.FORBIDDEN, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_reportsLockedFromCacheAndDatabase() {
        NodeSecurity security = createSecurityWithFailedLogins(MAX_FAILED_LOGINS);
        doReturn(security).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.LOCKED, PASSWORD);
        givenCachedSecurity(security);
        assertStatus(AuthenticationStatus.LOCKED, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_reportsFailedDecryptFromCacheAndDatabase() {
        NodeSecurity security = createSecurity(CLIENT_NODE_ID, null);
        doReturn(security).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.FAILED_DECRYPT, PASSWORD);
        givenCachedSecurity(security);
        assertStatus(AuthenticationStatus.FAILED_DECRYPT, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_readsSecurityRowOnceWhenRefusingUncachedNode() {
        doReturn(createSecurity(CLIENT_NODE_ID, PASSWORD)).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.FORBIDDEN, WRONG_PASSWORD);
        verify(nodeService, times(1)).findNodeSecurity(CLIENT_NODE_ID);
    }

    @Test
    void getAuthenticationStatus_skipsSecurityLookupForUnknownNode() {
        doReturn(null).when(nodeService).findNode(CLIENT_NODE_ID, true);
        doReturn(null).when(nodeService).findNode(CLIENT_NODE_ID, false);
        assertStatus(AuthenticationStatus.REGISTRATION_REQUIRED, PASSWORD);
        verify(nodeService, never()).findNodeSecurity(CLIENT_NODE_ID);
    }

    private void assertStatus(AuthenticationStatus expected, String password) {
        assertEquals(expected, nodeService.getAuthenticationStatus(CLIENT_NODE_ID, password));
    }

    private void givenNode(boolean isSyncEnabled) {
        Node node = new Node(CLIENT_NODE_ID, "client");
        node.setSyncEnabled(isSyncEnabled);
        doReturn(node).when(nodeService).findNode(CLIENT_NODE_ID, true);
    }

    private void givenCachedSecurity(NodeSecurity security) {
        cachedSecurities.put(security.getNodeId(), security);
    }

    private NodeSecurity createSecurityWithFailedLogins(int failedLogins) {
        NodeSecurity security = createSecurity(CLIENT_NODE_ID, PASSWORD);
        security.setFailedLogins(failedLogins);
        return security;
    }

    private NodeSecurity createSecurity(String nodeId, String password) {
        NodeSecurity security = new NodeSecurity();
        security.setNodeId(nodeId);
        security.setNodePassword(password);
        return security;
    }
}
