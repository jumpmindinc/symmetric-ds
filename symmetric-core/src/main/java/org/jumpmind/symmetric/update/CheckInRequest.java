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

import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

/**
 * The v1 getlatest check-in body (Jupiter's GetlatestRequest): payloadVersion, instanceId, edition, version, timeZone, plus the optional usage block and extra
 * sections. The legacy guid travels as an extra field, which Jupiter keeps in its raw payload.
 */
public class CheckInRequest {
    public static final int PAYLOAD_VERSION = 1;
    private static final Set<String> RESERVED_NAMES = Set.of("payloadVersion", "instanceId", "guid", "edition", "version", "timeZone", "usage",
            "requestSecret");
    private static final Gson GSON = new Gson();
    private final JsonObject body = new JsonObject();

    private CheckInRequest(String instanceId, String guid, String edition, String version, String timeZone) {
        body.addProperty("payloadVersion", PAYLOAD_VERSION);
        body.addProperty("instanceId", instanceId);
        body.addProperty("guid", guid);
        body.addProperty("edition", edition);
        body.addProperty("version", version);
        body.addProperty("timeZone", timeZone);
    }

    public static CheckInRequest of(String instanceId, String guid, String edition, String version, String timeZone) {
        return new CheckInRequest(instanceId, guid, edition, version, timeZone);
    }

    public CheckInRequest withUsage(CheckInUsage usage) {
        body.add("usage", usage.toJsonObject());
        return this;
    }

    public CheckInRequest withSection(ICheckInSection section) {
        String name = section.getName();
        if (RESERVED_NAMES.contains(name) || body.has(name)) {
            throw new IllegalArgumentException("The check-in already has a member named " + name);
        }
        body.add(name, section.toJsonObject());
        return this;
    }

    public JsonObject toJsonObject() {
        return body.deepCopy();
    }

    public String toJson() {
        return GSON.toJson(body);
    }
}
