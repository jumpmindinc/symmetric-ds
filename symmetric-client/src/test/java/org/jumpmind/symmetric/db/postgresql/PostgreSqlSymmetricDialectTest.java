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
package org.jumpmind.symmetric.db.postgresql;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;

import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.platform.postgresql.PostgreSqlDdlBuilder;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.ISqlTransaction;
import org.jumpmind.symmetric.service.IParameterService;
import org.jumpmind.symmetric.service.impl.ParameterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PostgreSqlSymmetricDialectTest {
    private PostgreSqlSymmetricDialect dialect;
    private IDatabasePlatform platform;
    private ISqlTemplate sqlTemplate;

    @BeforeEach
    void setup() {
        IParameterService parameterService = mock(ParameterService.class);
        platform = mock(IDatabasePlatform.class);
        sqlTemplate = mock(ISqlTemplate.class);
        when(platform.getSqlTemplate()).thenReturn(sqlTemplate);
        when(sqlTemplate.getDatabaseMajorVersion()).thenReturn(14);
        when(parameterService.getTablePrefix()).thenReturn("sym");
        when(platform.getDdlBuilder()).thenReturn(new PostgreSqlDdlBuilder());
        when(platform.getDatabaseInfo()).thenReturn(new DatabaseInfo());
        dialect = new PostgreSqlSymmetricDialect(parameterService, platform);
    }

    @Test
    void constructor_disablesPersistedAndNonPersistedGeneratedColumnSupport_belowVersion12() {
        setupWithMajorVersion(11);
        assertFalse(platform.getDatabaseInfo().isPersistedGeneratedColumnsSupported());
        assertFalse(platform.getDatabaseInfo().isNonPersistedGeneratedColumnsSupported());
    }

    @Test
    void constructor_enablesPersistedButNotNonPersistedGeneratedColumnSupport_atVersion14() {
        setupWithMajorVersion(14);
        assertTrue(platform.getDatabaseInfo().isPersistedGeneratedColumnsSupported());
        assertFalse(platform.getDatabaseInfo().isNonPersistedGeneratedColumnsSupported());
    }

    @Test
    void constructor_enablesPersistedAndNonPersistedGeneratedColumnSupport_atVersion18() {
        setupWithMajorVersion(18);
        assertTrue(platform.getDatabaseInfo().isPersistedGeneratedColumnsSupported());
        assertTrue(platform.getDatabaseInfo().isNonPersistedGeneratedColumnsSupported());
    }

    private void setupWithMajorVersion(int majorVersion) {
        IParameterService parameterService = mock(ParameterService.class);
        platform = mock(IDatabasePlatform.class);
        sqlTemplate = mock(ISqlTemplate.class);
        when(platform.getSqlTemplate()).thenReturn(sqlTemplate);
        when(sqlTemplate.getDatabaseMajorVersion()).thenReturn(majorVersion);
        when(parameterService.getTablePrefix()).thenReturn("sym");
        when(platform.getDdlBuilder()).thenReturn(new PostgreSqlDdlBuilder());
        when(platform.getDatabaseInfo()).thenReturn(new DatabaseInfo());
        dialect = new PostgreSqlSymmetricDialect(parameterService, platform);
    }

    @Test
    void acquireDatabaseInstallLock_executesAdvisoryXactLockAndReturnsTransaction() {
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        when(sqlTemplate.startSqlTransaction()).thenReturn(transaction);
        ISqlTransaction result = dialect.acquireDatabaseInstallLock();
        assertSame(transaction, result);
        verify(transaction).execute(eq("select pg_advisory_xact_lock(" + PostgreSqlSymmetricDialect.DATABASE_INSTALL_LOCK_KEY + ")"));
        verify(transaction, never()).close();
    }

    @Test
    void acquireDatabaseInstallLock_closesTransactionAndRethrowsWhenLockExecuteFails() {
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        when(sqlTemplate.startSqlTransaction()).thenReturn(transaction);
        RuntimeException failure = new RuntimeException("could not acquire lock");
        when(transaction.execute(eq("select pg_advisory_xact_lock(" + PostgreSqlSymmetricDialect.DATABASE_INSTALL_LOCK_KEY + ")")))
                .thenThrow(failure);
        RuntimeException thrown = assertThrows(RuntimeException.class, () -> dialect.acquireDatabaseInstallLock());
        assertSame(failure, thrown);
        verify(transaction).close();
    }

    @Test
    void disableSyncTriggers_bindsNodeIdContainingQuote() {
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        dialect.disableSyncTriggers(transaction, "a'b");
        verify(transaction).prepareAndExecute("select set_config('symmetric.node_disabled', ?, false)", "a'b");
    }

    @Test
    void disableSyncTriggers_bindsEmptyNodeIdWhenNull() {
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        dialect.disableSyncTriggers(transaction, null);
        verify(transaction).prepareAndExecute("select set_config('symmetric.node_disabled', ?, false)", "");
    }

    @Test
    void disableSyncTriggers_keepsCaptureOfIncomingChanges() {
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        dialect.disableSyncTriggers(transaction, "001");
        verify(transaction).prepareAndExecute("select set_config('symmetric.triggers_disabled', '1', false)");
    }

    @Test
    void disableAllSyncTriggers_stopsCaptureOfIncomingChanges() {
        ISqlTransaction transaction = mock(ISqlTransaction.class);
        dialect.disableAllSyncTriggers(transaction, "001");
        verify(transaction).prepareAndExecute("select set_config('symmetric.triggers_disabled', '2', false)");
        verify(transaction).prepareAndExecute("select set_config('symmetric.node_disabled', ?, false)", "001");
    }

    @Test
    void disableSyncTriggersOnConnection_bindsNodeIdContainingQuote() throws SQLException {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        PreparedStatement nodeStatement = mock(PreparedStatement.class);
        when(connection.createStatement()).thenReturn(statement);
        when(connection.prepareStatement("select set_config('symmetric.node_disabled', ?, false)")).thenReturn(nodeStatement);
        dialect.disableSyncTriggers(connection, "a'b");
        verify(statement).execute("select set_config('symmetric.triggers_disabled', '1', false)");
        verify(nodeStatement).setString(1, "a'b");
        verify(nodeStatement).execute();
    }

    @Test
    void createSharedTruncateCaptureFunctions_skipsInstallWhenSourceIsCurrent() {
        when(sqlTemplate.queryForInt(eq(PostgreSqlSymmetricDialect.SQL_FUNCTION_INSTALLED_WITH_SOURCE), any(Object[].class))).thenReturn(1);
        dialect.createSharedTruncateCaptureFunctions(null);
        verify(sqlTemplate, never()).update(contains("CREATE OR REPLACE FUNCTION"));
    }

    @Test
    void createSharedTruncateCaptureFunctions_replacesFunctionWhenSourceIsOutdated() {
        when(sqlTemplate.queryForInt(eq(PostgreSqlSymmetricDialect.SQL_FUNCTION_INSTALLED_WITH_SOURCE), any(Object[].class))).thenReturn(0);
        dialect.createSharedTruncateCaptureFunctions(null);
        verify(sqlTemplate).update(contains("CREATE OR REPLACE FUNCTION"));
    }

    @Test
    void createSharedTruncateCaptureFunctions_treatsBlankHistorySchemaAsDefaultSchema() {
        when(platform.getDefaultSchema()).thenReturn("o'brien");
        dialect.createSharedTruncateCaptureFunctions(null);
        verify(sqlTemplate).update(contains("lower(coalesce(nullif(th.source_schema_name, ''), 'o''brien')) = lower(tableSchema)"));
    }

    @Test
    void truncateCaptureFunction_matchesTableByTriggerHistory() {
        PostgreSqlTriggerTemplate template = (PostgreSqlTriggerTemplate) dialect.getTriggerTemplate();
        String functionSql = template.getEntry(template.getTruncateSharedFunctionName());
        assertTrue(functionSql.contains("lower(th.source_table_name) = lower(tableName)"));
        assertTrue(functionSql.contains("lower(coalesce(nullif(th.source_schema_name, ''), '$(defaultSchemaName)')) = lower(tableSchema)"));
        assertFalse(functionSql.contains("tr.source_"));
        assertFalse(functionSql.contains("USING MESSAGE"));
    }
}
