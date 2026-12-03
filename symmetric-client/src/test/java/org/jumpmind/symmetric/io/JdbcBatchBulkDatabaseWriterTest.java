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
package org.jumpmind.symmetric.io;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.sql.DmlStatement;
import org.jumpmind.db.sql.JdbcSqlTemplate;
import org.jumpmind.db.sql.JdbcSqlTransaction;
import org.jumpmind.db.sql.SqlTemplateSettings;
import org.jumpmind.db.util.BinaryEncoding;
import org.jumpmind.symmetric.SymmetricException;
import org.jumpmind.symmetric.io.data.Batch;
import org.jumpmind.symmetric.io.data.Batch.BatchType;
import org.jumpmind.symmetric.io.data.DataContext;
import org.jumpmind.symmetric.io.data.writer.DatabaseWriterSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class JdbcBatchBulkDatabaseWriterTest {
    private JdbcSqlTransaction transaction;
    private JdbcBatchBulkDatabaseWriter writer;

    @BeforeEach
    void setUp() {
        transaction = mock(JdbcSqlTransaction.class);
        IDatabasePlatform platform = mock(IDatabasePlatform.class);
        JdbcSqlTemplate template = mock(JdbcSqlTemplate.class);
        when(template.getSettings()).thenReturn(new SqlTemplateSettings());
        when(template.startSqlTransaction()).thenReturn(transaction);
        when(template.startSqlTransaction(anyBoolean())).thenReturn(transaction);
        when(platform.getSqlTemplate()).thenReturn(template);
        when(platform.getDatabaseInfo()).thenReturn(new DatabaseInfo());
        writer = new JdbcBatchBulkDatabaseWriter(platform, platform, "sym", new DatabaseWriterSettings()) {
            {
                currentDmlStatement = mock(DmlStatement.class);
                when(currentDmlStatement.getSql()).thenReturn("insert into item values (?)");
            }
        };
        Batch batch = new Batch(BatchType.LOAD, 1, "reload", BinaryEncoding.BASE64, "source", "target", false);
        writer.open(new DataContext(batch));
    }

    @Test
    void testFlushPendingRows_sendsTheRowsThatAreWaiting() {
        when(transaction.isInBatchMode()).thenReturn(true);
        when(transaction.getUnflushedMarkers(false)).thenReturn(List.of("marker")).thenReturn(List.of());
        writer.flushPendingRows();
        verify(transaction).flush();
    }

    @Test
    void testFlushPendingRows_withoutRowsWaitingFlushesNothing() {
        when(transaction.isInBatchMode()).thenReturn(true);
        when(transaction.getUnflushedMarkers(false)).thenReturn(List.of());
        writer.flushPendingRows();
        verify(transaction, never()).flush();
    }

    @Test
    void testFlushPendingRows_withoutBatchModeFlushesNothing() {
        when(transaction.isInBatchMode()).thenReturn(false);
        writer.flushPendingRows();
        verify(transaction, never()).flush();
    }

    @Test
    void testFlushPendingRows_reportsAConflictWhenTheRowCountDoesNotMatch() {
        when(transaction.isInBatchMode()).thenReturn(true);
        when(transaction.getUnflushedMarkers(false)).thenReturn(List.of("marker")).thenReturn(List.of());
        when(transaction.flush()).thenReturn(3);
        assertThrows(SymmetricException.class, () -> writer.flushPendingRows());
    }

    @Test
    void testPrepare_sendsTheRowsThatAreWaitingBeforePreparingTheStatement() {
        when(transaction.isInBatchMode()).thenReturn(true);
        when(transaction.getUnflushedMarkers(false)).thenReturn(List.of("marker")).thenReturn(List.of());
        writer.prepare();
        InOrder order = inOrder(transaction);
        order.verify(transaction).flush();
        order.verify(transaction).prepare("insert into item values (?)");
    }
}
