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
package org.jumpmind.symmetric.db.hsqldb2;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.platform.IDdlBuilder;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.ISqlTransaction;
import org.jumpmind.symmetric.service.IParameterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HsqlDb2SymmetricDialectTest {
    private static final String NODE_ID_WITH_QUOTE = "a'b";
    private IParameterService parameterService;
    private IDatabasePlatform platform;
    private ISqlTemplate sqlTemplate;
    private ISqlTransaction transaction;

    @BeforeEach
    void setUp() {
        parameterService = mock(IParameterService.class);
        platform = mock(IDatabasePlatform.class);
        sqlTemplate = mock(ISqlTemplate.class);
        DatabaseInfo databaseInfo = new DatabaseInfo();
        IDdlBuilder ddlBuilder = mock(IDdlBuilder.class);
        when(ddlBuilder.getDatabaseInfo()).thenReturn(databaseInfo);
        when(parameterService.getTablePrefix()).thenReturn("sym");
        when(platform.getSqlTemplate()).thenReturn(sqlTemplate);
        when(platform.getDdlBuilder()).thenReturn(ddlBuilder);
        when(platform.getDatabaseInfo()).thenReturn(databaseInfo);
        transaction = mock(ISqlTransaction.class);
    }

    @Test
    void testDisableSyncTriggers_bindsNodeIdContainingQuote() {
        new HsqlDb2SymmetricDialect(parameterService, platform).disableSyncTriggers(transaction, NODE_ID_WITH_QUOTE);
        verify(transaction).prepareAndExecute("CALL sym_set_session('node_value',?)", NODE_ID_WITH_QUOTE);
    }

    @Test
    void testDisableSyncTriggers_setsNullNodeValueWhenNodeIdMissing() {
        new HsqlDb2SymmetricDialect(parameterService, platform).disableSyncTriggers(transaction, null);
        verify(transaction).prepareAndExecute("CALL sym_set_session('node_value',null)");
    }

    @Test
    void testTruncateTable() {
        new HsqlDb2SymmetricDialect(parameterService, platform).truncateTable("item");
        verify(sqlTemplate).update("delete from item");
    }

    @Test
    void testTruncateTable_keepsQuotedQualifiedName() {
        new HsqlDb2SymmetricDialect(parameterService, platform).truncateTable("\"APP\".\"item\"");
        verify(sqlTemplate).update("delete from \"APP\".\"item\"");
    }

    @Test
    void testTruncateTable_stripsStatementCharacters() {
        new HsqlDb2SymmetricDialect(parameterService, platform).truncateTable("\"item\";drop table x'");
        verify(sqlTemplate).update("delete from \"item\"drop table x");
    }
}
