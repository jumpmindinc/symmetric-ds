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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.model.ProcessInfo;
import org.jumpmind.symmetric.model.ProcessInfoKey;
import org.jumpmind.symmetric.model.ProcessType;
import org.jumpmind.symmetric.service.FilterCriterion;
import org.jumpmind.symmetric.service.FilterCriterion.FilterOption;
import org.jumpmind.symmetric.service.IExtensionService;
import org.jumpmind.symmetric.service.IParameterService;
import org.jumpmind.symmetric.statistic.IStatisticManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NodeServiceTest {
    private static final String DELETED_NODE_ID = "deleted";
    private static final String OTHER_NODE_ID = "other";
    private final List<ProcessInfo> processInfos = new ArrayList<>();
    private NodeService nodeService;

    @BeforeEach
    void setUp() {
        ISymmetricEngine engine = mock(ISymmetricEngine.class);
        IParameterService parameterService = mock(IParameterService.class);
        ISymmetricDialect symmetricDialect = mock(ISymmetricDialect.class);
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
        nodeService = new NodeService(engine);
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
}
