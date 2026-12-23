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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jumpmind.db.io.DatabaseXmlParseException;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.exception.IoException;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.service.IParameterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SymmetricSchemaLoaderTest {
    private static final String EXTRA_RESOURCE = "/extra.xml";
    private IDatabasePlatform platform;
    private IParameterService parameterService;
    private SymmetricSchemaLoader loader;

    @BeforeEach
    void setUp() {
        platform = mock(IDatabasePlatform.class);
        parameterService = mock(IParameterService.class);
        when(parameterService.getTablePrefix()).thenReturn("sym");
        loader = new SymmetricSchemaLoader(platform, parameterService);
    }

    @Test
    void testLoadMergesSymmetricAndConsoleSchemas() {
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE, true)).thenReturn(databaseOf("a"));
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE, true)).thenReturn(databaseOf("b"));
        Database database = loader.load();
        assertEquals(2, database.getTableCount());
        assertNotNull(database.findTable("a"));
        assertNotNull(database.findTable("b"));
    }

    @Test
    void testLoadSkipsMissingConsoleSchema() {
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE, true)).thenReturn(databaseOf("a"));
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE, true)).thenThrow(new IoException("missing"));
        Database database = loader.load();
        assertEquals(1, database.getTableCount());
    }

    @Test
    void testLoadFailsOnMissingSymmetricSchema() {
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE, true))
                .thenThrow(new IoException("missing"));
        SymmetricSchemaLoader schemaLoader = new SymmetricSchemaLoader(platform, parameterService);
        assertThrows(IoException.class, schemaLoader::load);
    }

    @Test
    void testLoadFailsOnUnparsableConsoleSchema() {
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE, true)).thenReturn(databaseOf("a"));
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE, true))
                .thenThrow(new DatabaseXmlParseException("bad xml"));
        assertThrows(DatabaseXmlParseException.class, loader::load);
    }

    @Test
    void testLoadSkipsMissingExtraTables() {
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(EXTRA_RESOURCE);
        when(platform.readDatabaseFromXml(anyString(), eq(true))).thenReturn(new Database());
        when(platform.readDatabaseFromXml(EXTRA_RESOURCE, true)).thenThrow(new IoException("missing"));
        assertEquals(0, loader.load().getTableCount());
    }

    @Test
    void testLoadSkipsExtraTablesWhenParameterBlank() {
        when(platform.readDatabaseFromXml(anyString(), eq(true))).thenReturn(new Database());
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(" ");
        assertEquals(0, loader.load().getTableCount());
        verify(platform, never()).readDatabaseFromXml(" ", true);
    }

    @Test
    void testLoadSkipsInvalidExtraTables() {
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(EXTRA_RESOURCE);
        when(platform.readDatabaseFromXml(anyString(), eq(true))).thenReturn(new Database());
        when(platform.readDatabaseFromXml(EXTRA_RESOURCE, true)).thenThrow(new DatabaseXmlParseException("bad xml"));
        assertEquals(0, loader.load().getTableCount());
    }

    @Test
    void testLoadPrefixesBaseTablesButNotExtraTables() {
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE, true)).thenReturn(databaseOf("a"));
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE, true)).thenReturn(new Database());
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(EXTRA_RESOURCE);
        when(platform.readDatabaseFromXml(EXTRA_RESOURCE, true)).thenReturn(databaseOf("extra"));
        List<String> prefixedTableNames = new ArrayList<>();
        doAnswer(invocation -> {
            Database database = invocation.getArgument(1);
            Arrays.stream(database.getTables()).forEach(table -> prefixedTableNames.add(table.getName()));
            return null;
        }).when(platform).prefixDatabase(eq("sym"), any());
        Database database = loader.load();
        assertEquals(2, database.getTableCount());
        assertNotNull(database.findTable("extra"));
        assertEquals(List.of("a"), prefixedTableNames);
    }

    private Database databaseOf(String tableName) {
        Database database = new Database();
        database.addTable(new Table(tableName));
        return database;
    }

    @Test
    void testLoadWithoutParameterServiceLeavesTablesUnprefixed() {
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE, true)).thenReturn(databaseOf("a"));
        when(platform.readDatabaseFromXml(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE, true)).thenReturn(new Database());
        Database database = new SymmetricSchemaLoader(platform).load();
        assertEquals("a", database.getTable(0).getName());
        verify(platform, never()).prefixDatabase(any(), any());
    }
}
