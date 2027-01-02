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
package org.jumpmind.symmetric.io.data.writer;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;

import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Table;
import org.jumpmind.symmetric.io.data.CsvData;
import org.jumpmind.symmetric.io.data.DataEventType;
import org.jumpmind.util.LogMasking;
import org.jumpmind.util.TestMaskers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ConflictExceptionTest {
    private static final String OWNER = "ConflictExceptionTest";

    @AfterEach
    void turnMaskingOff() {
        LogMasking.disable(OWNER);
    }

    private ConflictException conflictOnRowWithSecrets() {
        Table table = new Table("ORDERS", new Column("ID", true), new Column("NAME"));
        CsvData data = new CsvData(DataEventType.INSERT, new String[] { "TOPSECRET-key", "name" });
        SQLException driver = new SQLException("Key (id)=(TOPSECRET-key) already exists.", "23505", 7);
        return new ConflictException(data, table, false, null, new RuntimeException("insert failed", driver));
    }

    @Test
    void messageHasTheKeyAndTheDriverTextWhenMaskingIsOff() {
        String message = conflictOnRowWithSecrets().getMessage();
        assertTrue(message.contains("TOPSECRET-key"), message);
        assertTrue(message.contains("already exists"), message);
    }

    @Test
    void messageHasNeitherTheKeyNorTheDriverTextWhenMaskingIsOn() {
        LogMasking.install(OWNER, TestMaskers.STARS);
        String message = conflictOnRowWithSecrets().getMessage();
        assertFalse(message.contains("TOPSECRET"), message);
        // the column name, the table and the SQL state are still there to diagnose with
        assertTrue(message.contains("ID=********"), message);
        assertTrue(message.contains("ORDERS"), message);
        assertTrue(message.contains("SQLState=23505"), message);
    }
}
