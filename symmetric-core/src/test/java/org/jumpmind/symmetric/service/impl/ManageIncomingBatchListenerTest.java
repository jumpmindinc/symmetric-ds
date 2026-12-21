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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.ISqlTransaction;
import org.jumpmind.db.sql.SqlException;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.ext.ISyncEventListener;
import org.jumpmind.symmetric.io.data.Batch;
import org.jumpmind.symmetric.io.data.CsvData;
import org.jumpmind.symmetric.io.data.DataContext;
import org.jumpmind.symmetric.io.data.DataEventType;
import org.jumpmind.symmetric.io.data.IDataReader;
import org.jumpmind.symmetric.io.data.IDataWriter;
import org.jumpmind.symmetric.io.data.MaskOptions;
import org.jumpmind.symmetric.io.data.SensitiveDataMasker;
import org.jumpmind.symmetric.io.data.ProtocolException;
import org.jumpmind.symmetric.model.AbstractBatch.Status;
import org.jumpmind.symmetric.model.IncomingBatch;
import org.jumpmind.symmetric.model.IncomingError;
import org.jumpmind.symmetric.model.ProcessInfo;
import org.jumpmind.symmetric.service.IDataLoaderService;
import org.jumpmind.symmetric.service.IExtensionService;
import org.jumpmind.symmetric.service.IIncomingBatchService;
import org.jumpmind.symmetric.service.IParameterService;
import org.jumpmind.symmetric.statistic.IStatisticManager;
import org.jumpmind.util.LogOutputCapture;
import org.jumpmind.util.LogMasking;
import org.jumpmind.util.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ManageIncomingBatchListenerTest {
    private static final String TABLE_PREFIX = "sym";
    private static final String MASKING_OWNER = "ManageIncomingBatchListenerTest";
    private static final String SECRET = "TOPSECRET-jane.doe@example.com";
    private ISymmetricEngine engine;
    private ISymmetricDialect symmetricDialect;
    private IIncomingBatchService incomingBatchService;
    private IDataLoaderService dataLoaderService;
    private ISyncEventListener syncEventListener;
    private ISqlTransaction writerTransaction;
    private DataContext context;
    private Batch batch;
    private IncomingBatch incomingBatch;
    private ManageIncomingBatchListener listener;
    private LogOutputCapture log;

    @BeforeEach
    void setUp() {
        engine = mock(ISymmetricEngine.class);
        incomingBatchService = mock(IIncomingBatchService.class);
        dataLoaderService = mock(IDataLoaderService.class);
        syncEventListener = mock(ISyncEventListener.class);
        writerTransaction = mock(ISqlTransaction.class);
        IExtensionService extensionService = mock(IExtensionService.class);
        when(extensionService.getExtensionPointList(ISyncEventListener.class)).thenReturn(List.of(syncEventListener));
        IParameterService parameterService = mock(IParameterService.class);
        symmetricDialect = mock(ISymmetricDialect.class);
        IStatisticManager statisticManager = mock(IStatisticManager.class);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(parameterService.is(ParameterConstants.SYNC_EVENT_ENABLED)).thenReturn(true);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(engine.getDataLoaderService()).thenReturn(dataLoaderService);
        when(engine.getIncomingBatchService()).thenReturn(incomingBatchService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getTablePrefix()).thenReturn(TABLE_PREFIX);
        batch = new Batch();
        batch.setBatchId(5);
        context = mock(DataContext.class);
        IDataReader reader = mock(IDataReader.class);
        IDataWriter writer = mock(IDataWriter.class);
        Map<Batch, Statistics> readerStatistics = new HashMap<>();
        readerStatistics.put(batch, new Statistics());
        Map<Batch, Statistics> writerStatistics = new HashMap<>();
        writerStatistics.put(batch, new Statistics());
        when(reader.getStatistics()).thenReturn(readerStatistics);
        when(writer.getStatistics()).thenReturn(writerStatistics);
        when(context.getBatch()).thenReturn(batch);
        when(context.getReader()).thenReturn(reader);
        when(context.getWriter()).thenReturn(writer);
        when(context.findSymmetricTransaction(TABLE_PREFIX)).thenReturn(writerTransaction);
        incomingBatch = new IncomingBatch();
        incomingBatch.setBatchId(5);
        incomingBatch.setNodeId("source");
        incomingBatch.setStatus(Status.LD);
        listener = new ManageIncomingBatchListener(new ProcessInfo(), engine);
        listener.currentBatch = incomingBatch;
    }

    @AfterEach
    void tearDown() {
        if (log != null) {
            log.close();
        }
        LogMasking.disable(MASKING_OWNER);
    }

    @Test
    void testBatchSuccessful_notifiesListenersOutsideTransaction() {
        listener.batchSuccessful(context);
        verify(syncEventListener).incomingBatchEnded(isNull(), any(IncomingBatch.class), isNull());
        assertEquals(Status.OK, incomingBatch.getStatus());
    }

    @Test
    void testBatchSuccessful_whenStatusUpdateFails() {
        when(incomingBatchService.isRecordOkBatchesEnabled()).thenReturn(true);
        doThrow(new IllegalStateException("update failed")).when(incomingBatchService).updateIncomingBatch(incomingBatch);
        assertThrows(IllegalStateException.class, () -> listener.batchSuccessful(context));
        verify(syncEventListener, never()).incomingBatchEnded(any(), any(), any());
        assertEquals(Status.LD, incomingBatch.getStatus());
    }

    @Test
    void testBatchInError_withFailingRow() {
        failOnTable("ORDERS");
        listener.batchInError(context, new IllegalStateException("load failed"));
        ArgumentCaptor<IncomingError> error = ArgumentCaptor.forClass(IncomingError.class);
        verify(syncEventListener).incomingBatchEnded(any(ISqlTransaction.class), any(IncomingBatch.class), error.capture());
        verify(syncEventListener).incomingBatchEnded(writerTransaction, incomingBatch, error.getValue());
        assertEquals("ORDERS", error.getValue().getTargetTableName());
        assertEquals(Status.ER, incomingBatch.getStatus());
    }

    @Test
    void testBatchInError_withUnknownFailingRow() {
        listener.batchInError(context, new IllegalStateException("load failed"));
        verify(syncEventListener).incomingBatchEnded(writerTransaction, incomingBatch, null);
    }

    @Test
    void testBatchInError_withSuppressedError() {
        batch.setLineCount(7);
        failOnTable("ORDERS");
        listener.batchInError(context, new ProtocolException("bad protocol"));
        verify(syncEventListener, never()).incomingBatchEnded(any(), any(), any());
        assertEquals(Status.LD, incomingBatch.getStatus());
    }

    @Test
    void testBatchInError_withFailingListener() {
        doThrow(new IllegalStateException("listener failure")).when(syncEventListener).incomingBatchEnded(any(), any(), any());
        listener.batchInError(context, new IllegalStateException("load failed"));
        verify(incomingBatchService).insertIncomingBatch(writerTransaction, incomingBatch);
        assertSame(incomingBatch, listener.currentBatch);
    }

    @Test
    void testBatchInError_withValueInDriverMessage_isLoggedAndStoredAsIsWhenMaskingIsOff() {
        captureLog();
        listener.batchInError(context, failureQuotingAValue());
        // Proves the checks below can see a leak
        assertTrue(log.text().contains(SECRET), log.text());
        assertTrue(incomingBatch.getSqlMessage().contains(SECRET), incomingBatch.getSqlMessage());
    }

    @Test
    void testBatchInError_withValueInDriverMessage_isMaskedInTheLogAndTheStoredMessage() {
        LogMasking.install(MASKING_OWNER, new SensitiveDataMasker(MaskOptions.full()));
        captureLog();
        listener.batchInError(context, failureQuotingAValue());
        assertTrue(log.text().contains("Failed to load batch"), log.text());
        assertFalse(log.text().contains("TOPSECRET"), "row data reached the log:\n" + log.text());
        assertFalse(incomingBatch.getSqlMessage().contains("TOPSECRET"), "row data was stored in the batch: " + incomingBatch.getSqlMessage());
        // What is left is enough to diagnose with
        assertTrue(incomingBatch.getSqlMessage().contains("23505"), incomingBatch.getSqlMessage());
        assertEquals("23505", incomingBatch.getSqlState());
    }

    /** A unique violation, where the database quotes the value in its message as PostgreSQL does. */
    private SqlException failureQuotingAValue() {
        IDatabasePlatform platform = mock(IDatabasePlatform.class);
        when(platform.getSqlTemplate()).thenReturn(mock(ISqlTemplate.class));
        when(symmetricDialect.getTargetPlatform()).thenReturn(platform);
        SQLException driver = new SQLException("ERROR: duplicate key value violates unique constraint\nDetail: Key (email)=(" + SECRET
                + ") already exists.", "23505");
        return new SqlException("Failed to execute insert", driver);
    }

    private void captureLog() {
        log = LogOutputCapture.start();
    }

    private void failOnTable(String tableName) {
        Table table = new Table(tableName, new Column("ID", true));
        when(context.getRelation()).thenReturn(table);
        when(context.getData()).thenReturn(new CsvData(DataEventType.INSERT));
    }
}
