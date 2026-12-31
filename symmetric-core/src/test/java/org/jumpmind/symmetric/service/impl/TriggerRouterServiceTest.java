package org.jumpmind.symmetric.service.impl;

import static org.mockito.ArgumentMatchers.eq;

import static org.mockito.ArgumentMatchers.any;

import static org.mockito.ArgumentMatchers.anyBoolean;

import static org.mockito.AdditionalMatchers.aryEq;

import static org.mockito.Mockito.doThrow;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.sql.Types;
import java.sql.SQLException;
import java.util.Arrays;
import org.jumpmind.db.platform.IDdlReader;
import org.jumpmind.db.model.Database;
import java.util.Set;
import java.util.Collections;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
<<<<<<< HEAD
import java.util.Optional;
=======
import java.util.Map;
>>>>>>> bedd7de721 (SYM-710: Respect db.metadata.ignore.case for trigger catalog and schema names (#1488))

import org.jumpmind.db.io.DatabaseXmlUtil;
import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.IIndex;
import org.jumpmind.db.model.IndexColumn;
import org.jumpmind.db.model.Relation;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.platform.DatabaseNamesConstants;
import org.jumpmind.db.model.UniqueIndex;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.ISqlTransaction;
import org.jumpmind.db.sql.Row;
import org.jumpmind.properties.TypedProperties;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.cache.ICacheManager;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.common.TableConstants;
import org.jumpmind.symmetric.config.ITriggerValidator;
import org.jumpmind.symmetric.config.TriggerFailureListener;
import org.jumpmind.symmetric.config.TriggerValidationException;
import org.jumpmind.symmetric.db.AbstractTriggerTemplate;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.io.data.DataEventType;
import org.jumpmind.symmetric.model.Router;
import org.jumpmind.symmetric.cache.TriggerRouterRoutersCache;
import org.jumpmind.symmetric.model.Trigger;
import org.jumpmind.symmetric.model.TriggerHistory;
import org.jumpmind.symmetric.model.TriggerReBuildReason;
import org.jumpmind.symmetric.model.TriggerRouter;
import org.jumpmind.symmetric.service.IClusterService;
import org.jumpmind.symmetric.service.IConfigurationService;
import org.jumpmind.symmetric.service.IExtensionService;
import org.jumpmind.symmetric.service.IGroupletService;
import org.jumpmind.symmetric.service.INodeService;
import org.jumpmind.symmetric.service.IParameterService;
import org.jumpmind.symmetric.service.ISequenceService;
import org.jumpmind.symmetric.service.impl.TriggerRouterService.TriggerHistoryMapper;
import org.jumpmind.symmetric.service.impl.TriggerRouterService.TriggerRelationSupportingInfo;
import org.jumpmind.symmetric.service.impl.TriggerRouterService.TriggerSyncOptions;
import org.jumpmind.symmetric.statistic.IStatisticManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.AdditionalAnswers;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class TriggerRouterServiceTest {
    private static final int RUNTIME_TEMPLATE_HASH = 111;
    private static final int TARGET_TEMPLATE_HASH = 222;
    private static final String DECLARED_SCHEMA_COLUMN = "declared_schema";
    private static final String DECLARED_SCHEMA = "{\"version\":1,\"columns\":[{\"name\":\"Id\",\"type\":\"VARCHAR\",\"size\":18,\"primaryKey\":true}]}";
    private AbstractTriggerTemplate runtimeTemplate;
    private AbstractTriggerTemplate targetTemplate;
    protected ICacheManager cacheManager;
    protected IClusterService clusterService;
    protected IConfigurationService configurationService;
    protected IStatisticManager statisticManager;
    protected IGroupletService groupletService;
    protected INodeService nodeService;
    protected ISequenceService sequenceService;
    protected IExtensionService extensionService;
    protected IParameterService parameterService;
    protected ISymmetricEngine engine;
    protected ISymmetricDialect symmetricDialect;
    protected IDatabasePlatform platform;
    protected ISqlTemplate sqlTemplate;
    protected ISqlTransaction sqlTransaction;
    protected String tablePrefix;
    protected TriggerFailureListener failureListener;

    @BeforeEach
    void setup() throws Exception {
        engine = mock(ISymmetricEngine.class);
        cacheManager = mock(ICacheManager.class);
        clusterService = mock(IClusterService.class);
        configurationService = mock(IConfigurationService.class);
        statisticManager = mock(IStatisticManager.class);
        groupletService = mock(IGroupletService.class);
        nodeService = mock(INodeService.class);
        sequenceService = mock(ISequenceService.class);
        extensionService = mock(IExtensionService.class);
        parameterService = mock(IParameterService.class);
        platform = mock(IDatabasePlatform.class);
        sqlTemplate = mock(ISqlTemplate.class);
        symmetricDialect = mock(ISymmetricDialect.class);
        sqlTransaction = mock(ISqlTransaction.class);
        failureListener = mock(TriggerFailureListener.class);
        tablePrefix = "test";
    }

    @Test
    void testTriggerRouterServiceConstructor() throws Exception {
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        doNothing().when(extensionService).addExtensionPoint(failureListener);
        new TriggerRouterService(engine);
    }

    @Test
    void testRefreshFromDatabase() throws Exception {
        Date date = new Date();
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        doNothing().when(extensionService).addExtensionPoint(failureListener);
        doReturn(date).when(sqlTemplate).queryForObject("null", Date.class);
        TriggerRouterService triggerRouterService = new TriggerRouterService(engine);
        boolean testRefreshFromDatabase = triggerRouterService.refreshFromDatabase();
        assertTrue(testRefreshFromDatabase);
    }

    @Test
    void testGetTriggers() throws Exception {
        List<Trigger> dummyTriggerList = new ArrayList<Trigger>();
        Trigger dummyTrigger = new Trigger();
        dummyTrigger.setTriggerId("test");
        dummyTrigger.setSourceCatalogName("$(cat)");
        dummyTrigger.setSourceSchemaName("$(schem)");
        dummyTrigger.setSourceTableName("$(table)");
        dummyTriggerList.add(dummyTrigger);
        TypedProperties replacements = new TypedProperties();
        replacements.put("schem", "schemTest");
        replacements.put("cat", "catTest");
        replacements.put("table", "tableTest");
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        doReturn(replacements).when(parameterService).getAllParameters();
        doNothing().when(extensionService).addExtensionPoint(failureListener);
        doReturn(dummyTriggerList).when(sqlTemplate).query(ArgumentMatchers.anyString(), ArgumentMatchers.any(),
                ArgumentMatchers.any(Object[].class));
        TriggerRouterService triggerRouterService = new TriggerRouterService(engine);
        List<Trigger> actualTriggerList = triggerRouterService.getTriggers(true);
        List<Trigger> expectedTriggerList = new ArrayList<Trigger>();
        Trigger expectedTrigger = new Trigger();
        expectedTrigger.setTriggerId("test");
        expectedTrigger.setSourceCatalogName("catTest");
        expectedTrigger.setSourceSchemaName("schemTest");
        expectedTrigger.setSourceTableName("tableTest");
        expectedTriggerList.add(expectedTrigger);
        assertEquals(expectedTriggerList, actualTriggerList);
        assertEquals(expectedTriggerList.get(0), actualTriggerList.get(0));
    }

    @Test
    void testDeleteTriggers() throws Exception {
        List<Trigger> dummyTriggerList = new ArrayList<Trigger>();
        List<TriggerRouter> dummyTriggerRouterList = new ArrayList<TriggerRouter>();
        Trigger dummyTrigger = new Trigger();
        dummyTrigger.setTriggerId("test");
        dummyTrigger.setSourceCatalogName("$(cat)");
        dummyTrigger.setSourceSchemaName("$(schem)");
        dummyTrigger.setSourceTableName("$(table)");
        dummyTriggerList.add(dummyTrigger);
        TriggerRouter dummyTriggerRouter = new TriggerRouter();
        dummyTriggerRouter.setTriggerId("testTriggerRouter");
        dummyTriggerRouter.setTrigger(dummyTrigger);
        dummyTriggerRouterList.add(dummyTriggerRouter);
        // initial mocks to get things setup for constructor
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        when(parameterService.getInt("data.flush.jdbc.batch.size")).thenReturn(10);
        when(sqlTemplate.startSqlTransaction()).thenReturn(sqlTransaction);
        doNothing().when(extensionService).addExtensionPoint(failureListener);
        doReturn(dummyTriggerList).when(sqlTemplate).query(ArgumentMatchers.anyString(), ArgumentMatchers.any(),
                (Object) ArgumentMatchers.any());
        TriggerRouterService triggerRouterService = new TriggerRouterService(engine);
        TriggerRouterService spyTriggerRouterService = spy(triggerRouterService);
        when(spyTriggerRouterService.getTriggerRouters(true)).thenReturn(dummyTriggerRouterList);
        spyTriggerRouterService.deleteTriggers(dummyTriggerList);
        verify(sqlTransaction, times(2)).prepare("null");
        verify(sqlTransaction, times(2)).addRow(ArgumentMatchers.any(), (Object[]) ArgumentMatchers.any(), ArgumentMatchers.any());
    }

    @Test
    void testCreateTriggersOnChannelForTables() throws Exception {
        List<String> tables = new ArrayList<String>();
        tables.add("testTable");
        // block for get triggers. cant figure out why it doesnt let me just
        // return and instead goes into the method
        List<Trigger> dummyTriggerList = new ArrayList<Trigger>();
        Trigger dummyTrigger = new Trigger();
        Trigger dummyTrigger2 = new Trigger();
        dummyTrigger.setTriggerId("testTable");
        dummyTrigger.setSourceCatalogName("$(cat)");
        dummyTrigger.setSourceSchemaName("$(schem)");
        dummyTrigger.setSourceTableName("$(table)");
        dummyTrigger2.setTriggerId("testTable_0");
        dummyTrigger2.setSourceCatalogName("$(cat)");
        dummyTrigger2.setSourceSchemaName("$(schem)");
        dummyTrigger2.setSourceTableName("$(table)");
        dummyTriggerList.add(dummyTrigger);
        dummyTriggerList.add(dummyTrigger2);
        TypedProperties replacements = new TypedProperties();
        replacements.put("schem", "schemTest");
        replacements.put("cat", "catTest");
        replacements.put("table", "tableTest");
        // initial mocks to get things setup for constructor
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        when(parameterService.getInt("data.flush.jdbc.batch.size")).thenReturn(10);
        when(sqlTemplate.startSqlTransaction()).thenReturn(sqlTransaction);
        when(sqlTemplate.update(ArgumentMatchers.anyString(), (Object[]) ArgumentMatchers.any(), (int[]) ArgumentMatchers.any()))
                .thenReturn(1);
        doReturn(replacements).when(parameterService).getAllParameters();
        doNothing().when(extensionService).addExtensionPoint(failureListener);
        doReturn(dummyTriggerList).when(sqlTemplate).query(ArgumentMatchers.anyString(), ArgumentMatchers.any(),
                (Object) ArgumentMatchers.any());
        TriggerRouterService triggerRouterService = new TriggerRouterService(engine);
        TriggerRouterService spyTriggerRouterService = spy(triggerRouterService);
        spyTriggerRouterService.createTriggersOnChannelForTables("test", "cat", "schem", tables, "admin");
        // when(spyTriggerRouterService.getTriggers(true)).thenReturn(dummyTriggerList);
        doReturn(dummyTriggerList).when(spyTriggerRouterService).getTriggers();
    }

    @ParameterizedTest
    @CsvSource({ "INSERT," + 10 + ",true,false,false", "INSERT," + 30 + ",false,true,false", "UPDATE," + 10 + ",true,false,false",
            "UPDATE," + 30 + ",false,false,true", "DELETE," + 10 + ",true,false,false", "DELETE," + 30 + ",false,false,false",
            "INSERT," + 30 + ",true,true,false", "INSERT," + 2 + ",true,true,false" })
    void testGetTriggerName(String dmlType, int triggerNameLength, boolean isDupe, boolean isTableNameWildCarded, boolean isTableNameExpanded)
            throws Exception {
        List<String> mockTriggerNamesGeneratedThisSession = new ArrayList<String>();
        List<TriggerHistory> dummyActiveTriggerHistory = new ArrayList<TriggerHistory>();
        TriggerHistory dummyTriggerHist = new TriggerHistory();
        Trigger dummyTrigger = new Trigger();
        if (triggerNameLength >= 10) {
            dummyTriggerHist.setTriggerHistoryId(0);
            dummyTriggerHist.setTriggerId("testTable");
            dummyTriggerHist.setNameForDeleteTrigger("TESTINSER");
            dummyActiveTriggerHistory.add(dummyTriggerHist);
            dummyTrigger.setTriggerId("testTable");
            dummyTrigger.setSourceCatalogName("$(cat)");
            dummyTrigger.setSourceSchemaName("$(schem)");
            dummyTrigger.setSourceTableName("$(table)");
            if (isDupe) {
                dummyTrigger.setNameForInsertTrigger("TESTINSER");
                dummyTrigger.setNameForUpdateTrigger("testUpdateName");
                dummyTrigger.setNameForDeleteTrigger("testDeleteName");
            }
            if (isTableNameWildCarded) {
                dummyTrigger.setSourceTableName("*sourceTableName");
            }
            if (isTableNameExpanded) {
                dummyTrigger.setSourceTableNameExpanded(isTableNameExpanded);
            }
        } else {
            dummyTriggerHist.setTriggerHistoryId(0);
            dummyTriggerHist.setTriggerId("testTable");
            dummyTriggerHist.setNameForDeleteTrigger("TE");
            dummyActiveTriggerHistory.add(dummyTriggerHist);
            dummyTrigger.setTriggerId("testTable");
            dummyTrigger.setSourceCatalogName("$(cat)");
            dummyTrigger.setSourceSchemaName("$(schem)");
            dummyTrigger.setSourceTableName("$(table)");
            if (isDupe) {
                dummyTrigger.setNameForInsertTrigger("TE");
                dummyTrigger.setNameForUpdateTrigger("testUpdateName");
                dummyTrigger.setNameForDeleteTrigger("testDeleteName");
            }
            if (isTableNameWildCarded) {
                dummyTrigger.setSourceTableName("*sourceTableName");
            }
            if (isTableNameExpanded) {
                dummyTrigger.setSourceTableNameExpanded(isTableNameExpanded);
            }
        }
        TriggerHistory oldHist = new TriggerHistory();
        oldHist.setTriggerHistoryId(1);
        Table dummyTable = new Table();
        dummyTable.setName("testingTable");
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        when(parameterService.getInt("data.flush.jdbc.batch.size")).thenReturn(10);
        when(sqlTemplate.startSqlTransaction()).thenReturn(sqlTransaction);
        when(sqlTemplate.update(ArgumentMatchers.anyString(), (Object[]) ArgumentMatchers.any(), (int[]) ArgumentMatchers.any()))
                .thenReturn(1);
        when(parameterService.getString(ParameterConstants.RUNTIME_CONFIG_TRIGGER_PREFIX, tablePrefix)).thenReturn("test");
        when(parameterService.getNodeGroupId()).thenReturn("TestNodeGroup");
        TriggerRouterService triggerRouterService = new TriggerRouterService(engine);
        TriggerRouterService spyTriggerRouterService = spy(triggerRouterService);
        DataEventType dml = null;
        if (dmlType.equals("INSERT")) {
            dml = DataEventType.INSERT;
        } else if (dmlType.equals("UPDATE")) {
            dml = DataEventType.UPDATE;
        } else if (dmlType.equals("DELETE")) {
            dml = DataEventType.DELETE;
        }
        String actualTriggerName = spyTriggerRouterService.getTriggerName(dml, triggerNameLength, dummyTrigger, dummyTable,
                dummyActiveTriggerHistory, oldHist, mockTriggerNamesGeneratedThisSession);
        String expectedTriggerName;
        if (triggerNameLength == 30) {
            if (isDupe && isTableNameWildCarded) {
                // This only needs the Insert ID as that is the only one used in
                // this test
                expectedTriggerName = "TESTINSER1";
            } else {
                if (dmlType.equals("INSERT")) {
                    expectedTriggerName = "TEST_ON_I_FOR_TSTNGTBL";
                } else if (dmlType.equals("UPDATE")) {
                    expectedTriggerName = "TEST_ON_U_FOR_TSTNGTBL";
                } else {
                    expectedTriggerName = "TEST_ON_D_FOR_TSTTBL_TSTNDGRP";
                }
            }
        } else if (triggerNameLength == 10) {
            if (dmlType.equals("INSERT")) {
                expectedTriggerName = "TESTINSER";
            } else if (dmlType.equals("UPDATE")) {
                expectedTriggerName = "TESTUPDAT";
            } else {
                expectedTriggerName = "TESTDELET";
            }
        } else {
            if (isDupe && isTableNameWildCarded) {
                expectedTriggerName = "T1";
            } else {
                expectedTriggerName = "TE";
            }
        }
        assertEquals(expectedTriggerName, actualTriggerName);
    }

    @ParameterizedTest
    @CsvSource({ "INSERT", "UPDATE", "DELETE" })
    void testGetTriggerNameSimple(String dmlType) throws Exception {
        TriggerRelationSupportingInfo mockTriggerRelationSupportingInfo = mock(TriggerRelationSupportingInfo.class);
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        when(parameterService.getInt("data.flush.jdbc.batch.size")).thenReturn(10);
        when(sqlTemplate.startSqlTransaction()).thenReturn(sqlTransaction);
        when(sqlTemplate.update(ArgumentMatchers.anyString(), (Object[]) ArgumentMatchers.any(), (int[]) ArgumentMatchers.any()))
                .thenReturn(1);
        when(parameterService.getString(ParameterConstants.RUNTIME_CONFIG_TRIGGER_PREFIX, tablePrefix)).thenReturn("test");
        when(parameterService.getNodeGroupId()).thenReturn("TestNodeGroup");
        when(mockTriggerRelationSupportingInfo.getInsertTriggerName()).thenReturn("testInsertTriggerName");
        when(mockTriggerRelationSupportingInfo.getUpdateTriggerName()).thenReturn("testUpdateTriggerName");
        when(mockTriggerRelationSupportingInfo.getDeleteTriggerName()).thenReturn("testDeleteTriggerName");
        TriggerRouterService triggerRouterService = new TriggerRouterService(engine);
        TriggerRouterService spyTriggerRouterService = spy(triggerRouterService);
        DataEventType dml = null;
        String expectedTriggerName = null;
        if (dmlType.equals("INSERT")) {
            dml = DataEventType.INSERT;
            expectedTriggerName = "testInsertTriggerName";
        } else if (dmlType.equals("UPDATE")) {
            dml = DataEventType.UPDATE;
            expectedTriggerName = "testUpdateTriggerName";
        } else if (dmlType.equals("DELETE")) {
            dml = DataEventType.DELETE;
            expectedTriggerName = "testDeleteTriggerName";
        }
        String actualTriggerName = spyTriggerRouterService.getTriggerName(dml, mockTriggerRelationSupportingInfo);
        assertEquals(expectedTriggerName, actualTriggerName);
    }

    @Test
    void testFindTriggerHistoryForGenericSync() throws Exception {
        TriggerHistory dummyTriggerHist = new TriggerHistory();
        dummyTriggerHist.setTriggerHistoryId(2);
        dummyTriggerHist.setTriggerId("testTable");
        dummyTriggerHist.setNameForDeleteTrigger("TESTINSER");
        dummyTriggerHist.setSourceTableName("test_node");
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        when(parameterService.getInt("data.flush.jdbc.batch.size")).thenReturn(10);
        when(sqlTemplate.startSqlTransaction()).thenReturn(sqlTransaction);
        when(sqlTemplate.update(ArgumentMatchers.anyString(), (Object[]) ArgumentMatchers.any(), (int[]) ArgumentMatchers.any()))
                .thenReturn(1);
        when(parameterService.getString(ParameterConstants.RUNTIME_CONFIG_TRIGGER_PREFIX, tablePrefix)).thenReturn("test");
        when(parameterService.getNodeGroupId()).thenReturn("TestNodeGroup");
        when(sqlTemplate.queryForObject(ArgumentMatchers.anyString(), ArgumentMatchers.any(TriggerHistoryMapper.class), ArgumentMatchers.anyInt()))
                .thenReturn(dummyTriggerHist);
        TriggerRouterService triggerRouterService = new TriggerRouterService(engine);
        TriggerRouterService spyTriggerRouterService = spy(triggerRouterService);
        spyTriggerRouterService.getTriggerHistory(2);
        TriggerHistory actualTriggerHistory = spyTriggerRouterService.findTriggerHistoryForGenericSync();
        assertEquals(dummyTriggerHist, actualTriggerHistory);
    }

    @Test
    void testFindMatchingTriggers() throws Exception {
        List<Trigger> dummyTriggerList = new ArrayList<Trigger>();
        Trigger dummyTrigger = new Trigger();
        dummyTrigger.setTriggerId("test");
        dummyTrigger.setSourceCatalogName("cat");
        dummyTrigger.setSourceSchemaName("schem");
        dummyTrigger.setSourceTableName("table");
        dummyTriggerList.add(dummyTrigger);
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(platform.getDefaultCatalog()).thenReturn("cat");
        when(platform.getDefaultSchema()).thenReturn("schem");
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        when(symmetricDialect.getTargetDialect()).thenReturn(symmetricDialect);
        when(parameterService.getInt("data.flush.jdbc.batch.size")).thenReturn(10);
        when(sqlTemplate.startSqlTransaction()).thenReturn(sqlTransaction);
        when(sqlTemplate.update(ArgumentMatchers.anyString(), (Object[]) ArgumentMatchers.any(), (int[]) ArgumentMatchers.any()))
                .thenReturn(1);
        when(parameterService.getString(ParameterConstants.RUNTIME_CONFIG_TRIGGER_PREFIX, tablePrefix)).thenReturn("table");
        when(parameterService.getNodeGroupId()).thenReturn("TestNodeGroup");
        TriggerRouterService triggerRouterService = new TriggerRouterService(engine);
        TriggerRouterService spyTriggerRouterService = spy(triggerRouterService);
        Collection<Trigger> actualMatchingTriggers = spyTriggerRouterService.findMatchingTriggers(dummyTriggerList, "cat", "schem", "table");
        Collection<Trigger> expectedMatchingTriggers = new ArrayList<Trigger>();
        expectedMatchingTriggers.add(dummyTrigger);
        assertArrayEquals(expectedMatchingTriggers.toArray(), actualMatchingTriggers.toArray());
        dummyTrigger.setTriggerId("testing");
        dummyTrigger.setSourceCatalogName("catalog");
        dummyTrigger.setSourceSchemaName("schema");
        dummyTrigger.setSourceTableName("tableName");
        assertNotEquals(expectedMatchingTriggers, actualMatchingTriggers);
        dummyTriggerList.clear();
        dummyTrigger = new Trigger();
        dummyTrigger.setTriggerId("test");
        dummyTrigger.setSourceCatalogName("");
        dummyTrigger.setSourceSchemaName("");
        dummyTrigger.setSourceTableName("table");
        dummyTriggerList.add(dummyTrigger);
        expectedMatchingTriggers.clear();
        expectedMatchingTriggers.add(dummyTrigger);
        actualMatchingTriggers = spyTriggerRouterService.findMatchingTriggers(dummyTriggerList, "cat", "schem", "table");
        assertArrayEquals(expectedMatchingTriggers.toArray(), actualMatchingTriggers.toArray());
        dummyTrigger.setSourceCatalogName(null);
        dummyTrigger.setSourceSchemaName(null);
        actualMatchingTriggers = spyTriggerRouterService.findMatchingTriggers(dummyTriggerList, "cat", "schem", "table");
        assertArrayEquals(expectedMatchingTriggers.toArray(), actualMatchingTriggers.toArray());
    }

    @Test
    void testFindMatchingTriggerInfo_nullListReturnsNull() throws Exception {
        TriggerRouterService spy = spy(buildService());
        TriggerRelationSupportingInfo result = invokeFindMatchingTriggerInfo(spy, null,
                new Table("cat", "schem", TableConstants.getTableName("sym", TableConstants.SYM_NODE_HOST)));
        assertNull(result);
    }

    @Test
    void testFindMatchingTriggerInfo_emptyListReturnsNull() throws Exception {
        TriggerRouterService spy = spy(buildService());
        stubGetFullyQualifiedName(spy);
        TriggerRelationSupportingInfo result = invokeFindMatchingTriggerInfo(spy, new ArrayList<>(),
                new Table("cat", "schem", TableConstants.getTableName("sym", TableConstants.SYM_NODE_HOST)));
        assertNull(result);
    }

    @ParameterizedTest
    @CsvSource({
            "sym_node_host, sym_node_host",
            "SYM_NODE_HOST, sym_node_host",
            "sym_node_host, SYM_NODE_HOST"
    })
    void testFindMatchingTriggerInfo_matchesTableNameCaseInsensitively(String supportingInfoName, String inputName) throws Exception {
        TriggerRouterService spy = spy(buildService());
        stubGetFullyQualifiedName(spy);
        TriggerRelationSupportingInfo info = mock(TriggerRelationSupportingInfo.class);
        when(info.getRelation()).thenReturn(new Table("cat", "schem", supportingInfoName));
        TriggerRelationSupportingInfo result = invokeFindMatchingTriggerInfo(spy, List.of(info), new Table("cat", "schem", inputName));
        assertEquals(info, result);
    }

    @Test
    void testFindMatchingTriggerInfo_noMatchReturnsNull() throws Exception {
        TriggerRouterService spy = spy(buildService());
        stubGetFullyQualifiedName(spy);
        TriggerRelationSupportingInfo info = mock(TriggerRelationSupportingInfo.class);
        when(info.getRelation()).thenReturn(new Table("cat", "schem", TableConstants.getTableName("sym", TableConstants.SYM_DATA)));
        TriggerRelationSupportingInfo result = invokeFindMatchingTriggerInfo(spy, List.of(info),
                new Table("cat", "schem", TableConstants.getTableName("sym", TableConstants.SYM_NODE_HOST)));
        assertNull(result);
    }

    @Test
    void testFindTriggerHistories() throws Exception {
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(platform.getDefaultCatalog()).thenReturn("cat");
        when(platform.getDefaultSchema()).thenReturn("schem");
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        when(parameterService.getInt("data.flush.jdbc.batch.size")).thenReturn(10);
        when(sqlTemplate.startSqlTransaction()).thenReturn(sqlTransaction);
        when(sqlTemplate.update(ArgumentMatchers.anyString(), (Object[]) ArgumentMatchers.any(), (int[]) ArgumentMatchers.any()))
                .thenReturn(1);
        when(parameterService.getString(ParameterConstants.RUNTIME_CONFIG_TRIGGER_PREFIX, tablePrefix)).thenReturn("table");
        when(parameterService.getNodeGroupId()).thenReturn("TestNodeGroup");
        when(parameterService.is(ParameterConstants.DB_METADATA_IGNORE_CASE)).thenReturn(true);
        List<TriggerHistory> expectedList = new ArrayList<TriggerHistory>();
        TriggerHistory hist = new TriggerHistory();
        hist.setSourceTableName("table");
        expectedList.add(hist);
        TriggerRouterService triggerRouterService = new TriggerRouterService(engine) {
            public List<TriggerHistory> getActiveTriggerHistories() {
                return expectedList;
            }
        };
        TriggerRouterService spyTriggerRouterService = spy(triggerRouterService);
        Collection<TriggerHistory> actualList = spyTriggerRouterService.findTriggerHistories(null, null, "table");
        assertArrayEquals(expectedList.toArray(), actualList.toArray());
        actualList = spyTriggerRouterService.findTriggerHistories(null, null, "TABLE");
        assertArrayEquals(expectedList.toArray(), actualList.toArray());
        actualList = spyTriggerRouterService.findTriggerHistories("cat", "schem", "TABLE");
        assertArrayEquals(expectedList.toArray(), actualList.toArray());
        actualList = spyTriggerRouterService.findTriggerHistories("cat", "schem", "table");
        assertArrayEquals(expectedList.toArray(), actualList.toArray());
        actualList = spyTriggerRouterService.findTriggerHistories("cat", "schem", "Table");
        assertNotEquals(expectedList.size(), actualList.size());
        actualList = spyTriggerRouterService.findTriggerHistories("cat", null, "table");
        assertArrayEquals(expectedList.toArray(), actualList.toArray());
        actualList = spyTriggerRouterService.findTriggerHistories("", "schem", "table");
        assertArrayEquals(expectedList.toArray(), actualList.toArray());
    }

    @Test
    void testUpdateOrCreateDatabaseTriggers_targetDialectWithProblemLogsOneLineWithoutAStackTrace() {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        Trigger trigger = newTrigger("customer_trigger", "customer");
        Table relation = buildKeyedTable("customer");
        ITriggerValidator validator = givenValidator(null);
        when(validator.findProblem(trigger, DataEventType.DELETE, relation)).thenReturn(Optional.of("Deletes can't be captured"));
        TriggerRouterContext context = new TriggerRouterContext();
        ListAppender<ILoggingEvent> appender = attachAppenderToServiceLogger();
        try {
            updateOrCreateDatabaseTriggers(service, trigger, relation, context);
        } finally {
            detachAppenderFromServiceLogger(appender);
        }
        ILoggingEvent event = findErrorEvent(appender);
        assertEquals("Failed to create triggers for " + trigger.qualifiedSourceTableName() + ": Deletes can't be captured", event.getFormattedMessage());
        assertNull(event.getThrowableProxy());
        assertEquals(1, context.getTriggersFailedCount());
    }

    @Test
    void testUpdateOrCreateDatabaseTriggers_targetDialectWithFailureOfTheValidatorLogsTheStackTrace() {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        Trigger trigger = newTrigger("customer_trigger", "customer");
        Table relation = buildKeyedTable("customer");
        ITriggerValidator validator = givenValidator(null);
        when(validator.findProblem(any(), any(), any())).thenThrow(new IllegalStateException("The validator failed"));
        TriggerRouterContext context = new TriggerRouterContext();
        ListAppender<ILoggingEvent> appender = attachAppenderToServiceLogger();
        try {
            updateOrCreateDatabaseTriggers(service, trigger, relation, context);
        } finally {
            detachAppenderFromServiceLogger(appender);
        }
        ILoggingEvent event = findErrorEvent(appender);
        assertEquals("Failed to create triggers for " + trigger.qualifiedSourceTableName(), event.getFormattedMessage());
        assertEquals("The validator failed", event.getThrowableProxy().getMessage());
        assertEquals(1, context.getTriggersFailedCount());
    }

    @Test
    void testRebuildTriggerIfNecessary_deadlockRetryReactivatesSharedHistory() {
        TriggerRouterService service = spy(buildService());
        Table table = new Table("orders");
        when(symmetricDialect.getTargetPlatform("orders")).thenReturn(platform);
        when(platform.getName()).thenReturn("h2");
        RuntimeException deadlock = new RuntimeException(new SQLException("deadlock", "40001", 1205));
        when(sqlTemplate.isDeadlock(deadlock)).thenReturn(true);
        TriggerHistory sharedHistory = new TriggerHistory();
        sharedHistory.setTriggerHistoryId(7);
        doAnswer(invocation -> {
            service.invalidateTriggerHistory(sharedHistory, deadlock);
            throw deadlock;
        }).doReturn(sharedHistory).when(service).rebuildTriggerIfNecessaryWithException(any(), anyBoolean(), any(), any(), any(), any(), any(),
                anyBoolean(), any(), any(), any());
        TriggerHistory result = service.rebuildTriggerIfNecessary(new StringBuilder(), false, new Trigger(), DataEventType.UPDATE,
                TriggerReBuildReason.NEW_TRIGGERS, null, sharedHistory, true, table, new ArrayList<TriggerHistory>(), null);
        assertSame(sharedHistory, result);
        assertNull(result.getInactiveTime());
        assertNull(result.getErrorMessage());
        verify(sqlTemplate).update(eq(service.getSql("inactivateTriggerHistorySql")), aryEq(new Object[] { null, null, 7 }), any(int[].class));
    }

    @Test
    void testRebuildTriggerIfNecessary_deadlockRetryKeepsHistoryThatWasAlreadyInactive() {
        TriggerRouterService service = spy(buildService());
        Table table = new Table("orders");
        when(symmetricDialect.getTargetPlatform("orders")).thenReturn(platform);
        when(platform.getName()).thenReturn("h2");
        RuntimeException deadlock = new RuntimeException(new SQLException("deadlock", "40001", 1205));
        when(sqlTemplate.isDeadlock(deadlock)).thenReturn(true);
        TriggerHistory inactiveHistory = new TriggerHistory();
        inactiveHistory.setTriggerHistoryId(8);
        Date inactiveTime = new Date(1000);
        inactiveHistory.setInactiveTime(inactiveTime);
        doThrow(deadlock).doReturn(inactiveHistory).when(service).rebuildTriggerIfNecessaryWithException(any(), anyBoolean(), any(), any(), any(),
                any(), any(), anyBoolean(), any(), any(), any());
        TriggerHistory result = service.rebuildTriggerIfNecessary(new StringBuilder(), false, new Trigger(), DataEventType.UPDATE,
                TriggerReBuildReason.NEW_TRIGGERS, null, inactiveHistory, true, table, new ArrayList<TriggerHistory>(), null);
        assertEquals(inactiveTime, result.getInactiveTime());
    }

    @Test
    void testRebuildTriggerIfNecessary_invalidObjectRetryOnMssqlReactivatesSharedHistory() {
        TriggerRouterService service = spy(buildService());
        Table table = new Table("orders");
        Table rereadTable = new Table("orders");
        when(symmetricDialect.getTargetPlatform("orders")).thenReturn(platform);
        when(platform.getName()).thenReturn(DatabaseNamesConstants.MSSQL2016);
        when(platform.readRelationFromDatabase(null, null, "orders")).thenReturn(rereadTable);
        RuntimeException invalidObject = new RuntimeException(new SQLException("invalid object", "S0002", 207));
        TriggerHistory sharedHistory = new TriggerHistory();
        sharedHistory.setTriggerHistoryId(9);
        doAnswer(invocation -> {
            service.invalidateTriggerHistory(sharedHistory, invalidObject);
            throw invalidObject;
        }).doReturn(sharedHistory).when(service).rebuildTriggerIfNecessaryWithException(any(), anyBoolean(), any(), any(), any(), any(), any(),
                anyBoolean(), any(), any(), any());
        TriggerHistory result = service.rebuildTriggerIfNecessary(new StringBuilder(), false, new Trigger(), DataEventType.UPDATE,
                TriggerReBuildReason.NEW_TRIGGERS, null, sharedHistory, true, table, new ArrayList<TriggerHistory>(), null);
        assertSame(sharedHistory, result);
        assertNull(result.getInactiveTime());
        verify(sqlTemplate).update(eq(service.getSql("inactivateTriggerHistorySql")), aryEq(new Object[] { null, null, 9 }), any(int[].class));
    }

    @Test
    void testRebuildTriggerIfNecessary_deadlockWithoutSqlExceptionIsRetried() {
        TriggerRouterService service = spy(buildService());
        Table table = new Table("orders");
        when(symmetricDialect.getTargetPlatform("orders")).thenReturn(platform);
        when(platform.getName()).thenReturn("h2");
        RuntimeException deadlock = new RuntimeException("deadlock without sql exception");
        when(sqlTemplate.isDeadlock(deadlock)).thenReturn(true);
        TriggerHistory history = new TriggerHistory();
        history.setTriggerHistoryId(10);
        doThrow(deadlock).doReturn(history).when(service).rebuildTriggerIfNecessaryWithException(any(), anyBoolean(), any(), any(), any(), any(),
                any(), anyBoolean(), any(), any(), any());
        TriggerHistory result = service.rebuildTriggerIfNecessary(new StringBuilder(), false, new Trigger(), DataEventType.UPDATE,
                TriggerReBuildReason.NEW_TRIGGERS, null, history, true, table, new ArrayList<TriggerHistory>(), null);
        assertSame(history, result);
    }

    @Test
    void testRebuildTriggerIfNecessaryWithException_targetDialectWithProblemMarksTheHistoryWithTheErrorAndThrows() {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        Trigger trigger = newTrigger("customer_trigger", "customer");
        Table relation = buildKeyedTable("customer");
        ITriggerValidator validator = givenValidator(null);
        when(validator.findProblem(trigger, DataEventType.DELETE, relation)).thenReturn(Optional.of("Deletes can't be captured"));
        StringBuilder sqlBuffer = new StringBuilder();
        List<TriggerHistory> activeHistories = new ArrayList<>();
        TriggerValidationException thrown = assertThrows(TriggerValidationException.class,
                () -> service.rebuildTriggerIfNecessaryWithException(sqlBuffer, false, trigger, DataEventType.DELETE,
                        TriggerReBuildReason.NEW_TRIGGERS, null, null, true, relation, activeHistories, null));
        TriggerHistory history = activeHistories.get(0);
        assertEquals("Deletes can't be captured", thrown.getMessage());
        assertEquals("Deletes can't be captured", history.getErrorMessage());
        assertNotNull(history.getInactiveTime());
    }

    @Test
    void testRebuildTriggerIfNecessaryWithException_targetDialectWithoutProblemKeepsTheHistoryActive() {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        Trigger trigger = newTrigger("customer_trigger", "customer");
        Table relation = buildKeyedTable("customer");
        ITriggerValidator validator = givenValidator(null);
        TriggerHistory history = service.rebuildTriggerIfNecessaryWithException(new StringBuilder(), false, trigger, DataEventType.DELETE,
                TriggerReBuildReason.NEW_TRIGGERS, null, null, true, relation, new ArrayList<>(), null);
        verify(validator).findProblem(trigger, DataEventType.DELETE, relation);
        assertNull(history.getErrorMessage());
        assertNull(history.getInactiveTime());
    }

    @Test
    void testRebuildTriggerIfNecessaryWithException_targetDialectDoesNotAskTheValidatorForAnInactiveTrigger() {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        ITriggerValidator validator = givenValidator(null);
        service.rebuildTriggerIfNecessaryWithException(new StringBuilder(), false, newTrigger("customer_trigger", "customer"), DataEventType.DELETE,
                TriggerReBuildReason.NEW_TRIGGERS, null, null, false, buildKeyedTable("customer"), new ArrayList<>(), null);
        verify(validator, never()).findProblem(any(), any(), any());
    }

    @Test
    void testResetCachedRelationModels_resetsTargetPlatformWhenCaptureIsNotTriggerBased() {
        TriggerRouterService service = buildService();
        IDatabasePlatform targetPlatform = mock(IDatabasePlatform.class);
        when(symmetricDialect.getTargetPlatform()).thenReturn(targetPlatform);
        service.resetCachedRelationModels();
        verify(platform).resetCachedRelationModel();
        verify(targetPlatform).resetCachedRelationModel();
    }

    @Test
    void testResetCachedRelationModels_resetsSharedPlatformOnce() {
        TriggerRouterService service = buildService();
        when(symmetricDialect.getTargetPlatform()).thenReturn(platform);
        service.resetCachedRelationModels();
        verify(platform, times(1)).resetCachedRelationModel();
    }

    @Test
    void testFindTriggerHistories_catalogAndSchemaIgnoreCaseWhenEnabled() {
        TriggerHistory hist = newTriggerHistory("SALES", "DBO", "ORDERS");
        TriggerRouterService service = buildServiceWithActiveTriggerHistories(true, hist);
        assertEquals(Arrays.asList(hist), service.findTriggerHistories("sales", "dbo", "orders"));
        assertEquals(Arrays.asList(hist), service.findTriggerHistories("SALES", "DBO", "ORDERS"));
        assertEquals(Collections.emptyList(), service.findTriggerHistories("Sales", "DBO", "ORDERS"));
        assertEquals(Collections.emptyList(), service.findTriggerHistories("SALES", "Dbo", "ORDERS"));
    }

    @Test
    void testFindTriggerHistories_catalogAndSchemaAreCaseSensitiveWhenIgnoreCaseDisabled() {
        TriggerHistory hist = newTriggerHistory("SALES", "DBO", "ORDERS");
        TriggerRouterService service = buildServiceWithActiveTriggerHistories(false, hist);
        assertEquals(Arrays.asList(hist), service.findTriggerHistories("SALES", "DBO", "ORDERS"));
        assertEquals(Collections.emptyList(), service.findTriggerHistories("sales", "DBO", "ORDERS"));
        assertEquals(Collections.emptyList(), service.findTriggerHistories("SALES", "dbo", "ORDERS"));
    }

    @Test
    void testFindTriggerHistories_defaultSchemaIgnoresCaseWhenEnabled() {
        TriggerHistory hist = newTriggerHistory(null, null, "ORDERS");
        TriggerRouterService service = buildServiceWithActiveTriggerHistories(true, hist);
        assertEquals(Arrays.asList(hist), service.findTriggerHistories("CAT", "SCHEM", "orders"));
    }

    @Test
    void testGetRelationsForTrigger_wildcardTableResolvesSchemaCaseWhenIgnoreCaseEnabled() {
        Table table = new Table(null, "symds", "t710_item");
        TriggerRouterService service = buildServiceWithSchemaTables(true, "symds", table);
        Trigger trigger = newWildcardTableTrigger("SYMDS", "t710_*");
        Set<Relation> relations = service.getRelationsForTriggerWithException(trigger, Arrays.asList(trigger), false, new TriggerRouterContext());
        assertEquals(Collections.singleton(table), relations);
    }

    @Test
    void testGetRelationsForTrigger_wildcardTableKeepsSchemaCaseWhenIgnoreCaseDisabled() {
        Table table = new Table(null, "symds", "t710_item");
        TriggerRouterService service = buildServiceWithSchemaTables(false, "symds", table);
        Trigger trigger = newWildcardTableTrigger("SYMDS", "t710_*");
        Set<Relation> relations = service.getRelationsForTriggerWithException(trigger, Arrays.asList(trigger), false, new TriggerRouterContext());
        assertEquals(Collections.emptySet(), relations);
    }

    @Test
    void testFindNameIgnoringCase_prefersExactMatch() {
        assertEquals("Sales", TriggerRouterService.findNameIgnoringCase(Arrays.asList("SALES", "Sales"), "Sales"));
    }

    @Test
    void testFindNameIgnoringCase_returnsExistingNameWithDifferentCase() {
        assertEquals("symds", TriggerRouterService.findNameIgnoringCase(Arrays.asList("public", "symds"), "SYMDS"));
    }

    @Test
    void testFindNameIgnoringCase_returnsNameWhenNotFound() {
        assertEquals("SYMDS", TriggerRouterService.findNameIgnoringCase(Arrays.asList("public"), "SYMDS"));
        assertEquals("SYMDS", TriggerRouterService.findNameIgnoringCase(null, "SYMDS"));
    }

    @Test
    void testGetNewestTriggerHistory_findsHistoryWithDifferentSchemaCaseWhenIgnoreCaseEnabled() {
        TriggerRouterService service = buildService();
        when(parameterService.is(ParameterConstants.DB_METADATA_IGNORE_CASE)).thenReturn(true);
        TriggerHistory configuredCaseHist = newTriggerHistory("SALES", "DBO", "orders");
        configuredCaseHist.setTriggerId("orders");
        List<TriggerHistory> histories = Arrays.asList(configuredCaseHist);
        assertEquals(configuredCaseHist, service.getNewestTriggerHistoryForTrigger(histories, "orders", "sales", "dbo", "orders"));
        assertNull(service.getNewestTriggerHistoryForTrigger(histories, "orders", "sales", "audit", "orders"));
        assertNull(service.getNewestTriggerHistoryForTrigger(histories, "orders", "sales", "dbo", "ORDERS"));
        assertNull(service.getNewestTriggerHistoryForTrigger(histories, "other", "sales", "dbo", "orders"));
    }

    @Test
    void testGetNewestTriggerHistory_prefersExactSchemaCase() {
        TriggerRouterService service = buildService();
        when(parameterService.is(ParameterConstants.DB_METADATA_IGNORE_CASE)).thenReturn(true);
        TriggerHistory upperCaseHist = newTriggerHistory(null, "DBO", "orders");
        upperCaseHist.setTriggerId("orders");
        TriggerHistory lowerCaseHist = newTriggerHistory(null, "dbo", "orders");
        lowerCaseHist.setTriggerId("orders");
        assertSame(lowerCaseHist, service.getNewestTriggerHistoryForTrigger(Arrays.asList(upperCaseHist, lowerCaseHist), "orders", null, "dbo", "orders"));
    }

    @Test
    void testGetNewestTriggerHistory_isCaseSensitiveWhenIgnoreCaseDisabled() {
        TriggerRouterService service = buildService();
        when(parameterService.is(ParameterConstants.DB_METADATA_IGNORE_CASE)).thenReturn(false);
        TriggerHistory hist = newTriggerHistory(null, "DBO", "orders");
        hist.setTriggerId("orders");
        assertNull(service.getNewestTriggerHistoryForTrigger(Arrays.asList(hist), "orders", null, "dbo", "orders"));
    }

    @Test
    void testIsMatch_ignoresCaseOnlyWhenEnabled() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger("orders", "ORDERS");
        trigger.setSourceCatalogName("SALES");
        trigger.setSourceSchemaName("DBO");
        assertTrue(service.isMatch("sales", "dbo", "orders", trigger, true));
        assertFalse(service.isMatch("sales", "audit", "orders", trigger, true));
        assertFalse(service.isMatch("sales", "dbo", "items", trigger, true));
        assertFalse(service.isMatch("SALES", "DBO", "orders", trigger, false));
        assertTrue(service.isMatch("SALES", "DBO", "ORDERS", trigger, false));
    }

    @Test
    void testGetTriggerRouterForTable_findsTableNameIgnoringCase() {
        TriggerRouter upperCase = new TriggerRouter(newTrigger("upper", "T_ITEM"), new Router());
        assertEquals(Set.of(upperCase), findTriggerRoutersForTable(true, "t_item", upperCase));
    }

    @Test
    void testGetTriggerRouterForTable_prefersExactTableName() {
        TriggerRouter mixedCase = new TriggerRouter(newTrigger("mixed", "Item"), new Router());
        TriggerRouter lowerCase = new TriggerRouter(newTrigger("lower", "item"), new Router());
        assertEquals(Set.of(lowerCase), findTriggerRoutersForTable(true, "item", mixedCase, lowerCase));
    }

    @Test
    void testGetTriggerRouterForTable_isCaseSensitiveWhenIgnoreCaseDisabled() {
        TriggerRouter upperCase = new TriggerRouter(newTrigger("upper", "T_ITEM"), new Router());
        assertTrue(findTriggerRoutersForTable(false, "t_item", upperCase).isEmpty());
    }

    private Set<TriggerRouter> findTriggerRoutersForTable(boolean isIgnoreCaseEnabled, String tableName, TriggerRouter... triggerRouters) {
        TriggerRouterService service = spy(buildService());
        when(parameterService.is(ParameterConstants.DB_METADATA_IGNORE_CASE)).thenReturn(isIgnoreCaseEnabled);
        Map<String, List<TriggerRouter>> triggerRoutersByTriggerId = new HashMap<>();
        for (TriggerRouter triggerRouter : triggerRouters) {
            triggerRoutersByTriggerId.put(triggerRouter.getTrigger().getTriggerId(), List.of(triggerRouter));
        }
        doReturn(new TriggerRouterRoutersCache(triggerRoutersByTriggerId, new HashMap<>())).when(service)
                .getTriggerRoutersCacheForCurrentNode(false);
        return service.getTriggerRouterForTableForCurrentNode(null, null, tableName, false);
    }

    private Trigger newWildcardTableTrigger(String schemaName, String tableName) {
        Trigger trigger = new Trigger();
        trigger.setTriggerId("wildcard");
        trigger.setSourceSchemaName(schemaName);
        trigger.setSourceTableName(tableName);
        return trigger;
    }

    private TriggerRouterService buildServiceWithSchemaTables(boolean isIgnoreCaseEnabled, String schemaName, Table... tables) {
        TriggerRouterService service = buildService();
        when(parameterService.is(ParameterConstants.DB_METADATA_IGNORE_CASE)).thenReturn(isIgnoreCaseEnabled);
        when(symmetricDialect.getTargetDialect()).thenReturn(symmetricDialect);
        IDdlReader ddlReader = mock(IDdlReader.class);
        when(platform.getDdlReader()).thenReturn(ddlReader);
        when(ddlReader.getSchemaNames(null)).thenReturn(Arrays.asList("public", schemaName));
        when(platform.readDatabase(ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any())).thenReturn(new Database());
        Database database = new Database();
        database.addTables(Arrays.asList(tables));
        when(platform.readDatabase(null, schemaName, new String[] { "TABLE" })).thenReturn(database);
        return service;
    }

    private TriggerHistory newTriggerHistory(String catalogName, String schemaName, String tableName) {
        TriggerHistory hist = new TriggerHistory();
        hist.setSourceCatalogName(catalogName);
        hist.setSourceSchemaName(schemaName);
        hist.setSourceTableName(tableName);
        return hist;
    }

    private TriggerRouterService buildServiceWithActiveTriggerHistories(boolean isIgnoreCaseEnabled, TriggerHistory... histories) {
        TriggerRouterService service = buildService();
        when(platform.getDefaultCatalog()).thenReturn("cat");
        when(platform.getDefaultSchema()).thenReturn("schem");
        when(parameterService.is(ParameterConstants.DB_METADATA_IGNORE_CASE)).thenReturn(isIgnoreCaseEnabled);
        TriggerRouterService spyService = spy(service);
        doReturn(Arrays.asList(histories)).when(spyService).getActiveTriggerHistories();
        return spyService;
    }

    @Test
    void testSaveTriggerInsertsNewTriggerAfterUpdateWithoutCreateTime() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger();
        when(sqlTemplate.update(ArgumentMatchers.anyString(), ArgumentMatchers.any(Object[].class), ArgumentMatchers.any(int[].class)))
                .thenReturn(0, 1);
        service.saveTrigger(trigger);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> values = ArgumentCaptor.forClass(Object[].class);
        ArgumentCaptor<int[]> types = ArgumentCaptor.forClass(int[].class);
        verify(sqlTemplate, times(2)).update(sql.capture(), values.capture(), types.capture());
        String insertSql = service.getSql("insertTriggerSql");
        assertEquals(service.getSql(TriggerRouterServiceSqlMap.SQL_UPDATE_TRIGGER), sql.getAllValues().get(0));
        UpsertSqlAssertions.assertUpdateMatchesInsertWithoutCreateTime(insertSql, sql.getAllValues().get(0),
                values.getAllValues().get(0), types.getAllValues().get(0));
        assertEquals(insertSql, sql.getAllValues().get(1));
        assertNotNull(trigger.getCreateTime());
        assertEquals(trigger.getCreateTime(), values.getAllValues().get(1)[UpsertSqlAssertions.getCreateTimeIndex(insertSql)]);
        assertEquals(Types.TIMESTAMP, types.getAllValues().get(1)[UpsertSqlAssertions.getCreateTimeIndex(insertSql)]);
    }

    @Test
    void testSaveTriggerUpdatesExistingTriggerWithoutTouchingCreateTime() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger();
        when(sqlTemplate.update(ArgumentMatchers.anyString(), ArgumentMatchers.any(Object[].class), ArgumentMatchers.any(int[].class)))
                .thenReturn(1);
        service.saveTrigger(trigger);
        verify(sqlTemplate, times(1)).update(ArgumentMatchers.anyString(), ArgumentMatchers.any(Object[].class),
                ArgumentMatchers.any(int[].class));
        assertNull(trigger.getCreateTime());
    }

    @Test
    void testSaveTriggerInTransactionUpdatesWithoutCreateTime() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger();
        when(sqlTransaction.prepareAndExecute(ArgumentMatchers.anyString(), ArgumentMatchers.any(Object[].class),
                ArgumentMatchers.any(int[].class))).thenReturn(0, 1);
        service.saveTrigger(sqlTransaction, trigger);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> values = ArgumentCaptor.forClass(Object[].class);
        ArgumentCaptor<int[]> types = ArgumentCaptor.forClass(int[].class);
        verify(sqlTransaction, times(2)).prepareAndExecute(sql.capture(), values.capture(), types.capture());
        String insertSql = service.getSql("insertTriggerSql");
        UpsertSqlAssertions.assertUpdateMatchesInsertWithoutCreateTime(insertSql, sql.getAllValues().get(0),
                values.getAllValues().get(0), types.getAllValues().get(0));
        assertEquals(trigger.getCreateTime(), values.getAllValues().get(1)[UpsertSqlAssertions.getCreateTimeIndex(insertSql)]);
    }

    @Test
    void testSaveTriggerInsertsDeclaredSchema() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger();
        trigger.setDeclaredSchema(DECLARED_SCHEMA);
        when(sqlTemplate.update(ArgumentMatchers.anyString(), ArgumentMatchers.any(Object[].class), ArgumentMatchers.any(int[].class)))
                .thenReturn(0, 1);
        service.saveTrigger(trigger);
        ArgumentCaptor<Object[]> values = ArgumentCaptor.forClass(Object[].class);
        ArgumentCaptor<int[]> types = ArgumentCaptor.forClass(int[].class);
        verify(sqlTemplate, times(2)).update(ArgumentMatchers.anyString(), values.capture(), types.capture());
        int index = UpsertSqlAssertions.getInsertColumns(service.getSql("insertTriggerSql")).indexOf("declared_schema");
        assertTrue(index >= 0);
        assertEquals(DECLARED_SCHEMA, values.getAllValues().get(1)[index]);
        assertEquals(Types.VARCHAR, types.getAllValues().get(1)[index]);
    }

    @Test
    void testSaveTriggerInsertsNullDeclaredSchemaAsNull() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger();
        when(sqlTemplate.update(ArgumentMatchers.anyString(), ArgumentMatchers.any(Object[].class), ArgumentMatchers.any(int[].class)))
                .thenReturn(0, 1);
        service.saveTrigger(trigger);
        ArgumentCaptor<Object[]> values = ArgumentCaptor.forClass(Object[].class);
        verify(sqlTemplate, times(2)).update(ArgumentMatchers.anyString(), values.capture(), ArgumentMatchers.any(int[].class));
        int index = UpsertSqlAssertions.getInsertColumns(service.getSql("insertTriggerSql")).indexOf("declared_schema");
        assertTrue(index >= 0);
        assertNull(values.getAllValues().get(1)[index]);
    }

    @Test
    void testSaveTriggerUpdatesDeclaredSchema() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger();
        trigger.setDeclaredSchema(DECLARED_SCHEMA);
        when(sqlTemplate.update(ArgumentMatchers.anyString(), ArgumentMatchers.any(Object[].class), ArgumentMatchers.any(int[].class)))
                .thenReturn(1);
        service.saveTrigger(trigger);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> values = ArgumentCaptor.forClass(Object[].class);
        verify(sqlTemplate).update(sql.capture(), values.capture(), ArgumentMatchers.any(int[].class));
        int index = UpsertSqlAssertions.getUpdateColumns(sql.getValue()).indexOf("declared_schema");
        assertTrue(index >= 0);
        assertEquals(DECLARED_SCHEMA, values.getValue()[index]);
    }

    @Test
    void testSaveTriggerRouterInsertsNewTriggerRouterAfterUpdateWithoutCreateTime() {
        TriggerRouterService service = buildService();
        TriggerRouter triggerRouter = newTriggerRouter();
        when(sqlTemplate.update(ArgumentMatchers.anyString(), ArgumentMatchers.any(Object[].class), ArgumentMatchers.any(int[].class)))
                .thenReturn(0, 1);
        service.saveTriggerRouter(triggerRouter, true);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> values = ArgumentCaptor.forClass(Object[].class);
        ArgumentCaptor<int[]> types = ArgumentCaptor.forClass(int[].class);
        verify(sqlTemplate, times(2)).update(sql.capture(), values.capture(), types.capture());
        String insertSql = service.getSql("insertTriggerRouterSql");
        assertEquals(service.getSql(TriggerRouterServiceSqlMap.SQL_UPDATE_TRIGGER_ROUTER), sql.getAllValues().get(0));
        UpsertSqlAssertions.assertUpdateMatchesInsertWithoutCreateTime(insertSql, sql.getAllValues().get(0),
                values.getAllValues().get(0), types.getAllValues().get(0));
        assertEquals(insertSql, sql.getAllValues().get(1));
        assertNotNull(triggerRouter.getCreateTime());
        assertEquals(triggerRouter.getCreateTime(), values.getAllValues().get(1)[UpsertSqlAssertions.getCreateTimeIndex(insertSql)]);
        assertEquals(Types.TIMESTAMP, types.getAllValues().get(1)[UpsertSqlAssertions.getCreateTimeIndex(insertSql)]);
    }

    @Test
    void testSaveTriggerRouterInTransactionUpdatesWithoutCreateTime() {
        TriggerRouterService service = buildService();
        TriggerRouter triggerRouter = newTriggerRouter();
        when(sqlTransaction.prepareAndExecute(ArgumentMatchers.anyString(), ArgumentMatchers.any(Object[].class),
                ArgumentMatchers.any(int[].class))).thenReturn(1);
        service.saveTriggerRouter(sqlTransaction, triggerRouter, true);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> values = ArgumentCaptor.forClass(Object[].class);
        ArgumentCaptor<int[]> types = ArgumentCaptor.forClass(int[].class);
        verify(sqlTransaction, times(1)).prepareAndExecute(sql.capture(), values.capture(), types.capture());
        UpsertSqlAssertions.assertUpdateMatchesInsertWithoutCreateTime(service.getSql("insertTriggerRouterSql"), sql.getValue(),
                values.getValue(), types.getValue());
        assertNull(triggerRouter.getCreateTime());
    }

    @Test
    void testUpdateTriggerRoutersBatchesUpdateWithoutCreateTime() {
        TriggerRouterService service = buildService();
        when(sqlTemplate.startSqlTransaction()).thenReturn(sqlTransaction);
        List<TriggerRouter> triggerRouters = new ArrayList<>();
        triggerRouters.add(newTriggerRouter());
        service.updateTriggerRouters(triggerRouters);
        ArgumentCaptor<Object[]> values = ArgumentCaptor.forClass(Object[].class);
        ArgumentCaptor<int[]> types = ArgumentCaptor.forClass(int[].class);
        String updateSql = service.getSql(TriggerRouterServiceSqlMap.SQL_UPDATE_TRIGGER_ROUTER);
        verify(sqlTransaction).prepare(updateSql);
        verify(sqlTransaction).addRow(ArgumentMatchers.isNull(), values.capture(), types.capture());
        UpsertSqlAssertions.assertUpdateMatchesInsertWithoutCreateTime(service.getSql("insertTriggerRouterSql"), updateSql,
                values.getValue(), types.getValue());
        verify(sqlTransaction).commit();
    }

    @Test
    void testInsertTriggersAndTriggerRoutersBatchesInsertWithCreateTime() {
        TriggerRouterService service = buildService();
        when(sqlTemplate.startSqlTransaction()).thenReturn(sqlTransaction);
        TriggerRouter triggerRouter = newTriggerRouter();
        List<Trigger> triggers = new ArrayList<>();
        triggers.add(triggerRouter.getTrigger());
        List<TriggerRouter> triggerRouters = new ArrayList<>();
        triggerRouters.add(triggerRouter);
        service.insertTriggersAndTriggerRouters(triggers, triggerRouters);
        ArgumentCaptor<Object[]> values = ArgumentCaptor.forClass(Object[].class);
        verify(sqlTransaction, times(2)).addRow(ArgumentMatchers.isNull(), values.capture(), ArgumentMatchers.any(int[].class));
        String insertTriggerSql = service.getSql("insertTriggerSql");
        String insertTriggerRouterSql = service.getSql("insertTriggerRouterSql");
        assertEquals(UpsertSqlAssertions.getInsertColumns(insertTriggerSql).size(), values.getAllValues().get(0).length);
        assertEquals(triggerRouter.getTrigger().getCreateTime(),
                values.getAllValues().get(0)[UpsertSqlAssertions.getCreateTimeIndex(insertTriggerSql)]);
        assertEquals(UpsertSqlAssertions.getInsertColumns(insertTriggerRouterSql).size(), values.getAllValues().get(1).length);
        assertEquals(triggerRouter.getCreateTime(), values.getAllValues().get(1)[UpsertSqlAssertions.getCreateTimeIndex(insertTriggerRouterSql)]);
    }

    @Test
    void testCreateTimeIndexesMatchInsertColumns() {
        TriggerRouterService service = buildService();
        assertEquals(TriggerRouterService.TRIGGER_CREATE_TIME_INDEX, UpsertSqlAssertions.getCreateTimeIndex(service.getSql("insertTriggerSql")));
        assertEquals(TriggerRouterService.TRIGGER_ROUTER_CREATE_TIME_INDEX,
                UpsertSqlAssertions.getCreateTimeIndex(service.getSql("insertTriggerRouterSql")));
    }

    private Trigger newTrigger() {
        Trigger trigger = new Trigger("item", "default");
        trigger.setTriggerId("item_trigger");
        trigger.setCreateTime(null);
        return trigger;
    }

    private TriggerRouter newTriggerRouter() {
        Router router = new Router();
        router.setRouterId("corp_2_store");
        TriggerRouter triggerRouter = new TriggerRouter(newTrigger(), router);
        triggerRouter.setCreateTime(null);
        return triggerRouter;
    }

    private TriggerRouterService buildService() {
        when(engine.getCacheManager()).thenReturn(cacheManager);
        when(engine.getClusterService()).thenReturn(clusterService);
        when(engine.getConfigurationService()).thenReturn(configurationService);
        when(engine.getStatisticManager()).thenReturn(statisticManager);
        when(engine.getGroupletService()).thenReturn(groupletService);
        when(engine.getNodeService()).thenReturn(nodeService);
        when(engine.getSequenceService()).thenReturn(sequenceService);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(parameterService.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(symmetricDialect.getPlatform().getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getPlatform().getSqlTemplateDirty()).thenReturn(sqlTemplate);
        when(platform.scrubSql(ArgumentMatchers.anyString())).thenAnswer(AdditionalAnswers.returnsFirstArg());
        return new TriggerRouterService(engine);
    }

    private TriggerRelationSupportingInfo invokeFindMatchingTriggerInfo(TriggerRouterService spy,
            List<TriggerRelationSupportingInfo> list, Relation relation) throws Exception {
        Method method = TriggerRouterService.class.getDeclaredMethod("findMatchingTriggerInfo", List.class, Relation.class);
        method.setAccessible(true);
        return (TriggerRelationSupportingInfo) method.invoke(spy, list, relation);
    }

    private void stubGetFullyQualifiedName(TriggerRouterService spy) {
        doAnswer(invocation -> {
            Relation r = invocation.getArgument(0);
            return r.getCatalog() + "." + r.getSchema() + "." + r.getName();
        }).when(spy).getFullyQualifiedName(ArgumentMatchers.any(Relation.class));
    }

    private Trigger newTrigger(String triggerId, String tableName) {
        Trigger trigger = new Trigger();
        trigger.setTriggerId(triggerId);
        trigger.setSourceTableName(tableName);
        return trigger;
    }

    @Test
    void testGetFilteredRelationFromExcludeAndIncludeColumns_noPrimaryKey_synthesizesPrimaryKeys() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger("test_table", "test_table");
        Table sourceTable = new Table("test_table");
        sourceTable.addColumn(new Column("col1"));
        sourceTable.addColumn(new Column("col2"));
        Table allColumnsPkTable = new Table("test_table");
        Column pk1 = new Column("col1");
        pk1.setPrimaryKey(true);
        Column pk2 = new Column("col2");
        pk2.setPrimaryKey(true);
        allColumnsPkTable.addColumn(pk1);
        allColumnsPkTable.addColumn(pk2);
        when(platform.makeAllColumnsPrimaryKeys(ArgumentMatchers.any(Relation.class))).thenReturn(allColumnsPkTable);
        Relation result = service.getFilteredRelationFromExcludeAndIncludeColumns(sourceTable, trigger);
        // A table with no primary key among the synced columns gets a synthetic key, and that result is returned.
        verify(platform, times(1)).makeAllColumnsPrimaryKeys(ArgumentMatchers.any(Relation.class));
        assertSame(allColumnsPkTable, result);
    }

    @Test
    void testGetFilteredRelationFromExcludeAndIncludeColumns_withPrimaryKey_doesNotSynthesizePrimaryKeys() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger("test_table", "test_table");
        Table sourceTable = new Table("test_table");
        Column idColumn = new Column("id");
        idColumn.setPrimaryKey(true);
        sourceTable.addColumn(idColumn);
        sourceTable.addColumn(new Column("name"));
        Relation result = service.getFilteredRelationFromExcludeAndIncludeColumns(sourceTable, trigger);
        // A real primary key is present among the synced columns, so no synthetic key is generated and the relation is unchanged.
        verify(platform, never()).makeAllColumnsPrimaryKeys(ArgumentMatchers.any(Relation.class));
        assertSame(sourceTable, result);
    }

    private Table buildTableWithUniqueIndexOnExcludedColumn() {
        Table sourceTable = new Table("test_table");
        sourceTable.addColumn(new Column("id"));
        sourceTable.addColumn(new Column("status"));
        UniqueIndex uniqueIndex = new UniqueIndex("status_uidx");
        uniqueIndex.addColumn(new IndexColumn("status"));
        sourceTable.addIndex(uniqueIndex);
        return sourceTable;
    }

    @Test
    void testGetFilteredRelationFromExcludeAndIncludeColumns_excludedUniqueIndexColumn_filtersColumnsBeforeSynthesizingPk() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger("test_table", "test_table");
        trigger.setExcludedColumnNames("status");
        Table sourceTable = buildTableWithUniqueIndexOnExcludedColumn();
        Table synthesized = new Table("test_table");
        Column synthesizedPk = new Column("id");
        synthesizedPk.setPrimaryKey(true);
        synthesized.addColumn(synthesizedPk);
        ArgumentCaptor<Relation> captor = ArgumentCaptor.forClass(Relation.class);
        when(platform.makeAllColumnsPrimaryKeys(captor.capture())).thenReturn(synthesized);
        service.getFilteredRelationFromExcludeAndIncludeColumns(sourceTable, trigger);
        verify(platform, times(1)).makeAllColumnsPrimaryKeys(ArgumentMatchers.any(Relation.class));
        Table passedToSynthesis = (Table) captor.getValue();
        assertNotNull(passedToSynthesis.getColumnWithName("id"));
        assertNull(passedToSynthesis.getColumnWithName("status"));
        assertEquals(0, passedToSynthesis.getUniqueIndices().length);
    }

    @Test
    void testGetFilteredRelationFromExcludeAndIncludeColumns_excludedUniqueIndexColumn_producesNonBlankPrimaryKey() {
        TriggerRouterService service = buildService();
        Trigger trigger = newTrigger("test_table", "test_table");
        trigger.setExcludedColumnNames("status");
        Table sourceTable = buildTableWithUniqueIndexOnExcludedColumn();
        when(platform.makeAllColumnsPrimaryKeys(ArgumentMatchers.any(Relation.class))).thenAnswer(invocation -> {
            Table passed = (Table) invocation.getArgument(0);
            Table result = passed.copy();
            IIndex[] uniqueIndices = result.getUniqueIndices();
            if (uniqueIndices != null && uniqueIndices.length > 0) {
                for (IndexColumn indexColumn : uniqueIndices[0].getColumns()) {
                    Column column = result.getColumnWithName(indexColumn.getName());
                    if (column != null) {
                        column.setPrimaryKey(true);
                    }
                }
            } else {
                for (Column column : result.getColumns()) {
                    column.setPrimaryKey(true);
                }
                result.setMadeAllColumnsPrimaryKey(true);
            }
            return result;
        });
        Table resultTable = (Table) service.getFilteredRelationFromExcludeAndIncludeColumns(sourceTable, trigger);
        Column[] pkColumns = trigger.filterExcludedAndIncludedColumns(trigger.getSyncKeysColumnsForTable(resultTable));
        String pkColumnNames = Table.getCommaDeliminatedColumns(pkColumns);
        assertFalse(pkColumnNames.isEmpty());
        assertEquals(1, pkColumns.length);
        assertEquals("id", pkColumns[0].getName());
    }

    @Test
    void testDetermineForceRebuildReason_nonSymTableWithUnchangedTargetTemplate_returnsNull() throws Exception {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        Trigger trigger = newTrigger("customer_trigger", "customer");
        Table relation = buildKeyedTable("customer");
        TriggerHistory latestHistory = new TriggerHistory(relation, trigger, targetTemplate, TriggerReBuildReason.NEW_TRIGGERS);
        assertNull(invokeDetermineForceRebuildReason(service, latestHistory, relation, trigger));
    }

    @Test
    void testDetermineForceRebuildReason_nonSymTableWithChangedTargetTemplate_returnsTemplateChanged() throws Exception {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        Trigger trigger = newTrigger("customer_trigger", "customer");
        Table relation = buildKeyedTable("customer");
        TriggerHistory latestHistory = new TriggerHistory(relation, trigger, targetTemplate, TriggerReBuildReason.NEW_TRIGGERS);
        when(targetTemplate.toHashedValue()).thenReturn(TARGET_TEMPLATE_HASH + 1);
        assertEquals(TriggerReBuildReason.TRIGGER_TEMPLATE_CHANGED, invokeDetermineForceRebuildReason(service, latestHistory, relation, trigger));
    }

    @Test
    void testDetermineForceRebuildReason_symTableWithUnchangedRuntimeTemplate_returnsNull() throws Exception {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        String tableName = TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE);
        Trigger trigger = newTrigger("node_trigger", tableName);
        Table relation = buildKeyedTable(tableName);
        TriggerHistory latestHistory = new TriggerHistory(relation, trigger, runtimeTemplate, TriggerReBuildReason.NEW_TRIGGERS);
        assertNull(invokeDetermineForceRebuildReason(service, latestHistory, relation, trigger));
    }

    @Test
    void testDetermineForceRebuildReason_symTableWithChangedRuntimeTemplate_returnsTemplateChanged() throws Exception {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        String tableName = TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE);
        Trigger trigger = newTrigger("node_trigger", tableName);
        Table relation = buildKeyedTable(tableName);
        TriggerHistory latestHistory = new TriggerHistory(relation, trigger, runtimeTemplate, TriggerReBuildReason.NEW_TRIGGERS);
        when(runtimeTemplate.toHashedValue()).thenReturn(RUNTIME_TEMPLATE_HASH + 1);
        assertEquals(TriggerReBuildReason.TRIGGER_TEMPLATE_CHANGED, invokeDetermineForceRebuildReason(service, latestHistory, relation, trigger));
    }

    @Test
    void testDetermineForceRebuildReason_symTableIgnoresTargetTemplateChange() throws Exception {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        String tableName = TableConstants.getTableName(tablePrefix, TableConstants.SYM_NODE);
        Trigger trigger = newTrigger("node_trigger", tableName);
        Table relation = buildKeyedTable(tableName);
        TriggerHistory latestHistory = new TriggerHistory(relation, trigger, runtimeTemplate, TriggerReBuildReason.NEW_TRIGGERS);
        when(targetTemplate.toHashedValue()).thenReturn(TARGET_TEMPLATE_HASH + 1);
        assertNull(invokeDetermineForceRebuildReason(service, latestHistory, relation, trigger));
    }

    @Test
    void testDetermineForceRebuildReason_withoutSeparateTargetDialect_comparesRuntimeTemplate() throws Exception {
        TriggerRouterService service = buildServiceWithSeparateTargetDialect();
        when(symmetricDialect.getTargetDialect()).thenReturn(symmetricDialect);
        Trigger trigger = newTrigger("customer_trigger", "customer");
        Table relation = buildKeyedTable("customer");
        TriggerHistory latestHistory = new TriggerHistory(relation, trigger, runtimeTemplate, TriggerReBuildReason.NEW_TRIGGERS);
        assertNull(invokeDetermineForceRebuildReason(service, latestHistory, relation, trigger));
    }

    @Test
    void testTriggerMapperReadsDeclaredSchema() throws IOException {
        Row row = newTriggerRow();
        row.put(DECLARED_SCHEMA_COLUMN, DECLARED_SCHEMA);
        Trigger trigger = new TriggerRouterService.TriggerMapper().mapRow(row);
        assertEquals(DECLARED_SCHEMA, trigger.getDeclaredSchema());
    }

    @Test
    void testTriggerMapperLeavesDeclaredSchemaNullWhenColumnIsMissing() throws IOException {
        Row row = newTriggerRow();
        Trigger trigger = new TriggerRouterService.TriggerMapper().mapRow(row);
        assertNull(trigger.getDeclaredSchema());
    }

    private TriggerRouterService buildServiceWithSeparateTargetDialect() {
        runtimeTemplate = mock(AbstractTriggerTemplate.class);
        targetTemplate = mock(AbstractTriggerTemplate.class);
        ISymmetricDialect targetDialect = mock(ISymmetricDialect.class);
        when(runtimeTemplate.toHashedValue()).thenReturn(RUNTIME_TEMPLATE_HASH);
        when(targetTemplate.toHashedValue()).thenReturn(TARGET_TEMPLATE_HASH);
        when(symmetricDialect.getTriggerTemplate()).thenReturn(runtimeTemplate);
        when(symmetricDialect.getTablePrefix()).thenReturn(tablePrefix);
        when(symmetricDialect.getTargetDialect()).thenReturn(targetDialect);
        when(targetDialect.getTriggerTemplate()).thenReturn(targetTemplate);
        return buildService();
    }

    private ITriggerValidator givenValidator(String problem) {
        ITriggerValidator validator = mock(ITriggerValidator.class);
        when(validator.findProblem(any(), any(), any())).thenReturn(Optional.ofNullable(problem));
        when(extensionService.getExtensionPointList(ITriggerValidator.class)).thenReturn(List.of(validator));
        return validator;
    }

    private void updateOrCreateDatabaseTriggers(TriggerRouterService service, Trigger trigger, Table relation, TriggerRouterContext context) {
        DatabaseInfo databaseInfo = mock(DatabaseInfo.class);
        when(platform.getDatabaseInfo()).thenReturn(databaseInfo);
        when(databaseInfo.isTriggersSupported()).thenReturn(true);
        IDatabasePlatform targetPlatform = mock(IDatabasePlatform.class);
        when(targetPlatform.getName()).thenReturn(DatabaseNamesConstants.H2);
        when(targetPlatform.getSqlTemplate()).thenReturn(sqlTemplate);
        when(symmetricDialect.getTargetPlatform(ArgumentMatchers.anyString())).thenReturn(targetPlatform);
        TriggerRelationSupportingInfo info = service.new TriggerRelationSupportingInfo(trigger.getTriggerId(), null, null, null, null, relation);
        service.updateOrCreateDatabaseTriggers(trigger, relation, new TriggerSyncOptions(new StringBuilder(), false, false), new ArrayList<>(),
                info, context);
    }

    private ListAppender<ILoggingEvent> attachAppenderToServiceLogger() {
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        ((Logger) LoggerFactory.getLogger(TriggerRouterService.class)).addAppender(appender);
        return appender;
    }

    private void detachAppenderFromServiceLogger(ListAppender<ILoggingEvent> appender) {
        ((Logger) LoggerFactory.getLogger(TriggerRouterService.class)).detachAppender(appender);
        appender.stop();
    }

    private ILoggingEvent findErrorEvent(ListAppender<ILoggingEvent> appender) {
        return appender.list.stream().filter(event -> event.getLevel() == Level.ERROR).findFirst().orElseThrow();
    }

    private Table buildKeyedTable(String tableName) {
        return new Table(tableName, new Column("id", true, Types.INTEGER, 10, 0), new Column("name", false, Types.VARCHAR, 50, 0));
    }

    private TriggerReBuildReason invokeDetermineForceRebuildReason(TriggerRouterService service, TriggerHistory latestHistory, Relation relation,
            Trigger trigger) throws Exception {
        trigger.setLastUpdateTime(new Date(0));
        latestHistory.setCreateTime(new Date());
        Method method = TriggerRouterService.class.getDeclaredMethod("determineForceRebuildReason", TriggerHistory.class, Relation.class, Trigger.class,
                boolean.class);
        method.setAccessible(true);
        return (TriggerReBuildReason) method.invoke(service, latestHistory, relation, trigger, false);
    }

    private Row newTriggerRow() throws IOException {
        try (InputStream schema = TriggerRouterServiceTest.class.getResourceAsStream("/symmetric-schema.xml")) {
            String[] columns = Arrays.stream(DatabaseXmlUtil.read(schema).findTable("trigger").getColumnNames())
                    .filter(name -> !DECLARED_SCHEMA_COLUMN.equals(name)).toArray(String[]::new);
            return new Row(columns, new Object[columns.length]);
        }
    }
}
