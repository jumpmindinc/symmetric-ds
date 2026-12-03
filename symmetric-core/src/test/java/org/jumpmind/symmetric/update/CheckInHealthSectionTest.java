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

import java.time.Instant;
import java.util.Date;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

class CheckInHealthSectionTest {
    private static final String HOUR_14 = "2026-12-03T14:00:00Z";
    private static final String HOUR_15 = "2026-12-03T15:00:00Z";

    @Test
    void testIsTheHealthSection() {
        assertEquals("health", new CheckInHealthSection().getName());
    }

    @Test
    void testWithoutDataTheJsonIsEmpty() {
        assertEquals(0, new CheckInHealthSection().toJsonObject().size());
    }

    @Test
    void testTotalsTheCounterIncreasesPerHour() {
        CheckInHealthSection section = new CheckInHealthSection()
                .addInterval(CheckInHealthMetric.ROWS_SENT, at("2026-12-03T14:05:00Z"), 0, 6, 3)
                .addInterval(CheckInHealthMetric.ROWS_SENT, at("2026-12-03T14:55:00Z"), 6, 22, 1)
                .addInterval(CheckInHealthMetric.ROWS_SENT, at("2026-12-03T15:00:00Z"), 22, 29, 1);
        JsonArray hours = hours(section);
        assertEquals(2, hours.size());
        assertEquals(HOUR_14, hours.get(0).getAsJsonObject().get("start").getAsString());
        assertEquals(22, hours.get(0).getAsJsonObject().get("rowsSent").getAsLong());
        assertEquals(HOUR_15, hours.get(1).getAsJsonObject().get("start").getAsString());
        assertEquals(7, hours.get(1).getAsJsonObject().get("rowsSent").getAsLong());
    }

    @Test
    void testKeepsTheHighestUtilizationOfTheHour() {
        CheckInHealthSection section = new CheckInHealthSection()
                .addInterval(CheckInHealthMetric.DB_POOL_UTILIZATION, at("2026-12-03T14:05:00Z"), 10, 33.3333, 4)
                .addInterval(CheckInHealthMetric.DB_POOL_UTILIZATION, at("2026-12-03T14:10:00Z"), 5, 12.5, 4);
        assertEquals(33.33, hours(section).get(0).getAsJsonObject().get("dbPoolUtilizationMax").getAsDouble());
    }

    @Test
    void testLeavesOutZeroValuesAndHoursWithoutAnyValue() {
        CheckInHealthSection section = new CheckInHealthSection()
                .addInterval(CheckInHealthMetric.LOAD_ERRORS, at("2026-12-03T14:05:00Z"), 0, 0, 2)
                .addInterval(CheckInHealthMetric.DB_POOL_UTILIZATION, at("2026-12-03T14:05:00Z"), 0, 0, 4)
                .addInterval(CheckInHealthMetric.ROWS_ROUTED, at("2026-12-03T15:05:00Z"), 10, 15, 1)
                .addInterval(CheckInHealthMetric.LOAD_ERRORS, at("2026-12-03T15:05:00Z"), 3, 3, 1);
        JsonArray hours = hours(section);
        assertEquals(1, hours.size());
        JsonObject hour = hours.get(0).getAsJsonObject();
        assertEquals(HOUR_15, hour.get("start").getAsString());
        assertEquals(5, hour.get("rowsRouted").getAsLong());
        assertFalse(hour.has("loadErrors"));
    }

    @Test
    void testCountsARestartFromZero() {
        CheckInHealthSection section = new CheckInHealthSection().addInterval(CheckInHealthMetric.ENGINE_RESTARTS, at("2026-12-03T14:05:00Z"), 0, 1, 1);
        assertEquals(1, hours(section).get(0).getAsJsonObject().get("engineRestarts").getAsLong());
    }

    @Test
    void testIgnoresIntervalsWithoutObservations() {
        CheckInHealthSection section = new CheckInHealthSection().addInterval(CheckInHealthMetric.ENGINE_RESTARTS, at("2026-12-03T14:05:00Z"), 0, 1, 0)
                .addOutgoingBatches(at("2026-12-03T14:05:00Z"), "NE", 4, 0);
        assertEquals(0, section.toJsonObject().size());
    }

    @Test
    void testOutgoingBatchesSumNodesPerIntervalAndKeepTheHourlyPeak() {
        CheckInHealthSection section = new CheckInHealthSection()
                .addOutgoingBatches(at("2026-12-03T14:00:00Z"), "NE", 3, 1)
                .addOutgoingBatches(at("2026-12-03T14:00:00Z"), "ER", 2, 1)
                .addOutgoingBatches(at("2026-12-03T14:00:00Z"), "OK", 500, 1)
                .addOutgoingBatches(at("2026-12-03T14:15:00Z"), "NE", 4, 1)
                .addOutgoingBatches(at("2026-12-03T14:30:00Z"), "ER", 1, 1);
        JsonObject hour = hours(section).get(0).getAsJsonObject();
        assertEquals(5, hour.get("batchesPendingMax").getAsLong());
        assertEquals(2, hour.get("batchesErrorMax").getAsLong());
    }

    @Test
    void testOnlyOkBatchesLeaveTheSectionEmpty() {
        assertEquals(0, new CheckInHealthSection().addOutgoingBatches(at("2026-12-03T14:00:00Z"), "OK", 500, 1).toJsonObject().size());
    }

    private static JsonArray hours(CheckInHealthSection section) {
        return section.toJsonObject().getAsJsonArray("hours");
    }

    private static Date at(String instant) {
        return Date.from(Instant.parse(instant));
    }
}
