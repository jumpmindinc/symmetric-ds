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
package org.jumpmind.symmetric.db.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;

import org.jumpmind.db.io.DatabaseXmlParseException;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.model.View;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.exception.IoException;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.service.IParameterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class SymmetricSchemaLoaderTest {
    private static final String EXTRA_RESOURCE = "/extra-tables.xml";
    private final IDatabasePlatform platform = mock(IDatabasePlatform.class);
    private final IParameterService parameterService = mock(IParameterService.class);

    private static Database databaseOf(String tableName) {
        Database database = new Database();
        database.addTable(new Table(tableName));
        return database;
    }

    private static List<String> tableNames(Database database) {
        return Arrays.stream(database.getTables()).map(Table::getName).toList();
    }

    @BeforeEach
    void setUp() {
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE, true)).thenReturn(databaseOf("a"));
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE, true)).thenReturn(databaseOf("b"));
    }

    @Test
    void testLoadMergesBaseSchemas() {
        Database database = new SymmetricSchemaLoader(platform, List.of()).load();
        assertEquals(List.of("a", "b"), tableNames(database));
    }

    @Test
    void testLoadWithMissingConsoleSchema() {
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE, true)).thenThrow(new IoException("missing"));
        Database database = new SymmetricSchemaLoader(platform, List.of()).load();
        assertEquals(List.of("a"), tableNames(database));
    }

    @Test
    void testLoadWithPlatformOnly() {
        Database database = new SymmetricSchemaLoader(platform).load();
        assertEquals(List.of("a", "b"), tableNames(database));
    }

    @Test
    void testLoadFailsOnMissingSymmetricSchema() {
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE, true))
                .thenThrow(new IoException("missing"));
        SymmetricSchemaLoader schemaLoader = new SymmetricSchemaLoader(platform);
        assertThrows(IoException.class, schemaLoader::load);
    }

    @Test
    void testLoadFailsOnUnparsableConsoleSchema() {
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE, true))
                .thenThrow(new DatabaseXmlParseException("bad xml"));
        SymmetricSchemaLoader loader = new SymmetricSchemaLoader(platform);
        assertThrows(DatabaseXmlParseException.class, loader::load);
    }

    @Test
    void testLoadRunsCustomizersInOrder() {
        List<IDbSchemaCustomizer> customizers = List.of(database -> database.addTable(new Table("c")),
                database -> database.addTable(new Table("d")));
        Database database = new SymmetricSchemaLoader(platform, customizers).load();
        assertEquals(List.of("a", "b", "c", "d"), tableNames(database));
    }

    @Test
    void testTablePrefixCustomizerDelegatesToPlatform() {
        Database database = new Database();
        new TablePrefixCustomizer(platform, "sym").customize(database);
        verify(platform).prefixDatabase("sym", database);
    }

    @Test
    void testAddExtraTables() {
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(EXTRA_RESOURCE);
        when(platform.readDatabaseFromXml(EXTRA_RESOURCE, true)).thenReturn(databaseOf("extra"));
        Database database = databaseOf("a");
        new AddExtraTablesCustomizer(platform, parameterService).customize(database);
        assertEquals(List.of("a", "extra"), tableNames(database));
    }

    @Test
    void testAddExtraViews() {
        View view = new View();
        view.setName("extra_view");
        Database extraDatabase = new Database();
        extraDatabase.addView(view);
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(EXTRA_RESOURCE);
        when(platform.readDatabaseFromXml(EXTRA_RESOURCE, true)).thenReturn(extraDatabase);
        Database database = databaseOf("a");
        new AddExtraTablesCustomizer(platform, parameterService).customize(database);
        assertEquals("extra_view", database.getViews()[0].getName());
    }

    @ParameterizedTest
    @NullAndEmptySource
    void testAddExtraTablesWithoutResource(String resourceName) {
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(resourceName);
        Database database = databaseOf("a");
        new AddExtraTablesCustomizer(platform, parameterService).customize(database);
        assertEquals(List.of("a"), tableNames(database));
    }

    @ParameterizedTest
    @ValueSource(classes = { IoException.class, DatabaseXmlParseException.class })
    void testAddExtraTablesSkipsUnreadableResource(Class<? extends IoException> exceptionClass) {
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(EXTRA_RESOURCE);
        when(platform.readDatabaseFromXml(EXTRA_RESOURCE, true)).thenThrow(mock(exceptionClass));
        Database database = databaseOf("a");
        new AddExtraTablesCustomizer(platform, parameterService).customize(database);
        assertEquals(List.of("a"), tableNames(database));
    }
}
