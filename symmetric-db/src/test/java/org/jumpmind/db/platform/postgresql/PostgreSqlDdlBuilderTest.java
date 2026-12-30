package org.jumpmind.db.platform.postgresql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Types;
import java.util.List;
import java.util.stream.Stream;

import org.jumpmind.db.alter.ColumnSizeChange;
import org.jumpmind.db.alter.IModelChange;
import org.jumpmind.db.alter.ModelComparator;
import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.ColumnTypes;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.TypeMap;
import org.jumpmind.db.model.IIndex;
import org.jumpmind.db.model.IndexColumn;
import org.jumpmind.db.model.NonUniqueIndex;
import org.jumpmind.db.model.PlatformColumn;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.model.UniqueIndex;
import org.jumpmind.db.platform.DatabaseNamesConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

public class PostgreSqlDdlBuilderTest {
    @Test
    void testWriteExternalIndexCreate() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        StringBuilder ddl = new StringBuilder();
        Table table = new Table("test_table");
        IndexColumn column1 = new IndexColumn("test_column1");
        IIndex index = new UniqueIndex("test_index");
        index.addColumn(column1);
        ddlBuilder.writeExternalIndexCreate(table, index, ddl);
        String expectedDdl = "CREATE UNIQUE INDEX \"test_index\" ON \"test_table\" (\"test_column1\")";
        assertEquals(expectedDdl, ddl.toString().trim());
    }

    @Test
    void testWriteExternalIndexCreateWithInclude() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        StringBuilder ddl = new StringBuilder();
        Table table = new Table("test_table");
        IndexColumn column1 = new IndexColumn("test_column1");
        IndexColumn column2 = new IndexColumn("test_column2");
        IIndex index = new UniqueIndex("test_index");
        index.addColumn(column1);
        index.addIncludedColumn(column2);
        ddlBuilder.writeExternalIndexCreate(table, index, ddl);
        String expectedDdl = "CREATE UNIQUE INDEX \"test_index\" ON \"test_table\" (\"test_column1\") INCLUDE (\"test_column2\")";
        assertEquals(expectedDdl, ddl.toString().trim());
    }

    @Test
    void testWriteGeneratedColumn_persisted_emitsStoredKeyword() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        ddlBuilder.getDatabaseInfo().setGeneratedColumnsSupported(true);
        String sql = ddlBuilder.createTable(buildTableWithComputedColumn(true));
        assertTrue(sql.contains("GENERATED ALWAYS AS"));
        assertTrue(sql.contains("STORED"));
        assertFalse(sql.contains("VIRTUAL"));
    }

    @Test
    void testWriteGeneratedColumn_nonPersisted_emitsVirtualKeyword_whenTargetSupportsNonPersisted() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        ddlBuilder.getDatabaseInfo().setGeneratedColumnsSupported(true);
        ddlBuilder.getDatabaseInfo().setNonPersistedGeneratedColumnsSupported(true);
        String sql = ddlBuilder.createTable(buildTableWithComputedColumn(false));
        assertTrue(sql.contains("VIRTUAL"));
        assertFalse(sql.contains("STORED"));
    }

    @Test
    void testWriteGeneratedColumn_nonPersisted_fallsBackToStored_whenTargetLacksNonPersistedSupport() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        ddlBuilder.getDatabaseInfo().setGeneratedColumnsSupported(true);
        ddlBuilder.getDatabaseInfo().setNonPersistedGeneratedColumnsSupported(false);
        String sql = ddlBuilder.createTable(buildTableWithComputedColumn(false));
        assertTrue(sql.contains("STORED"));
        assertFalse(sql.contains("VIRTUAL"));
    }

    @Test
    void testWriteGeneratedColumn_indexRetained_whenPersistedGeneratedColumnsSupported() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        ddlBuilder.getDatabaseInfo().setGeneratedColumnsSupported(true);
        ddlBuilder.getDatabaseInfo().setPersistedGeneratedColumnsSupported(true);
        Table table = buildTableWithComputedColumn(true);
        NonUniqueIndex index = new NonUniqueIndex("idx_computed");
        index.addColumn(new IndexColumn("total"));
        table.addIndex(index);
        String sql = ddlBuilder.createTable(table);
        assertTrue(sql.contains("idx_computed"));
    }

    @Test
    void testGetSqlType_unsizedVarcharWithPlatformColumn_keepsVarchar() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        Column column = new Column("theme", false, Types.VARCHAR, Integer.MAX_VALUE, 0);
        column.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "varchar", -1, -1, null));
        assertEquals("varchar", ddlBuilder.getSqlType(column));
    }

    @Test
    void testGetSqlType_hugeVarcharWithoutPlatformColumn_fallsBackToText() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        Column column = new Column("notes", false, Types.VARCHAR, Integer.MAX_VALUE, 0);
        assertEquals("TEXT", ddlBuilder.getSqlType(column));
    }

    @Test
    void testGetSqlType_hugePlatformColumnSize_stillUsesText() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        Column column = new Column("notes", false, Types.VARCHAR, Integer.MAX_VALUE, 0);
        column.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "varchar", Integer.MAX_VALUE, -1, null));
        assertEquals("TEXT", ddlBuilder.getSqlType(column));
    }

    @Test
    void testGetSqlType_uuidColumnMappedAsVarchar_keepsUuid() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        Column column = new Column("id", false, Types.VARCHAR, 36, 0);
        column.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "uuid", -1, -1, null));
        assertEquals("uuid", ddlBuilder.getSqlType(column));
    }

    @ParameterizedTest(name = "[{index}] source={1}({0}) target={3}({2}) => {4}")
    @MethodSource("areMappedTypesTheSameCases")
    void testAreMappedTypesTheSame(int sourceTypeCode, String sourcePlatformType,
            int targetTypeCode, String targetPlatformType, boolean expected) {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        Column sourceColumn = new Column("col", false, sourceTypeCode, 0, 0);
        if (sourcePlatformType != null) {
            sourceColumn.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, sourcePlatformType, -1, -1, null));
        }
        Column targetColumn = new Column("col", false, targetTypeCode, 0, 0);
        if (targetPlatformType != null) {
            targetColumn.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, targetPlatformType, -1, -1, null));
        }
        assertEquals(expected, ddlBuilder.areMappedTypesTheSame(sourceColumn, targetColumn));
    }

    private static Stream<Arguments> areMappedTypesTheSameCases() {
        return Stream.of(
                // same generic type code, no platform columns -> true (generic comparison alone matches)
                Arguments.of(Types.VARCHAR, null, Types.VARCHAR, null, true),
                // same generic type code even though platform types differ -> still true
                Arguments.of(Types.VARCHAR, "varchar", Types.VARCHAR, "text", true),
                // different generic type codes, but same platform type (case-insensitive) -> true
                Arguments.of(Types.LONGVARCHAR, "varchar", Types.VARCHAR, "VARCHAR", true),
                // different generic type codes, different platform type -> false
                Arguments.of(Types.LONGVARCHAR, "varchar", Types.VARCHAR, "uuid", false),
                // different generic type codes, neither side has a platform column -> false
                Arguments.of(Types.LONGVARCHAR, null, Types.VARCHAR, null, false),
                // different generic type codes, only the source has a platform column -> false
                Arguments.of(Types.LONGVARCHAR, "varchar", Types.VARCHAR, null, false),
                // different generic type codes, only the target has a platform column -> false
                Arguments.of(Types.LONGVARCHAR, null, Types.VARCHAR, "varchar", false));
    }

    private Table buildTableWithComputedColumn(boolean persisted) {
        Column idCol = new Column("id", true, Types.INTEGER, 0, 0);
        Column aCol = new Column("a", false, Types.INTEGER, 0, 0);
        Column bCol = new Column("b", false, Types.INTEGER, 0, 0);
        Column computedCol = new Column("total");
        computedCol.setMappedTypeCode(Types.INTEGER);
        computedCol.setGenerated(true);
        computedCol.setPersisted(persisted);
        computedCol.setDefaultValue("(a + b)");
        computedCol.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "INTEGER", 0, 0, null));
        return new Table("test_computed", idCol, aCol, bCol, computedCol);
    }

    @ParameterizedTest(name = "[{index}] {1} live=({2},{3}) desired=({4},{5}) => {6}")
    @MethodSource("areColumnSizesTheSameCases")
    void testAreColumnSizesTheSame(int typeCode, String platformType, String liveSize, int livePlatformSize, String desiredSize,
            int desiredPlatformSize, boolean expected) {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        Column live = new Column("c1");
        live.setMappedTypeCode(typeCode);
        live.setSize(liveSize);
        live.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, platformType, livePlatformSize, -1, null));
        Column desired = new Column("c1");
        desired.setMappedTypeCode(typeCode);
        desired.setSize(desiredSize);
        desired.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, platformType, desiredPlatformSize, -1, null));
        assertEquals(expected, ddlBuilder.areColumnSizesTheSame(live, desired));
    }

    private static Stream<Arguments> areColumnSizesTheSameCases() {
        return Stream.of(
                Arguments.of(ColumnTypes.TIMESTAMPTZ, "TIMESTAMPTZ", "6", 6, null, -1, true),
                Arguments.of(ColumnTypes.TIMESTAMPTZ, "TIMESTAMPTZ", "6", 6, "6", -1, true),
                Arguments.of(ColumnTypes.TIMESTAMPTZ, "TIMESTAMPTZ", "6", 6, null, 6, true),
                Arguments.of(ColumnTypes.TIMESTAMPTZ, "TIMESTAMPTZ", null, -1, null, 6, true),
                Arguments.of(ColumnTypes.TIMESTAMPTZ, "TIMESTAMPTZ", "6", 6, "3", -1, false),
                Arguments.of(ColumnTypes.TIMESTAMPTZ, "TIMESTAMPTZ", "6", 6, null, 3, false),
                Arguments.of(ColumnTypes.TIMESTAMPTZ, "TIMESTAMPTZ", "0", 0, null, -1, false),
                Arguments.of(Types.TIMESTAMP, "TIMESTAMP", "6", 6, null, -1, true),
                Arguments.of(Types.TIME, "TIME", "6", 6, null, -1, true),
                Arguments.of(ColumnTypes.TIMETZ, "TIMETZ", "6", 6, null, -1, true),
                Arguments.of(Types.VARCHAR, "UUID", "36", -1, "36", -1, true),
                Arguments.of(Types.VARCHAR, "VARCHAR", "2147483647", -1, "2147483647", -1, true),
                Arguments.of(Types.VARCHAR, "VARCHAR", "50", 50, "100", 100, false));
    }

    @Test
    void testCompareTables_uuidColumnReadFromBothSides_hasNoChanges() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        Column liveUid = new Column("uid");
        liveUid.setMappedTypeCode(Types.VARCHAR);
        liveUid.setSize("36");
        liveUid.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "UUID", -1, -1, null));
        Table live = new Table("item", new Column("id", true, Types.INTEGER, 10, 0), liveUid);
        Column desiredUid = new Column("uid");
        desiredUid.setMappedTypeCode(Types.VARCHAR);
        desiredUid.setSize("36");
        desiredUid.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "UUID", -1, -1, null));
        Table desired = new Table("item", new Column("id", true, Types.INTEGER, 10, 0), desiredUid);
        ModelComparator comparator = new ModelComparator(ddlBuilder, ddlBuilder.getDatabaseInfo(), false);
        assertEquals(List.of(), comparator.compareTables(new Database(), live, new Database(), desired));
    }

    @Test
    void testCompareTables_timestamptzWithoutDesiredSize_hasNoChanges() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        Column liveCreatedAt = new Column("created_at");
        liveCreatedAt.setMappedType(TypeMap.TIMESTAMPTZ);
        liveCreatedAt.setSize("6");
        liveCreatedAt.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "TIMESTAMPTZ", 6, -1, null));
        Table live = new Table("item", new Column("id", true, Types.INTEGER, 10, 0), liveCreatedAt);
        Column desiredCreatedAt = new Column("created_at");
        desiredCreatedAt.setMappedType(TypeMap.TIMESTAMPTZ);
        desiredCreatedAt.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "TIMESTAMPTZ", -1, -1, null));
        Table desired = new Table("item", new Column("id", true, Types.INTEGER, 10, 0), desiredCreatedAt);
        ModelComparator comparator = new ModelComparator(ddlBuilder, ddlBuilder.getDatabaseInfo(), false);
        assertEquals(List.of(), comparator.compareTables(new Database(), live, new Database(), desired));
    }

    @Test
    void testCompareTables_timestamptzWithSmallerDesiredSize_changesSize() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        Column liveCreatedAt = new Column("created_at");
        liveCreatedAt.setMappedType(TypeMap.TIMESTAMPTZ);
        liveCreatedAt.setSize("6");
        liveCreatedAt.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "TIMESTAMPTZ", 6, -1, null));
        Table live = new Table("item", new Column("id", true, Types.INTEGER, 10, 0), liveCreatedAt);
        Column desiredCreatedAt = new Column("created_at");
        desiredCreatedAt.setMappedType(TypeMap.TIMESTAMPTZ);
        desiredCreatedAt.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "TIMESTAMPTZ", 3, -1, null));
        Table desired = new Table("item", new Column("id", true, Types.INTEGER, 10, 0), desiredCreatedAt);
        ModelComparator comparator = new ModelComparator(ddlBuilder, ddlBuilder.getDatabaseInfo(), false);
        List<IModelChange> changes = comparator.compareTables(new Database(), live, new Database(), desired);
        assertEquals(1, changes.size());
        assertInstanceOf(ColumnSizeChange.class, changes.get(0));
    }

    @Test
    void testGetSqlType_timeZoneTypeWithSize_putsSizeBeforeTimeZoneClause() {
        PostgreSqlDdlBuilder ddlBuilder = new PostgreSqlDdlBuilder();
        Column column = new Column("created_at");
        column.setMappedType(TypeMap.TIMESTAMPTZ);
        column.addPlatformColumn(new PlatformColumn(DatabaseNamesConstants.POSTGRESQL, "TIMESTAMP WITH TIME ZONE", 6, -1, null));
        assertEquals("TIMESTAMP(6) WITH TIME ZONE", ddlBuilder.getSqlType(column));
    }

    @Test
    void testMoveSizeBeforeTimeZoneClause() {
        assertEquals("TIMESTAMP(3) WITH TIME ZONE", PostgreSqlDdlBuilder.moveSizeBeforeTimeZoneClause("TIMESTAMP WITH TIME ZONE(3)"));
        assertEquals("time(6) without time zone", PostgreSqlDdlBuilder.moveSizeBeforeTimeZoneClause("time without time zone(6)"));
        assertEquals("TIMESTAMPTZ(6)", PostgreSqlDdlBuilder.moveSizeBeforeTimeZoneClause("TIMESTAMPTZ(6)"));
        assertEquals("TIMESTAMP WITH TIME ZONE", PostgreSqlDdlBuilder.moveSizeBeforeTimeZoneClause("TIMESTAMP WITH TIME ZONE"));
    }
}
