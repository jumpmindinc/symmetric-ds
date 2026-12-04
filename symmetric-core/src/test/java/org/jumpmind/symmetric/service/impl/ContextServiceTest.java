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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.Map;

import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.sql.ISqlRowMapper;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.ISqlTransaction;
import org.jumpmind.db.sql.Row;
import org.jumpmind.db.sql.UniqueKeyException;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.service.IParameterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ContextServiceTest {
    private ISqlTemplate sqlTemplate;
    private ISqlTransaction transaction;
    private ContextService contextService;

    @BeforeEach
    void setUp() {
        sqlTemplate = mock(ISqlTemplate.class);
        transaction = mock(ISqlTransaction.class);
        IParameterService parameterService = mock(IParameterService.class);
        when(parameterService.getTablePrefix()).thenReturn("sym");
        contextService = new ContextService(parameterService, newSymmetricDialect());
    }

    @Test
    void testIs_withTrueValue() {
        stubStoredValue("true");
        assertTrue(contextService.is("name"));
    }

    @Test
    void testIs_withNonBooleanValue() {
        stubStoredValue("yes");
        assertFalse(contextService.is("name"));
    }

    @Test
    void testIs_withMissingValue() {
        stubStoredValue(null);
        assertFalse(contextService.is("name"));
    }

    @Test
    void testGetInt() {
        stubStoredValue("42");
        assertEquals(42, contextService.getInt("name"));
    }

    @Test
    void testGetInt_withMissingValueThrows() {
        stubStoredValue(null);
        assertThrows(NumberFormatException.class, () -> contextService.getInt("name"));
    }

    @Test
    void testGetInt_withMissingValueReturnsDefault() {
        stubStoredValue(null);
        assertEquals(7, contextService.getInt("name", 7));
    }

    @Test
    void testGetInt_withValuePreferredOverDefault() {
        stubStoredValue("3");
        assertEquals(3, contextService.getInt("name", 7));
    }

    @Test
    void testGetLong_withMissingValueReturnsZero() {
        stubStoredValue(null);
        assertEquals(0L, contextService.getLong("name"));
    }

    @Test
    void testGetLong() {
        stubStoredValue("9000000000");
        assertEquals(9000000000L, contextService.getLong("name"));
    }

    @Test
    void testGetLong_withMissingValueReturnsDefault() {
        stubStoredValue(null);
        assertEquals(5L, contextService.getLong("name", 5L));
    }

    @Test
    void testGetString() {
        stubStoredValue("value");
        assertEquals("value", contextService.getString("name"));
        verify(sqlTemplate).queryForString(contextService.getSql("selectSql"), "name");
    }

    @Test
    void testGetStrings_returnsTheValuesOfTheNamesWithThePrefix() {
        stubStoredRows("rest.miner.floor.", new Row(new String[] { "name", "context_value" }, new Object[] { "rest.miner.floor.A", "1" }),
                new Row(new String[] { "name", "context_value" }, new Object[] { "rest.miner.floor.B", "2" }));
        assertEquals(Map.of("rest.miner.floor.A", "1", "rest.miner.floor.B", "2"), contextService.getStrings("rest.miner.floor."));
    }

    @Test
    void testGetStrings_leavesOutNamesThatOnlyMatchTheLikeWildcards() {
        stubStoredRows("rest_miner.", new Row(new String[] { "name", "context_value" }, new Object[] { "rest_miner.A", "1" }),
                new Row(new String[] { "name", "context_value" }, new Object[] { "restXminer.B", "2" }));
        assertEquals(Map.of("rest_miner.A", "1"), contextService.getStrings("rest_miner."));
    }

    @Test
    void testGetStrings_withNoMatchReturnsNoValues() {
        stubStoredRows("rest.miner.floor.");
        assertEquals(Map.of(), contextService.getStrings("rest.miner.floor."));
    }

    @Test
    void testInsert_writesThroughTheTransaction() {
        when(transaction.prepareAndExecute(eq(contextService.getSql("insertSql")), eq("name"), eq("value"), any(Date.class))).thenReturn(1);
        assertEquals(1, contextService.insert(transaction, "name", "value"));
    }

    @Test
    void testUpdate_writesThroughTheTransaction() {
        when(transaction.prepareAndExecute(eq(contextService.getSql("updateSql")), eq("value"), any(Date.class), eq("name"))).thenReturn(1);
        assertEquals(1, contextService.update(transaction, "name", "value"));
    }

    @Test
    void testDelete_writesThroughTheTransaction() {
        when(transaction.prepareAndExecute(contextService.getSql("deleteSql"), "name")).thenReturn(1);
        assertEquals(1, contextService.delete(transaction, "name"));
    }

    @Test
    void testDelete_withExpectedValueWritesThroughTheTransaction() {
        when(transaction.prepareAndExecute(contextService.getSql("deleteIfUnchangedSql"), "name", "old")).thenReturn(1);
        assertEquals(1, contextService.delete(transaction, "name", "old"));
    }

    @Test
    void testDelete_withExpectedValueThatWasReplacedDeletesNothing() {
        when(transaction.prepareAndExecute(contextService.getSql("deleteIfUnchangedSql"), "name", "old")).thenReturn(0);
        assertEquals(0, contextService.delete(transaction, "name", "old"));
    }

    @Test
    void testDelete_withoutTransactionUsesTheTemplate() {
        when(sqlTemplate.update(contextService.getSql("deleteSql"), "name")).thenReturn(1);
        assertEquals(1, contextService.delete("name"));
    }

    @Test
    void testSave_withTransactionInsertsWhenNothingWasUpdated() {
        when(transaction.prepareAndExecute(eq(contextService.getSql("updateSql")), eq("value"), any(Date.class), eq("name"))).thenReturn(0);
        contextService.save(transaction, "name", "value");
        verify(transaction).prepareAndExecute(eq(contextService.getSql("insertSql")), eq("name"), eq("value"), any(Date.class));
    }

    @Test
    void testSave_withTransactionSkipsTheInsertWhenTheUpdateSucceeded() {
        when(transaction.prepareAndExecute(eq(contextService.getSql("updateSql")), eq("value"), any(Date.class), eq("name"))).thenReturn(1);
        contextService.save(transaction, "name", "value");
        verify(transaction, never()).prepareAndExecute(eq(contextService.getSql("insertSql")), eq("name"), eq("value"), any(Date.class));
    }

    @Test
    void testSave_withoutTransactionInsertsWhenNothingWasUpdated() {
        when(sqlTemplate.update(eq(contextService.getSql("updateSql")), eq("value"), any(Date.class), eq("name"))).thenReturn(0);
        contextService.save("name", "value");
        verify(sqlTemplate).update(eq(contextService.getSql("insertSql")), eq("name"), eq("value"), any(Date.class));
    }

    @Test
    void testSaveIfUnchanged_withExpectedValueUpdatesOnlyWhileItIsUnchanged() {
        when(sqlTemplate.update(eq(contextService.getSql("updateIfUnchangedSql")), eq("new"), any(Date.class), eq("name"), eq("old")))
                .thenReturn(1);
        assertTrue(contextService.saveIfUnchanged("name", "old", "new"));
        verify(sqlTemplate, never()).update(eq(contextService.getSql("insertSql")), eq("name"), eq("new"), any(Date.class));
    }

    @Test
    void testSaveIfUnchanged_withExpectedValueThatWasChangedReturnsFalse() {
        when(sqlTemplate.update(eq(contextService.getSql("updateIfUnchangedSql")), eq("new"), any(Date.class), eq("name"), eq("old")))
                .thenReturn(0);
        assertFalse(contextService.saveIfUnchanged("name", "old", "new"));
    }

    @Test
    void testSaveIfUnchanged_withoutExpectedValueInsertsTheName() {
        when(sqlTemplate.update(eq(contextService.getSql("insertSql")), eq("name"), eq("new"), any(Date.class))).thenReturn(1);
        assertTrue(contextService.saveIfUnchanged("name", null, "new"));
        verify(sqlTemplate, never()).update(eq(contextService.getSql("updateIfUnchangedSql")), any(), any(), any(), any());
    }

    @Test
    void testSaveIfUnchanged_withoutExpectedValueReturnsFalseWhenAnotherWriterCreatedTheName() {
        when(sqlTemplate.update(eq(contextService.getSql("insertSql")), eq("name"), eq("new"), any(Date.class)))
                .thenThrow(new UniqueKeyException());
        assertFalse(contextService.saveIfUnchanged("name", null, "new"));
    }

    @Test
    void testGetSql_resolvesTheTablePrefix() {
        assertEquals("select context_value from sym_context where name = ?", contextService.getSql("selectSql"));
    }

    private ISymmetricDialect newSymmetricDialect() {
        ISymmetricDialect symmetricDialect = mock(ISymmetricDialect.class);
        IDatabasePlatform platform = mock(IDatabasePlatform.class);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(platform.getSqlTemplate()).thenReturn(sqlTemplate);
        when(platform.getSqlTemplateDirty()).thenReturn(sqlTemplate);
        when(platform.scrubSql(anyString())).thenAnswer(returnsFirstArg());
        return symmetricDialect;
    }

    @SuppressWarnings("unchecked")
    private void stubStoredRows(String namePrefix, Row... rows) {
        doAnswer(invocation -> {
            ISqlRowMapper<?> mapper = invocation.getArgument(1);
            for (Row row : rows) {
                mapper.mapRow(row);
            }
            return null;
        }).when(sqlTemplate).query(eq(contextService.getSql("selectByPrefixSql")), any(ISqlRowMapper.class), eq(namePrefix + "%"));
    }

    private void stubStoredValue(String value) {
        when(sqlTemplate.queryForString(contextService.getSql("selectSql"), "name")).thenReturn(value);
    }
}
