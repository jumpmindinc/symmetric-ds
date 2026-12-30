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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.Properties;

import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.symmetric.ClientSymmetricEngine;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.model.NodeGroupLink;
import org.jumpmind.symmetric.model.Router;
import org.jumpmind.symmetric.model.Trigger;
import org.jumpmind.symmetric.model.TriggerHistory;
import org.jumpmind.symmetric.model.TriggerRouter;
import org.jumpmind.symmetric.service.ITriggerRouterService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TriggerSchemaIgnoreCaseTest {
    private static final String TRIGGER_ID = "item";
    private ClientSymmetricEngine engine;
    private ITriggerRouterService triggerRouterService;
    private ISqlTemplate sqlTemplate;

    @BeforeEach
    void setUp() {
        Properties properties = new Properties();
        properties.setProperty(ParameterConstants.ENGINE_NAME, "ignorecase");
        properties.setProperty(ParameterConstants.NODE_GROUP_ID, "corp");
        properties.setProperty(ParameterConstants.EXTERNAL_ID, "000");
        properties.setProperty(ParameterConstants.SYNC_URL, "http://localhost/sync/ignorecase");
        properties.setProperty(ParameterConstants.REGISTRATION_URL, "");
        properties.setProperty(ParameterConstants.DB_METADATA_IGNORE_CASE, "true");
        properties.setProperty("db.driver", "org.h2.Driver");
        properties.setProperty("db.url", "jdbc:h2:mem:ignorecase");
        properties.setProperty("db.user", "sa");
        properties.setProperty("db.password", "");
        engine = new ClientSymmetricEngine(properties, false);
        engine.setup();
        triggerRouterService = engine.getTriggerRouterService();
        sqlTemplate = engine.getSqlTemplate();
        sqlTemplate.update("create schema \"symds\"");
        sqlTemplate.update("create table \"symds\".\"t_item\" (\"id\" integer primary key, \"name\" varchar(50))");
        engine.start();
    }

    @AfterEach
    void tearDown() {
        engine.stop();
        engine.destroy();
    }

    @Test
    void testSyncTriggers_wildcardTableCapturesWithDatabaseSchemaName() {
        saveTrigger("SYMDS", "t_*");
        triggerRouterService.syncTriggers();
        assertEquals("symds", getOnlyActiveHistory().getSourceSchemaName());
        assertCapturedOnce();
    }

    @Test
    void testSyncTriggers_literalTableCapturesWithDatabaseSchemaName() {
        saveTrigger("SYMDS", "t_item");
        triggerRouterService.syncTriggers();
        assertEquals("symds", getOnlyActiveHistory().getSourceSchemaName());
        assertCapturedOnce();
    }

    @Test
    void testSyncTriggers_keepsHistoryOnRepeatedSync() {
        Trigger trigger = saveTrigger("SYMDS", "t_item");
        triggerRouterService.syncTriggers();
        int triggerHistoryId = getOnlyActiveHistory().getTriggerHistoryId();
        triggerRouterService.syncTriggers();
        assertEquals(triggerHistoryId, getOnlyActiveHistory().getTriggerHistoryId());
        triggerRouterService.syncTriggers(Collections.singletonList(trigger), null, false, true);
        assertEquals(triggerHistoryId, getOnlyActiveHistory().getTriggerHistoryId());
        assertCapturedOnce();
    }

    @Test
    void testGetNewestTriggerHistory_findsHistoryByConfiguredNames() {
        Trigger trigger = saveTrigger("SYMDS", "t_item");
        triggerRouterService.syncTriggers();
        assertNotNull(triggerRouterService.getNewestTriggerHistoryForTrigger(TRIGGER_ID, trigger.getSourceCatalogName(),
                trigger.getSourceSchemaName(), trigger.getSourceTableName()));
    }

    @Test
    void testSyncTriggers_removesTriggersWhenConfigurationIsDeleted() {
        Trigger trigger = saveTrigger("SYMDS", "t_item");
        triggerRouterService.syncTriggers();
        triggerRouterService.deleteTriggerRouter(TRIGGER_ID, "corp2store");
        triggerRouterService.deleteTrigger(trigger);
        triggerRouterService.syncTriggers();
        assertTrue(triggerRouterService.getActiveTriggerHistories(trigger).isEmpty());
        sqlTemplate.update("insert into \"symds\".\"t_item\" values (1, 'one')");
        assertEquals(0, countCapturedRows());
    }

    private Trigger saveTrigger(String schemaName, String tableName) {
        NodeGroupLink link = new NodeGroupLink("corp", "store");
        engine.getConfigurationService().saveNodeGroupLink(link);
        Router router = new Router("corp2store", link);
        Trigger trigger = new Trigger();
        trigger.setTriggerId(TRIGGER_ID);
        trigger.setChannelId("default");
        trigger.setSourceSchemaName(schemaName);
        trigger.setSourceTableName(tableName);
        triggerRouterService.saveTriggerRouter(new TriggerRouter(trigger, router));
        engine.clearCaches();
        return trigger;
    }

    private TriggerHistory getOnlyActiveHistory() {
        List<TriggerHistory> histories = triggerRouterService.getActiveTriggerHistories().stream()
                .filter(history -> TRIGGER_ID.equals(history.getTriggerId())).toList();
        assertEquals(1, histories.size());
        return histories.get(0);
    }

    private void assertCapturedOnce() {
        sqlTemplate.update("insert into \"symds\".\"t_item\" values (1, 'one')");
        assertEquals(1, countCapturedRows());
    }

    private int countCapturedRows() {
        return sqlTemplate.queryForInt("select count(*) from sym_data where table_name = 't_item'");
    }
}
