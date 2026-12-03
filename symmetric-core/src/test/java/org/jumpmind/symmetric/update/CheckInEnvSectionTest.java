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
package org.jumpmind.symmetric.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Date;
import java.util.GregorianCalendar;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

class CheckInEnvSectionTest {
    @Test
    void testIsSentAsJupitersUsageMember() {
        assertEquals("usage", new CheckInEnvSection().getName());
    }

    @Test
    void testWritesDatesAsIsoAndNumbersAsNumbers() {
        JsonObject facts = new CheckInEnvSection().setDate("nodeCreateDate", date(2025, 6, 1)).set("jvmMemory", 2147483648L)
                .setDate("missingDate", null).toJsonObject();
        assertEquals("2025-06-01", facts.get("nodeCreateDate").getAsString());
        assertTrue(facts.get("jvmMemory").getAsJsonPrimitive().isNumber());
        assertFalse(facts.has("missingDate"));
    }

    @Test
    void testAcceptsSqlDates() {
        JsonObject facts = new CheckInEnvSection().setDate("nodeCreateDate", java.sql.Date.valueOf("2025-06-01")).toJsonObject();
        assertEquals("2025-06-01", facts.get("nodeCreateDate").getAsString());
    }

    @Test
    void testListsNoClientDatabasesByDefault() {
        assertEquals(0, new CheckInEnvSection().toJsonObject().getAsJsonArray("clientDatabases").size());
    }

    @Test
    void testListsDistinctClientDatabasesUpToTheMaximum() {
        CheckInEnvSection envSection = new CheckInEnvSection();
        assertTrue(envSection.addClientDatabase("PostgreSQL", "17.2"));
        assertFalse(envSection.addClientDatabase("PostgreSQL", "17.2"));
        for (int index = 1; index < CheckInEnvSection.MAX_CLIENT_DATABASES; index++) {
            assertTrue(envSection.addClientDatabase("SQLite", "3." + index));
        }
        assertFalse(envSection.addClientDatabase("Oracle", "19"));
        JsonArray clientDatabases = envSection.toJsonObject().getAsJsonArray("clientDatabases");
        assertEquals(CheckInEnvSection.MAX_CLIENT_DATABASES, clientDatabases.size());
        assertEquals("PostgreSQL", clientDatabases.get(0).getAsJsonObject().get("type").getAsString());
        assertEquals("17.2", clientDatabases.get(0).getAsJsonObject().get("version").getAsString());
    }

    private static Date date(int year, int month, int day) {
        return new GregorianCalendar(year, month - 1, day).getTime();
    }
}
