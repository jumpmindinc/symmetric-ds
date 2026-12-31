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
package org.jumpmind.symmetric.extract;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.jumpmind.db.model.ForeignKey;
import org.jumpmind.db.model.Reference;
import org.jumpmind.db.model.SchemaObject;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.sql.ISqlReadCursor;
import org.jumpmind.db.sql.ISqlRowMapper;
import org.jumpmind.db.sql.Row;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.SymmetricException;
import org.jumpmind.symmetric.common.Constants;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.io.data.Batch;
import org.jumpmind.symmetric.io.data.CsvData;
import org.jumpmind.symmetric.io.data.DataEventType;
import org.jumpmind.symmetric.load.IRelationReloadVariableFilter;
import org.jumpmind.symmetric.load.IReloadVariableFilter;
import org.jumpmind.symmetric.model.Channel;
import org.jumpmind.symmetric.model.Data;
import org.jumpmind.symmetric.model.DataMetaData;
import org.jumpmind.symmetric.model.Node;
import org.jumpmind.symmetric.model.NodeChannel;
import org.jumpmind.symmetric.model.OutgoingBatch;
import org.jumpmind.symmetric.model.Router;
import org.jumpmind.symmetric.model.TableReloadRequest;
import org.jumpmind.symmetric.model.TriggerHistory;
import org.jumpmind.symmetric.model.TriggerRouter;
import org.jumpmind.symmetric.route.DefaultDataRouter;
import org.jumpmind.symmetric.route.IDataRouter;
import org.jumpmind.symmetric.route.SimpleRouterContext;
import org.jumpmind.symmetric.util.SymmetricUtils;
import org.jumpmind.util.LogData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SelectFromTableSource extends SelectFromSource {
    private final Logger log = LoggerFactory.getLogger(getClass());
    protected OutgoingBatch outgoingBatch;
    protected List<SelectFromTableEvent> selectFromTableEventsToSend;
    protected SelectFromTableEvent currentInitialLoadEvent;
    protected ISqlReadCursor<Data> cursor;
    protected SimpleRouterContext routingContext;
    protected Node node;
    protected Set<Node> nodeSet;
    protected TriggerRouter triggerRouter;
    protected Map<String, IDataRouter> routers;
    protected IDataRouter dataRouter;
    protected boolean isDefaultRouter;
    protected ColumnsAccordingToTriggerHistory columnsAccordingToTriggerHistory;
    protected String overrideSelectSql;
    protected boolean initialLoadSelectUsed;
    protected boolean isSelfReferencingFk;
    protected int selfRefLevel;
    protected String selfRefParentColumnName;
    protected String selfRefChildColumnName;
    protected boolean isFirstRow;
    protected boolean isLobFirstPass;
    protected boolean isConfiguration;
    protected boolean isInitialLoadUseColumnTemplates;

    public SelectFromTableSource(ISymmetricEngine engine, OutgoingBatch outgoingBatch, Batch batch, SelectFromTableEvent event) {
        super(engine);
        this.outgoingBatch = outgoingBatch;
        List<SelectFromTableEvent> initialLoadEvents = new ArrayList<SelectFromTableEvent>(1);
        initialLoadEvents.add(event);
        outgoingBatch.resetExtractRowStats();
        init(batch, initialLoadEvents);
    }

    public SelectFromTableSource(ISymmetricEngine engine, Batch batch, List<SelectFromTableEvent> initialLoadEvents) {
        super(engine);
        init(batch, initialLoadEvents);
    }

    protected final void init(Batch batch, List<SelectFromTableEvent> initialLoadEvents) {
        this.batch = batch;
        selectFromTableEventsToSend = new ArrayList<SelectFromTableEvent>(initialLoadEvents);
        node = nodeService.findNode(batch.getTargetNodeId(), true);
        nodeSet = new HashSet<Node>(1);
        nodeSet.add(node);
        routers = engine.getRouterService().getRouters();
        if (node == null) {
            throw new SymmetricException("Could not find a node represented by %s", batch.getTargetNodeId());
        }
        columnsAccordingToTriggerHistory = createColumnsAccordingToTriggerHistory(engine, nodeService.findIdentity(), node);
        isInitialLoadUseColumnTemplates = parameterService.is(ParameterConstants.INITIAL_LOAD_USE_COLUMN_TEMPLATES_ENABLED);
    }

    /**
     * Called by the constructor, so an override can use only its arguments and not the fields of its own class, which aren't set yet.
     */
    protected ColumnsAccordingToTriggerHistory createColumnsAccordingToTriggerHistory(ISymmetricEngine engine, Node sourceNode, Node targetNode) {
        return new ColumnsAccordingToTriggerHistory(engine, sourceNode, targetNode);
    }

    public void setConfiguration(boolean isConfiguration) {
        this.isConfiguration = isConfiguration;
    }

    public CsvData next() {
        CsvData data = null;
        do {
            data = selectNext();
        } while (data != null && routingContext != null && (!isDefaultRouter && !shouldDataBeRouted(data)));
        if (data != null && outgoingBatch != null && !outgoingBatch.isExtractJobFlag()) {
            outgoingBatch.incrementExtractRowCount();
            outgoingBatch.incrementExtractRowCount(data.getDataEventType());
        }
        return data;
    }

    public boolean shouldDataBeRouted(CsvData data) {
        DataMetaData dataMetaData = new DataMetaData((Data) data, sourceRelation, triggerRouter.getRouter(), routingContext.getChannel());
        Collection<String> nodeIds = dataRouter.routeToNodes(routingContext, dataMetaData, nodeSet, true, initialLoadSelectUsed, triggerRouter);
        return nodeIds != null && nodeIds.contains(node.getNodeId());
    }

    protected CsvData selectNext() {
        CsvData data = null;
        if (currentInitialLoadEvent == null && selectFromTableEventsToSend.size() > 0) {
            currentInitialLoadEvent = selectFromTableEventsToSend.remove(0);
            TriggerHistory history = currentInitialLoadEvent.getTriggerHistory();
            isSelfReferencingFk = false;
            isFirstRow = true;
            if (currentInitialLoadEvent.containsData()) {
                data = currentInitialLoadEvent.getData();
                sourceRelation = columnsAccordingToTriggerHistory.lookup(
                        currentInitialLoadEvent.getTriggerRouter().getRouterId(), history, false, true, false, false);
                targetRelation = columnsAccordingToTriggerHistory.lookup(
                        currentInitialLoadEvent.getTriggerRouter().getRouterId(), history, true, false, false, false);
                currentInitialLoadEvent = null;
            } else {
                triggerRouter = currentInitialLoadEvent.getTriggerRouter();
                initialLoadSelectUsed = currentInitialLoadEvent.getInitialLoadSelect() != null && !currentInitialLoadEvent.getInitialLoadSelect().equals("1=1")
                        ? true
                        : StringUtils.isNotBlank(triggerRouter.getInitialLoadSelect());
                Router router = triggerRouter.getRouter();
                if (!StringUtils.isBlank(router.getRouterType())) {
                    dataRouter = routers.get(router.getRouterType());
                }
                if (dataRouter == null) {
                    dataRouter = routers.get("default");
                }
                isDefaultRouter = dataRouter instanceof DefaultDataRouter;
                if (routingContext == null) {
                    NodeChannel channel = batch != null ? configurationService.getNodeChannel(batch.getChannelId(), false) : null;
                    if (channel == null) {
                        channel = new NodeChannel(triggerRouter.getTrigger().getChannelId());
                    }
                    routingContext = new SimpleRouterContext(batch == null ? null : batch.getTargetNodeId(), channel);
                }
                sourceRelation = columnsAccordingToTriggerHistory.lookup(triggerRouter.getRouter().getRouterId(), history, false, true, false, false);
                targetRelation = columnsAccordingToTriggerHistory.lookup(triggerRouter.getRouter().getRouterId(), history, true, false, false, false);
                overrideSelectSql = currentInitialLoadEvent.getInitialLoadSelect();
                if (overrideSelectSql != null && overrideSelectSql.trim().toUpperCase().startsWith("WHERE")) {
                    overrideSelectSql = overrideSelectSql.trim().substring(5);
                }
                if (parameterService.is(ParameterConstants.INITIAL_LOAD_RECURSION_SELF_FK)
                        && (StringUtils.isBlank(overrideSelectSql) || overrideSelectSql.equals(Constants.ALWAYS_TRUE_CONDITION))) {
                    ForeignKey fk = sourceRelation instanceof Table t ? t.getSelfReferencingForeignKey() : null;
                    if (fk != null) {
                        Reference[] refs = fk.getReferences();
                        if (refs.length == 1) {
                            TableReloadRequest loadRequest = null;
                            if (outgoingBatch != null) {
                                loadRequest = dataService.getTableReloadRequest(outgoingBatch.getLoadId());
                            }
                            if (loadRequest == null || !loadRequest.isCreateTable() ||
                                    !parameterService.is(ParameterConstants.INITIAL_LOAD_DEFER_CREATE_CONSTRAINTS)) {
                                isSelfReferencingFk = true;
                                selfRefParentColumnName = refs[0].getLocalColumnName();
                                selfRefChildColumnName = refs[0].getForeignColumnName();
                                selfRefLevel = 0;
                                log.info("Ordering rows for table {} using self-referencing foreign key {} -> {}",
                                        sourceRelation.getName(), selfRefParentColumnName, selfRefChildColumnName);
                            }
                        } else {
                            log.warn("Unable to order rows for self-referencing foreign key because it contains multiple columns");
                        }
                    }
                }
                ISymmetricDialect symmetricDialectToUse = getSymmetricDialect();
                if (routingContext.getChannel().isReloadFlag() && symmetricDialectToUse.isInitialLoadTwoPassLob(sourceRelation)) {
                    isLobFirstPass = true;
                }
                startNewCursor(history, triggerRouter);
            }
        }
        if (cursor != null) {
            data = cursor.next();
            if (data == null) {
                closeCursor();
                ISymmetricDialect symmetricDialectToUse = getSymmetricDialect();
                if (isSelfReferencingFk && !isFirstRow) {
                    selfRefLevel++;
                    startNewCursor(currentInitialLoadEvent.getTriggerHistory(), triggerRouter);
                    isFirstRow = true;
                } else if (symmetricDialectToUse.isInitialLoadTwoPassLob(sourceRelation) && isLobFirstPass) {
                    isLobFirstPass = false;
                    startNewCursor(currentInitialLoadEvent.getTriggerHistory(), triggerRouter);
                } else {
                    currentInitialLoadEvent = null;
                }
                data = next();
            } else if (isFirstRow) {
                isFirstRow = false;
            }
        }
        return data;
    }

    protected void closeCursor() {
        if (cursor != null) {
            cursor.close();
            cursor = null;
        }
    }

    public ISymmetricDialect getSymmetricDialect() {
        ISymmetricDialect dialect = null;
        if (isConfiguration || (sourceRelation != null && sourceRelation.getNameLowerCase().startsWith(parameterService.getTablePrefix().toLowerCase()
                + "_"))) {
            dialect = symmetricDialect;
        } else {
            dialect = symmetricDialect.getTargetDialect();
        }
        return dialect;
    }

    @SuppressWarnings("removal")
    protected void startNewCursor(final TriggerHistory triggerHistory, final TriggerRouter triggerRouter) {
        ISymmetricDialect symmetricDialectToUse = getSymmetricDialect();
        String selectSql = isSelfReferencingFk ? buildSelfReferencingFkSelectSql(symmetricDialectToUse) : overrideSelectSql;
        Channel channel = configurationService.getChannel(triggerRouter.getTrigger().getReloadChannelId());
        if (channel.isReloadFlag() && symmetricDialectToUse.isInitialLoadTwoPassLob(sourceRelation)) {
            channel = new Channel();
            channel.setContainsBigLob(!isLobFirstPass);
            selectSql = symmetricDialectToUse.getInitialLoadTwoPassLobSql(selectSql, sourceRelation, isLobFirstPass);
            log.info("Querying {} pass LOB for table {}: {}", (isLobFirstPass ? "first" : "second"), sourceRelation.getName(), selectSql);
        }
        String sql = symmetricDialectToUse.createInitialLoadSqlFor(currentInitialLoadEvent.getNode(), triggerRouter,
                sourceRelation, triggerHistory, channel, selectSql);
        if (parameterService.is(ParameterConstants.EXTENSION_USE_LEGACY_INTERFACE)) {
            for (IReloadVariableFilter filter : extensionService.getExtensionPointList(IReloadVariableFilter.class)) {
                sql = filter.filterInitalLoadSql(sql, node, (Table) targetRelation);
            }
        } else {
            for (IRelationReloadVariableFilter filter : extensionService.getExtensionPointList(IRelationReloadVariableFilter.class)) {
                sql = filter.filterInitalLoadSql(sql, node, targetRelation);
            }
        }
        boolean checkRowLength = parameterService.is(ParameterConstants.EXTRACT_CHECK_ROW_SIZE, false);
        SelectFromTableOptions options = new SelectFromTableOptions().triggerHistory(triggerHistory).initialLoadSql(sql)
                .expectedCommaCount(triggerHistory.getParsedColumnNames().length - 1).selectedAsCsv(symmetricDialectToUse.getParameterService()
                        .is(ParameterConstants.INITIAL_LOAD_CONCAT_CSV_IN_SQL_ENABLED)).maxBatchSize(channel.getMaxBatchSize())
                .objectValuesWillNeedEscaped(!symmetricDialectToUse.getTriggerTemplate().useTriggerTemplateForColumnTemplatesDuringInitialLoad())
                .columnPositionUsingTemplate(symmetricDialectToUse.getColumnPositionUsingTemplate(sourceRelation, triggerHistory))
                .checkRowLength(checkRowLength).rowMaxLength(parameterService.getLong(ParameterConstants.EXTRACT_ROW_MAX_LENGTH, 1000000000))
                .returnLobObjects(checkRowLength && sourceRelation.containsLobColumns(symmetricDialect.getPlatform()) && !sourceRelation.getNameLowerCase()
                        .startsWith(symmetricDialect.getTablePrefix()));
        log.debug(sql);
        cursor = createCursor(symmetricDialectToUse, options);
    }

    private String buildSelfReferencingFkSelectSql(ISymmetricDialect dialectToUse) {
        String selectSql;
        if (selfRefLevel == 0) {
            selectSql = "(" + SymmetricUtils.quote(dialectToUse, selfRefParentColumnName)
                    + " is null or " + SymmetricUtils.quote(dialectToUse, selfRefParentColumnName)
                    + " = " + SymmetricUtils.quote(dialectToUse, selfRefChildColumnName) + ") ";
        } else {
            DatabaseInfo info = dialectToUse.getPlatform().getDatabaseInfo();
            String tableName = SchemaObject.getFullyQualifiedName(sourceRelation.getCatalog(), sourceRelation.getSchema(),
                    sourceRelation.getName(), info.getDelimiterToken(), info.getCatalogSeparator(), info.getSchemaSeparator());
            String refSql = "select " + SymmetricUtils.quote(dialectToUse, selfRefChildColumnName)
                    + " from " + tableName + " where " + SymmetricUtils.quote(dialectToUse, selfRefParentColumnName);
            StringBuilder sb = new StringBuilder(SymmetricUtils.quote(dialectToUse, selfRefParentColumnName)).append(" in (");
            for (int i = 1; i < selfRefLevel; i++) {
                sb.append(refSql).append(" in (");
            }
            sb.append(refSql).append(" is null or ").append(SymmetricUtils.quote(dialectToUse, selfRefChildColumnName))
                    .append(" = ").append(SymmetricUtils.quote(dialectToUse, selfRefParentColumnName))
                    .append(" ) and ").append(SymmetricUtils.quote(dialectToUse, selfRefParentColumnName))
                    .append(" != ").append(SymmetricUtils.quote(dialectToUse, selfRefChildColumnName))
                    .append(StringUtils.repeat(")", selfRefLevel - 1));
            selectSql = sb.toString();
        }
        log.info("Querying level {} for table {}: {}", selfRefLevel, sourceRelation.getName(), selectSql);
        return selectSql;
    }

    protected ISqlReadCursor<Data> createCursor(ISymmetricDialect symmetricDialectToUse, SelectFromTableOptions options) {
        return symmetricDialectToUse.getPlatform().getSqlTemplate().queryForCursor(options.getInitialLoadSql(), new ISqlRowMapper<Data>() {
            public Data mapRow(Row row) {
                if (options.isCheckRowLength()) {
                    // Account for double byte characters and encoding
                    long rowSize = row.getLength() * 2;
                    if (rowSize > options.getRowMaxLength()) {
                        StringBuilder pkValues = new StringBuilder();
                        int i = 0;
                        Object[] rowValues = row.values().toArray();
                        for (String name : sourceRelation.getPrimaryKeyColumnNames()) {
                            pkValues.append(name).append("=").append(LogData.value(rowValues[i]));
                            i++;
                        }
                        log.warn("Extract row max size exceeded, keys [" + pkValues.toString() + "], size=" + rowSize);
                        Data data = new Data(0, null, "", DataEventType.SQL, options.getTriggerHistory().getSourceTableName(), null,
                                options.getTriggerHistory(), batch.getChannelId(), null, null);
                        return data;
                    }
                }
                String csvRow = null;
                if (options.isSelectedAsCsv()) {
                    csvRow = row.stringValue();
                    int commaCount = StringUtils.countMatches(csvRow, ",");
                    if (commaCount < options.getExpectedCommaCount()) {
                        throw new SymmetricException(
                                "The extracted row data did not have the expected (%d) number of columns (actual=%s): %s.  The initial load sql was: %s",
                                options.getExpectedCommaCount(), commaCount, csvRow, options.getInitialLoadSql());
                    }
                } else if (options.isObjectValuesWillNeedEscaped()) {
                    csvRow = platform.getCsvStringValue(symmetricDialect.getBinaryEncoding(), sourceRelation.getColumns(), row, options
                            .isColumnPositionUsingTemplate());
                } else {
                    csvRow = row.csvValue();
                }
                Data data = new Data(0, null, csvRow, DataEventType.INSERT, options.getTriggerHistory().getSourceTableName(), null,
                        options.getTriggerHistory(), batch.getChannelId(), null, null);
                return data;
            }
        }, options.isReturnLobObjects());
    }

    public boolean requiresLobsSelectedFromSource(CsvData data) {
        if (isInitialLoadUseColumnTemplates && currentInitialLoadEvent != null && currentInitialLoadEvent.getTriggerRouter() != null) {
            if (currentInitialLoadEvent.getTriggerRouter().getTrigger().isUseStreamLobs()
                    || (data != null && hasLobsThatNeedExtract(sourceRelation, data))) {
                return true;
            }
            return currentInitialLoadEvent.getTriggerRouter().getTrigger().isUseStreamLobs();
        } else {
            return false;
        }
    }

    public void close() {
        closeCursor();
    }
}
