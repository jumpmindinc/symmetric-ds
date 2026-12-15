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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.jumpmind.db.platform.DatabaseNamesConstants;
import org.jumpmind.db.platform.DdlException;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.sql.ISqlReadCursor;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.ISqlTransaction;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.common.Constants;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.ext.ISyncEventListener;
import org.jumpmind.symmetric.extract.SelectFromSymDataSource;
import org.jumpmind.symmetric.io.data.CsvConstants;
import org.jumpmind.symmetric.io.data.DataEventType;
import org.jumpmind.symmetric.io.data.IDataWriter;
import org.jumpmind.symmetric.io.data.transform.TransformColumn;
import org.jumpmind.symmetric.io.stage.IStagedResource;
import org.jumpmind.symmetric.io.stage.IStagedResource.State;
import org.jumpmind.symmetric.io.stage.IStagingManager;
import org.jumpmind.symmetric.io.stage.StagedResourceETag;
import org.jumpmind.symmetric.model.AbstractBatch.Status;
import org.jumpmind.symmetric.model.Data;
import org.jumpmind.symmetric.model.ExtractRequest;
import org.jumpmind.symmetric.model.Node;
import org.jumpmind.symmetric.model.NodeChannels;
import org.jumpmind.symmetric.model.OutgoingBatch;
import org.jumpmind.symmetric.model.OutgoingBatches;
import org.jumpmind.symmetric.model.ProcessInfo;
import org.jumpmind.symmetric.model.ProcessInfoKey;
import org.jumpmind.symmetric.model.TableReloadRequest;
import org.jumpmind.symmetric.model.TableReloadStatus;
import org.jumpmind.symmetric.model.TriggerHistory;
import org.jumpmind.symmetric.route.AbstractFileParsingRouter;
import org.jumpmind.symmetric.service.IClusterService;
import org.jumpmind.symmetric.service.IConfigurationService;
import org.jumpmind.symmetric.service.IDataService;
import org.jumpmind.symmetric.service.IExtensionService;
import org.jumpmind.symmetric.service.IInitialLoadService;
import org.jumpmind.symmetric.service.INodeCommunicationService;
import org.jumpmind.symmetric.service.INodeService;
import org.jumpmind.symmetric.service.IOutgoingBatchService;
import org.jumpmind.symmetric.service.IParameterService;
import org.jumpmind.symmetric.service.IRouterService;
import org.jumpmind.symmetric.service.ISequenceService;
import org.jumpmind.symmetric.service.ITransformService;
import org.jumpmind.symmetric.service.ITriggerRouterService;
import org.jumpmind.symmetric.service.impl.DataExtractorService.ExtractMode;
import org.jumpmind.symmetric.service.impl.TransformService.TransformTableNodeGroupLink;
import org.jumpmind.symmetric.statistic.IStatisticManager;
import org.jumpmind.symmetric.transport.IOutgoingTransport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class DataExtractorServiceTest {
    private static final long LOAD_ID = 7929;
    private static final String EXTRACT_TARGET_NODE_ID = "target1";
    private static final String EXTRACT_CHANNEL = "testchannel";
    private static final String EXTRACT_SECOND_CHANNEL = "othertestchannel";
    private static final String EXTRACT_QUEUE = "default";
    private static final Node SELF = new Node("server", "server");
    protected ISymmetricEngine engine;
    protected IStagingManager stagingManager;
    protected INodeService nodeService;
    protected IParameterService parameterService;
    protected DataExtractorService dataExtractorService;
    private ISqlTemplate sqlTemplate;
    private ISqlTemplate sqlTemplateDirty;
    private IDataService dataService;
    private IConfigurationService configurationService;
    private IOutgoingBatchService outgoingBatchService;
    private IRouterService routerService;
    private IInitialLoadService initialLoadService;
    private IExtensionService extensionService;
    private TestableDataExtractorService service;
    private Node targetNode;

    static class TestableDataExtractorService extends DataExtractorService {
        AtomicInteger sendPasses = new AtomicInteger();
        OutgoingBatches pendingBatches;
        List<OutgoingBatch> batchesHandedToExtract;

        TestableDataExtractorService(ISymmetricEngine engine) {
            super(engine);
        }

        @Override
        public List<ExtractRequest> getTablesForExtractByLoadId(long loadId) {
            sendPasses.incrementAndGet();
            return Collections.emptyList();
        }

        @Override
        protected OutgoingBatches loadPendingBatches(ProcessInfo extractInfo, Node targetNode, String queue, IOutgoingTransport transport) {
            return pendingBatches;
        }

        @Override
        protected List<OutgoingBatch> extract(ProcessInfo extractInfo, Node targetNode, List<OutgoingBatch> activeBatches, IDataWriter dataWriter,
                BufferedWriter writer, ExtractMode mode) {
            batchesHandedToExtract = activeBatches;
            return activeBatches;
        }
    }

    @BeforeEach
    void setUp() {
        engine = mock(ISymmetricEngine.class);
        when(engine.getTablePrefix()).thenReturn("sym");
        when(engine.getNodeId()).thenReturn("source");
        TriggerRouterService triggerRouterService = mock(TriggerRouterService.class);
        when(triggerRouterService.getTriggerRoutersByTriggerHist("target", false)).thenReturn(null);
        when(engine.getTriggerRouterService()).thenReturn(triggerRouterService);
        parameterService = mock(IParameterService.class);
        when(parameterService.getTablePrefix()).thenReturn("sym");
        when(engine.getParameterService()).thenReturn(parameterService);
        when(parameterService.is(ParameterConstants.SYNC_EVENT_ENABLED)).thenReturn(true);
        ISymmetricDialect symmetricDialect = mock(ISymmetricDialect.class);
        when(symmetricDialect.getName()).thenReturn("H2");
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        IDatabasePlatform platform = mock(IDatabasePlatform.class);
        when(platform.supportsParametersInSelect()).thenReturn(true);
        when(engine.getDatabasePlatform()).thenReturn(platform);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(symmetricDialect.getSqlReplacementTokens()).thenReturn(new HashMap<String, String>());
        sqlTemplate = mock(ISqlTemplate.class);
        sqlTemplateDirty = mock(ISqlTemplate.class);
        when(platform.getSqlTemplate()).thenReturn(sqlTemplate);
        when(platform.getSqlTemplateDirty()).thenReturn(sqlTemplateDirty);
        dataService = mock(IDataService.class);
        when(engine.getDataService()).thenReturn(dataService);
        stagingManager = mock(IStagingManager.class);
        when(engine.getStagingManager()).thenReturn(stagingManager);
        nodeService = mock(INodeService.class);
        when(engine.getNodeService()).thenReturn(nodeService);
        configurationService = mock(IConfigurationService.class);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(configurationService.getSuspendIgnoreChannelLists()).thenReturn(new NodeChannels());
        outgoingBatchService = mock(IOutgoingBatchService.class);
        when(engine.getOutgoingBatchService()).thenReturn(outgoingBatchService);
        routerService = mock(IRouterService.class);
        when(engine.getRouterService()).thenReturn(routerService);
        initialLoadService = mock(IInitialLoadService.class);
        when(engine.getInitialLoadService()).thenReturn(initialLoadService);
        extensionService = mock(IExtensionService.class);
        when(engine.getExtensionService()).thenReturn(extensionService);
        dataExtractorService = new DataExtractorService(engine);
        service = new TestableDataExtractorService(engine);
        targetNode = new Node();
        when(parameterService.is(ParameterConstants.INITIAL_LOAD_DEFER_CREATE_CONSTRAINTS, false)).thenReturn(true);
        TableReloadRequest createTableLoad = new TableReloadRequest();
        createTableLoad.setCreateTable(true);
        when(dataService.getTableReloadRequest(anyLong())).thenReturn(createTableLoad);
        when(sqlTemplateDirty.queryForLong(any(), anyLong(), any())).thenReturn(0L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void selectFromSymDataSource_csvValuesAreExtracted_triggerRouterIsNotMarkedAsMissing() {
        ISqlReadCursor<Data> cursor = mock(ISqlReadCursor.class);
        TriggerHistory hist = new TriggerHistory("foo", "id", "id");
        hist.setTriggerId(AbstractFileParsingRouter.TRIGGER_ID_FILE_PARSER);
        Data data = new Data(1, "1", "1", DataEventType.INSERT, "foo", new Date(), hist, "default", null, null);
        when(cursor.next()).thenReturn(data);
        when(engine.getDataService().selectDataFor(any(), any(), eq(false))).thenReturn(cursor);
        SelectFromSymDataSource source = new SelectFromSymDataSource(engine, new OutgoingBatch(), new Node(), new Node(), new ProcessInfo(), false);
        assertTrue(source.next().equals(data));
    }

    @Test
    void getStagedResourceForResume_nullBatch_returnsNull() {
        assertNull(dataExtractorService.getStagedResourceForResume(null));
    }

    @Test
    void getStagedResourceForResume_delegatesToStagingManagerLookup() {
        OutgoingBatch batch = new OutgoingBatch();
        batch.setBatchId(123);
        batch.setNodeId("node1");
        IStagedResource resource = mock(IStagedResource.class);
        when(stagingManager.find(Constants.STAGING_CATEGORY_OUTGOING, batch.getStagedLocation(), batch.getBatchId())).thenReturn(resource);
        assertEquals(resource, dataExtractorService.getStagedResourceForResume(batch));
    }

    @Test
    void getResumeEtagIfEligible_resumeDisabled_returnsNull() {
        when(parameterService.is(ParameterConstants.TRANSPORT_HTTP_RESUME_ENABLED)).thenReturn(false);
        IStagedResource resource = mock(IStagedResource.class);
        assertNull(dataExtractorService.getResumeEtagIfEligible(new OutgoingBatch(), resource));
    }

    @Test
    void getResumeEtagIfEligible_nullStagedResource_returnsNull() {
        when(parameterService.is(ParameterConstants.TRANSPORT_HTTP_RESUME_ENABLED)).thenReturn(true);
        assertNull(dataExtractorService.getResumeEtagIfEligible(new OutgoingBatch(), null));
    }

    @Test
    void getResumeEtagIfEligible_resourceNotDone_returnsNull() {
        when(parameterService.is(ParameterConstants.TRANSPORT_HTTP_RESUME_ENABLED)).thenReturn(true);
        IStagedResource resource = mock(IStagedResource.class);
        when(resource.getState()).thenReturn(State.CREATE);
        assertNull(dataExtractorService.getResumeEtagIfEligible(new OutgoingBatch(), resource));
    }

    @Test
    void getResumeEtagIfEligible_resourceNotFileBacked_returnsNull() {
        when(parameterService.is(ParameterConstants.TRANSPORT_HTTP_RESUME_ENABLED)).thenReturn(true);
        IStagedResource resource = mock(IStagedResource.class);
        when(resource.getState()).thenReturn(State.DONE);
        when(resource.isFileResource()).thenReturn(false);
        assertNull(dataExtractorService.getResumeEtagIfEligible(new OutgoingBatch(), resource));
    }

    @Test
    void getResumeEtagIfEligible_nodeNotFound_returnsNull() {
        when(parameterService.is(ParameterConstants.TRANSPORT_HTTP_RESUME_ENABLED)).thenReturn(true);
        IStagedResource resource = mock(IStagedResource.class);
        when(resource.getState()).thenReturn(State.DONE);
        when(resource.isFileResource()).thenReturn(true);
        OutgoingBatch batch = new OutgoingBatch();
        batch.setNodeId("node1");
        when(nodeService.findNode("node1", true)).thenReturn(null);
        assertNull(dataExtractorService.getResumeEtagIfEligible(batch, resource));
    }

    @Test
    void getResumeEtagIfEligible_nodeVersionTooOld_returnsNull() {
        when(parameterService.is(ParameterConstants.TRANSPORT_HTTP_RESUME_ENABLED)).thenReturn(true);
        IStagedResource resource = mock(IStagedResource.class);
        when(resource.getState()).thenReturn(State.DONE);
        when(resource.isFileResource()).thenReturn(true);
        OutgoingBatch batch = new OutgoingBatch();
        batch.setNodeId("node1");
        Node node = new Node();
        node.setSymmetricVersion("3.18.0");
        when(nodeService.findNode("node1", true)).thenReturn(node);
        assertNull(dataExtractorService.getResumeEtagIfEligible(batch, resource));
    }

    @Test
    void getResumeEtagIfEligible_allConditionsMet_returnsEtag() {
        when(parameterService.is(ParameterConstants.TRANSPORT_HTTP_RESUME_ENABLED)).thenReturn(true);
        IStagedResource resource = mock(IStagedResource.class);
        when(resource.getState()).thenReturn(State.DONE);
        when(resource.isFileResource()).thenReturn(true);
        when(resource.getGenerationTime()).thenReturn(1000L);
        when(resource.getSize()).thenReturn(2000L);
        OutgoingBatch batch = new OutgoingBatch();
        batch.setNodeId("node1");
        Node node = new Node();
        node.setSymmetricVersion("3.19.0");
        when(nodeService.findNode("node1", true)).thenReturn(node);
        StagedResourceETag etag = dataExtractorService.getResumeEtagIfEligible(batch, resource);
        assertNotNull(etag);
        assertEquals(1000L, etag.getGenerationTime());
        assertEquals(2000L, etag.getSize());
    }

    @Test
    void writeBatchPreambleExtras_neitherStatsNorEtag_writesBufferUnchanged() throws IOException {
        String content = "\n" + CsvConstants.BATCH + ",1\ndata after batch line";
        char[] buffer = content.toCharArray();
        StringWriter stringWriter = new StringWriter();
        try (BufferedWriter writer = new BufferedWriter(stringWriter)) {
            boolean injected = dataExtractorService.writeBatchPreambleExtras(writer, buffer, buffer.length, "", new OutgoingBatch(), false, null);
            writer.flush();
            assertTrue(injected);
            assertEquals(content, stringWriter.toString());
        }
    }

    @Test
    void writeBatchPreambleExtras_etagOnly_injectsEtagLineAfterBatchLine() throws IOException {
        String content = "\n" + CsvConstants.BATCH + ",1\ndata after batch line";
        char[] buffer = content.toCharArray();
        StringWriter stringWriter = new StringWriter();
        StagedResourceETag etag = new StagedResourceETag(1000L, 2000L);
        try (BufferedWriter writer = new BufferedWriter(stringWriter)) {
            boolean injected = dataExtractorService.writeBatchPreambleExtras(writer, buffer, buffer.length, "", new OutgoingBatch(), false, etag);
            writer.flush();
            assertTrue(injected);
            String result = stringWriter.toString();
            assertTrue(result.contains(CsvConstants.ETAG + "," + etag.toJson()));
            assertTrue(result.endsWith("data after batch line"));
        }
    }

    @Test
    void writeBatchPreambleExtras_statsAndEtag_injectsBothInOrder() throws IOException {
        String content = "\n" + CsvConstants.BATCH + ",1\ndata after batch line";
        char[] buffer = content.toCharArray();
        StringWriter stringWriter = new StringWriter();
        StagedResourceETag etag = new StagedResourceETag(1000L, 2000L);
        OutgoingBatch batch = new OutgoingBatch();
        try (BufferedWriter writer = new BufferedWriter(stringWriter)) {
            boolean injected = dataExtractorService.writeBatchPreambleExtras(writer, buffer, buffer.length, "", batch, true, etag);
            writer.flush();
            assertTrue(injected);
            String result = stringWriter.toString();
            int statsIndex = result.indexOf(CsvConstants.STATS_COLUMNS);
            int etagIndex = result.indexOf(CsvConstants.ETAG + ",");
            assertTrue(statsIndex >= 0);
            assertTrue(etagIndex > statsIndex);
        }
    }

    @Test
    void writeBatchPreambleExtras_noBatchLineFound_writesBufferUnchangedAndReturnsFalse() throws IOException {
        String content = "no batch marker in this text";
        char[] buffer = content.toCharArray();
        StringWriter stringWriter = new StringWriter();
        try (BufferedWriter writer = new BufferedWriter(stringWriter)) {
            boolean injected = dataExtractorService.writeBatchPreambleExtras(writer, buffer, buffer.length, "", new OutgoingBatch(), true,
                    new StagedResourceETag(1L, 2L));
            writer.flush();
            assertFalse(injected);
            assertEquals(content, stringWriter.toString());
        }
    }

    @Test
    void checkSendDeferredForeignKeys_deferConstraintsDisabled_neverSends() {
        when(parameterService.is(ParameterConstants.INITIAL_LOAD_DEFER_CREATE_CONSTRAINTS, false)).thenReturn(false);
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        assertEquals(0, service.sendPasses.get(), "nothing should be sent when constraint deferral is off");
    }

    @Test
    void checkSendDeferredForeignKeys_extractThreadsStillRunning_skipsWithoutConsumingClaim() {
        when(sqlTemplateDirty.queryForLong(any(), anyLong(), any())).thenReturn(3L).thenReturn(0L);
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        assertEquals(0, service.sendPasses.get(), "should skip while other extract threads are incomplete");
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        assertEquals(1, service.sendPasses.get(),
                "a skipped call must not consume the claim; the last thread to finish still has to send");
    }

    @Test
    void checkSendDeferredForeignKeys_calledAgainForSameLoad_sendsOnlyOnce() {
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        assertEquals(1, service.sendPasses.get(), "second call for the same load must be a no-op");
    }

    @Test
    void checkSendDeferredForeignKeys_differentLoads_eachLoadSendsOnce() {
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        service.checkSendDeferredForeignKeys(LOAD_ID + 1, targetNode);
        assertEquals(2, service.sendPasses.get(), "the claim is per load, not global");
    }

    @Test
    void checkSendDeferredForeignKeys_concurrentExtractThreads_exactlyOneSends() throws Exception {
        int threadCount = 8;
        CyclicBarrier lineUp = new CyclicBarrier(threadCount);
        Callable<Void> race = () -> {
            lineUp.await();
            service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
            return null;
        };
        ExecutorService threads = Executors.newFixedThreadPool(threadCount);
        try {
            for (Future<Void> result : threads.invokeAll(Collections.nCopies(threadCount, race))) {
                result.get();
            }
        } finally {
            threads.shutdown();
        }
        assertEquals(1, service.sendPasses.get(),
                "all racing extract threads see zero incomplete requests, but only one may send (SYM-7929)");
    }

    @Test
    void handleLoadTerminated_releasesClaim_soANewLoadRunCanSendAgain() {
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        assertEquals(1, service.sendPasses.get());
        TableReloadStatus status = new TableReloadStatus();
        status.setLoadId((int) LOAD_ID);
        status.setFullLoad(true);
        status.setCompleted(true);
        service.handleLoadTerminated(mock(ISqlTransaction.class), status, "target");
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        assertEquals(2, service.sendPasses.get(),
                "terminating the load must release its claim so a later load with the same id could send");
    }

    @Test
    void handleLoadTerminated_partialLoad_marksPartialLoadEndedAndReleasesClaim() {
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        TableReloadStatus status = new TableReloadStatus();
        status.setLoadId((int) LOAD_ID);
        status.setFullLoad(false);
        status.setCompleted(true);
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        service.handleLoadTerminated(transaction, status, "target");
        verify(nodeService).setPartialLoadEnded(transaction, "target");
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        assertEquals(2, service.sendPasses.get(), "a terminated partial load must release its claim too");
    }

    @Test
    void updateExtractRequestLoadTime_loadReachesTerminalState_marksInitialLoadEndedAndReleasesClaim() {
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        assertEquals(1, service.sendPasses.get());
        TableReloadStatus status = new TableReloadStatus();
        status.setLoadId((int) LOAD_ID);
        status.setFullLoad(true);
        status.setCompleted(true);
        when(dataService.updateTableReloadStatusDataLoaded(any(), anyLong(), any(), anyLong(), anyInt(), anyBoolean())).thenReturn(status);
        OutgoingBatch outgoingBatch = new OutgoingBatch();
        outgoingBatch.setBatchId(1);
        outgoingBatch.setNodeId("target");
        outgoingBatch.setLoadId(LOAD_ID);
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        service.updateExtractRequestLoadTime(transaction, new Date(), outgoingBatch);
        verify(nodeService).setInitialLoadEnded(transaction, "target");
        service.checkSendDeferredForeignKeys(LOAD_ID, targetNode);
        assertEquals(2, service.sendPasses.get(),
                "a load completed through the batch-loaded path must release its deferred-constraints claim");
    }

    @Test
    void testUpdateExtractRequestLoadTime_withTerminatedLoadNotifiesListeners() {
        TableReloadStatus status = new TableReloadStatus();
        status.setLoadId((int) LOAD_ID);
        status.setFullLoad(true);
        status.setCompleted(true);
        when(dataService.updateTableReloadStatusDataLoaded(any(), anyLong(), any(), anyLong(), anyInt(), anyBoolean())).thenReturn(status);
        ISyncEventListener listener = mock(ISyncEventListener.class);
        when(extensionService.getExtensionPointList(ISyncEventListener.class)).thenReturn(List.of(listener));
        OutgoingBatch outgoingBatch = new OutgoingBatch();
        outgoingBatch.setBatchId(1);
        outgoingBatch.setNodeId("target");
        outgoingBatch.setLoadId(LOAD_ID);
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        service.updateExtractRequestLoadTime(transaction, new Date(), outgoingBatch);
        verify(listener).loadTerminated(transaction, status, "target");
    }

    @Test
    void testUpdateExtractRequestLoadTime_withRunningLoadSkipsListeners() {
        TableReloadStatus status = new TableReloadStatus();
        status.setLoadId((int) LOAD_ID);
        status.setFullLoad(true);
        when(dataService.updateTableReloadStatusDataLoaded(any(), anyLong(), any(), anyLong(), anyInt(), anyBoolean())).thenReturn(status);
        ISyncEventListener listener = mock(ISyncEventListener.class);
        when(extensionService.getExtensionPointList(ISyncEventListener.class)).thenReturn(List.of(listener));
        OutgoingBatch outgoingBatch = new OutgoingBatch();
        outgoingBatch.setBatchId(1);
        outgoingBatch.setNodeId("target");
        outgoingBatch.setLoadId(LOAD_ID);
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        service.updateExtractRequestLoadTime(transaction, new Date(), outgoingBatch);
        verify(listener, never()).loadTerminated(any(), any(), any());
    }

    @Test
    void testGetTablesForExtractByLoadId_withTransaction_queriesThroughTransaction() {
        ExtractRequest request = new ExtractRequest();
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        when(transaction.query(any(String.class), any(), aryEq(new Object[] { LOAD_ID, "source" }), isNull())).thenReturn(List.of(request));
        DataExtractorService extractorService = new DataExtractorService(engine);
        assertEquals(List.of(request), extractorService.getTablesForExtractByLoadId(transaction, LOAD_ID));
        verifyNoInteractions(sqlTemplate);
    }

    @Test
    void testGetTablesForExtractByLoadIdAndSourceNodeIdAndNodeId_queriesBySourceAndTarget() {
        ExtractRequest request = new ExtractRequest();
        when(sqlTemplate.query(any(String.class), any(), eq(LOAD_ID), eq("store2"), eq("hub"))).thenReturn(List.of(request));
        DataExtractorService extractorService = new DataExtractorService(engine);
        assertEquals(List.of(request), extractorService.getTablesForExtractByLoadIdAndSourceNodeIdAndNodeId(LOAD_ID, "store2", "hub"));
    }

    @Test
    void testGetTablesForExtractByLoadIdAndSourceNodeIdAndNodeId_withTransaction_queriesThroughTransaction() {
        ExtractRequest request = new ExtractRequest();
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        when(transaction.query(any(String.class), any(), aryEq(new Object[] { LOAD_ID, "store2", "hub" }), isNull())).thenReturn(List.of(request));
        DataExtractorService extractorService = new DataExtractorService(engine);
        assertEquals(List.of(request), extractorService.getTablesForExtractByLoadIdAndSourceNodeIdAndNodeId(transaction, LOAD_ID, "store2", "hub"));
        verifyNoInteractions(sqlTemplate);
    }

    @Test
    void testGetTablesForExtractByLoadIdAndNodeId_withTransaction_queriesThroughTransaction() {
        ExtractRequest request = new ExtractRequest();
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        when(transaction.query(any(String.class), any(), aryEq(new Object[] { LOAD_ID, "target" }), isNull())).thenReturn(List.of(request));
        DataExtractorService extractorService = new DataExtractorService(engine);
        assertEquals(List.of(request), extractorService.getTablesForExtractByLoadIdAndNodeId(transaction, LOAD_ID, "target"));
        verifyNoInteractions(sqlTemplate);
    }

    @Test
    void verifyDdlBuilderAvailable_databaseTypeHasNoDdlBuilder_throwsIllegalStateExceptionNamingTheNode() {
        Node node = new Node("node1", "group1");
        node.setDatabaseType("unmapped");
        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> service.verifyDdlBuilderAvailable(node));
        assertEquals("No DDL builder is available for database 'unmapped'. "
                + "Databases that are not part of SymmetricDS open source require SymmetricDS Pro. "
                + "Please check the database type setting for node 'node1'", exception.getMessage());
        assertInstanceOf(DdlException.class, exception.getCause());
    }

    @Test
    void verifyDdlBuilderAvailable_databaseTypeHasDdlBuilder_doesNotThrow() {
        Node node = new Node("node1", "group1");
        node.setDatabaseType(DatabaseNamesConstants.MYSQL);
        assertDoesNotThrow(() -> service.verifyDdlBuilderAvailable(node));
    }

    @Test
    void extract_failureDuringSendPhase_incrementsDataSentErrorsOnly() throws Exception {
        IStatisticManager statisticManager = mock(IStatisticManager.class);
        IOutgoingBatchService failingOutgoingBatchService = mock(IOutgoingBatchService.class);
        DataExtractorService extractService = spy(buildExtractService(statisticManager, failingOutgoingBatchService));
        OutgoingBatch batch = new OutgoingBatch("target1", "testchannel", Status.NE);
        batch.setBatchId(1);
        when(failingOutgoingBatchService.findOutgoingBatch(1, "target1")).thenReturn(batch);
        doReturn(new DataExtractorService.FutureOutgoingBatch(batch, false)).when(extractService)
                .extractBatch(any(OutgoingBatch.class), any(), any(ProcessInfo.class), any(Node.class), any(), any(), anyList());
        doThrow(new RuntimeException("simulated send failure")).when(extractService)
                .sendOutgoingBatch(any(ProcessInfo.class), any(Node.class), any(OutgoingBatch.class), anyBoolean(), any(), any(), any());
        Node extractTargetNode = new Node();
        extractTargetNode.setNodeId("target1");
        ProcessInfo extractInfo = new ProcessInfo(new ProcessInfoKey("source1", "target1", null));
        List<OutgoingBatch> activeBatches = new ArrayList<OutgoingBatch>();
        activeBatches.add(batch);
        extractService.extract(extractInfo, extractTargetNode, activeBatches, mock(IDataWriter.class), null, ExtractMode.FOR_PAYLOAD_CLIENT);
        verify(statisticManager).incrementDataSentErrors("testchannel", 1);
        verify(statisticManager, never()).incrementDataExtractedErrors(any(), anyLong());
    }

    @Test
    void extract_failureDuringExtractPhase_incrementsDataExtractedErrorsOnly() throws Exception {
        IStatisticManager statisticManager = mock(IStatisticManager.class);
        IOutgoingBatchService failingOutgoingBatchService = mock(IOutgoingBatchService.class);
        DataExtractorService extractService = spy(buildExtractService(statisticManager, failingOutgoingBatchService));
        OutgoingBatch batch = new OutgoingBatch("target1", "testchannel", Status.NE);
        batch.setBatchId(1);
        when(failingOutgoingBatchService.findOutgoingBatch(1, "target1")).thenReturn(batch);
        doThrow(new RuntimeException("simulated extract failure")).when(extractService)
                .extractBatch(any(OutgoingBatch.class), any(), any(ProcessInfo.class), any(Node.class), any(), any(), anyList());
        Node extractTargetNode = new Node();
        extractTargetNode.setNodeId("target1");
        ProcessInfo extractInfo = new ProcessInfo(new ProcessInfoKey("source1", "target1", null));
        List<OutgoingBatch> activeBatches = new ArrayList<OutgoingBatch>();
        activeBatches.add(batch);
        extractService.extract(extractInfo, extractTargetNode, activeBatches, mock(IDataWriter.class), null, ExtractMode.FOR_PAYLOAD_CLIENT);
        verify(statisticManager).incrementDataExtractedErrors("testchannel", 1);
        verify(statisticManager, never()).incrementDataSentErrors(any(), anyLong());
    }

    private DataExtractorService buildExtractService(IStatisticManager statisticManager, IOutgoingBatchService failingOutgoingBatchService) {
        IParameterService testParameterService = mock(IParameterService.class);
        when(testParameterService.getTablePrefix()).thenReturn("sym");
        when(testParameterService.getEngineName()).thenReturn("Test");
        when(testParameterService.is(ParameterConstants.STREAM_TO_FILE_ENABLED)).thenReturn(false);
        when(testParameterService.is(ParameterConstants.SYNCHRONIZE_ALL_JOBS)).thenReturn(false);
        when(testParameterService.getLong(ParameterConstants.DATA_LOADER_SEND_ACK_KEEPALIVE)).thenReturn(30000L);
        when(testParameterService.getLong(ParameterConstants.INITIAL_LOAD_TRANSPORT_MAX_BYTES_TO_SYNC)).thenReturn(Long.MAX_VALUE);
        when(engine.getParameterService()).thenReturn(testParameterService);
        IDatabasePlatform testPlatform = mock(IDatabasePlatform.class);
        ISymmetricDialect testSymmetricDialect = mock(ISymmetricDialect.class);
        when(testSymmetricDialect.getPlatform()).thenReturn(testPlatform);
        when(engine.getSymmetricDialect()).thenReturn(testSymmetricDialect);
        when(engine.getOutgoingBatchService()).thenReturn(failingOutgoingBatchService);
        IRouterService testRouterService = mock(IRouterService.class);
        when(engine.getRouterService()).thenReturn(testRouterService);
        IDataService testDataService = mock(IDataService.class);
        when(engine.getDataService()).thenReturn(testDataService);
        IConfigurationService testConfigurationService = mock(IConfigurationService.class);
        when(engine.getConfigurationService()).thenReturn(testConfigurationService);
        ITriggerRouterService testTriggerRouterService = mock(ITriggerRouterService.class);
        when(engine.getTriggerRouterService()).thenReturn(testTriggerRouterService);
        INodeService testNodeService = mock(INodeService.class);
        Node sourceNode = new Node();
        sourceNode.setNodeId("source1");
        when(testNodeService.findIdentity()).thenReturn(sourceNode);
        when(testNodeService.findIdentityNodeId()).thenReturn("source1");
        when(engine.getNodeService()).thenReturn(testNodeService);
        ITransformService testTransformService = mock(ITransformService.class);
        when(engine.getTransformService()).thenReturn(testTransformService);
        when(statisticManager.newProcessInfo(any(ProcessInfoKey.class)))
                .thenAnswer(invocation -> new ProcessInfo(invocation.getArgument(0)));
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        IStagingManager testStagingManager = mock(IStagingManager.class);
        when(engine.getStagingManager()).thenReturn(testStagingManager);
        INodeCommunicationService testNodeCommunicationService = mock(INodeCommunicationService.class);
        when(engine.getNodeCommunicationService()).thenReturn(testNodeCommunicationService);
        IClusterService testClusterService = mock(IClusterService.class);
        when(engine.getClusterService()).thenReturn(testClusterService);
        ISequenceService testSequenceService = mock(ISequenceService.class);
        when(engine.getSequenceService()).thenReturn(testSequenceService);
        IInitialLoadService testInitialLoadService = mock(IInitialLoadService.class);
        when(engine.getInitialLoadService()).thenReturn(testInitialLoadService);
        return new DataExtractorService(engine);
    }

    @Test
    void extract_localSuspendListRemovesEveryBatch_neverAsksTransportForReservation() {
        IOutgoingTransport transport = reservingTransport();
        service.pendingBatches = batchesOn(EXTRACT_CHANNEL);
        when(configurationService.getSuspendIgnoreChannelLists()).thenReturn(suspending(EXTRACT_CHANNEL));
        List<OutgoingBatch> extracted = service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertTrue(extracted.isEmpty(), "nothing should be extracted when the local list suspends the channel");
        verify(transport, never()).getSuspendIgnoreChannelLists(any(), any(), any());
        verify(transport, never()).openWriter();
    }

    @Test
    void extract_noPendingBatches_neverAsksTransportForReservation() {
        IOutgoingTransport transport = reservingTransport();
        service.pendingBatches = new OutgoingBatches(new ArrayList<OutgoingBatch>());
        List<OutgoingBatch> extracted = service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertTrue(extracted.isEmpty(), "nothing should be extracted when there are no pending batches");
        verify(transport, never()).getSuspendIgnoreChannelLists(any(), any(), any());
    }

    @Test
    void extract_localIgnoreListRemovesEveryBatch_marksBatchIgnoredWithoutReservation() {
        IOutgoingTransport transport = reservingTransport();
        OutgoingBatch batch = new OutgoingBatch(EXTRACT_TARGET_NODE_ID, EXTRACT_CHANNEL, Status.NE);
        service.pendingBatches = new OutgoingBatches(new ArrayList<OutgoingBatch>(Collections.singletonList(batch)));
        when(configurationService.getSuspendIgnoreChannelLists()).thenReturn(ignoring(EXTRACT_CHANNEL));
        service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertEquals(Status.OK, batch.getStatus(), "an ignored batch should be completed rather than left pending");
        assertEquals(1, batch.getIgnoreCount(), "the ignore count should be incremented once");
        verify(outgoingBatchService).updateOutgoingBatches(anyList());
        verify(transport, never()).getSuspendIgnoreChannelLists(any(), any(), any());
    }

    @Test
    void extract_remoteSuspendListRemovesEveryBatch_takesReservationButWritesNothing() {
        IOutgoingTransport transport = reservingTransport();
        service.pendingBatches = batchesOn(EXTRACT_CHANNEL);
        when(transport.getSuspendIgnoreChannelLists(any(), any(), any())).thenReturn(suspending(EXTRACT_CHANNEL));
        List<OutgoingBatch> extracted = service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertTrue(extracted.isEmpty(), "nothing should be extracted when the remote list suspends the channel");
        verify(transport).getSuspendIgnoreChannelLists(any(), any(), any());
        verify(transport, never()).openWriter();
    }

    @Test
    void extract_batchesSurviveBothFilters_takesReservationAndExtracts() {
        IOutgoingTransport transport = reservingTransport();
        service.pendingBatches = batchesOn(EXTRACT_CHANNEL);
        when(transport.getSuspendIgnoreChannelLists(any(), any(), any())).thenReturn(new NodeChannels());
        when(transport.openWriter()).thenReturn(new BufferedWriter(new StringWriter()));
        List<OutgoingBatch> extracted = service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertEquals(1, extracted.size(), "the surviving batch should be extracted");
        assertEquals(1, service.batchesHandedToExtract.size(), "the surviving batch should be handed to the extractor");
        verify(transport).getSuspendIgnoreChannelLists(any(), any(), any());
        verify(transport).openWriter();
    }

    @Test
    void extract_withoutReservation_remoteIgnoreWinsOverLocalSuspend_marksBatchIgnored() {
        IOutgoingTransport transport = mock(IOutgoingTransport.class);
        OutgoingBatch batch = new OutgoingBatch(EXTRACT_TARGET_NODE_ID, EXTRACT_CHANNEL, Status.NE);
        service.pendingBatches = new OutgoingBatches(new ArrayList<OutgoingBatch>(Collections.singletonList(batch)));
        when(configurationService.getSuspendIgnoreChannelLists()).thenReturn(suspending(EXTRACT_CHANNEL));
        NodeChannels combinedChannels = suspending(EXTRACT_CHANNEL);
        combinedChannels.addIgnoreChannels(EXTRACT_TARGET_NODE_ID, EXTRACT_CHANNEL);
        when(transport.getSuspendIgnoreChannelLists(any(), any(), any())).thenReturn(combinedChannels);
        List<OutgoingBatch> extracted = service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertTrue(extracted.isEmpty(), "an ignored batch should not be extracted");
        assertEquals(Status.OK, batch.getStatus(), "the remote ignore should complete the batch even though the local list suspends the channel");
        assertEquals(1, batch.getIgnoreCount(), "the ignore count should be incremented once");
        verify(outgoingBatchService).updateOutgoingBatches(anyList());
        verify(transport, never()).openWriter();
    }

    @Test
    void extract_withoutReservation_suspendListRemovesEveryBatch_leavesBatchPending() {
        IOutgoingTransport transport = mock(IOutgoingTransport.class);
        OutgoingBatch batch = new OutgoingBatch(EXTRACT_TARGET_NODE_ID, EXTRACT_CHANNEL, Status.NE);
        service.pendingBatches = new OutgoingBatches(new ArrayList<OutgoingBatch>(Collections.singletonList(batch)));
        when(transport.getSuspendIgnoreChannelLists(any(), any(), any())).thenReturn(suspending(EXTRACT_CHANNEL));
        List<OutgoingBatch> extracted = service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertTrue(extracted.isEmpty(), "a suspended batch should not be extracted");
        assertEquals(Status.NE, batch.getStatus(), "a suspended batch should stay pending");
        verify(configurationService, never()).getSuspendIgnoreChannelLists();
        verify(transport, never()).openWriter();
    }

    @Test
    void extract_withoutReservation_batchesSurviveFilter_extracts() {
        IOutgoingTransport transport = mock(IOutgoingTransport.class);
        service.pendingBatches = batchesOn(EXTRACT_CHANNEL);
        when(transport.getSuspendIgnoreChannelLists(any(), any(), any())).thenReturn(new NodeChannels());
        when(transport.openWriter()).thenReturn(new BufferedWriter(new StringWriter()));
        List<OutgoingBatch> extracted = service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertEquals(1, extracted.size(), "the surviving batch should be extracted");
        verify(transport).getSuspendIgnoreChannelLists(any(), any(), any());
        verify(transport).openWriter();
    }

    static Stream<Status> pendingStatuses() {
        return Stream.of(Status.RQ, Status.NE, Status.QY, Status.SE, Status.LD, Status.ER, Status.IG, Status.RS);
    }

    @ParameterizedTest
    @MethodSource("pendingStatuses")
    void extract_withReservation_localIgnoreList_marksBatchOkWhateverItsStatus(Status status) {
        IOutgoingTransport transport = reservingTransport();
        OutgoingBatch batch = pendingBatchIn(status);
        when(configurationService.getSuspendIgnoreChannelLists()).thenReturn(ignoring(EXTRACT_CHANNEL));
        service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertEquals(Status.OK, batch.getStatus());
        assertEquals(1, batch.getIgnoreCount());
    }

    @ParameterizedTest
    @MethodSource("pendingStatuses")
    void extract_withReservation_localSuspendList_leavesStatusUnchanged(Status status) {
        IOutgoingTransport transport = reservingTransport();
        OutgoingBatch batch = pendingBatchIn(status);
        when(configurationService.getSuspendIgnoreChannelLists()).thenReturn(suspending(EXTRACT_CHANNEL));
        service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertEquals(status, batch.getStatus());
        assertEquals(0, batch.getIgnoreCount());
    }

    @ParameterizedTest
    @MethodSource("pendingStatuses")
    void extract_withReservation_remoteIgnoreList_marksBatchOkWhateverItsStatus(Status status) {
        IOutgoingTransport transport = reservingTransport();
        OutgoingBatch batch = pendingBatchIn(status);
        when(transport.getSuspendIgnoreChannelLists(any(), any(), any())).thenReturn(ignoring(EXTRACT_CHANNEL));
        service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertEquals(Status.OK, batch.getStatus());
        assertEquals(1, batch.getIgnoreCount());
    }

    @ParameterizedTest
    @MethodSource("pendingStatuses")
    void extract_withoutReservation_ignoreWinsOverSuspend_marksBatchOkWhateverItsStatus(Status status) {
        IOutgoingTransport transport = mock(IOutgoingTransport.class);
        OutgoingBatch batch = pendingBatchIn(status);
        NodeChannels combinedChannels = suspending(EXTRACT_CHANNEL);
        combinedChannels.addIgnoreChannels(EXTRACT_TARGET_NODE_ID, EXTRACT_CHANNEL);
        when(transport.getSuspendIgnoreChannelLists(any(), any(), any())).thenReturn(combinedChannels);
        service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertEquals(Status.OK, batch.getStatus());
        assertEquals(1, batch.getIgnoreCount());
    }

    @ParameterizedTest
    @MethodSource("pendingStatuses")
    void extract_withoutReservation_suspendList_leavesStatusUnchanged(Status status) {
        IOutgoingTransport transport = mock(IOutgoingTransport.class);
        OutgoingBatch batch = pendingBatchIn(status);
        when(transport.getSuspendIgnoreChannelLists(any(), any(), any())).thenReturn(suspending(EXTRACT_CHANNEL));
        service.extract(new ProcessInfo(), extractTarget(), EXTRACT_QUEUE, transport);
        assertEquals(status, batch.getStatus());
        assertEquals(0, batch.getIgnoreCount());
    }

    @Test
    void isRoutingJobStarted_startRouteJob38IsBlank_fallsBackToStartRouteJob() {
        when(parameterService.getString(ParameterConstants.START_ROUTE_JOB_38)).thenReturn(null);
        when(parameterService.is(ParameterConstants.START_ROUTE_JOB)).thenReturn(true);
        assertTrue(service.isRoutingJobStarted(), "the legacy parameter should decide when the 3.8 parameter is blank");
    }

    @Test
    void isRoutingJobStarted_startRouteJob38IsSet_ignoresStartRouteJob() {
        when(parameterService.getString(ParameterConstants.START_ROUTE_JOB_38)).thenReturn("false");
        when(parameterService.is(ParameterConstants.START_ROUTE_JOB)).thenReturn(true);
        when(parameterService.is(ParameterConstants.START_ROUTE_JOB_38)).thenReturn(false);
        assertFalse(service.isRoutingJobStarted(), "the 3.8 parameter should win when it is set");
    }

    @Test
    void routeDataIfRequiredBeforeExtract_routingJobIsStarted_doesNotRoute() {
        when(parameterService.is(ParameterConstants.START_ROUTE_JOB)).thenReturn(true);
        when(parameterService.is(ParameterConstants.ROUTE_ON_EXTRACT)).thenReturn(true);
        service.routeDataIfRequiredBeforeExtract();
        verify(routerService, never()).routeData(anyBoolean());
        verify(initialLoadService, never()).queueLoads(anyBoolean());
    }

    @Test
    void routeDataIfRequiredBeforeExtract_routeOnExtractIsDisabled_doesNotRoute() {
        when(parameterService.is(ParameterConstants.ROUTE_ON_EXTRACT)).thenReturn(false);
        service.routeDataIfRequiredBeforeExtract();
        verify(routerService, never()).routeData(anyBoolean());
        verify(initialLoadService, never()).queueLoads(anyBoolean());
    }

    @Test
    void routeDataIfRequiredBeforeExtract_routingJobIsOffAndRouteOnExtractIsEnabled_routes() {
        when(parameterService.is(ParameterConstants.START_ROUTE_JOB)).thenReturn(false);
        when(parameterService.is(ParameterConstants.ROUTE_ON_EXTRACT)).thenReturn(true);
        service.routeDataIfRequiredBeforeExtract();
        verify(initialLoadService).queueLoads(true);
        verify(routerService).routeData(true);
    }

    @Test
    void filterSuspendedAndIgnoredBatches_nothingIsSuspendedOrIgnored_returnsNoRemovedBatches() {
        OutgoingBatches batches = batchesOn(EXTRACT_CHANNEL);
        List<OutgoingBatch> removed = service.filterSuspendedAndIgnoredBatches(batches, new NodeChannels());
        assertTrue(removed.isEmpty(), "no batch should be reported as removed");
        assertEquals(1, batches.getBatches().size(), "the batch should survive");
    }

    @Test
    void filterSuspendedAndIgnoredBatches_channelIsIgnored_returnsTheIgnoredBatch() {
        OutgoingBatches batches = batchesOn(EXTRACT_CHANNEL);
        OutgoingBatch ignored = batches.getBatches().get(0);
        List<OutgoingBatch> removed = service.filterSuspendedAndIgnoredBatches(batches, ignoring(EXTRACT_CHANNEL));
        assertEquals(1, removed.size(), "the ignored batch should be reported as removed");
        assertSame(ignored, removed.get(0), "the reported batch should be the ignored one");
        assertTrue(batches.getBatches().isEmpty(), "the ignored batch should no longer be pending");
    }

    @Test
    void filterSuspendedAndIgnoredBatches_channelIsSuspended_returnsTheSuspendedBatch() {
        OutgoingBatches batches = batchesOn(EXTRACT_CHANNEL);
        OutgoingBatch suspended = batches.getBatches().get(0);
        List<OutgoingBatch> removed = service.filterSuspendedAndIgnoredBatches(batches, suspending(EXTRACT_CHANNEL));
        assertEquals(1, removed.size(), "the suspended batch should be reported as removed");
        assertSame(suspended, removed.get(0), "the reported batch should be the suspended one");
        assertTrue(batches.getBatches().isEmpty(), "the suspended batch should no longer be pending");
    }

    @Test
    void filterSuspendedAndIgnoredBatches_oneChannelIgnoredAndAnotherSuspended_returnsBothBatches() {
        OutgoingBatches batches = batchesOn(EXTRACT_CHANNEL, EXTRACT_SECOND_CHANNEL);
        List<OutgoingBatch> pending = new ArrayList<OutgoingBatch>(batches.getBatches());
        NodeChannels nodeChannels = ignoring(EXTRACT_CHANNEL);
        nodeChannels.addSuspendChannels(EXTRACT_TARGET_NODE_ID, EXTRACT_SECOND_CHANNEL);
        List<OutgoingBatch> removed = service.filterSuspendedAndIgnoredBatches(batches, nodeChannels);
        assertEquals(2, removed.size(), "both the ignored and the suspended batch should be reported as removed");
        assertTrue(removed.containsAll(pending), "the reported batches should be the ignored and the suspended one");
        assertTrue(batches.getBatches().isEmpty(), "neither batch should remain pending");
    }

    @Test
    void filterSuspendedAndIgnoredBatches_batchesAreNull_returnsNoRemovedBatches() {
        assertTrue(service.filterSuspendedAndIgnoredBatches(null, new NodeChannels()).isEmpty(), "a missing batch list should remove nothing");
    }

    @Test
    void filterSuspendedAndIgnoredBatches_suspendIgnoreListIsNull_returnsNoRemovedBatches() {
        OutgoingBatches batches = batchesOn(EXTRACT_CHANNEL);
        assertTrue(service.filterSuspendedAndIgnoredBatches(batches, null).isEmpty(), "a missing suspend and ignore list should remove nothing");
        assertEquals(1, batches.getBatches().size(), "the batch should survive");
    }

    @Test
    void filterSuspendedAndIgnoredBatches_thereAreNoBatches_returnsNoRemovedBatches() {
        OutgoingBatches batches = new OutgoingBatches(new ArrayList<OutgoingBatch>());
        assertTrue(service.filterSuspendedAndIgnoredBatches(batches, ignoring(EXTRACT_CHANNEL)).isEmpty(), "an empty batch list should remove nothing");
    }

    @Test
    void testRemoveSmtpPasswordDecryptTransformIfExportingToSelf_withSmtpRule_removesOnlySmtpRule() {
        TransformTableNodeGroupLink heartbeatRule = transformRule("sym_node_host", "system_timestamp");
        TransformTableNodeGroupLink nodePasswordRule = transformRule("sym_node_security", "filter.onNodeSecurityRender(currentValue)");
        TransformTableNodeGroupLink smtpPasswordRule = transformRule("sym_parameter", "filter.onSmtpPasswordRender(currentValue)");
        List<TransformTableNodeGroupLink> transforms = new ArrayList<>(List.of(heartbeatRule, nodePasswordRule, smtpPasswordRule));
        service.removeSmtpPasswordDecryptTransformIfExportingToSelf(transforms, SELF, SELF);
        assertEquals(List.of(heartbeatRule, nodePasswordRule), transforms);
    }

    @Test
    void testRemoveSmtpPasswordDecryptTransformIfExportingToSelf_withoutSmtpRule_keepsAllRules() {
        TransformTableNodeGroupLink heartbeatRule = transformRule("sym_node_host", "system_timestamp");
        List<TransformTableNodeGroupLink> transforms = new ArrayList<>(List.of(heartbeatRule));
        service.removeSmtpPasswordDecryptTransformIfExportingToSelf(transforms, SELF, SELF);
        assertEquals(List.of(heartbeatRule), transforms);
    }

    @Test
    void testRemoveSmtpPasswordDecryptTransformIfExportingToSelf_withOtherParameterRule_keepsIt() {
        TransformTableNodeGroupLink otherParameterRule = transformRule("sym_parameter", "currentValue");
        List<TransformTableNodeGroupLink> transforms = new ArrayList<>(List.of(otherParameterRule));
        service.removeSmtpPasswordDecryptTransformIfExportingToSelf(transforms, SELF, SELF);
        assertEquals(List.of(otherParameterRule), transforms);
    }

    @Test
    void testRemoveSmtpPasswordDecryptTransformIfExportingToSelf_withColumnWithoutExpression_keepsRule() {
        TransformTableNodeGroupLink copyRule = transformRule("sym_parameter", null);
        List<TransformTableNodeGroupLink> transforms = new ArrayList<>(List.of(copyRule));
        service.removeSmtpPasswordDecryptTransformIfExportingToSelf(transforms, SELF, SELF);
        assertEquals(List.of(copyRule), transforms);
    }

    @Test
    void testRemoveSmtpPasswordDecryptTransformIfExportingToSelf_withOtherTargetNode_keepsSmtpRule() {
        TransformTableNodeGroupLink smtpPasswordRule = transformRule("sym_parameter", "filter.onSmtpPasswordRender(currentValue)");
        List<TransformTableNodeGroupLink> transforms = new ArrayList<>(List.of(smtpPasswordRule));
        service.removeSmtpPasswordDecryptTransformIfExportingToSelf(transforms, SELF, new Node("client", "client"));
        assertEquals(List.of(smtpPasswordRule), transforms);
    }

    private IOutgoingTransport reservingTransport() {
        IOutgoingTransport transport = mock(IOutgoingTransport.class);
        when(transport.isReservationRequired()).thenReturn(true);
        return transport;
    }

    private OutgoingBatch pendingBatchIn(Status status) {
        OutgoingBatch batch = new OutgoingBatch(EXTRACT_TARGET_NODE_ID, EXTRACT_CHANNEL, status);
        service.pendingBatches = new OutgoingBatches(new ArrayList<OutgoingBatch>(Collections.singletonList(batch)));
        return batch;
    }

    private Node extractTarget() {
        Node node = new Node();
        node.setNodeId(EXTRACT_TARGET_NODE_ID);
        node.setSymmetricVersion("3.17.0");
        return node;
    }

    private OutgoingBatches batchesOn(String... channelIds) {
        List<OutgoingBatch> batches = new ArrayList<OutgoingBatch>();
        for (String channelId : channelIds) {
            OutgoingBatch batch = new OutgoingBatch(EXTRACT_TARGET_NODE_ID, channelId, Status.NE);
            batch.setBatchId(batches.size() + 1);
            batches.add(batch);
        }
        return new OutgoingBatches(batches);
    }

    private NodeChannels suspending(String channelId) {
        NodeChannels nodeChannels = new NodeChannels();
        nodeChannels.addSuspendChannels(EXTRACT_TARGET_NODE_ID, channelId);
        return nodeChannels;
    }

    private NodeChannels ignoring(String channelId) {
        NodeChannels nodeChannels = new NodeChannels();
        nodeChannels.addIgnoreChannels(EXTRACT_TARGET_NODE_ID, channelId);
        return nodeChannels;
    }

    private TransformTableNodeGroupLink transformRule(String tableName, String expression) {
        TransformColumn column = new TransformColumn("value", "value", false);
        column.setTransformExpression(expression);
        TransformTableNodeGroupLink rule = new TransformTableNodeGroupLink();
        rule.setSourceTableName(tableName);
        rule.setTargetTableName(tableName);
        rule.addTransformColumn(column);
        return rule;
    }

    @Test
    void buildDeleteIncomingBatchRangeSql_escapesQuotedNodeId() {
        assertEquals("delete from sym_incoming_batch where node_id = 'a''b' and batch_id between 10 and 20",
                DataExtractorService.buildDeleteIncomingBatchRangeSql("sym_incoming_batch", "a'b", 10, 20));
    }
}
