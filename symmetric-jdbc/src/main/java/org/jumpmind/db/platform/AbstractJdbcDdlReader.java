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
package org.jumpmind.db.platform;

/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jumpmind.cache.ObjectDefinitionCache;
import org.jumpmind.db.model.CatalogSchema;
import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.ForeignKey;
import org.jumpmind.db.model.ForeignKey.ForeignKeyAction;
import org.jumpmind.db.model.IIndex;
import org.jumpmind.db.model.IndexColumn;
import org.jumpmind.db.model.NonUniqueIndex;
import org.jumpmind.db.model.PlatformColumn;
import org.jumpmind.db.model.PlatformTrigger;
import org.jumpmind.db.model.Reference;
import org.jumpmind.db.model.Relation;
import org.jumpmind.db.model.RelationsList;
import org.jumpmind.db.model.SchemaObject;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.model.Trigger;
import org.jumpmind.db.model.View;
import org.jumpmind.db.model.TypeMap;
import org.jumpmind.db.model.UniqueIndex;
import org.jumpmind.db.sql.DmlStatement;
import org.jumpmind.db.sql.DmlStatement.DmlType;
import org.jumpmind.db.sql.IConnectionCallback;
import org.jumpmind.db.sql.IConnectionHandler;
import org.jumpmind.db.sql.ISqlTransaction;
import org.jumpmind.db.sql.JdbcSqlTemplate;
import org.jumpmind.db.sql.JdbcSqlTransaction;
import org.jumpmind.db.sql.Row;
import org.jumpmind.db.sql.SqlException;
import org.jumpmind.db.sql.SqlUtils;
import org.jumpmind.db.sql.mapper.RowMapper;
import org.jumpmind.db.util.BinaryEncoding;
import org.jumpmind.db.util.TableRow;
import org.jumpmind.util.LogData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/*
 * An utility class to create a Database model from a live database.
 */
public abstract class AbstractJdbcDdlReader implements IDdlReader {
    /* The Log to which logging calls will be made. */
    protected Logger log = LoggerFactory.getLogger(getClass());
    /* The descriptors for the relevant columns in the table meta data. */
    private final List<MetaDataColumnDescriptor> columnsForTable;
    /* The descriptors for the relevant columns in the table column meta data. */
    private final List<MetaDataColumnDescriptor> columnsForColumn;
    /* The descriptors for the relevant columns in the primary key meta data. */
    private final List<MetaDataColumnDescriptor> columnsForPK;
    /* The descriptors for the relevant columns in the foreign key meta data. */
    private final List<MetaDataColumnDescriptor> columnsForFK;
    /* The descriptors for the relevant columns in the exported foreign key meta data. */
    private final List<MetaDataColumnDescriptor> columnsForExportedFK;
    /* The descriptors for the relevant columns in the index meta data. */
    private final List<MetaDataColumnDescriptor> columnsForIndex;
    /* The platform that this model reader belongs to. */
    protected IDatabasePlatform platform;
    /* The cache containing definitions of database objects. */
    protected ObjectDefinitionCache objectDefinitionCache = new ObjectDefinitionCache(this);
    /*
     * Contains default column sizes (minimum sizes that a JDBC-compliant db must support).
     */
    private HashMap<Integer, String> defaultSizes = new HashMap<>();
    /* The default database catalog to read. */
    private String defaultCatalogPattern = "%";
    /* The default database schema(s) to read. */
    private String defaultSchemaPattern = "%";
    /* The default pattern for reading all tables. */
    private String defaultTablePattern = "%";
    /* The default pattern for reading all columns. */
    private String defaultColumnPattern;
    /* The table types to recognize per default. */
    private String[] defaultRelationTypes = { "TABLE" };

    public AbstractJdbcDdlReader(IDatabasePlatform platform) {
        this.platform = platform;
        defaultSizes.put(Integer.valueOf(Types.CHAR), "254");
        defaultSizes.put(Integer.valueOf(Types.VARCHAR), "254");
        defaultSizes.put(Integer.valueOf(Types.LONGVARCHAR), "254");
        defaultSizes.put(Integer.valueOf(Types.BINARY), "254");
        defaultSizes.put(Integer.valueOf(Types.VARBINARY), "254");
        defaultSizes.put(Integer.valueOf(Types.LONGVARBINARY), "254");
        defaultSizes.put(Integer.valueOf(Types.INTEGER), "32");
        defaultSizes.put(Integer.valueOf(Types.BIGINT), "64");
        defaultSizes.put(Integer.valueOf(Types.REAL), "7,0");
        defaultSizes.put(Integer.valueOf(Types.FLOAT), "15,0");
        defaultSizes.put(Integer.valueOf(Types.DOUBLE), "15,0");
        defaultSizes.put(Integer.valueOf(Types.DECIMAL), "15,15");
        defaultSizes.put(Integer.valueOf(Types.NUMERIC), "15,15");
        columnsForTable = initColumnsForTable();
        columnsForColumn = initColumnsForColumn();
        columnsForPK = initColumnsForPK();
        columnsForFK = initColumnsForFK();
        columnsForExportedFK = initColumnsForExportedFK();
        columnsForIndex = initColumnsForIndex();
    }

    @Override
    public List<Trigger> getTriggers(String catalog, String schema,
            String tableName) {
        return Collections.emptyList();
    }

    @Override
    public List<Trigger> getApplicationTriggersForModel(String catalog, String schema, String tableName, String triggerPrefix) {
        List<org.jumpmind.db.model.Trigger> triggers = platform.getDdlReader().getTriggers(catalog, schema, tableName)
                .stream()
                .filter(t -> !t.getName().toUpperCase().startsWith(triggerPrefix.toUpperCase() + "_"))
                .collect(Collectors.toList());
        if (triggers != null && triggers.size() > 0) {
            for (org.jumpmind.db.model.Trigger trigger : triggers) {
                PlatformTrigger platformTrigger = getPlatformTrigger(this.platform, trigger);
                if (platformTrigger != null) {
                    trigger.addPlatformTrigger(platformTrigger);
                }
            }
        }
        return triggers;
    }

    @Override
    public PlatformTrigger getPlatformTrigger(IDatabasePlatform platform, Trigger trigger) {
        return new PlatformTrigger(platform.getName(), trigger.getSource());
    }

    /*
     * Returns the platform that this model reader belongs to.
     * 
     * @return The platform
     */
    public IDatabasePlatform getPlatform() {
        return platform;
    }

    /*
     * Returns the platform specific settings.
     * 
     * @return The platform settings
     */
    public DatabaseInfo getPlatformInfo() {
        return platform.getDatabaseInfo();
    }

    /*
     * Returns descriptors for the columns that shall be read from the result set when reading the meta data for a table. Note that the columns are read in the
     * order defined by this list.<br/> Redefine this method if you want more columns or a different order.
     * 
     * @return The descriptors for the result set columns
     */
    protected List<MetaDataColumnDescriptor> initColumnsForTable() {
        List<MetaDataColumnDescriptor> result = new ArrayList<>();
        result.add(new MetaDataColumnDescriptor(getName("TABLE_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("TABLE_TYPE"), Types.VARCHAR, "UNKNOWN"));
        result.add(new MetaDataColumnDescriptor(getResultSetCatalogName(), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getResultSetSchemaName(), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("REMARKS"), Types.VARCHAR));
        return result;
    }

    /*
     * Returns descriptors for the columns that shall be read from the result set when reading the meta data for table columns. Note that the columns are read
     * in the order defined by this list.<br/> Redefine this method if you want more columns or a different order.
     * 
     * @return The map column name -> descriptor for the result set columns
     */
    protected List<MetaDataColumnDescriptor> initColumnsForColumn() {
        List<MetaDataColumnDescriptor> result = new ArrayList<>();
        // As suggested by Alexandre Borgoltz, we're reading the COLUMN_DEF
        // first because Oracle
        // has problems otherwise (it seemingly requires a LONG column to be the
        // first to be read)
        // See also DDLUTILS-29
        result.add(new MetaDataColumnDescriptor(getName("COLUMN_DEF"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("COLUMN_DEFAULT"), Types.VARCHAR));
        // we're also reading the table name so that a model reader impl can
        // filter manually
        result.add(new MetaDataColumnDescriptor(getName("TABLE_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("COLUMN_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("TYPE_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("DATA_TYPE"), Types.INTEGER, Integer.valueOf(
                java.sql.Types.OTHER)));
        result.add(new MetaDataColumnDescriptor(getName("NUM_PREC_RADIX"), Types.INTEGER, Integer.valueOf(10)));
        result.add(new MetaDataColumnDescriptor(getName("DECIMAL_DIGITS"), Types.INTEGER, Integer.valueOf(0)));
        result.add(new MetaDataColumnDescriptor(getName("COLUMN_SIZE"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("CHAR_OCTET_LENGTH"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("IS_NULLABLE"), Types.VARCHAR, "YES"));
        result.add(new MetaDataColumnDescriptor(getName("IS_AUTOINCREMENT"), Types.VARCHAR, "YES"));
        result.add(new MetaDataColumnDescriptor(getName("REMARKS"), Types.VARCHAR));
        return result;
    }

    /*
     * Returns descriptors for the columns that shall be read from the result set when reading the meta data for primary keys. Note that the columns are read in
     * the order defined by this list.<br/> Redefine this method if you want more columns or a different order.
     * 
     * @return The map column name -> descriptor for the result set columns
     */
    protected List<MetaDataColumnDescriptor> initColumnsForPK() {
        List<MetaDataColumnDescriptor> result = new ArrayList<>();
        result.add(new MetaDataColumnDescriptor(getName("COLUMN_NAME"), Types.VARCHAR));
        // we're also reading the table name so that a model reader impl can
        // filter manually
        result.add(new MetaDataColumnDescriptor(getName("TABLE_NAME"), Types.VARCHAR));
        // the name of the primary key is currently only interesting to the pk
        // index name resolution
        result.add(new MetaDataColumnDescriptor(getName("PK_NAME"), Types.VARCHAR));
        return result;
    }

    /*
     * Returns descriptors for the columns that shall be read from the result set when reading the meta data for foreign keys originating from a table. Note
     * that the columns are read in the order defined by this list.<br/> Redefine this method if you want more columns or a different order.
     * 
     * @return The map column name -> descriptor for the result set columns
     */
    protected List<MetaDataColumnDescriptor> initColumnsForFK() {
        List<MetaDataColumnDescriptor> result = new ArrayList<>();
        result.add(new MetaDataColumnDescriptor(getName("PKTABLE_NAME"), Types.VARCHAR));
        // we're also reading the table name so that a model reader impl can
        // filter manually
        result.add(new MetaDataColumnDescriptor(getName("FKTABLE_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("KEY_SEQ"), Types.TINYINT, Short.valueOf((short) 0)));
        result.add(new MetaDataColumnDescriptor(getName("FK_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("FKTABLE_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("PKCOLUMN_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("FKCOLUMN_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("UPDATE_RULE"), Types.TINYINT));
        result.add(new MetaDataColumnDescriptor(getName("DELETE_RULE"), Types.TINYINT));
        return result;
    }

    protected List<MetaDataColumnDescriptor> initColumnsForExportedFK() {
        List<MetaDataColumnDescriptor> result = new ArrayList<>();
        result.add(new MetaDataColumnDescriptor(getName("PKTABLE_CAT"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("PKTABLE_SCHEM"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("PKTABLE_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("PKCOLUMN_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("FKTABLE_CAT"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("FKTABLE_SCHEM"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("FKTABLE_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("FKCOLUMN_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("KEY_SEQ"), Types.TINYINT, Short.valueOf((short) 0)));
        result.add(new MetaDataColumnDescriptor(getName("UPDATE_RULE"), Types.TINYINT, Short.valueOf((short) 0)));
        result.add(new MetaDataColumnDescriptor(getName("DELETE_RULE"), Types.TINYINT, Short.valueOf((short) 0)));
        result.add(new MetaDataColumnDescriptor(getName("FK_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("PK_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("DEFERRABILITY"), Types.TINYINT, Short.valueOf((short) 0)));
        return result;
    }

    /*
     * Returns descriptors for the columns that shall be read from the result set when reading the meta data for indices. Note that the columns are read in the
     * order defined by this list.<br/> Redefine this method if you want more columns or a different order.
     * 
     * @return The map column name -> descriptor for the result set columns
     */
    protected List<MetaDataColumnDescriptor> initColumnsForIndex() {
        List<MetaDataColumnDescriptor> result = new ArrayList<>();
        result.add(new MetaDataColumnDescriptor(getName("INDEX_NAME"), Types.VARCHAR));
        // we're also reading the table name so that a model reader impl can
        // filter manually
        result.add(new MetaDataColumnDescriptor(getName("TABLE_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("NON_UNIQUE"), Types.BIT, Boolean.TRUE));
        result.add(new MetaDataColumnDescriptor(getName("ORDINAL_POSITION"), Types.TINYINT, Short.valueOf(
                (short) 0)));
        result.add(new MetaDataColumnDescriptor(getName("COLUMN_NAME"), Types.VARCHAR));
        result.add(new MetaDataColumnDescriptor(getName("TYPE"), Types.TINYINT));
        return result;
    }

    protected String getName(String defaultName) {
        return defaultName;
    }

    /*
     * Returns the catalog(s) in the database to read per default.
     * 
     * @return The default catalog(s)
     */
    public String getDefaultCatalogPattern() {
        return defaultCatalogPattern;
    }

    /*
     * Sets the catalog(s) in the database to read per default.
     * 
     * @param catalogPattern The catalog(s)
     */
    public void setDefaultCatalogPattern(String catalogPattern) {
        defaultCatalogPattern = catalogPattern;
    }

    /*
     * Returns the schema(s) in the database to read per default.
     * 
     * @return The default schema(s)
     */
    public String getDefaultSchemaPattern() {
        return defaultSchemaPattern;
    }

    /*
     * Sets the schema(s) in the database to read per default.
     * 
     * @param schemaPattern The schema(s)
     */
    public void setDefaultSchemaPattern(String schemaPattern) {
        defaultSchemaPattern = schemaPattern;
    }

    /*
     * Returns the default pattern to read the relevant tables from the database.
     * 
     * @return The table pattern
     */
    public String getDefaultTablePattern() {
        return defaultTablePattern;
    }

    /*
     * Sets the default pattern to read the relevant tables from the database.
     * 
     * @param tablePattern The table pattern
     */
    public void setDefaultTablePattern(String tablePattern) {
        defaultTablePattern = tablePattern;
    }

    /*
     * Returns the default pattern to read the relevant columns from the database.
     * 
     * @return The column pattern
     */
    public String getDefaultColumnPattern() {
        return defaultColumnPattern;
    }

    /*
     * Sets the default pattern to read the relevant columns from the database.
     * 
     * @param columnPattern The column pattern
     */
    public void setDefaultColumnPattern(String columnPattern) {
        defaultColumnPattern = columnPattern;
    }

    /*
     * Returns the relation types to recognize per default.
     * 
     * @return The default relation types
     */
    public String[] getDefaultRelationTypes() {
        return defaultRelationTypes;
    }

    /*
     * Sets the relation types to recognize per default. Typical types are "TABLE", "VIEW", "SYSTEM TABLE", "GLOBAL TEMPORARY", "LOCAL TEMPORARY", "ALIAS",
     * "SYNONYM".
     * 
     * @param types The relation types
     */
    public void setDefaultRelationTypes(String[] types) {
        defaultRelationTypes = types;
    }

    /*
     * Returns the descriptors for the columns to be read from the table meta data result set.
     * 
     * @return The column descriptors
     */
    protected List<MetaDataColumnDescriptor> getColumnsForTable() {
        return columnsForTable;
    }

    /*
     * Returns the descriptors for the columns to be read from the column meta data result set.
     * 
     * @return The column descriptors
     */
    protected List<MetaDataColumnDescriptor> getColumnsForColumn() {
        return columnsForColumn;
    }

    /*
     * Returns the descriptors for the columns to be read from the primary key meta data result set.
     * 
     * @return The column descriptors
     */
    protected List<MetaDataColumnDescriptor> getColumnsForPK() {
        return columnsForPK;
    }

    /*
     * Returns the descriptors for the columns to be read from the foreign key meta data result set.
     * 
     * @return The column descriptors
     */
    protected List<MetaDataColumnDescriptor> getColumnsForFK() {
        return columnsForFK;
    }

    /*
     * Returns the descriptors for the columns to be read from the exported foreign key meta data result set.
     * 
     * @return The column descriptors
     */
    protected List<MetaDataColumnDescriptor> getColumnsForExportedFK() {
        return columnsForExportedFK;
    }

    /*
     * Returns the descriptors for the columns to be read from the index meta data result set.
     * 
     * @return The column descriptors
     */
    protected List<MetaDataColumnDescriptor> getColumnsForIndex() {
        return columnsForIndex;
    }

    /*
     * Reads the database model from the given connection.
     * 
     * @param connection The connection
     * 
     * @param name The name of the resulting database; <code>null</code> when the default name (the catalog) is desired which might be <code>null</code> itself
     * though
     * 
     * @return The database model
     */
    public Database getDatabase(Connection connection) throws SQLException {
        return readRelations(null, null, null);
    }

    protected String getResultSetSchemaName() {
        return "TABLE_SCHEM";
    }

    protected String getResultSetCatalogName() {
        return "TABLE_CAT";
    }

    /*
     * Reads the database model from the given connection.
     * 
     * @param catalog The catalog to access in the database; use <code>null</code> for the default value
     * 
     * @param schema The schema to access in the database; use <code>null</code> for the default value
     * 
     * @param relationTypes The relation types to process; use <code>null</code> or an empty list for the default ones
     * 
     * @return The database model
     */
    @Override
    public Database readRelations(final String catalog, final String schema, final String[] relationTypes) {
        JdbcSqlTemplate sqlTemplate = (JdbcSqlTemplate) platform.getSqlTemplateDirty();
        return postprocessModelFromDatabase(sqlTemplate
                .execute(new IConnectionCallback<Database>() {
                    @Override
                    public Database execute(Connection connection) throws SQLException {
                        Database db = new Database();
                        db.setName(SchemaObject.getFullyQualifiedPrefix(catalog, schema));
                        db.setCatalog(catalog);
                        db.setSchema(schema);
                        for (Relation relation : readRelations(connection, catalog, schema, relationTypes)) {
                            if (relation instanceof View view) {
                                db.addView(view);
                            } else if (relation instanceof Table table) {
                                db.addTable(table);
                            }
                        }
                        db.initialize();
                        return db;
                    }
                }));
    }

    /*
     * Allows the platform to postprocess the model just read from the database.
     * 
     * @param model The model
     */
    protected Database postprocessModelFromDatabase(Database model) {
        // Default values for CHAR/VARCHAR/LONGVARCHAR columns have quotation
        // marks around them which we'll remove now
        for (int tableIdx = 0; tableIdx < model.getTableCount(); tableIdx++) {
            postprocessRelationFromDatabase(model.getTable(tableIdx));
        }
        return model;
    }

    /*
     * Reads the relations from the database metadata.
     * 
     * @param catalog The catalog to access in the database; use <code>null</code> for the default value
     * 
     * @param schemaPattern The schema(s) to access in the database; use <code>null</code> for the default value
     * 
     * @param relationTypes The relation types to process; use <code>null</code> or an empty list for the default ones
     * 
     * @return The relations
     */
    protected RelationsList readRelations(Connection connection, String catalog,
            String schemaPattern, String[] relationTypes) throws SQLException {
        ResultSet tableData = null;
        try {
            DatabaseMetaDataWrapper metaData = new DatabaseMetaDataWrapper();
            metaData.setMetaData(connection.getMetaData());
            metaData.setCatalog(catalog == null ? getDefaultCatalogPattern() : catalog);
            metaData.setSchemaPattern(schemaPattern == null ? getDefaultSchemaPattern()
                    : schemaPattern);
            metaData.setRelationTypes((relationTypes == null) || (relationTypes.length == 0) ? getDefaultRelationTypes()
                    : relationTypes);
            tableData = metaData.getTables(getDefaultTablePattern());
            RelationsList relations = new RelationsList();
            while (tableData.next()) {
                Map<String, Object> values = readMetaData(tableData, getColumnsForTable());
                Relation relation = readRelation(connection, metaData, values);
                if (relation != null) {
                    relations.add(relation);
                }
            }
            final Collator collator = Collator.getInstance();
            Collections.sort(relations, (obj1, obj2) -> collator.compare(obj1.getName().toUpperCase(), obj2.getName().toUpperCase()));
            return relations;
        } finally {
            if (tableData != null) {
                tableData.close();
            }
        }
    }

    @Override
    public Relation readRelation(final String catalog, final String schema, final String relationName) {
        try {
            JdbcSqlTemplate sqlTemplate = (JdbcSqlTemplate) platform.getSqlTemplateDirty();
            return postprocessRelationFromDatabase(sqlTemplate.execute(new IConnectionCallback<Relation>() {
                @Override
                public Relation execute(Connection connection) throws SQLException {
                    return readRelationFromConnection(connection, catalog, schema, relationName);
                }
            }));
        } catch (SqlException e) {
            if (e.getMessage() != null && Strings.CI.contains(e.getMessage(), "does not exist")) {
                return null;
            } else {
                log.error("Failed to get metadata for {} because: {} {}", SchemaObject.getFullyQualifiedName(catalog, schema, relationName), e.getClass()
                        .getName(), e
                                .getMessage());
                throw e;
            }
        }
    }

    @Override
    public Relation readRelation(ISqlTransaction transaction, final String catalog, final String schema, final String relationName) {
        try {
            log.debug("reading table {}", relationName);
            if (transaction instanceof JdbcSqlTransaction) {
                return postprocessRelationFromDatabase(((JdbcSqlTransaction) transaction).executeCallback(new IConnectionCallback<Relation>() {
                    @Override
                    public Relation execute(Connection connection) throws SQLException {
                        return readRelationFromConnection(connection, catalog, schema, relationName);
                    }
                }));
            } else {
                return readRelation(catalog, schema, relationName);
            }
        } catch (SqlException e) {
            if (e.getMessage() != null && Strings.CI.contains(e.getMessage(), "does not exist")) {
                return null;
            } else {
                log.error("Failed to get metadata for {} because: {} {}", SchemaObject.getFullyQualifiedName(catalog, schema, relationName), e.getClass()
                        .getName(), e
                                .getMessage());
                throw e;
            }
        }
    }

    protected Relation readRelationFromConnection(Connection connection, final String catalog, final String schema, final String relationName)
            throws SQLException {
        log.debug("reading table {}", relationName);
        DatabaseMetaDataWrapper metaData = new DatabaseMetaDataWrapper();
        metaData.setMetaData(connection.getMetaData());
        if (isNotBlank(catalog)) {
            metaData.setCatalog(catalog);
        }
        if (isNotBlank(schema)) {
            metaData.setSchemaPattern(schema);
        }
        metaData.setRelationTypes(null);
        ResultSet rs = null;
        try {
            log.debug("getting table metadata for {}", relationName);
            rs = metaData.getTables(getRelationNamePattern(relationName));
            log.debug("done getting table metadata for {}", relationName);
            if (rs != null && rs.next()) {
                Map<String, Object> values = readMetaData(rs, initColumnsForTable());
                return readRelation(connection, metaData, values);
            } else {
                log.debug("table {} not found", relationName);
                return null;
            }
        } finally {
            close(rs);
        }
    }

    protected Relation postprocessRelationFromDatabase(Relation relation) {
        if (relation != null) {
            for (int columnIdx = 0; columnIdx < relation.getColumnCount(); columnIdx++) {
                Column column = relation.getColumn(columnIdx);
                if (TypeMap.isTextType(column.getMappedTypeCode())
                        || TypeMap.isDateTimeType(column.getMappedTypeCode())) {
                    String defaultValue = column.getDefaultValue();
                    if ((defaultValue != null) && (defaultValue.length() >= 2)
                            && defaultValue.startsWith("'") && defaultValue.endsWith("'")) {
                        defaultValue = defaultValue.substring(1, defaultValue.length() - 1);
                        column.setDefaultValue(defaultValue);
                    }
                }
            }
        }
        return relation;
    }

    protected void close(ResultSet rs) {
        if (rs != null) {
            try {
                rs.close();
            } catch (SQLException ex) {
            }
        }
    }

    protected void close(Statement stmt) {
        if (stmt != null) {
            try {
                stmt.close();
            } catch (SQLException ex) {
            }
        }
    }

    protected String getRelationNamePattern(String relationName) {
        return relationName;
    }

    protected String getTableNamePatternForConstraints(String tableName) {
        return tableName;
    }

    /*
     * Reads the next relation from the meta data.
     * 
     * @param metaData The database meta data
     * 
     * @param values The relation metadata values as defined by {@link #getColumnsForTable()}
     * 
     * @return The relation or <code>null</code> if the result set row did not contain a valid relation
     */
    protected Relation readRelation(Connection connection, DatabaseMetaDataWrapper metaData,
            Map<String, Object> values) throws SQLException {
        String relationName = (String) values.get(getName("TABLE_NAME"));
        if (relationName == null) {
            relationName = (String) values.get("NAME");
        }
        try {
            if (relationName == null || relationName.isEmpty()) {
                return null;
            }
            String type = (String) values.get(getName("TABLE_TYPE"));
            if (isUnsupportedRelationType(type)) {
                return null;
            }
            if ("VIEW".equalsIgnoreCase(type) || "MATERIALIZED VIEW".equalsIgnoreCase(type)) {
                return readView(metaData, relationName, values);
            }
            Table table = buildTable(connection, metaData, values, relationName, type);
            return table;
        } catch (RuntimeException ex) {
            log.error("Failed to read schema object: {}.  Error: {}", relationName, ex.getMessage());
            throw ex;
        } catch (SQLException ex) {
            log.error("Failed to read schema object: {}.  Error: {}", relationName, ex.getMessage());
            throw ex;
        }
    }

    private boolean isUnsupportedRelationType(String type) {
        for (String unsupportedRelationType : getUnsupportedRelationTypes()) {
            if (StringUtils.isNotBlank(type) && type.equals(unsupportedRelationType)) {
                return true;
            }
        }
        return false;
    }

    private Table buildTable(Connection connection, DatabaseMetaDataWrapper metaData,
            Map<String, Object> values, String relationName, String type) throws SQLException {
        Table table = new Table();
        table.setName(relationName);
        table.setType(type);
        table.setCatalog((String) values.get(getName(getResultSetCatalogName())));
        table.setSchema((String) values.get(getName(getResultSetSchemaName())));
        table.setDescription((String) values.get(getName("REMARKS")));
        table.addColumns(readColumns(metaData, relationName));
        if (table.getColumnCount() == 0) {
            return null;
        }
        table.addForeignKeys(readForeignKeys(connection, metaData, relationName));
        table.addIndices(readIndices(connection, metaData, relationName));
        table.addExportedForeignKeys(readExportedForeignKeys(metaData, relationName));
        setPrimaryKeys(table, readPrimaryKeyNames(metaData, relationName));
        if (getPlatformInfo().isSystemIndicesReturned()) {
            removeSystemIndices(connection, metaData, table);
        }
        removeGeneratedColumns(connection, metaData, table);
        return table;
    }

    private void setPrimaryKeys(Table table, Collection<String> primaryKeys) {
        int primaryKeySequence = 1;
        for (Iterator<String> it = primaryKeys.iterator(); it.hasNext();) {
            Column column = table.findColumn(it.next(), true);
            if (column != null) {
                column.setPrimaryKey(true);
                column.setPrimaryKeySequence(primaryKeySequence);
                primaryKeySequence++;
            }
        }
    }

    protected View readView(DatabaseMetaDataWrapper metaData, String viewName,
            Map<String, Object> values) throws SQLException {
        View view = new View();
        view.setName(viewName);
        view.setType("VIEW");
        String catalog = (String) values.get(getName(getResultSetCatalogName()));
        view.setCatalog(catalog);
        String schema = (String) values.get(getName(getResultSetSchemaName()));
        view.setSchema(schema);
        view.setDescription((String) values.get(getName("REMARKS")));
        view.addColumns(readColumns(metaData, viewName));
        return view.getColumnCount() > 0 ? view : null;
    }

    protected String[] getUnsupportedRelationTypes() {
        return new String[0];
    }

    /*
     * Removes system indices (generated by the database for primary and foreign keys) from the table.
     * 
     * @param metaData The database meta data
     * 
     * @param table The table
     */
    protected void removeSystemIndices(Connection connection, DatabaseMetaDataWrapper metaData,
            Table table) throws SQLException {
        removeInternalPrimaryKeyIndex(connection, metaData, table);
        for (int fkIdx = 0; fkIdx < table.getForeignKeyCount(); fkIdx++) {
            removeInternalForeignKeyIndex(connection, metaData, table, table.getForeignKey(fkIdx));
        }
    }

    /*
     * Removes any system generated columns that would be used during comparison
     * 
     * @param connection
     * 
     * @param metaData
     * 
     * @param table
     * 
     * @throws SQLException
     */
    protected void removeGeneratedColumns(Connection connection, DatabaseMetaDataWrapper metaData,
            Table table) throws SQLException {
    }

    /*
     * Tries to remove the internal index for the table's primary key.
     * 
     * @param metaData The database meta data
     * 
     * @param table The table
     */
    protected void removeInternalPrimaryKeyIndex(Connection connection,
            DatabaseMetaDataWrapper metaData, Table table) throws SQLException {
        Column[] pks = table.getPrimaryKeyColumns();
        List<String> columnNames = new ArrayList<String>();
        for (int columnIdx = 0; columnIdx < pks.length; columnIdx++) {
            columnNames.add(pks[columnIdx].getName());
        }
        for (int indexIdx = 0; indexIdx < table.getIndexCount();) {
            IIndex index = table.getIndex(indexIdx);
            if (index.isUnique() && matches(index, columnNames)
                    && isInternalPrimaryKeyIndex(connection, metaData, table, index)) {
                table.removeIndex(indexIdx);
            } else {
                indexIdx++;
            }
        }
    }

    /*
     * Tries to remove the internal index for the given foreign key.
     * 
     * @param metaData The database meta data
     * 
     * @param table The table where the table is defined
     * 
     * @param fk The foreign key
     */
    protected void removeInternalForeignKeyIndex(Connection connection,
            DatabaseMetaDataWrapper metaData, Table table, ForeignKey fk) throws SQLException {
        List<String> columnNames = new ArrayList<String>();
        for (int columnIdx = 0; columnIdx < fk.getReferenceCount(); columnIdx++) {
            columnNames.add(fk.getReference(columnIdx).getLocalColumnName());
        }
        for (int indexIdx = 0; indexIdx < table.getIndexCount();) {
            IIndex index = table.getIndex(indexIdx);
            if (matches(index, columnNames) && isInternalForeignKeyIndex(connection, metaData, table, fk, index)) {
                fk.setAutoIndexPresent(true);
                table.removeIndex(indexIdx);
            } else {
                indexIdx++;
            }
        }
    }

    /*
     * Checks whether the given index matches the column list.
     * 
     * @param index The index
     * 
     * @param columnsToSearchFor The names of the columns that the index should be for
     * 
     * @return <code>true</code> if the index matches the columns
     */
    protected boolean matches(IIndex index, List<String> columnsToSearchFor) {
        for (String column : columnsToSearchFor) {
            boolean found = false;
            for (int i = 0; i < index.getColumnCount(); i++) {
                if (column != null && column.equals(index.getColumn(i).getName())) {
                    found = true;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    /*
     * Tries to determine whether the index is the internal database-generated index for the given table's primary key. Note that only unique indices with the
     * correct columns are fed to this method. Redefine this method for specific platforms if there are better ways to determine internal indices.
     * 
     * @param metaData The database meta data
     * 
     * @param table The table owning the index
     * 
     * @param index The index to check
     * 
     * @return <code>true</code> if the index seems to be an internal primary key one
     */
    protected boolean isInternalPrimaryKeyIndex(Connection connection,
            DatabaseMetaDataWrapper metaData, Table table, IIndex index) throws SQLException {
        return false;
    }

    /*
     * Tries to determine whether the index is the internal database-generated index for the given foreign key. Note that only non-unique indices with the
     * correct columns are fed to this method. Redefine this method for specific platforms if there are better ways to determine internal indices.
     * 
     * @param metaData The database meta data
     * 
     * @param table The table owning the index and foreign key
     * 
     * @param fk The foreign key
     * 
     * @param index The index to check
     * 
     * @return <code>true</code> if the index seems to be an internal primary key one
     */
    protected boolean isInternalForeignKeyIndex(Connection connection,
            DatabaseMetaDataWrapper metaData, Table table, ForeignKey fk, IIndex index)
            throws SQLException {
        return false;
    }

    /*
     * Reads the column definitions for the indicated relation.
     * 
     * @param metaData The database meta data
     * 
     * @param relationName The name of the relation
     * 
     * @return The columns
     */
    protected Collection<Column> readColumns(DatabaseMetaDataWrapper metaData, String relationName)
            throws SQLException {
        ResultSet columnData = null;
        try {
            Set<String> columnNames = new HashSet<String>();
            columnData = metaData.getColumns(getRelationNamePattern(relationName),
                    getDefaultColumnPattern());
            List<Column> columns = new ArrayList<Column>();
            while (columnData.next()) {
                Map<String, Object> values = readMetaData(columnData, getColumnsForColumn());
                // TODO Pass connection to readColumn(...)
                Column column = readColumn(metaData, values);
                if (!columnNames.contains(column.getName())) {
                    columnNames.add(column.getName());
                    columns.add(column);
                }
                genericizeDefaultValuesAndUpdatePlatformColumn(column);
            }
            return columns;
        } finally {
            close(columnData);
        }
    }

    protected void genericizeDefaultValuesAndUpdatePlatformColumn(Column column) {
        PlatformColumn platformColumn = column.findPlatformColumn(platform.getName());
        platformColumn.setDefaultValue(column.getDefaultValue());
        /*
         * Translate from platform specific functions to ansi sql functions
         */
        if ("getdate()".equalsIgnoreCase(column.getDefaultValue())) {
            column.setDefaultValue("CURRENT_TIMESTAMP");
        }
    }

    protected Integer mapUnknownJdbcTypeForColumn(Map<String, Object> values) {
        return null;
    }

    /*
     * Extracts a column definition from the result set.
     * 
     * @param metaData The database meta data
     * 
     * @param values The column meta data values as defined by {@link #getColumnsForColumn()}
     * 
     * @return The column
     */
    protected Column readColumn(DatabaseMetaDataWrapper metaData, Map<String, Object> values)
            throws SQLException {
        Column column = new Column();
        PlatformColumn platformColumn = new PlatformColumn();
        platformColumn.setName(platform.getName());
        String columnName = (String) values.get(getName("COLUMN_NAME"));
        column.setName(columnName);
        if (columnName == null) {
            log.warn("Encountered null column name when reading column metadata: {}", values);
        }
        String defaultValue = (String) values.get(getName("COLUMN_DEF"));
        if (defaultValue == null) {
            defaultValue = (String) values.get(getName("COLUMN_DEFAULT"));
        }
        if (defaultValue != null) {
            defaultValue = defaultValue.trim();
            column.setDefaultValue(defaultValue);
        }
        String typeName = (String) values.get(getName("TYPE_NAME"));
        column.setJdbcTypeName(typeName);
        Integer mappedType = mapUnknownJdbcTypeForColumn(values);
        if (mappedType != null) {
            column.setMappedTypeCode(mappedType);
        } else {
            column.setMappedTypeCode((Integer) values.get(getName("DATA_TYPE")));
        }
        column.setJdbcTypeCode((Integer) values.get(getName("DATA_TYPE")));
        column.setPrecisionRadix(((Integer) values.get(getName("NUM_PREC_RADIX"))).intValue());
        String columnSize = (String) values.get(getName("COLUMN_SIZE"));
        int decimalDigits = ((Integer) values.get(getName("DECIMAL_DIGITS"))).intValue();
        try {
            platformColumn.setType(typeName);
            if (isNotBlank(columnSize)) {
                platformColumn.setSize(Integer.parseInt(columnSize));
            }
            platformColumn.setDecimalDigits(decimalDigits);
            column.addPlatformColumn(platformColumn);
        } catch (Exception ex) {
            log.warn("", ex);
        }
        if (columnSize == null) {
            columnSize = defaultSizes.get(Integer.valueOf(column.getMappedTypeCode()));
        }
        // we're setting the size after the precision and radix in case
        // the database prefers to return them in the size value
        column.setSize(columnSize);
        if (decimalDigits != 0) {
            // if there is a scale value, set it after the size (which probably
            // did not contain
            // a scale specification)
            column.setScale(decimalDigits);
        }
        if (values.get(getName("IS_NULLABLE")) != null) {
            column.setRequired("NO".equalsIgnoreCase(((String) values.get(getName("IS_NULLABLE"))).trim()));
        }
        if (values.get(getName("IS_GENERATEDCOLUMN")) != null) {
            column.setGenerated("YES".equalsIgnoreCase(((String) values.get(getName("IS_GENERATEDCOLUMN"))).trim()));
        }
        column.setDescription((String) values.get(getName("REMARKS")));
        Object octetLength = values.get(getName("CHAR_OCTET_LENGTH"));
        if (octetLength != null) {
            try {
                column.setCharOctetLength(Integer.parseInt(octetLength.toString()));
            } catch (NumberFormatException e) {
            }
        }
        return column;
    }

    /*
     * Retrieves the names of the columns that make up the primary key for a given table.
     * 
     * @param metaData The database meta data
     * 
     * @param tableName The name of the table from which to retrieve PK information
     * 
     * @return The primary key column names
     */
    protected Collection<String> readPrimaryKeyNames(DatabaseMetaDataWrapper metaData,
            String tableName) throws SQLException {
        TreeMap<Integer, String> pks = new TreeMap<Integer, String>();
        ResultSet pkData = null;
        try {
            pkData = metaData.getPrimaryKeys(getTableNamePatternForConstraints(tableName));
            int i = 1;
            while (pkData.next()) {
                Map<String, Object> values = readMetaData(pkData, getColumnsForPK());
                Integer pkSequence = readPrimaryKeySequence(values);
                if (pkSequence != null) {
                    pks.put(pkSequence, readPrimaryKeyName(metaData, values));
                } else {
                    pks.put(i, readPrimaryKeyName(metaData, values));
                    i++;
                }
            }
        } finally {
            close(pkData);
        }
        return pks.values();
    }

    /*
     * Extracts a primary key name from the result set.
     * 
     * @param metaData The database meta data
     * 
     * @param values The primary key meta data values as defined by {@link #getColumnsForPK()}
     * 
     * @return The primary key name
     */
    protected String readPrimaryKeyName(DatabaseMetaDataWrapper metaData, Map<String, Object> values)
            throws SQLException {
        return (String) values.get(getName("COLUMN_NAME"));
    }

    /*
     * Extracts a primary key sequence from the result set.
     * 
     * @param metaData The database meta data
     * 
     * @param values The primary key meta data values as defined by {@link #getColumnsForPK()}
     * 
     * @return The primary key sequence
     */
    protected Integer readPrimaryKeySequence(Map<String, Object> values)
            throws SQLException {
        Number primaryKeySequence = (Number) values.get(getName("KEY_SEQ"));
        if (primaryKeySequence == null) {
            primaryKeySequence = (Number) values.get(getName("ORDINAL_POSITION"));
        }
        return primaryKeySequence != null ? primaryKeySequence.intValue() : null;
    }

    /*
     * Retrieves the foreign keys of the indicated table.
     * 
     * @param metaData The database meta data
     * 
     * @param tableName The name of the table from which to retrieve FK information
     * 
     * @return The foreign keys
     */
    protected Collection<ForeignKey> readForeignKeys(Connection connection,
            DatabaseMetaDataWrapper metaData, String tableName) throws SQLException {
        Map<String, ForeignKey> fks = new LinkedHashMap<String, ForeignKey>();
        if (getPlatformInfo().isForeignKeysSupported()) {
            ResultSet fkData = null;
            try {
                fkData = metaData.getForeignKeys(getTableNamePatternForConstraints(tableName));
                while (fkData.next()) {
                    Map<String, Object> values = readMetaData(fkData, getColumnsForFK());
                    String fkTableName = (String) values.get(getName("FKTABLE_NAME"));
                    if (isBlank(fkTableName) || fkTableName.equalsIgnoreCase(tableName)) {
                        readForeignKey(metaData, values, fks);
                    }
                }
            } finally {
                close(fkData);
            }
        }
        return fks.values();
    }

    protected Collection<ForeignKey> readExportedForeignKeys(DatabaseMetaDataWrapper metaData, String tableName) throws SQLException {
        Map<String, ForeignKey> fks = new LinkedHashMap<>();
        if (getPlatformInfo().isForeignKeysSupported()) {
            ResultSet fkData = null;
            try {
                fkData = metaData.getExportedKeys(getTableNamePatternForConstraints(tableName));
                if (fkData != null) {
                    while (fkData.next()) {
                        Map<String, Object> values = readMetaData(fkData, getColumnsForExportedFK());
                        String pkTableName = (String) values.get(getName("PKTABLE_NAME"));
                        if (isBlank(pkTableName) || pkTableName.equalsIgnoreCase(tableName)) {
                            readExportedKey(metaData, values, fks);
                        }
                    }
                }
            } finally {
                close(fkData);
            }
        }
        return fks.values();
    }

    /*
     * Reads the next foreign key spec from the result set.
     * 
     * @param metaData The database meta data
     * 
     * @param values The foreign key meta data as defined by {@link #getColumnsForFK()}
     * 
     * @param knownFks The already read foreign keys for the current table
     */
    protected void readForeignKey(DatabaseMetaDataWrapper metaData, Map<String, Object> values,
            Map<String, ForeignKey> knownFks) throws SQLException {
        String fkName = (String) values.get(getName("FK_NAME"));
        ForeignKey fk = knownFks.computeIfAbsent(fkName,
                key -> createForeignKey(fkName, values,
                        (String) values.get(getName("PKTABLE_NAME")),
                        (String) values.getOrDefault(getName("PKTABLE_CAT"), values.get(getName("pktable_cat"))),
                        (String) values.getOrDefault(getName("PKTABLE_SCHEM"), values.get(getName("pktable_schem")))));
        Reference ref = new Reference();
        ref.setForeignColumnName((String) values.get(getName("PKCOLUMN_NAME")));
        ref.setLocalColumnName((String) values.get(getName("FKCOLUMN_NAME")));
        if (values.containsKey(getName("KEY_SEQ"))) {
            ref.setSequenceValue(((Short) values.get(getName("KEY_SEQ"))).intValue());
        }
        fk.addReference(ref);
    }

    private ForeignKey createForeignKey(String fkName, Map<String, Object> values,
            String tableName, String catalog, String schema) {
        ForeignKey fk = new ForeignKey(fkName);
        fk.setForeignTableName(tableName);
        fk.setForeignTableCatalog(catalog);
        fk.setForeignTableSchema(schema);
        readForeignKeyUpdateRule(values, fk);
        readForeignKeyDeleteRule(values, fk);
        return fk;
    }

    protected void readForeignKeyUpdateRule(Map<String, Object> values, ForeignKey fk) {
        if (values.get(getName("UPDATE_RULE")) != null && values.get(getName("UPDATE_RULE")) instanceof Short) {
            fk.setOnUpdateAction(ForeignKey.getForeignKeyAction((Short) values.get(getName("UPDATE_RULE"))));
        } else {
            fk.setOnUpdateAction(ForeignKeyAction.NOACTION);
        }
    }

    protected void readForeignKeyDeleteRule(Map<String, Object> values, ForeignKey fk) {
        if (values.get(getName("DELETE_RULE")) != null && values.get(getName("DELETE_RULE")) instanceof Short) {
            fk.setOnDeleteAction(ForeignKey.getForeignKeyAction((Short) values.get(getName("DELETE_RULE"))));
        } else {
            fk.setOnDeleteAction(ForeignKeyAction.NOACTION);
        }
    }

    /*
     * Retrieves the foreign keys that reference the indicated table.
     * 
     * @param metaData The database meta data
     * 
     * @param tableName The name of the table from which to retrieve FK information
     * 
     * @return The foreign keys
     */
    protected Collection<ForeignKey> readExportedKeys(Connection connection,
            DatabaseMetaDataWrapper metaData, String tableName) throws SQLException {
        Map<String, ForeignKey> fks = new LinkedHashMap<String, ForeignKey>();
        if (getPlatformInfo().isForeignKeysSupported()) {
            ResultSet fkData = null;
            try {
                fkData = metaData.getExportedKeys(getTableNamePatternForConstraints(tableName));
                while (fkData.next()) {
                    Map<String, Object> values = readMetaData(fkData, getColumnsForExportedFK());
                    String pkTableName = (String) values.get(getName("PKTABLE_NAME"));
                    if (isBlank(pkTableName) || pkTableName.equalsIgnoreCase(tableName)) {
                        readExportedKey(metaData, values, fks);
                    }
                }
            } finally {
                close(fkData);
            }
        }
        return fks.values();
    }

    /*
     * Reads the next exported foreign key spec from the result set.
     * 
     * @param metaData The database meta data
     * 
     * @param values The foreign key meta data as defined by {@link #getColumnsForFK()}
     * 
     * @param knownFks The already read foreign keys for the current table
     */
    protected void readExportedKey(DatabaseMetaDataWrapper metaData, Map<String, Object> values,
            Map<String, ForeignKey> knownFks) throws SQLException {
        String fkName = (String) values.get(getName("FK_NAME"));
        ForeignKey fk = knownFks.computeIfAbsent(fkName,
                key -> createForeignKey(fkName, values,
                        (String) values.get(getName("FKTABLE_NAME")),
                        (String) values.getOrDefault(getName("FKTABLE_CAT"), values.get(getName("fktable_cat"))),
                        (String) values.getOrDefault(getName("FKTABLE_SCHEM"), values.get(getName("fktable_schem")))));
        Reference ref = new Reference();
        ref.setForeignColumnName((String) values.get(getName("FKCOLUMN_NAME")));
        ref.setLocalColumnName((String) values.get(getName("PKCOLUMN_NAME")));
        if (values.containsKey(getName("KEY_SEQ"))) {
            ref.setSequenceValue(((Short) values.get(getName("KEY_SEQ"))).intValue());
        }
        fk.addReference(ref);
    }

    /*
     * Determines the indices for the indicated table.
     * 
     * @param metaData The database meta data
     * 
     * @param tableName The name of the table
     * 
     * @return The list of indices
     */
    protected Collection<IIndex> readIndices(Connection connection,
            DatabaseMetaDataWrapper metaData, String tableName) throws SQLException {
        Map<String, IIndex> indices = new LinkedHashMap<String, IIndex>();
        if (getPlatformInfo().isIndicesSupported()) {
            ResultSet indexData = null;
            try {
                indexData = metaData.getIndices(getTableNamePatternForConstraints(tableName), false, false);
                while (indexData.next()) {
                    Map<String, Object> values = readMetaData(indexData, getColumnsForIndex());
                    readIndex(metaData, values, indices);
                }
            } finally {
                close(indexData);
            }
        }
        return indices.values();
    }

    /*
     * Reads the next index spec from the result set.
     * 
     * @param metaData The database meta data
     * 
     * @param values The index meta data as defined by {@link #getColumnsForIndex()}
     * 
     * @param knownIndices The already read indices for the current table
     */
    protected void readIndex(DatabaseMetaDataWrapper metaData, Map<String, Object> values,
            Map<String, IIndex> knownIndices) throws SQLException {
        Short indexType = (Short) values.get(getName("TYPE"));
        // we're ignoring statistic indices
        if ((indexType != null) && (indexType.shortValue() == DatabaseMetaData.tableIndexStatistic)) {
            return;
        }
        String indexName = (String) values.get(getName("INDEX_NAME"));
        if (indexName != null) {
            IIndex index = knownIndices.get(indexName);
            if (index == null) {
                if (((Boolean) values.get(getName("NON_UNIQUE"))).booleanValue()) {
                    index = new NonUniqueIndex();
                } else {
                    index = new UniqueIndex();
                }
                index.setName(indexName);
                knownIndices.put(indexName, index);
            }
            IndexColumn indexColumn = new IndexColumn();
            String columnName = (String) values.get(getName("COLUMN_NAME"));
            if (columnName != null && columnName.startsWith("\"") && columnName.endsWith("\"")) {
                columnName = columnName.substring(1, columnName.length() - 1);
            }
            indexColumn.setName(columnName);
            if (values.containsKey(getName("ORDINAL_POSITION"))) {
                indexColumn.setOrdinalPosition(((Short) values.get(getName("ORDINAL_POSITION"))).intValue());
            }
            index.addColumn(indexColumn);
        }
    }

    /*
     * Reads the indicated columns from the result set.
     * 
     * @param resultSet The result set
     * 
     * @param columnDescriptors The descriptors of the columns to read
     * 
     * @return The read values keyed by the column name
     */
    protected Map<String, Object> readMetaData(ResultSet resultSet,
            List<MetaDataColumnDescriptor> columnDescriptors) throws SQLException {
        HashMap<String, Object> values = new HashMap<String, Object>();
        ResultSetMetaData meta = resultSet.getMetaData();
        int columnCount = meta.getColumnCount();
        Set<String> processed = new HashSet<String>(columnCount);
        for (int i = 1; i <= columnCount; i++) {
            boolean foundMetaDataDescriptor = false;
            String columnName = meta.getColumnName(i);
            for (MetaDataColumnDescriptor metaDataColumnDescriptor : columnDescriptors) {
                if (metaDataColumnDescriptor.getName().equals(columnName)) {
                    foundMetaDataDescriptor = true;
                    values.put(metaDataColumnDescriptor.getName(),
                            metaDataColumnDescriptor.readColumn(resultSet));
                    processed.add(columnName);
                    break;
                }
            }
            /*
             * Put all metadata values into the map for easy debugging of drivers that return nonstandard names
             */
            if (!foundMetaDataDescriptor) {
                try {
                    values.put(columnName, resultSet.getObject(i));
                } catch (Exception e) {
                    values.put(columnName, resultSet.getString(i));
                }
            }
        }
        for (MetaDataColumnDescriptor metaDataColumnDescriptor : columnDescriptors) {
            if (!processed.contains(metaDataColumnDescriptor.getName())) {
                values.put(metaDataColumnDescriptor.getName(),
                        metaDataColumnDescriptor.readColumn(resultSet));
            }
        }
        return values;
    }

    protected void determineAutoIncrementFromResultSetMetaData(Connection conn, Table table,
            final Column columnsToCheck[]) throws SQLException {
        determineAutoIncrementFromResultSetMetaData(conn, table, columnsToCheck, ".");
    }

    /*
     * Helper method that determines the auto increment status for the given columns via the {@link ResultSetMetaData#isAutoIncrement(int)} method.
     * 
     * Fix problems following problems: 1) identifiers that use keywords 2) different catalog and schema 3) different catalog separator character *
     * 
     * @param table The table
     * 
     * @param columnsToCheck The columns to check (e.g. the primary key columns)
     */
    protected void determineAutoIncrementFromResultSetMetaData(Connection conn, Table table,
            final Column columnsToCheck[], String catalogSeparator) throws SQLException {
        StringBuilder query = new StringBuilder();
        try {
            if (columnsToCheck == null || columnsToCheck.length == 0) {
                return;
            }
            query.append("SELECT ");
            for (int idx = 0; idx < columnsToCheck.length; idx++) {
                if (idx > 0) {
                    query.append(",");
                }
                query.append("t.");
                appendColumn(query, columnsToCheck[idx].getName());
            }
            query.append(" FROM ");
            if (table.getCatalog() != null && !table.getCatalog().trim().equals("")) {
                appendIdentifier(query, table.getCatalog());
                query.append(catalogSeparator);
            }
            if (table.getSchema() != null && !table.getSchema().trim().equals("")) {
                appendIdentifier(query, table.getSchema()).append(".");
            }
            appendIdentifier(query, table.getName()).append(" t " + getWithNoLockHint() + " WHERE 1 = 0");
            Statement stmt = null;
            try {
                stmt = conn.createStatement();
                if (log.isDebugEnabled()) {
                    log.debug(
                            "Running the following query to get metadata about whether a column is an auto increment column: \n{}",
                            query);
                }
                ResultSet rs = null;
                try {
                    rs = stmt.executeQuery(query.toString());
                    ResultSetMetaData rsMetaData = rs.getMetaData();
                    for (int idx = 0; idx < columnsToCheck.length; idx++) {
                        if (log.isDebugEnabled()) {
                            log.debug(columnsToCheck[idx] + " is auto increment? "
                                    + rsMetaData.isAutoIncrement(idx + 1));
                        }
                        if (rsMetaData.isAutoIncrement(idx + 1)) {
                            columnsToCheck[idx].setAutoIncrement(true);
                        }
                    }
                } finally {
                    close(rs);
                }
            } finally {
                close(stmt);
            }
        } catch (SQLException ex) {
            StringBuilder msg = new StringBuilder(
                    "Failed to determine auto increment columns using this query: '" + query
                            + "'.  This is probably not harmful, but should be fixed.  ");
            msg.append("\n");
            msg.append(table);
            if (columnsToCheck != null) {
                for (Column col : columnsToCheck) {
                    msg.append("\n");
                    msg.append(col);
                }
            }
            log.warn(msg.toString(), ex);
        }
    }

    protected String getWithNoLockHint() {
        return "";
    }

    protected StringBuilder appendIdentifier(StringBuilder query, String identifier) {
        if (getPlatform().getDdlBuilder().isDelimitedIdentifierModeOn()) {
            query.append(getPlatformInfo().getDelimiterToken());
        }
        query.append(SqlUtils.sanitizeIdentifier(identifier));
        if (getPlatform().getDdlBuilder().isDelimitedIdentifierModeOn()) {
            query.append(getPlatformInfo().getDelimiterToken());
        }
        return query;
    }

    /*
     * Allow subclasses to override column delimiters
     */
    protected StringBuilder appendColumn(StringBuilder query, String identifier) {
        return appendIdentifier(query, identifier);
    }

    /*
     * Replaces a specific character sequence in the given text with the character sequence whose escaped version it is.
     * 
     * @param text The text
     * 
     * @param unescaped The unescaped string, e.g. "'"
     * 
     * @param escaped The escaped version, e.g. "''"
     * 
     * @return The resulting text
     */
    protected String unescape(String text, String unescaped, String escaped) {
        // we need special handling if the single quote is escaped via a double
        // single quote
        if (text != null && !"''".equals(text)) {
            if (escaped.equals("''")) {
                if ((text.length() > 2) && text.startsWith("'") && text.endsWith("'")) {
                    text = "'"
                            + Strings.CS.replace(text.substring(1, text.length() - 1),
                                    escaped, unescaped) + "'";
                } else {
                    text = Strings.CS.replace(text, escaped, unescaped);
                }
            } else {
                text = Strings.CS.replace(text, escaped, unescaped);
            }
        }
        return text;
    }

    @Override
    public List<String> getRelationTypes() {
        JdbcSqlTemplate sqlTemplate = (JdbcSqlTemplate) platform.getSqlTemplateDirty();
        return sqlTemplate.execute(new IConnectionCallback<List<String>>() {
            @Override
            public List<String> execute(Connection connection) throws SQLException {
                ArrayList<String> types = new ArrayList<String>();
                DatabaseMetaData meta = connection.getMetaData();
                ResultSet rs = null;
                try {
                    rs = meta.getTableTypes();
                    while (rs.next()) {
                        types.add(rs.getString(1));
                    }
                    return types;
                } finally {
                    JdbcSqlTemplate.close(rs);
                }
            }
        });
    }

    @Override
    public List<String> getCatalogNames() {
        JdbcSqlTemplate sqlTemplate = (JdbcSqlTemplate) platform.getSqlTemplateDirty();
        return sqlTemplate.execute(new IConnectionCallback<List<String>>() {
            @Override
            public List<String> execute(Connection connection) throws SQLException {
                ArrayList<String> catalogs = new ArrayList<String>();
                DatabaseMetaData meta = connection.getMetaData();
                ResultSet rs = null;
                try {
                    rs = meta.getCatalogs();
                    while (rs.next()) {
                        String catalog = rs.getString(1);
                        if (catalog != null) {
                            catalogs.add(catalog);
                        }
                    }
                    return catalogs;
                } finally {
                    JdbcSqlTemplate.close(rs);
                }
            }
        });
    }

    @Override
    public List<String> getSchemaNames(final String catalog) {
        JdbcSqlTemplate sqlTemplate = (JdbcSqlTemplate) platform.getSqlTemplateDirty();
        return sqlTemplate.execute(new IConnectionCallback<List<String>>() {
            @Override
            public List<String> execute(Connection connection) throws SQLException {
                IConnectionHandler connectionHandler = getConnectionHandler(catalog);
                if (connectionHandler != null) {
                    connectionHandler.before(connection);
                }
                DatabaseMetaData meta = connection.getMetaData();
                ResultSet rs = null;
                try {
                    try {
                        rs = meta.getSchemas();
                        return processSchemaResultSet(rs, catalog);
                    } catch (SQLException e) {
                        close(rs);
                        rs = null;
                        rs = getSchemasHandleException(connection, meta, "", null);
                        return processSchemaResultSet(rs, catalog);
                    }
                } finally {
                    if (connectionHandler != null) {
                        connectionHandler.after(connection);
                    }
                    close(rs);
                }
            }
        });
    }

    protected ArrayList<String> processSchemaResultSet(ResultSet rs, String catalog) throws SQLException {
        ArrayList<String> schemas = new ArrayList<String>();
        while (rs.next()) {
            int columnCount = rs.getMetaData().getColumnCount();
            String schema = rs.getString(1);
            String schemaCatalog = null;
            if (columnCount > 1) {
                schemaCatalog = rs.getString(2);
            }
            if ((StringUtils.isBlank(schemaCatalog) || StringUtils.isBlank(catalog)) && !schemas.contains(schema)) {
                schemas.add(schema);
            } else if (StringUtils.isNotBlank(schemaCatalog)
                    && schemaCatalog.equals(catalog)) {
                schemas.add(schema);
            }
        }
        return schemas;
    }

    protected ResultSet getSchemasHandleException(Connection connection, DatabaseMetaData meta, String catalog, String schemaPattern) throws SQLException {
        return meta.getSchemas(catalog, schemaPattern);
    }

    protected IConnectionHandler getConnectionHandler(String catalog) {
        return null;
    }

    @Override
    public List<String> getRelationNames(final String catalog, final String schema,
            final String[] relationTypes) {
        return objectDefinitionCache.getRelationNames(new CatalogSchema(catalog, schema), relationTypes);
    }

    @Override
    public List<String> getViewNames(final String catalog, final String schema) {
        return objectDefinitionCache.getRelationNames(new CatalogSchema(catalog, schema), new String[] { "VIEW" });
    }

    public List<String> getRelationNamesFromDatabase(final String catalog, final String schema,
            final String[] tableTypes) {
        JdbcSqlTemplate sqlTemplate = (JdbcSqlTemplate) platform.getSqlTemplateDirty();
        List<String> list = sqlTemplate.execute(new IConnectionCallback<List<String>>() {
            @Override
            public List<String> execute(Connection connection) throws SQLException {
                ArrayList<String> list = new ArrayList<String>();
                DatabaseMetaData meta = connection.getMetaData();
                ResultSet rs = null;
                try {
                    rs = meta.getTables(catalog, schema, getDefaultTablePattern(), tableTypes);
                    while (rs.next()) {
                        String tableName = rs.getString("TABLE_NAME");
                        if (tableName == null) {
                            tableName = rs.getString("NAME");
                        }
                        list.add(tableName);
                    }
                    return list;
                } finally {
                    close(rs);
                }
            }
        });
        return list;
    }

    public void clearRelationNameCache() {
        objectDefinitionCache.clearRelationNameCache();
    }

    @Override
    public List<String> getColumnNames(final String catalog, final String schema, final String relationName) {
        JdbcSqlTemplate sqlTemplate = (JdbcSqlTemplate) platform.getSqlTemplateDirty();
        return sqlTemplate.execute(new IConnectionCallback<List<String>>() {
            @Override
            public List<String> execute(Connection connection) throws SQLException {
                ArrayList<String> list = new ArrayList<String>();
                DatabaseMetaData meta = connection.getMetaData();
                ResultSet rs = null;
                try {
                    rs = meta.getColumns(catalog, schema, relationName, null);
                    while (rs.next()) {
                        String tableName = rs.getString(getName("COLUMN_NAME"));
                        list.add(tableName);
                    }
                    return list;
                } finally {
                    close(rs);
                }
            }
        });
    }

    public List<String> getListOfTriggers() {
        return new ArrayList<String>();
    }

    @Override
    public Trigger getTriggerFor(Table table, String triggerName) {
        Trigger trigger = null;
        List<Trigger> triggers = getTriggers(table.getCatalog(), table.getSchema(), table.getName());
        for (Trigger t : triggers) {
            if (t.getName().equalsIgnoreCase(triggerName)) {
                trigger = t;
                break;
            }
        }
        return trigger;
    }

    @Override
    public Collection<ForeignKey> getExportedKeys(Table table) {
        try {
            JdbcSqlTemplate sqlTemplate = (JdbcSqlTemplate) platform.getSqlTemplateDirty();
            return sqlTemplate.execute(new IConnectionCallback<Collection<ForeignKey>>() {
                @Override
                public Collection<ForeignKey> execute(Connection connection) throws SQLException {
                    DatabaseMetaDataWrapper metaData = new DatabaseMetaDataWrapper();
                    metaData.setMetaData(connection.getMetaData());
                    metaData.setCatalog(table.getCatalog());
                    metaData.setSchemaPattern(table.getSchema());
                    metaData.setRelationTypes(null);
                    return readExportedKeys(connection, metaData, table.getName());
                }
            });
        } catch (SqlException e) {
            if (e.getMessage() != null && Strings.CI.contains(e.getMessage(), "does not exist")) {
                return null;
            } else {
                log.error("Failed to get metadata for {}, because {} {}", table.getFullyQualifiedName(), e.getClass().getName(), e.getMessage());
                throw e;
            }
        }
    }

    @Override
    public Collection<ForeignKey> getForeignKeys(String catalog, String schema, String tableName) {
        try {
            JdbcSqlTemplate sqlTemplate = (JdbcSqlTemplate) platform.getSqlTemplateDirty();
            return sqlTemplate.execute(new IConnectionCallback<Collection<ForeignKey>>() {
                @Override
                public Collection<ForeignKey> execute(Connection connection) throws SQLException {
                    DatabaseMetaDataWrapper metaData = new DatabaseMetaDataWrapper();
                    metaData.setMetaData(connection.getMetaData());
                    metaData.setCatalog(catalog);
                    metaData.setSchemaPattern(schema);
                    metaData.setRelationTypes(null);
                    return readForeignKeys(connection, metaData, tableName);
                }
            });
        } catch (SqlException e) {
            if (e.getMessage() != null && Strings.CI.contains(e.getMessage(), "does not exist")) {
                return null;
            } else {
                log.error("Failed to get metadata for {}, because {} {}",
                        SchemaObject.getFullyQualifiedName(catalog, schema, tableName), e.getClass().getName(), e.getMessage());
                throw e;
            }
        }
    }

    @Override
    public List<TableRow> getExportedForeignTableRows(ISqlTransaction transaction, List<TableRow> tableRows, Set<TableRow> visited, BinaryEncoding encoding) {
        List<TableRow> fkDepList = new ArrayList<TableRow>();
        for (TableRow tableRow : tableRows) {
            if (visited.add(tableRow)) {
                Collection<ForeignKey> exportedKeys = getExportedKeys(tableRow.getTable());
                if (exportedKeys != null) {
                    for (ForeignKey fk : exportedKeys) {
                        Table foreignTable = lookupForeignTable(platform, fk, false);
                        if (foreignTable != null) {
                            // Get the column names used by the foreign table and the values to bind to them from the primary table
                            Row selectRow = new Row(fk.getReferenceCount());
                            String referenceColumnName = null;
                            boolean[] nullValues = new boolean[fk.getReferenceCount()];
                            List<Column> fkColumns = new ArrayList<Column>();
                            int index = 0;
                            for (Reference ref : fk.getReferences()) {
                                Column foreignColumn = foreignTable.findColumn(ref.getForeignColumnName());
                                referenceColumnName = ref.getLocalColumnName();
                                Object value = tableRow.getRow().get(referenceColumnName);
                                nullValues[index++] = value == null;
                                selectRow.put(foreignColumn.getName(), value);
                                fkColumns.add(foreignColumn);
                            }
                            if (!isAllNullValues(nullValues)) {
                                // Query rows in foreign table that reference the row in the primary table
                                Column[] keyColumns = fkColumns.toArray(new Column[0]);
                                DmlStatement selectSt = platform.createDmlStatement(DmlType.SELECT, foreignTable.getCatalog(),
                                        foreignTable.getSchema(), foreignTable.getName(), keyColumns,
                                        foreignTable.getColumns(), nullValues, null);
                                List<Row> rows = transaction.query(selectSt.getSql(), new RowMapper(), selectRow.toArray(), selectSt.getTypes());
                                if (rows != null) {
                                    for (Row row : rows) {
                                        DmlStatement whereSt = null;
                                        String whereSql = null;
                                        if (foreignTable.getPrimaryKeyColumns() == null || foreignTable.getPrimaryKeyColumns().length == 0) {
                                            // No primary keys, create a where clause using the foreign key columns
                                            whereSt = platform.createDmlStatement(DmlType.WHERE, foreignTable.getCatalog(),
                                                    foreignTable.getSchema(), foreignTable.getName(), keyColumns,
                                                    foreignTable.getColumns(), nullValues, null);
                                            whereSql = whereSt.buildDynamicSql(BinaryEncoding.HEX, row, false, true,
                                                    keyColumns).substring(6);
                                        } else {
                                            // Return a TableRow with a where statement that can access this foreign table row by its primary key
                                            whereSt = platform.createDmlStatement(DmlType.WHERE, foreignTable.getCatalog(),
                                                    foreignTable.getSchema(), foreignTable.getName(), foreignTable.getPrimaryKeyColumns(),
                                                    foreignTable.getColumns(), nullValues, null);
                                            whereSql = whereSt.buildDynamicSql(BinaryEncoding.HEX, row, false, true,
                                                    foreignTable.getPrimaryKeyColumns()).substring(6);
                                        }
                                        String delimiter = platform.getDatabaseInfo().getSqlCommandDelimiter();
                                        if (delimiter != null && delimiter.length() > 0) {
                                            whereSql = whereSql.substring(0, whereSql.length() - delimiter.length());
                                        }
                                        TableRow foreignTableRow = new TableRow(foreignTable, row, whereSql, referenceColumnName, fk.getName());
                                        fkDepList.add(foreignTableRow);
                                        log.debug("Add foreign table reference '{}' whereSql='{}'", foreignTable.getName(), LogData.text(whereSql));
                                    }
                                }
                            } else {
                                log.debug("The foreign table reference was null for {}", foreignTable.getName());
                            }
                        } else {
                            log.debug("Foreign table '{}' not found for foreign key '{}'", fk.getForeignTableName(), fk.getName());
                        }
                        if (fkDepList.size() > 0) {
                            fkDepList.addAll(getExportedForeignTableRows(transaction, fkDepList, visited, encoding));
                        }
                    }
                }
            }
        }
        return fkDepList;
    }

    @Override
    public List<TableRow> getImportedForeignTableRows(List<TableRow> tableRows, Set<TableRow> visited, BinaryEncoding encoding) {
        return getImportedForeignTableRows(tableRows, visited, encoding, 1, 250);
    }

    protected List<TableRow> getImportedForeignTableRows(List<TableRow> tableRows, Set<TableRow> visited, BinaryEncoding encoding, int depth, int maxDepth) {
        List<TableRow> fkDepList = new ArrayList<TableRow>();
        for (TableRow tableRow : tableRows) {
            if (visited.add(tableRow)) {
                for (ForeignKey fk : tableRow.getTable().getForeignKeys()) {
                    Table foreignTable = lookupForeignTable(platform, fk, true);
                    if (foreignTable != null) {
                        Row whereRow = new Row(fk.getReferenceCount());
                        String referenceColumnName = null;
                        boolean[] nullValues = new boolean[fk.getReferenceCount()];
                        int index = 0;
                        for (Reference ref : fk.getReferences()) {
                            Column foreignColumn = foreignTable.findColumn(ref.getForeignColumnName());
                            referenceColumnName = ref.getLocalColumnName();
                            Object value = tableRow.getRow().get(referenceColumnName);
                            nullValues[index++] = value == null;
                            whereRow.put(foreignColumn.getName(), value);
                            foreignColumn.setPrimaryKey(true);
                        }
                        if (!isAllNullValues(nullValues)) {
                            DmlStatement whereSt = platform.createDmlStatement(DmlType.WHERE, foreignTable.getCatalog(),
                                    foreignTable.getSchema(), foreignTable.getName(), foreignTable.getPrimaryKeyColumns(),
                                    foreignTable.getColumns(), nullValues, null);
                            String whereSql = whereSt.buildDynamicSql(BinaryEncoding.HEX, whereRow, false, true,
                                    foreignTable.getPrimaryKeyColumns()).substring(6);
                            String delimiter = platform.getDatabaseInfo().getSqlCommandDelimiter();
                            if (delimiter != null && delimiter.length() > 0) {
                                whereSql = whereSql.substring(0, whereSql.length() - delimiter.length());
                            }
                            Row foreignRow = new Row(foreignTable.getColumnCount());
                            DmlStatement selectSt = platform.createDmlStatement(DmlType.SELECT, foreignTable, null);
                            Object[] keys = whereRow.toArray(foreignTable.getPrimaryKeyColumnNames());
                            Map<String, Object> values = platform.getSqlTemplateDirty().queryForMap(selectSt.getSql(), keys);
                            if (values == null) {
                                log.info("Unable to find missing foreign key data for table '{}', parent data not found.  Using sql='{}' with keys '{}'",
                                        foreignTable.getName(), selectSt.getSql(), LogData.values(keys));
                            } else {
                                foreignRow.putAll(values);
                            }
                            TableRow foreignTableRow = new TableRow(foreignTable, foreignRow, whereSql, referenceColumnName, fk.getName());
                            if (!fkDepList.contains(foreignTableRow)) {
                                fkDepList.add(foreignTableRow);
                            }
                            log.debug("Add foreign table reference '{}' whereSql='{}'", foreignTable.getName(), LogData.text(whereSql));
                        } else {
                            log.info("The foreign table reference was null for {}", foreignTable.getName());
                        }
                    } else {
                        log.warn("Foreign table '{}' not found for foreign key '{}'", fk.getForeignTableName(), fk.getName());
                    }
                }
            }
        }
        if (fkDepList.size() > 0) {
            if (depth < maxDepth) {
                fkDepList.addAll(getImportedForeignTableRows(fkDepList, visited, encoding, depth + 1, maxDepth));
            } else {
                log.warn("Reached max depth reading imported foreign table rows");
            }
        }
        return fkDepList;
    }

    private Table lookupForeignTable(IDatabasePlatform platform, ForeignKey fk, boolean clearPrimaryKeys) {
        Table foreignTable = null;
        Table table = null;
        if (platform.getRelationFromCache(fk.getForeignTableCatalog(), fk.getForeignTableSchema(), fk.getForeignTableName(), false) instanceof Table t) {
            table = t;
        }
        if (table == null) {
            table = fk.getForeignTable();
            if (table == null && platform.getRelationFromCache(fk.getForeignTableName(), false) instanceof Table t) {
                table = t;
            }
        }
        if (table != null) {
            foreignTable = table.copy();
            if (clearPrimaryKeys) {
                for (Column column : foreignTable.getColumns()) {
                    column.setPrimaryKey(false);
                }
            }
        }
        return foreignTable;
    }

    private boolean isAllNullValues(boolean[] nullValues) {
        boolean allNullValues = true;
        for (boolean b : nullValues) {
            if (!b) {
                allNullValues = false;
                break;
            }
        }
        return allNullValues;
    }

    protected void resetColumnSize(Column column, String size) {
        column.setSize(size);
        PlatformColumn platformColumn = column.findPlatformColumn(platform.getName());
        if (platformColumn != null) {
            platformColumn.setSize(column.getSizeAsInt());
            if (size != null && size.indexOf(",") != -1) {
                platformColumn.setDecimalDigits(column.getScale());
            } else {
                platformColumn.setDecimalDigits(-1);
            }
        }
    }

    protected void adjustColumnSize(Column column, int amount) {
        adjustColumnSize(column, amount, 0);
    }

    protected void adjustColumnSize(Column column, int amount, int maxSize) {
        int size = column.getSizeAsInt() + amount;
        if (size < 0) {
            size = 0;
        } else if (maxSize > 0 && size > maxSize) {
            size = maxSize;
        }
        resetColumnSize(column, String.valueOf(size));
    }

    protected void removeColumnSize(Column column) {
        column.setSize(null);
        removePlatformColumnSize(column);
    }

    protected void removePlatformColumnSize(Column column) {
        PlatformColumn platformColumn = column.findPlatformColumn(platform.getName());
        if (platformColumn != null) {
            platformColumn.setSize(-1);
            platformColumn.setDecimalDigits(-1);
        }
    }
}
