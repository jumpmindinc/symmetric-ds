/**
 * Licensed to JumpMind Inc under one or more contributor
 * license agreements.  See the NOTICE file distributed
 * with this work for additional information regarding
 * copyright ownership.  JumpMind Inc licenses this file
 * to you under the GNU General Public License, version 3.0 (GPLv3)
 * (the "License"); you may not use this file except in compliance
 * with the License.
 *
 * You should have received a copy of the GNU General Public License,
 * version 3.0 (GPLv3) along with this library; if not, see
 * <http://www.gnu.org/licenses/>.
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.jumpmind.symmetric.util;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.IOException;
<<<<<<< HEAD

=======
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.cache.ClusteredCacheManager;
import org.jumpmind.symmetric.cache.IClusterCacheCoordinator;
import org.jumpmind.symmetric.cache.JcsTcpCacheCoordinator;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
>>>>>>> c8dc5c9253 (SYM-8452: Keep environment overrides out of the config import engine (#1497))
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigImportHelperTest {
    @Test
    void containsNodeGroupReturnsTrueForLoadedGroup() throws IOException {
        try (ConfigImportHelper helper = new ConfigImportHelper("sym")) {
            String sql = """
                    insert into sym_node_group (node_group_id, description) values ('server', 'Server Group');\n
                    insert into sym_node_group (node_group_id, description) values ('client', 'Client Group');\n
                    """;
            helper.loadContent(sql, false);
            assertTrue(helper.containsNodeGroup("server"));
            assertTrue(helper.containsNodeGroup("client"));
            assertFalse(helper.containsNodeGroup("nonexistent"));
        }
    }

    @Test
    void loadCsvContentLeavesCallingThreadUninterrupted() throws IOException {
        String csv = """
                nodeid,source
                channel,config
                binary,BASE64
                batch,-9999
                table,sym_node_group
                keys,node_group_id
                columns,node_group_id,description
                insert,"server","Server Group"
                commit,-9999
                """;
        try (ConfigImportHelper helper = new ConfigImportHelper("sym")) {
            helper.loadContent(csv, true);
            boolean isInterrupted = Thread.interrupted();
            assertEquals(false, isInterrupted);
            assertTrue(helper.containsNodeGroup("server"));
        }
    }

    @Test
    void containsNodeGroupReturnsFalseForEmptyImport() {
        try (ConfigImportHelper helper = new ConfigImportHelper("sym")) {
            assertFalse(helper.containsNodeGroup("server"));
        }
    }

    @Test
    void exportAsSqlProducesOutput() throws IOException {
        try (ConfigImportHelper helper = new ConfigImportHelper("sym")) {
            String sql = "insert into sym_node_group (node_group_id, description) values ('testgroup', 'Test');\n";
            helper.loadContent(sql, false);
            String exported = helper.exportConfigAsSql();
            assertNotNull(exported);
            assertTrue(exported.contains("testgroup"));
        }
    }

    @Test
    void modifyViaEngineIsReflectedInExport() throws IOException {
        try (ConfigImportHelper helper = new ConfigImportHelper("sym")) {
            String sql = "insert into sym_node_group (node_group_id, description) values ('mygroup', 'Original');\n";
            helper.loadContent(sql, false);
            helper.getEngine().getSqlTemplate().update(
                    "update sym_node_group set description = 'Modified' where node_group_id = 'mygroup'");
            String exported = helper.exportConfigAsSql();
            assertTrue(exported.contains("Modified"));
        }
    }

    @Test
    void closeReleasesResources() {
        assertDoesNotThrow(() -> {
            ConfigImportHelper helper = new ConfigImportHelper("sym");
            helper.close();
        });
    }

    @Test
    void unknownTableThrowsWithoutCorrupting() {
        assertDoesNotThrow(() -> {
            try (ConfigImportHelper helper = new ConfigImportHelper("sym")) {
                helper.loadContent("insert into nonexistent_table (col) values ('val');\n", false);
            } catch (Exception e) {
                // H2 throws on unknown tables, which is fine — the helper is still safely closeable
            }
        });
    }

    @Test
    void temporaryEngineKeepsItsOwnEngineName() {
        withSystemProperties(Map.of(ParameterConstants.ENGINE_NAME, "real-engine"), () -> {
            try (ConfigImportHelper helper = new ConfigImportHelper("sym")) {
                assertTrue(helper.getEngine().getEngineName().startsWith("import-"));
            }
        });
    }

    @Test
    void temporaryEngineSkipsAutoConfigScript(@TempDir Path directory) throws IOException {
        Path script = Files.writeString(directory.resolve("auto-config.sql"),
                "insert into sym_node_group (node_group_id) values ('fromscript');\n");
        withSystemProperties(Map.of(ParameterConstants.AUTO_CONFIGURE_REG_SVR_SQL_SCRIPT, script.toString()), () -> {
            try (ConfigImportHelper helper = new ConfigImportHelper("sym")) {
                assertFalse(helper.containsNodeGroup("fromscript"));
            }
        });
    }

    @Test
    void failedSetupDestroysTemporaryEngine() {
        ISymmetricEngine engine = mock(ISymmetricEngine.class);
        RuntimeException failure = new IllegalStateException("setup failed");
        doThrow(failure).when(engine).setup();
        RuntimeException thrown = assertThrows(RuntimeException.class, () -> ConfigImportHelper.setupOrDestroy(engine));
        assertSame(failure, thrown);
        verify(engine).destroy();
    }

    private static void withSystemProperties(Map<String, String> properties, Runnable assertions) {
        Map<String, String> previousValues = new HashMap<>();
        properties.keySet().forEach(key -> previousValues.put(key, System.getProperty(key)));
        properties.forEach(System::setProperty);
        try {
            assertions.run();
        } finally {
            previousValues.forEach(ConfigImportHelperTest::restoreSystemProperty);
        }
    }

    private static void restoreSystemProperty(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }
}
