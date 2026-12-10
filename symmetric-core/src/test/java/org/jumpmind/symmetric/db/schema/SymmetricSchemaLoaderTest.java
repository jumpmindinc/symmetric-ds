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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
    void testLoadBaseMergesSymmetricAndConsoleSchemas() {
        when(platform.readDatabaseFromXml(eq(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE), eq(true))).thenReturn(databaseOf("a"));
        when(platform.readDatabaseFromXml(eq(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE), eq(true))).thenReturn(databaseOf("b"));
        Database database = loader.loadBase();
        assertEquals(2, database.getTableCount());
        assertNotNull(database.findTable("a"));
        assertNotNull(database.findTable("b"));
    }

    @Test
    void testLoadBaseSkipsMissingConsoleSchema() {
        when(platform.readDatabaseFromXml(eq(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE), eq(true))).thenReturn(databaseOf("a"));
        when(platform.readDatabaseFromXml(eq(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE), eq(true))).thenThrow(new IoException("missing"));
        Database database = loader.loadBase();
        assertEquals(1, database.getTableCount());
    }

    @Test
    void testLoadExtraIsEmptyWhenParameterBlank() {
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(" ");
        assertEquals(0, loader.loadExtra().getTableCount());
    }

    @Test
    void testLoadExtraIsEmptyWhenResourceIsInvalid() {
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(EXTRA_RESOURCE);
        when(platform.readDatabaseFromXml(anyString(), eq(true))).thenThrow(new IllegalStateException("bad xml"));
        assertEquals(0, loader.loadExtra().getTableCount());
    }

    @Test
    void testLoadPrefixesBaseTablesButNotExtraTables() {
        when(platform.readDatabaseFromXml(eq(SymmetricSchemaLoader.SYMMETRIC_SCHEMA_RESOURCE), eq(true))).thenReturn(databaseOf("a"));
        when(platform.readDatabaseFromXml(eq(SymmetricSchemaLoader.CONSOLE_SCHEMA_RESOURCE), eq(true))).thenReturn(new Database());
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn(EXTRA_RESOURCE);
        when(platform.readDatabaseFromXml(eq(EXTRA_RESOURCE), eq(true))).thenReturn(databaseOf("extra"));
        Database database = loader.load();
        assertEquals(2, database.getTableCount());
        assertNotNull(database.findTable("extra"));
        verify(platform).prefixDatabase(eq("sym"), argThat(base -> base.findTable("a") != null && base.findTable("extra") == null));
    }

    private Database databaseOf(String tableName) {
        Database database = new Database();
        database.addTable(new Table(tableName));
        return database;
    }
}
