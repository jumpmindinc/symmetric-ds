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

import java.io.IOException;
import java.sql.Types;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.commons.lang3.time.DateUtils;
import org.jumpmind.db.alter.AddColumnChange;
import org.jumpmind.db.alter.AddPrimaryKeyChange;
import org.jumpmind.db.alter.ColumnDataTypeChange;
import org.jumpmind.db.alter.ColumnSizeChange;
import org.jumpmind.db.alter.CopyColumnValueChange;
import org.jumpmind.db.alter.IModelChange;
import org.jumpmind.db.alter.PrimaryKeyChange;
import org.jumpmind.db.alter.RemoveColumnChange;
import org.jumpmind.db.alter.RemovePrimaryKeyChange;
import org.jumpmind.db.alter.TableChange;
import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.platform.DatabaseNamesConstants;
import org.jumpmind.db.platform.IAlterDatabaseInterceptor;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.ISqlTransaction;
import org.jumpmind.db.sql.Row;
import org.jumpmind.db.util.MultiInstanceofPredicate;
import org.jumpmind.extension.IBuiltInExtensionPoint;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.common.Constants;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.common.TableConstants;
import org.jumpmind.symmetric.ext.IDatabaseUpgradeListener;
import org.jumpmind.symmetric.ext.ISymmetricEngineAware;
import org.jumpmind.symmetric.model.Channel;
import org.jumpmind.symmetric.model.TriggerHistory;
import org.jumpmind.symmetric.service.IConfigurationService;
import org.jumpmind.symmetric.service.IParameterService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DatabaseUpgradeListener implements IDatabaseUpgradeListener, ISymmetricEngineAware, IBuiltInExtensionPoint {
    private static final String LAST_UPDATE_BY_UPGRADE = "upgrade";
    protected final Logger log = LoggerFactory.getLogger(getClass());
    protected ISymmetricEngine engine;
    protected boolean isUpgradeFromPre38;
    protected boolean isUpgradeFrom38;
    protected boolean isUpgradeFromPre3125;
    protected boolean isUpgradeFromPre314;
    protected boolean isUpgradeFromPre315;
    protected boolean isUpgradeFromPre316;
    protected boolean isUpgradeFromPre317;
    protected boolean isUpgradeFromPre318;

    @Override
    public void setSymmetricEngine(ISymmetricEngine engine) {
        this.engine = engine;
    }

    @Override
    public String beforeUpgrade(ISymmetricDialect symmetricDialect, String tablePrefix, Database currentModel, Database desiredModel)
            throws IOException {
        StringBuilder sqlScript = new StringBuilder();
        ISqlTemplate sqlTemplate = engine.getSqlTemplate();
        boolean isSuccessful = true;
        if (isUpgradeFromPre3_8(tablePrefix, currentModel, desiredModel)) {
            isUpgradeFromPre38 = true;
            isSuccessful &= beforeUpgradeFromPre3_8(tablePrefix, currentModel, sqlTemplate, sqlScript);
        }
        if (isUpgradeFromPre3_10(tablePrefix, currentModel)) {
            isSuccessful &= beforeUpgradeFromPre3_10(tablePrefix, currentModel, sqlTemplate, sqlScript);
        }
        if (isUpgradeFromPre3_11(tablePrefix, currentModel)) {
            isSuccessful &= beforeUpgradeFromPre3_11(tablePrefix);
        }
        if (isUpgradeFromPre3_12(tablePrefix, currentModel)) {
            isSuccessful &= beforeUpgradeFromPre3_12(tablePrefix, currentModel, sqlTemplate, sqlScript);
        }
        if (isUpgradeFromPre3_12_5(tablePrefix, currentModel)) {
            isUpgradeFromPre3125 = true;
        }
        isUpgradeFromPre314 = isUpgradeFromPre3_14(tablePrefix, currentModel);
        fixInformixTriggerLongVarcharColumns(tablePrefix, desiredModel);
        if (isUpgradeFromPre3_15(tablePrefix, currentModel)) {
            isUpgradeFromPre315 = true;
            isSuccessful &= beforeUpgradeFromPre3_15(tablePrefix, currentModel, sqlTemplate, sqlScript);
        }
        if (isUpgradeFromPre3_16(tablePrefix, currentModel)) {
            isUpgradeFromPre316 = true;
            isSuccessful &= beforeUpgradeFromPre3_16(tablePrefix, currentModel, sqlTemplate, sqlScript);
        }
        if (isUpgradeFromPre3_17(tablePrefix, currentModel)) {
            isUpgradeFromPre317 = true;
            isSuccessful &= beforeUpgradeFromPre3_17(tablePrefix, currentModel, sqlTemplate, sqlScript);
        }
        isUpgradeFromPre318 = detectUpgradeFromPre318(tablePrefix, currentModel);
        if (isOutgoingBatchChannelIdNullable(tablePrefix, currentModel)) {
            isSuccessful &= setDefaultChannelOnOutgoingBatches(tablePrefix, sqlTemplate, sqlScript);
        }
        // Leave this last in the sequence of steps to make sure to capture any DML changes done before this
        if (engine.getParameterService().is(ParameterConstants.AUTO_SYNC_TRIGGERS) &&
                currentModel.getTableCount() > 0 && currentModel.findTable(tablePrefix + "_" + TableConstants.SYM_TRIGGER_HIST) != null) {
            dropSymTriggersIfNecessary(currentModel, desiredModel);
        }
        if (isSuccessful) {
            log.debug("All before-upgrade steps succeeded; SQL script= \n{}", sqlScript);
        } else {
            log.warn("One or more upgrade steps failed; SQL script attempted=\n{}", sqlScript);
        }
        return ""; // No command left for the caller to execute.
    }

    protected boolean dropTableDueToUpgrade(Table table, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        if (table == null) {
            return false;
        }
        dropTriggers(currentModel, table.getName());
        String sql = "drop table " + table.getName();
        sqlScript.append(sql).append(";\n");
        try {
            log.info("Per upgrade process, dropping table: {}", table.getName());
            sqlTemplate.update(sql);
            return true;
        } catch (Exception e) {
            log.warn("Unable to drop table {} during upgrade process because: {}", table.getName(), e.getMessage());
        }
        return false;
    }

    protected boolean dropTables(String[] tableNames, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        boolean isSuccessful = true;
        for (String tableName : tableNames) {
            Table table = currentModel.findTable(tableName);
            if (table != null) {
                isSuccessful &= dropTableDueToUpgrade(table, currentModel, sqlTemplate, sqlScript);
            }
        }
        return isSuccessful;
    }

    protected boolean truncateTableDueToUpgrade(Table table, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        if (table == null) {
            return false;
        }
        String sql = "truncate table " + table.getName();
        sqlScript.append(sql).append(";\n");
        try {
            log.info("Per upgrade process, truncating table: {}", table.getName());
            sqlTemplate.update(sql);
            return true;
        } catch (Exception e) {
            log.warn("Unable to truncate table {} during upgrade process because: {}", table.getName(), e.getMessage());
        }
        return false;
    }

    protected boolean truncateTables(String[] tableNames, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        boolean isSuccessful = true;
        for (String tableName : tableNames) {
            Table table = currentModel.findTable(tableName);
            if (table != null) {
                isSuccessful &= truncateTableDueToUpgrade(table, sqlTemplate, sqlScript);
            }
        }
        return isSuccessful;
    }

    protected boolean dropMsSqlPrimaryKeyConstraintDueToUpgrade(Table table, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        if (table == null) {
            return false;
        }
        String sql = "select name from sysobjects where xtype = 'PK' and parent_obj = object_id('" + table.getName() + "')";
        sqlScript.append(sql).append(";\n");
        try {
            String constraintName = sqlTemplate.queryForString(sql);
            return dropConstraintFromTable(table, constraintName, sqlTemplate, sqlScript);
        } catch (Exception e) {
            log.warn("Unable to find primary key constraint for table {} during upgrade process because: {}", table.getName(), e.getMessage());
        }
        return false;
    }

    protected boolean dropMsSqlPrimaryKeyFromTables(String[] tableNames, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        boolean isSuccessful = true;
        for (String tableName : tableNames) {
            Table table = currentModel.findTable(tableName);
            if (table != null) {
                isSuccessful &= dropMsSqlPrimaryKeyConstraintDueToUpgrade(table, sqlTemplate, sqlScript);
            }
        }
        return isSuccessful;
    }

    protected boolean dropIndexFromTable(Table table, String indexName, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        if (table == null) {
            return false;
        }
        log.info("Per upgrade process, dropping index {} from table: {}", indexName, table.getName());
        String sql = "drop index " + table.getName() + "." + indexName;
        sqlScript.append(sql).append(";\n");
        try {
            sqlTemplate.update(sql);
            return true;
        } catch (Exception e) {
            log.warn("Unable to drop index {} from table {} during upgrade process because: {}", indexName, table.getName(), e.getMessage());
        }
        return false;
    }

    protected boolean dropConstraintFromTable(Table table, String constraintName, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        if (table == null) {
            return false;
        }
        if (constraintName == null) {
            log.warn("Cannot drop unspecified constraint from table: {}", table.getName());
            return false;
        }
        log.info("Per upgrade process, dropping constraint {} from table: {}", constraintName, table.getName());
        String sql = "alter table " + table.getName() + " drop constraint " + constraintName;
        sqlScript.append(sql).append(";\n");
        try {
            sqlTemplate.update(sql);
            return true;
        } catch (Exception e) {
            log.warn("Unable to drop constraint {} from table {} during upgrade process because: {}", constraintName, table.getName(), e.getMessage());
        }
        return false;
    }

    protected boolean deleteFromTableDueToUpgrade(Table table, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        if (table == null) {
            return false;
        }
        String sql = "delete from " + table.getName();
        sqlScript.append(sql).append(";\n");
        try {
            log.info("Per upgrade process, deleting from table: {}", table.getName());
            sqlTemplate.update(sql);
            return true;
        } catch (Exception e) {
            log.warn("Unable to delete from table {} during upgrade process because: {}", table.getName(), e.getMessage());
        }
        return false;
    }

    protected boolean deleteFromTables(String[] tableNames, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        boolean isSuccessful = true;
        for (String tableName : tableNames) {
            Table table = currentModel.findTable(tableName);
            if (table != null) {
                isSuccessful &= deleteFromTableDueToUpgrade(table, sqlTemplate, sqlScript);
            }
        }
        return isSuccessful;
    }

    protected void dropSymTriggersIfNecessary(Database currentModel, Database desiredModel) {
        List<IAlterDatabaseInterceptor> alterDatabaseInterceptors = engine.getExtensionService()
                .getExtensionPointList(IAlterDatabaseInterceptor.class);
        List<IModelChange> modelChanges = engine.getDatabasePlatform().getDdlBuilder().getDetectedChanges(currentModel, desiredModel,
                alterDatabaseInterceptors.toArray(new IAlterDatabaseInterceptor[alterDatabaseInterceptors.size()]));
        MultiInstanceofPredicate predicate = new MultiInstanceofPredicate(
                new Class<?>[] { RemovePrimaryKeyChange.class, AddPrimaryKeyChange.class, PrimaryKeyChange.class, RemoveColumnChange.class,
                        AddColumnChange.class, ColumnDataTypeChange.class, ColumnSizeChange.class, CopyColumnValueChange.class });
        Collection<IModelChange> modelChangesAffectingTriggers = modelChanges.stream().filter(c -> predicate.test(c)).collect(Collectors.toList());
        Set<String> setOfTableNamesToDropTriggersFor = new HashSet<String>();
        for (IModelChange change : modelChangesAffectingTriggers) {
            if (change instanceof TableChange) {
                setOfTableNamesToDropTriggersFor.add(((TableChange) change).getChangedTable().getName());
            }
        }
        engine.getTriggerRouterService().dropTriggers(setOfTableNamesToDropTriggersFor);
    }

    @Override
    public String afterUpgrade(ISymmetricDialect symmetricDialect, String tablePrefix, Database model) throws IOException {
        if (isUpgradeFromPre314 && engine.getNodeId() != null) {
            log.info("Fixing extract request table after upgrade");
            engine.getSqlTemplate().update("update " + tablePrefix + "_" + TableConstants.SYM_EXTRACT_REQUEST
                    + " set source_node_id = ? where source_node_id = 'default'", engine.getNodeId());
        }
        // Leave this first so triggers are put back in place before any DML is
        // done against SymmetricDS tables
        // Reinstall triggers on sym tables
        engine.getTriggerRouterService().syncTriggers();
        StringBuilder sb = new StringBuilder();
        if (isUpgradeFromPre38) {
            engine.getSqlTemplate().update(
                    "update " + tablePrefix + "_" + TableConstants.SYM_SEQUENCE + " set cache_size = 10 where sequence_name = ?",
                    Constants.SEQUENCE_OUTGOING_BATCH);
            engine.getSqlTemplate().update(
                    "update  " + tablePrefix + "_" + TableConstants.SYM_CHANNEL + " set max_batch_size = 10000 where reload_flag = 1 ");
        }
        if (isUpgradeFromPre3125 && engine.getParameterService().isRegistrationServer()) {
            log.info("After upgrade, fixing initial_load_end_time");
            engine.getSqlTemplate().update("update " + tablePrefix + "_" + TableConstants.SYM_NODE_SECURITY
                    + " set initial_load_end_time = initial_load_time where initial_load_time is not null");
        }
        if (isUpgradeFromPre316) {
            log.info("After upgrading, fixing loaded_time on sym_extract_request");
            engine.getSqlTemplate().update("update " + tablePrefix + "_" + TableConstants.SYM_EXTRACT_REQUEST
                    + " set loaded_time = last_update_time where source_node_id = ? and loaded_time is null"
                    + " and load_id in (select load_id from " + tablePrefix + "_" + TableConstants.SYM_TABLE_RELOAD_STATUS
                    + " where source_node_id = ? and completed = 1)",
                    engine.getNodeId(), engine.getNodeId());
        }
        if (isUpgradeFromPre317) {
            IConfigurationService configService = engine.getConfigurationService();
            Channel reloadChannel = configService.getChannel(Constants.CHANNEL_RELOAD);
            if (reloadChannel != null && !"bulk".equals(reloadChannel.getDataLoaderType())) {
                reloadChannel.setDataLoaderType("bulk");
                configService.saveChannel(reloadChannel, false);
            }
            migrateOracleTransactionViewParameters();
        }
        if (isUpgradeFromPre318) {
            log.info("Setting {} to true for upgrade from pre-3.18", ParameterConstants.EXTENSION_USE_LEGACY_INTERFACE);
            engine.getParameterService().saveParameter(ParameterConstants.EXTENSION_USE_LEGACY_INTERFACE, true, LAST_UPDATE_BY_UPGRADE);
        }
        if (engine.getDatabasePlatform().getName().equals(DatabaseNamesConstants.H2)) {
            createH2SequenceIfMissing(symmetricDialect, tablePrefix);
        }
        engine.getPullService().pullConfigData(false);
        return sb.toString();
    }

    protected void migrateOracleTransactionViewParameters() {
        IParameterService parameterService = engine.getParameterService();
        if (parameterService.is(ParameterConstants.DBDIALECT_ORACLE_USE_TRANSACTION_VIEW_LEGACY)) {
            parameterService.saveParameter(ParameterConstants.ROUTING_GAPS_USE_TRANSACTION_VIEW, true, LAST_UPDATE_BY_UPGRADE);
            log.info("Migrated {} to {}", ParameterConstants.DBDIALECT_ORACLE_USE_TRANSACTION_VIEW_LEGACY,
                    ParameterConstants.ROUTING_GAPS_USE_TRANSACTION_VIEW);
        }
        long threshold = parameterService.getLong(ParameterConstants.DBDIALECT_ORACLE_TRANSACTION_VIEW_CLOCK_SYNC_THRESHOLD_MS_LEGACY, 60000);
        if (threshold != 60000) {
            parameterService.saveParameter(ParameterConstants.ROUTING_GAPS_TRANSACTION_VIEW_CLOCK_SYNC_THRESHOLD_MS, threshold, LAST_UPDATE_BY_UPGRADE);
            log.info("Migrated {} ({}) to {}", ParameterConstants.DBDIALECT_ORACLE_TRANSACTION_VIEW_CLOCK_SYNC_THRESHOLD_MS_LEGACY,
                    threshold, ParameterConstants.ROUTING_GAPS_TRANSACTION_VIEW_CLOCK_SYNC_THRESHOLD_MS);
        }
    }

    protected void checkForDroppedColumns(Database currentModel, Database desiredModel) {
        for (Table currentTable : currentModel.getTables()) {
            Table desiredTable = desiredModel.findTable(currentTable.getName());
            if (desiredTable != null) {
                for (Column currentColumn : currentTable.getColumns()) {
                    Column desiredColumn = desiredTable.findColumn(currentColumn.getName());
                    if (desiredColumn == null) {
                        dropTriggers(currentModel, currentTable.getName(), currentColumn.getName());
                        break;
                    }
                }
            }
        }
    }

    protected void dropTriggers(Database currentModel, String tableName, String columnName) {
        Table table = currentModel.findTable(tableName);
        if (table != null && table.findColumn(columnName) != null) {
            TriggerHistory hist = engine.getTriggerRouterService().findTriggerHistory(null, null, tableName);
            if (hist != null) {
                log.info("Dropping triggers on " + tableName + " because " + columnName + " needs dropped");
                engine.getTriggerRouterService().dropTriggers(hist);
            }
        }
    }

    protected void dropTriggers(Database currentModel, String tableName) {
        Table table = currentModel.findTable(tableName);
        if (table != null) {
            TriggerHistory hist = engine.getTriggerRouterService().findTriggerHistory(null, null, tableName);
            if (hist != null) {
                log.info("Dropping triggers on " + tableName);
                engine.getTriggerRouterService().dropTriggers(hist);
            }
        }
    }

    protected boolean isUpgradeFromPre3_8(String tablePrefix, Database currentModel, Database desiredModel) {
        String monitorTableName = tablePrefix + "_" + TableConstants.SYM_MONITOR;
        String nodeTableName = tablePrefix + "_" + TableConstants.SYM_NODE;
        if (currentModel.findTable(nodeTableName) != null && currentModel.findTable(monitorTableName) == null
                && desiredModel.findTable(monitorTableName) != null) {
            log.info("Detected upgrade from pre-3.8 version.");
            return true;
        } else {
            return false;
        }
    }

    protected boolean isUpgradeFromPre3_10(String tablePrefix, Database currentModel) {
        String nodeTableName = tablePrefix + "_" + TableConstants.SYM_NODE;
        Table nodeTable = currentModel.findTable(nodeTableName);
        if (nodeTable != null) {
            Column heartbeatTime = nodeTable.getColumnWithName("heartbeat_time");
            if (heartbeatTime != null) {
                return true;
            }
        }
        return false;
    }

    protected boolean isUpgradeFromPre3_11(String tablePrefix, Database currentModel) {
        Table eventTable = currentModel.findTable(tablePrefix + "_" + TableConstants.SYM_DATA_EVENT);
        if (eventTable != null && eventTable.findColumn("router_id") != null) {
            log.info("Detected upgrade from pre-3.11 version.");
            return true;
        } else {
            return false;
        }
    }

    protected boolean shouldFixDataEvent3_11(String tablePrefix) {
        boolean isFixNeeded = engine.getParameterService().is("upgrade.force.fix.data.event");
        if (!isFixNeeded && !engine.getParameterService().is("upgrade.skip.fix.data.event")) {
            HashSet<String> set = new HashSet<String>();
            String sql = "select t.trigger_id, r.target_node_group_id from " + tablePrefix + "_trigger t inner join " + tablePrefix +
                    "_trigger_router tr on tr.trigger_id = t.trigger_id inner join " + tablePrefix +
                    "_router r on r.router_id = tr.router_id where r.source_node_group_id = ?";
            List<Row> rows = engine.getSqlTemplate().query(sql, new Object[] { engine.getParameterService().getNodeGroupId() });
            for (Row row : rows) {
                String key = row.getString("trigger_id") + "-" + row.getString("target_node_group_id");
                if (set.contains(key)) {
                    isFixNeeded = true;
                    break;
                }
                set.add(key);
            }
        }
        return isFixNeeded;
    }

    protected boolean fixDataEvent3_11(String tablePrefix) {
        log.info("Checking data_event for upgrade");
        List<Row> rows = engine.getDatabasePlatform().getSqlTemplateDirty().query("select batch_id, data_id, max(router_id) router_id " +
                "from " + tablePrefix + "_data_event group by batch_id, data_id having count(*) > 1");
        log.info("Found {} rows in data_event with duplicates", rows.size());
        if (rows.size() > 0) {
            long ts = System.currentTimeMillis();
            int commitSize = engine.getParameterService().getInt(ParameterConstants.PURGE_MAX_NUMBER_OF_DATA_IDS);
            ISqlTransaction transaction = null;
            try {
                transaction = engine.getSqlTemplate().startSqlTransaction();
                transaction.setInBatchMode(true);
                transaction.prepare("delete from " + tablePrefix + "_data_event where batch_id = ? and data_id = ? and router_id != ?");
                int[] types = new int[] { engine.getSymmetricDialect().getSqlTypeForIds(), engine.getSymmetricDialect().getSqlTypeForIds(),
                        Types.VARCHAR };
                int uncommittedCount = 0, totalRowCount = 0;
                for (Row row : rows) {
                    uncommittedCount += transaction.addRow(row, new Object[] { row.getLong("batch_id"), row.getLong("data_id"),
                            row.getString("router_id") }, types);
                    totalRowCount++;
                    if (uncommittedCount >= commitSize) {
                        transaction.commit();
                        uncommittedCount = 0;
                    }
                    if (System.currentTimeMillis() - ts > DateUtils.MILLIS_PER_MINUTE) {
                        log.info("Processed {} of {} rows so far", totalRowCount, rows.size());
                        ts = System.currentTimeMillis();
                    }
                }
                transaction.commit();
            } catch (Error ex) {
                if (transaction != null) {
                    transaction.rollback();
                }
                throw ex;
            } catch (RuntimeException ex) {
                if (transaction != null) {
                    transaction.rollback();
                }
                throw ex;
            } finally {
                if (transaction != null) {
                    transaction.close();
                }
            }
        }
        log.info("Done preparing data_event for upgrade");
        return true;
    }

    protected boolean isUpgradeFromPre3_12(String tablePrefix, Database currentModel) {
        Table eventTable = currentModel.findTable(tablePrefix + "_" + TableConstants.SYM_NODE_SECURITY);
        if (eventTable != null && eventTable.findColumn("failed_logins") == null) {
            log.info("Detected upgrade from pre-3.12 version.");
            return true;
        } else {
            return false;
        }
    }

    protected boolean isUpgradeFromPre3_12_5(String tablePrefix, Database currentModel) {
        Table eventTable = currentModel.findTable(tablePrefix + "_" + TableConstants.SYM_NODE_SECURITY);
        if (eventTable != null && eventTable.findColumn("initial_load_end_time") == null) {
            log.info("Detected upgrade from pre-3.12.5 version.");
            return true;
        } else {
            return false;
        }
    }

    protected boolean isUpgradeFromPre3_14(String tablePrefix, Database currentModel) {
        Table table = currentModel.findTable(tablePrefix + "_" + TableConstants.SYM_EXTRACT_REQUEST);
        if (table != null && table.findColumn("source_node_id") == null) {
            log.info("Detected upgrade from pre-3.14 version.");
            return true;
        } else {
            return false;
        }
    }

    protected boolean isUpgradeFromPre3_15(String tablePrefix, Database currentModel) {
        Table table = currentModel.findTable(tablePrefix + "_" + TableConstants.SYM_TABLE_RELOAD_REQUEST);
        if (table != null) {
            Column createTime = table.findColumn("create_time");
            if (createTime.getSizeAsInt() == 2) {
                return false;
            } else {
                return true;
            }
        }
        return false;
    }

    protected boolean isUpgradeFromPre3_16(String tablePrefix, Database currentModel) {
        Table table = currentModel.findTable(tablePrefix + "_" + TableConstants.SYM_EXTRACT_REQUEST);
        return table != null && table.findColumn("extract_thread_id") == null;
    }

    protected boolean isUpgradeFromPre3_17(String tablePrefix, Database currentModel) {
        Table nodeHostChannelStatsTable = currentModel.findTable(TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE_HOST_CHANNEL_STATS));
        return nodeHostChannelStatsTable != null && nodeHostChannelStatsTable.findColumn("data_received") == null;
    }

    protected boolean detectUpgradeFromPre318(String tablePrefix, Database currentModel) {
        Table nodeHostTable = currentModel.findTable(TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE_HOST));
        return nodeHostTable != null && nodeHostTable.findColumn("security_mode") == null;
    }

    protected void createH2SequenceIfMissing(ISymmetricDialect symmetricDialect, String tablePrefix) {
        String dataIdSequenceName = symmetricDialect.getSequenceName(SequenceIdentifier.DATA).toUpperCase() + "_SEQ";
        if (engine.getSqlTemplate().queryForInt("select count(*) from information_schema.sequences where sequence_name = ?", dataIdSequenceName) == 0) {
            String dataTableName = TableConstants.getTableName(tablePrefix, TableConstants.SYM_DATA);
            ISqlTransaction transaction = null;
            try {
                transaction = engine.getSqlTemplate().startSqlTransaction();
                transaction.prepareAndExecute("set exclusive 1");
                long maxDataId = Math.max(transaction.queryForInt("select max(data_id) from " + dataTableName), 1);
                log.info("After upgrade, creating {} sequence with a value of {} because it doesn't exist", dataIdSequenceName, maxDataId + 1);
                transaction.prepareAndExecute("create sequence \"" + dataIdSequenceName + "\" start with " + (maxDataId + 1));
                log.info("After upgrade, altering {}.data_id to use the new sequence instead of auto_increment", dataTableName);
                transaction.prepareAndExecute("alter table " + dataTableName
                        + " alter column data_id bigint not null default nextval('" + dataIdSequenceName + "')");
                transaction.prepareAndExecute("set exclusive 0");
            } catch (Exception e) {
                log.info("Unable to create sequence: {}", e.getMessage());
                if (transaction != null) {
                    transaction.rollback();
                }
            } finally {
                if (transaction != null) {
                    transaction.close();
                }
            }
        }
    }

    protected boolean beforeUpgradeFromPre3_8(String tablePrefix, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        boolean isSuccessful = true;
        Table transformTable = currentModel.findTable(TableConstants.getTableName(tablePrefix, TableConstants.SYM_TRANSFORM_TABLE));
        if (transformTable != null && transformTable.findColumn("update_action") != null) {
            String sql = "update " + TableConstants.getTableName(tablePrefix, TableConstants.SYM_TRANSFORM_TABLE)
                    + " set update_action = 'UPD_ROW' where update_action is null";
            sqlScript.append(sql).append(";\n");
            try {
                sqlTemplate.update(sql);
            } catch (Exception e) {
                log.warn("Unable to fix transform_table update_action during upgrade process because: {}", e.getMessage());
                isSuccessful = false;
            }
        }
        String[] tableNames = { TableConstants.getTableName(tablePrefix, TableConstants.SYM_DATA_GAP),
                TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE_COMMUNICATION) };
        isSuccessful &= deleteFromTables(tableNames, currentModel, sqlTemplate, sqlScript);
        return isSuccessful;
    }

    protected boolean beforeUpgradeFromPre3_10(String tablePrefix, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        boolean isSuccessful = true;
        if (engine.getDatabasePlatform().getName().equals(DatabaseNamesConstants.ASE)) {
            isSuccessful &= dropConstraintFromTable(currentModel.findTable(TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE_IDENTITY)),
                    tablePrefix + "_fk_ident_2_node", sqlTemplate, sqlScript);
            isSuccessful &= dropConstraintFromTable(currentModel.findTable(TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE_SECURITY)),
                    tablePrefix + "_fk_sec_2_node", sqlTemplate, sqlScript);
        }
        return isSuccessful;
    }

    protected boolean beforeUpgradeFromPre3_11(String tablePrefix) {
        if (shouldFixDataEvent3_11(tablePrefix)) {
            return fixDataEvent3_11(tablePrefix);
        }
        return true;
    }

    protected boolean beforeUpgradeFromPre3_12(String tablePrefix, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        boolean isSuccessful = true;
        if (engine.getParameterService().isRegistrationServer()) {
            log.info("Before upgrade, fixing router_type");
            String sql = "update " + TableConstants.getTableName(tablePrefix, TableConstants.SYM_ROUTER)
                    + " set router_type = 'default' where router_type is null";
            sqlScript.append(sql).append(";\n");
            try {
                sqlTemplate.update(sql);
            } catch (Exception e) {
                log.warn("Unable to fix router_type during upgrade process because: {}", e.getMessage());
                isSuccessful = false;
            }
        }
        /*
         * Workarounds for missing features (bugs) in ddl-utils
         */
        String name = engine.getDatabasePlatform().getName();
        if (name.equals(DatabaseNamesConstants.ORACLE) || name.equals(DatabaseNamesConstants.ORACLE122) || name.equals(DatabaseNamesConstants.ORACLE23)) {
            isSuccessful &= dropConstraintFromTable(currentModel.findTable(TableConstants.getTableName(tablePrefix, TableConstants.SYM_DATA)),
                    TableConstants.getTableName(tablePrefix, TableConstants.SYM_DATA) + "_pk", sqlTemplate, sqlScript);
        }
        if (name.equals(DatabaseNamesConstants.ASE)) {
            isSuccessful &= dropIndexFromTable(currentModel.findTable(TableConstants.getTableName(tablePrefix, TableConstants.SYM_DATA)),
                    tablePrefix + "_idx_d_channel_id", sqlTemplate, sqlScript);
            isSuccessful &= dropConstraintFromTable(currentModel.findTable(TableConstants.getTableName(tablePrefix, TableConstants.SYM_TRIGGER_ROUTER)),
                    tablePrefix + "_fk_tr_2_rtr", sqlTemplate, sqlScript);
            isSuccessful &= dropConstraintFromTable(currentModel.findTable(TableConstants.getTableName(tablePrefix, TableConstants.SYM_FILE_TRIGGER_ROUTER)),
                    tablePrefix + "_fk_ftr_2_rtr", sqlTemplate, sqlScript);
        }
        return isSuccessful;
    }

    // Informix cannot create sym_trigger with LONGVARCHAR columns (ticket 0002748), so always downgrade
    // them to VARCHAR(255) on this platform; unlike the other fixes here, this is not tied to any upgrade version.
    protected void fixInformixTriggerLongVarcharColumns(String tablePrefix, Database desiredModel) {
        if (engine.getDatabasePlatform().getName().equals(DatabaseNamesConstants.INFORMIX)) {
            Table triggerTable = desiredModel.findTable(tablePrefix + "_" + TableConstants.SYM_TRIGGER);
            if (triggerTable != null) {
                for (Column column : triggerTable.getColumns()) {
                    if (column.getMappedTypeCode() == Types.LONGVARCHAR) {
                        column.setJdbcTypeCode(Types.VARCHAR);
                        column.setMappedType("VARCHAR");
                        column.setMappedTypeCode(Types.VARCHAR);
                        column.setSize("255");
                    }
                }
            }
        }
    }

    protected boolean beforeUpgradeFromPre3_15(String tablePrefix, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        boolean isSuccessful = true;
        String name = engine.getDatabasePlatform().getName();
        String[] pre315TableNames = { TableConstants.getTableName(tablePrefix, TableConstants.SYM_TABLE_RELOAD_REQUEST),
                TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE_GROUP_CHANNEL_WND),
                TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE_HOST_CHANNEL_STATS),
                TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE_HOST_JOB_STATS),
                TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE_HOST_STATS),
                TableConstants.getTableName(tablePrefix, TableConstants.SYM_REGISTRATION_REQUEST) };
        if (name.contains(DatabaseNamesConstants.MSSQL)) {
            isSuccessful &= dropMsSqlPrimaryKeyFromTables(pre315TableNames, currentModel, sqlTemplate, sqlScript);
        }
        if (name.equals(DatabaseNamesConstants.ORACLE) || name.equals(DatabaseNamesConstants.ORACLE122) || name.equals(DatabaseNamesConstants.ORACLE23)) {
            isSuccessful &= truncateTables(pre315TableNames, currentModel, sqlTemplate, sqlScript);
        }
        return isSuccessful;
    }

    protected boolean beforeUpgradeFromPre3_16(String tablePrefix, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        String[] tableNames = { TableConstants.getTableName(tablePrefix, TableConstants.SYM_DESIGN_DIAGRAM),
                TableConstants.getTableName(tablePrefix, TableConstants.SYM_DIAGRAM_GROUP) };
        return dropTables(tableNames, currentModel, sqlTemplate, sqlScript);
    }

    protected boolean beforeUpgradeFromPre3_17(String tablePrefix, Database currentModel, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        String[] tableNames = { TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE_CHANNEL_CTL) };
        return dropTables(tableNames, currentModel, sqlTemplate, sqlScript);
    }

    protected boolean isOutgoingBatchChannelIdNullable(String tablePrefix, Database currentModel) {
        Table outgoingBatch = currentModel.findTable(TableConstants.getTableName(tablePrefix, TableConstants.SYM_OUTGOING_BATCH));
        if (outgoingBatch == null) {
            return false;
        }
        Column channelId = outgoingBatch.findColumn("channel_id");
        return channelId != null && !channelId.isRequired();
    }

    protected boolean setDefaultChannelOnOutgoingBatches(String tablePrefix, ISqlTemplate sqlTemplate, StringBuilder sqlScript) {
        String tableName = TableConstants.getTableName(tablePrefix, TableConstants.SYM_OUTGOING_BATCH);
        String sql = "update " + tableName + " set channel_id = ? where channel_id is null";
        sqlScript.append(sql).append(";\n");
        try {
            int count = sqlTemplate.update(sql, Constants.CHANNEL_DEFAULT);
            log.info("Per upgrade process, set channel_id to {} on {} batches of {} that had none", Constants.CHANNEL_DEFAULT, count, tableName);
            return true;
        } catch (Exception e) {
            log.warn("Unable to set the default channel on {} during upgrade process because: {}", tableName, e.getMessage());
        }
        return false;
    }
}
