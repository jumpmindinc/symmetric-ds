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

import static org.jumpmind.symmetric.observability.interfaces.SymMetricConstants.METRIC_ID_DATA_EXTRACTED_ERRORS;
import static org.jumpmind.symmetric.observability.interfaces.SymMetricConstants.METRIC_ID_DATA_LOADED_ERRORS;
import static org.jumpmind.symmetric.observability.interfaces.SymMetricConstants.METRIC_ID_DATA_ROUTED;
import static org.jumpmind.symmetric.observability.interfaces.SymMetricConstants.METRIC_ID_DATA_SENT;
import static org.jumpmind.symmetric.observability.interfaces.SymMetricConstants.METRIC_ID_DATA_SENT_BYTES;
import static org.jumpmind.symmetric.observability.interfaces.SymMetricConstants.METRIC_ID_DATA_SENT_ERRORS;
import static org.jumpmind.symmetric.observability.interfaces.SymMetricConstants.METRIC_ID_ENGINE_RESTARTS;
import static org.jumpmind.symmetric.observability.interfaces.SymMetricConstants.METRIC_ID_RUNTIME_DBPOOL_UTILIZATION;
import static org.jumpmind.symmetric.observability.interfaces.SymMetricConstants.METRIC_ID_SERVER_CONNECTIONS_UTILIZATION;

import java.util.Arrays;
import java.util.Optional;

/**
 * The server health metrics a check-in summarizes per hour: counters are totalled, utilization gauges report their highest value.
 */
public enum CheckInHealthMetric {
    ENGINE_RESTARTS(METRIC_ID_ENGINE_RESTARTS, "engineRestarts", true), DB_POOL_UTILIZATION(METRIC_ID_RUNTIME_DBPOOL_UTILIZATION, "dbPoolUtilizationMax",
            false), SERVER_CONNECTIONS_UTILIZATION(METRIC_ID_SERVER_CONNECTIONS_UTILIZATION, "serverConnectionsUtilizationMax", false), ROWS_ROUTED(
                    METRIC_ID_DATA_ROUTED, "rowsRouted", true), ROWS_SENT(METRIC_ID_DATA_SENT, "rowsSent", true), BYTES_SENT(METRIC_ID_DATA_SENT_BYTES,
                            "bytesSent", true), EXTRACT_ERRORS(METRIC_ID_DATA_EXTRACTED_ERRORS, "extractErrors", true), SEND_ERRORS(METRIC_ID_DATA_SENT_ERRORS,
                                    "sendErrors", true), LOAD_ERRORS(METRIC_ID_DATA_LOADED_ERRORS, "loadErrors", true);

    private final String metricId;
    private final String fieldName;
    private final boolean isTotal;

    CheckInHealthMetric(String metricId, String fieldName, boolean isTotal) {
        this.metricId = metricId;
        this.fieldName = fieldName;
        this.isTotal = isTotal;
    }

    public static Optional<CheckInHealthMetric> forMetricId(String metricId) {
        return Arrays.stream(values()).filter(metric -> metric.metricId.equals(metricId)).findFirst();
    }

    public String getMetricId() {
        return metricId;
    }

    public String getFieldName() {
        return fieldName;
    }

    public boolean isTotal() {
        return isTotal;
    }
}
