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

import java.text.SimpleDateFormat;
import java.util.Date;

import com.google.gson.JsonObject;

/**
 * The license block of a v1 check-in, sent by PRO installations only.
 */
public class CheckInLicense {
    private static final String ISO_DATE_FORMAT = "yyyy-MM-dd";
    private final JsonObject license = new JsonObject();

    private CheckInLicense(String holder, Date startDate, Date endDate, String tier, Integer nodes, Date maxBuildDate) {
        license.addProperty("holder", holder);
        addDate("startDate", startDate);
        addDate("endDate", endDate);
        license.addProperty("tier", tier);
        license.addProperty("nodes", nodes);
        addDate("maxBuildDate", maxBuildDate);
    }

    public static CheckInLicense of(String holder, Date startDate, Date endDate, String tier, Integer nodes, Date maxBuildDate) {
        return new CheckInLicense(holder, startDate, endDate, tier, nodes, maxBuildDate);
    }

    private void addDate(String name, Date value) {
        if (value != null) {
            license.addProperty(name, new SimpleDateFormat(ISO_DATE_FORMAT).format(value));
        }
    }

    public JsonObject toJsonObject() {
        return license.deepCopy();
    }
}
