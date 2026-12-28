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

import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.NonUniqueIndex;
import org.jumpmind.db.model.Table;
import org.jumpmind.symmetric.common.TableConstants;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RemoveRegistrationRequestIndexCustomizerTest {
    @ParameterizedTest
    @CsvSource({ "true,0", "false,1" })
    void testCustomize(boolean isRemovalRequired, int expectedIndexCount) {
        Table table = new Table(TableConstants.SYM_REGISTRATION_REQUEST);
        table.addIndex(new NonUniqueIndex("idx_rr_status"));
        Database database = new Database();
        database.addTable(table);
        new RemoveRegistrationRequestIndexCustomizer(() -> isRemovalRequired).customize(database);
        assertEquals(expectedIndexCount, table.getIndexCount());
    }
}
