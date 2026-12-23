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
package org.jumpmind.db.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;

import org.jumpmind.db.io.DatabaseXmlParseException;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.model.View;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.exception.IoException;
import org.junit.jupiter.api.Test;

class AbstractDbSchemaLoaderTest {
    private final IDatabasePlatform platform = mock(IDatabasePlatform.class);
    private final IDbSchemaLoader loader = new AbstractDbSchemaLoader(platform) {
        @Override
        protected List<String> getSchemaResourceNames() {
            return List.of("/first.xml", "/second.xml");
        }
    };

    private static Database databaseOf(String tableName) {
        Database database = new Database();
        database.addTable(new Table(tableName));
        return database;
    }

    private static List<String> tableNames(Database database) {
        return Arrays.stream(database.getTables()).map(Table::getName).toList();
    }

    private static Database databaseWithView(String viewName) {
        View view = new View();
        view.setName(viewName);
        Database database = new Database();
        database.addView(view);
        return database;
    }

    private static List<String> viewNames(Database database) {
        return Arrays.stream(database.getViews()).map(View::getName).toList();
    }

    @Test
    void testLoadMergesResourcesInOrder() {
        when(platform.readDatabaseFromXml("/first.xml", true)).thenReturn(databaseOf("a"));
        when(platform.readDatabaseFromXml("/second.xml", true)).thenReturn(databaseOf("b"));
        Database database = loader.load();
        assertEquals(List.of("a", "b"), tableNames(database));
    }

    @Test
    void testLoadKeepsViewsFromAllResources() {
        when(platform.readDatabaseFromXml("/first.xml", true)).thenReturn(databaseWithView("v1"));
        when(platform.readDatabaseFromXml("/second.xml", true)).thenReturn(databaseWithView("v2"));
        Database database = loader.load();
        assertEquals(List.of("v1", "v2"), viewNames(database));
    }

    @Test
    void testLoadFailsOnMissingResource() {
        when(platform.readDatabaseFromXml("/first.xml", true)).thenThrow(new IoException("missing"));
        assertThrows(IoException.class, loader::load);
    }

    @Test
    void testLoadReportsResourceNameOnParseError() {
        when(platform.readDatabaseFromXml("/first.xml", true)).thenThrow(new DatabaseXmlParseException("bad tag"));
        DatabaseXmlParseException ex = assertThrows(DatabaseXmlParseException.class, loader::load);
        assertEquals("Unable to parse schema resource /first.xml. bad tag", ex.getMessage());
    }

    @Test
    void testLoadUsesOverriddenResourceSource() {
        IDbSchemaLoader customSourceLoader = new AbstractDbSchemaLoader(platform) {
            @Override
            protected List<String> getSchemaResourceNames() {
                return List.of("custom");
            }

            @Override
            protected Database loadResource(String resourceName) {
                return databaseOf(resourceName);
            }
        };
        assertEquals(List.of("custom"), tableNames(customSourceLoader.load()));
    }
}
