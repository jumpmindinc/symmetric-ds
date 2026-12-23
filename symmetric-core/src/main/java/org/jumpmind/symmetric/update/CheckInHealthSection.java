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
import java.util.Date;
import java.util.EnumMap;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * Hourly server health for a v1 check-in, built from the 5-minute intervals of the metrics tables. A counter interval holds the running value since the engine
 * started, and each interval starts at the value the previous one ended with, so the increase in an interval is its max minus its min. Only hours with a
 * non-zero value are sent, and within an hour only the non-zero values. Without any such hour the JSON object is empty, and UpdateService leaves the section
 * out.
 */
public class CheckInHealthSection implements ICheckInSection {
    public static final String SECTION_NAME = "health";
    public static final String BATCH_STATUS_OK = "OK";
    public static final String BATCH_STATUS_ERROR = "ER";
    static final String FIELD_HOURS = "hours";
    static final String FIELD_START = "start";
    static final String FIELD_BATCHES_PENDING_MAX = "batchesPendingMax";
    static final String FIELD_BATCHES_ERROR_MAX = "batchesErrorMax";
    static final long HOUR_MILLIS = 3_600_000L;
    private static final double UTILIZATION_PRECISION = 100.0;
    private final SortedMap<Long, Map<CheckInHealthMetric, Double>> metricsByHour = new TreeMap<>();
    private final SortedMap<Long, OutgoingBatchCounts> outgoingBatchesByInterval = new TreeMap<>();

    public CheckInHealthSection addInterval(CheckInHealthMetric metric, Date intervalStart, double min, double max, long observationCount) {
        if (observationCount > 0) {
            Map<CheckInHealthMetric, Double> hour = metricsByHour.computeIfAbsent(toHourStart(intervalStart),
                    hourStart -> new EnumMap<>(CheckInHealthMetric.class));
            if (metric.isTotal()) {
                hour.merge(metric, max - min, Double::sum);
            } else {
                hour.merge(metric, max, Math::max);
            }
        }
        return this;
    }

    public CheckInHealthSection addOutgoingBatches(Date intervalStart, String batchStatus, long batchCount, long observationCount) {
        if (observationCount > 0 && !BATCH_STATUS_OK.equals(batchStatus)) {
            OutgoingBatchCounts counts = outgoingBatchesByInterval.computeIfAbsent(intervalStart.getTime(), start -> new OutgoingBatchCounts());
            counts.pending += batchCount;
            if (BATCH_STATUS_ERROR.equals(batchStatus)) {
                counts.error += batchCount;
            }
        }
        return this;
    }

    @Override
    public String getName() {
        return SECTION_NAME;
    }

    @Override
    public JsonObject toJsonObject() {
        SortedMap<Long, JsonObject> hours = new TreeMap<>();
        metricsByHour.forEach((hourStart, metrics) -> metrics
                .forEach((metric, value) -> addValue(hours, hourStart, metric.getFieldName(), toFieldValue(metric, value))));
        outgoingBatchesByInterval.forEach((intervalStart, counts) -> {
            long hourStart = toHourStart(new Date(intervalStart));
            addMax(hours, hourStart, FIELD_BATCHES_PENDING_MAX, counts.pending);
            addMax(hours, hourStart, FIELD_BATCHES_ERROR_MAX, counts.error);
        });
        JsonObject section = new JsonObject();
        if (!hours.isEmpty()) {
            JsonArray hourArray = new JsonArray();
            hours.values().forEach(hourArray::add);
            section.add(FIELD_HOURS, hourArray);
        }
        return section;
    }

    private static Number toFieldValue(CheckInHealthMetric metric, double value) {
        if (metric.isTotal()) {
            return Math.round(value);
        }
        return Math.round(value * UTILIZATION_PRECISION) / UTILIZATION_PRECISION;
    }

    private static void addValue(SortedMap<Long, JsonObject> hours, long hourStart, String fieldName, Number value) {
        if (value.doubleValue() != 0) {
            getHour(hours, hourStart).addProperty(fieldName, value);
        }
    }

    private static void addMax(SortedMap<Long, JsonObject> hours, long hourStart, String fieldName, long value) {
        if (value != 0) {
            JsonObject hour = getHour(hours, hourStart);
            long current = hour.has(fieldName) ? hour.get(fieldName).getAsLong() : 0;
            hour.addProperty(fieldName, Math.max(current, value));
        }
    }

    private static JsonObject getHour(SortedMap<Long, JsonObject> hours, long hourStart) {
        return hours.computeIfAbsent(hourStart, start -> {
            JsonObject hour = new JsonObject();
            hour.addProperty(FIELD_START, Instant.ofEpochMilli(start).toString());
            return hour;
        });
    }

    public static long toHourStart(Date time) {
        return Math.floorDiv(time.getTime(), HOUR_MILLIS) * HOUR_MILLIS;
    }

    private static class OutgoingBatchCounts {
        private long pending;
        private long error;
    }
}
