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
package org.jumpmind.symmetric.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;

import org.jumpmind.db.DbTestUtils;
import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Relation;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.SqlException;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.common.Constants;
import org.jumpmind.symmetric.common.TableConstants;
import org.jumpmind.symmetric.service.IParameterService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class OutgoingBatchChannelRequiredDbTest {
    private static final String TABLE_PREFIX = "sym";
    private static final String OUTGOING_BATCH = TableConstants.getTableName(TABLE_PREFIX, TableConstants.SYM_OUTGOING_BATCH);
    private static final String INSERT_SQL = "insert into " + OUTGOING_BATCH + " (batch_id, node_id, channel_id, status) values (?, ?, ?, ?)";
    private static IDatabasePlatform platform;

    @BeforeAll
    static void setUpBeforeClass() throws Exception {
        platform = DbTestUtils.createDatabasePlatform(DbTestUtils.ROOT);
    }

    @AfterEach
    void dropOutgoingBatch() {
        Table table = readOutgoingBatchFromDatabase();
        if (table != null) {
            platform.dropTables(true, table);
        }
    }

    @Test
    void testSchemaRequiresChannelWithDefaultChannel() {
        Column channelId = readChannelId(readOutgoingBatchModel());
        assertNotNull(channelId);
        assertTrue(channelId.isRequired());
        assertEquals(Constants.CHANNEL_DEFAULT, channelId.getDefaultValue());
    }

    @Test
    void testDatabaseRejectsNullChannel() {
        platform.createDatabase(readOutgoingBatchModel(), false, false);
        ISqlTemplate sqlTemplate = platform.getSqlTemplate();
        assertThrows(SqlException.class, () -> sqlTemplate.update(INSERT_SQL, 1, "node-1", null, "NE"));
        assertEquals(0, countNullChannels());
    }

    @Test
    void testDatabaseStoresDefaultChannelWhenColumnOmitted() {
        platform.createDatabase(readOutgoingBatchModel(), false, false);
        ISqlTemplate sqlTemplate = platform.getSqlTemplate();
        sqlTemplate.update("insert into " + OUTGOING_BATCH + " (batch_id, node_id, status) values (?, ?, ?)", 1, "node-1", "NE");
        assertEquals(Constants.CHANNEL_DEFAULT, sqlTemplate.queryForString("select channel_id from " + OUTGOING_BATCH + " where batch_id = 1"));
        assertEquals(0, countNullChannels());
    }

    @Test
    void testUpgradeSetsDefaultChannelOnNullRowsAndAlterSucceeds() throws IOException {
        Database nullableChannelModel = readOutgoingBatchModel();
        readChannelId(nullableChannelModel).setRequired(false);
        readChannelId(nullableChannelModel).setDefaultValue(null);
        platform.createDatabase(nullableChannelModel, false, false);
        ISqlTemplate sqlTemplate = platform.getSqlTemplate();
        sqlTemplate.update(INSERT_SQL, 1, "node-1", null, "NE");
        sqlTemplate.update(INSERT_SQL, 2, "node-2", "reload", "OK");
        sqlTemplate.update(INSERT_SQL, 3, "node-3", null, "ER");
        assertEquals(2, countNullChannels());
        Database desiredModel = readOutgoingBatchModel();
        Database currentModel = platform.readFromDatabase(desiredModel.getTables());
        runBeforeUpgrade(currentModel, desiredModel);
        platform.alterDatabase(desiredModel, null, false);
        assertEquals(0, countNullChannels());
        assertEquals(Constants.CHANNEL_DEFAULT, sqlTemplate.queryForString("select channel_id from " + OUTGOING_BATCH + " where batch_id = 1"));
        assertEquals("reload", sqlTemplate.queryForString("select channel_id from " + OUTGOING_BATCH + " where batch_id = 2"));
        assertTrue(readChannelId(platform.readFromDatabase(desiredModel.getTables())).isRequired());
        assertFalse(platform.getDdlBuilder().isAlterDatabase(platform.readFromDatabase(desiredModel.getTables()), desiredModel));
    }

    private void runBeforeUpgrade(Database currentModel, Database desiredModel) throws IOException {
        ISymmetricEngine engine = mock(ISymmetricEngine.class);
        IParameterService parameterService = mock(IParameterService.class);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSqlTemplate()).thenReturn(platform.getSqlTemplate());
        when(engine.getDatabasePlatform()).thenReturn(platform);
        DatabaseUpgradeListener listener = new DatabaseUpgradeListener();
        listener.setSymmetricEngine(engine);
        listener.beforeUpgrade(null, TABLE_PREFIX, currentModel, desiredModel);
    }

    private int countNullChannels() {
        return platform.getSqlTemplate().queryForInt("select count(*) from " + OUTGOING_BATCH + " where channel_id is null");
    }

    private static Database readOutgoingBatchModel() {
        Database database = new AbstractTriggerTemplateTest.MockAbstractSymmetricDialect(platform).readSymmetricSchemaFromXml();
        database.removeAllTablesExcept(platform.alterCaseToMatchDatabaseDefaultCase(OUTGOING_BATCH));
        return database;
    }

    private static Column readChannelId(Database database) {
        return database.findTable(OUTGOING_BATCH, false).findColumn("channel_id");
    }

    private static Table readOutgoingBatchFromDatabase() {
        Relation relation = platform.getRelationFromCache(platform.alterCaseToMatchDatabaseDefaultCase(OUTGOING_BATCH), true);
        return relation instanceof Table table ? table : null;
    }
}
