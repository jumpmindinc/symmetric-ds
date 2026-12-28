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

import java.util.List;

import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.ISqlTransaction;
import org.jumpmind.db.sql.SqlException;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.cache.IClusteredCacheManager;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.model.NodeHost;
import org.jumpmind.symmetric.service.IClusterService;
import org.jumpmind.symmetric.service.IExtensionService;
import org.jumpmind.symmetric.service.IParameterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class NodeServiceNodeHostTest {
    private static final String NODE_ID = "node-1";
    private static final String OTHER_NODE_ID = "node-2";
    private ISymmetricDialect symmetricDialect;
    private ISqlTemplate sqlTemplate;
    private ISqlTransaction transaction;
    private IClusteredCacheManager clusteredCacheManager;
    private NodeService nodeService;

    @BeforeEach
    void setUp() {
        ISymmetricEngine engine = mock(ISymmetricEngine.class);
        IParameterService parameterService = mock(IParameterService.class);
        symmetricDialect = mock(ISymmetricDialect.class);
        IExtensionService extensionService = mock(IExtensionService.class);
        IDatabasePlatform platform = mock(IDatabasePlatform.class);
        sqlTemplate = mock(ISqlTemplate.class);
        transaction = mock(ISqlTransaction.class);
        IClusterService clusterService = mock(IClusterService.class);
        clusteredCacheManager = mock(IClusteredCacheManager.class);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getClusteredCacheManager()).thenReturn(clusteredCacheManager);
        when(clusterService.getInstanceId()).thenReturn("instance-1");
        when(clusterService.getServerId()).thenReturn("server-1");
        when(clusteredCacheManager.getClusterPartitionId()).thenReturn("partition-1");
        when(parameterService.getTablePrefix()).thenReturn("sym");
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(platform.getDatabaseInfo()).thenReturn(new DatabaseInfo());
        when(platform.getSqlTemplate()).thenReturn(sqlTemplate);
        when(platform.scrubSql(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(sqlTemplate.startSqlTransaction()).thenReturn(transaction);
        nodeService = spy(new NodeService(engine));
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
        verify(symmetricDialect, never()).disableSyncTriggers(any(ISqlTransaction.class), any(String.class));
    }

    @Test
    void updateNodeHostForCurrentNode_refreshesHostDataOnEveryHeartbeat() {
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        doNothing().when(nodeService).updateNodeHost(any(NodeHost.class));
        when(clusteredCacheManager.getClusterPartitionId()).thenReturn("partition-1", "partition-2");
        nodeService.updateNodeHostForCurrentNode();
        nodeService.updateNodeHostForCurrentNode();
        ArgumentCaptor<NodeHost> captor = ArgumentCaptor.forClass(NodeHost.class);
        verify(nodeService, times(2)).updateNodeHost(captor.capture());
        NodeHost lastWritten = captor.getValue();
        assertEquals("partition-2", lastWritten.getClusterPartitionId());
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
        verify(symmetricDialect, never()).disableSyncTriggers(any(ISqlTransaction.class), any(String.class));
    }

    @Test
    void updateNodeHostForCurrentNode_bypassTriggerWritesWhileTriggersAreDisabledThenCommits() {
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        doNothing().when(nodeService).updateNodeHost(any(ISqlTransaction.class), any(NodeHost.class));
        nodeService.updateNodeHostForCurrentNode(true);
        InOrder inOrder = inOrder(symmetricDialect, nodeService, transaction);
        inOrder.verify(symmetricDialect).disableSyncTriggers(transaction, NODE_ID);
        inOrder.verify(nodeService).updateNodeHost(same(transaction), any(NodeHost.class));
        inOrder.verify(symmetricDialect).enableSyncTriggers(transaction);
        inOrder.verify(transaction).commit();
        inOrder.verify(transaction).close();
        verify(transaction, never()).rollback();
    }

    @Test
    void updateNodeHostForCurrentNode_bypassTriggerRollsBackAndRethrowsWhenWriteFails() {
        SqlException writeFailure = new SqlException("write failed");
        doReturn(NODE_ID).when(nodeService).findIdentityNodeId();
        doThrow(writeFailure).when(nodeService).updateNodeHost(any(ISqlTransaction.class), any(NodeHost.class));
        SqlException thrown = assertThrows(SqlException.class, () -> nodeService.updateNodeHostForCurrentNode(true));
        assertSame(writeFailure, thrown);
        verify(transaction).rollback();
        verify(transaction).close();
        verify(transaction, never()).commit();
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
}
