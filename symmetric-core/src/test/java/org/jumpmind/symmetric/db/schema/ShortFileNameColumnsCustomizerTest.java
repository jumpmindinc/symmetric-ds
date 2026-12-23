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

import java.sql.Types;

import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;
import org.jumpmind.symmetric.common.TableConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ShortFileNameColumnsCustomizerTest {
    private static Database databaseWithFileTables() {
        Database database = new Database();
        for (String tableName : new String[] { TableConstants.SYM_FILE_SNAPSHOT, TableConstants.SYM_FILE_INCOMING }) {
            database.addTable(new Table(tableName, new Column("relative_dir", false, Types.VARCHAR, 255, 0),
                    new Column("file_name", false, Types.VARCHAR, 255, 0)));
        }
        return database;
    }

    @ParameterizedTest
    @CsvSource({ "true,55", "false,255" })
    void testCustomize(boolean isShortNameRequired, String expectedSize) {
        Database database = databaseWithFileTables();
        new ShortFileNameColumnsCustomizer(() -> isShortNameRequired).customize(database);
        for (Table table : database.getTables()) {
            for (Column column : table.getColumns()) {
                assertEquals(expectedSize, column.getSize());
            }
        }
    }

    @Test
    void testCustomizeWithoutFileTables() {
        Database database = new Database();
        new ShortFileNameColumnsCustomizer(() -> true).customize(database);
        assertEquals(0, database.getTableCount());
    }
}
