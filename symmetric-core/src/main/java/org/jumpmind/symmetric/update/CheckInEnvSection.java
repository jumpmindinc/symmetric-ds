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

import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * The installation environment a v1 check-in carries when send.usage.stats is on, sent as Jupiter's "usage" member with camelCase field names. Values left
 * unset are omitted from the JSON.
 */
public class CheckInEnvSection implements ICheckInSection {
    public static final String SECTION_NAME = "usage";
    public static final int MAX_CLIENT_DATABASES = 10;
    private final JsonObject facts = new JsonObject();
    private final JsonArray clientDatabases = new JsonArray();
    private final Set<String> clientDatabaseKeys = new HashSet<String>();

    public CheckInEnvSection set(String name, String value) {
        facts.addProperty(name, value);
        return this;
    }

    public CheckInEnvSection set(String name, Number value) {
        facts.addProperty(name, value);
        return this;
    }

    public CheckInEnvSection setDate(String name, Date value) {
        if (value != null) {
            facts.addProperty(name, Instant.ofEpochMilli(value.getTime()).atZone(ZoneId.systemDefault()).toLocalDate().toString());
        }
        return this;
    }

    public boolean addClientDatabase(String type, String version) {
        if (clientDatabaseKeys.size() >= MAX_CLIENT_DATABASES || !clientDatabaseKeys.add(type + " " + version)) {
            return false;
        }
        JsonObject clientDatabase = new JsonObject();
        clientDatabase.addProperty("type", type);
        clientDatabase.addProperty("version", version);
        clientDatabases.add(clientDatabase);
        return true;
    }

    @Override
    public String getName() {
        return SECTION_NAME;
    }

    @Override
    public JsonObject toJsonObject() {
        JsonObject copy = facts.deepCopy();
        copy.add("clientDatabases", clientDatabases.deepCopy());
        return copy;
    }
}
