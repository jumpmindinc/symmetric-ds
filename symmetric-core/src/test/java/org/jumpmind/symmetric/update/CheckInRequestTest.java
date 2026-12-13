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
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

class CheckInRequestTest {
    @Test
    void testToJsonCarriesTheRequiredFieldsAndTheLegacyGuid() {
        JsonObject json = parse(CheckInRequest.of("host-uuid", "0b5e1c52", "pro", "3.19.4", "-05:00"));
        assertEquals(1, json.get("payloadVersion").getAsInt());
        assertEquals("host-uuid", json.get("instanceId").getAsString());
        assertEquals("0b5e1c52", json.get("guid").getAsString());
        assertEquals("pro", json.get("edition").getAsString());
        assertEquals("3.19.4", json.get("version").getAsString());
        assertEquals("-05:00", json.get("timeZone").getAsString());
        assertFalse(json.has("usage"));
        assertFalse(json.has("license"));
        assertFalse(json.has("requestSecret"));
    }

    @Test
    void testToJsonOmitsUnsetValuesAndCarriesTheEnvSectionAsUsage() {
        JsonObject json = parse(CheckInRequest.of("host-uuid", "0b5e1c52", "community", "3.19.4", null)
                .withSection(new CheckInEnvSection().set("nodeId", (String) null).set("nodes", 5)));
        assertFalse(json.has("timeZone"));
        JsonObject usage = json.getAsJsonObject("usage");
        assertFalse(usage.has("nodeId"));
        assertEquals(5, usage.get("nodes").getAsInt());
    }

    @Test
    void testWithSectionAddsTheSectionUnderItsName() {
        JsonObject license = new JsonObject();
        license.addProperty("holder", "Example Corp");
        JsonObject json = parse(CheckInRequest.of("host-uuid", "0b5e1c52", "pro", "3.19.4", "-05:00").withSection(newSection("license", license)));
        assertEquals("Example Corp", json.getAsJsonObject("license").get("holder").getAsString());
    }

    @Test
    void testWithSectionRejectsACoreMemberName() {
        CheckInRequest request = CheckInRequest.of("host-uuid", "0b5e1c52", "pro", "3.19.4", "-05:00");
        ICheckInSection section = newSection("version", new JsonObject());
        assertThrows(IllegalArgumentException.class, () -> request.withSection(section));
        assertEquals("3.19.4", parse(request).get("version").getAsString());
    }

    @Test
    void testWithSectionRejectsASecondSectionWithTheSameName() {
        CheckInRequest request = CheckInRequest.of("host-uuid", "0b5e1c52", "pro", "3.19.4", "-05:00").withSection(newSection("license", new JsonObject()));
        ICheckInSection duplicate = newSection("license", new JsonObject());
        assertThrows(IllegalArgumentException.class, () -> request.withSection(duplicate));
    }

    private static ICheckInSection newSection(String name, JsonObject body) {
        return new ICheckInSection() {
            @Override
            public String getName() {
                return name;
            }

            @Override
            public JsonObject toJsonObject() {
                return body;
            }
        };
    }

    private static JsonObject parse(CheckInRequest request) {
        return JsonParser.parseString(request.toJson()).getAsJsonObject();
    }
}
