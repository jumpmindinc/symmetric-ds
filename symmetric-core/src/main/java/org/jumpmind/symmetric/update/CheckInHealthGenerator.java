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

import java.time.Duration;
import java.util.Date;

import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.Row;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.util.AppUtils;

/**
 * Builds the health section from this server's rows of the engine's metrics tables. Only the registration node reports health, to keep the traffic of the many
 * client nodes out of the check-ins.
 */
public class CheckInHealthGenerator {
    public static final Duration WINDOW = Duration.ofHours(24);
    private final ISymmetricEngine engine;
    private final ISqlTemplate sqlTemplate;
    private final HealthQueries queries;

    public record HealthQueries(String int64IntervalsSql, String float64IntervalsSql, String outgoingBatchIntervalsSql) {
    }

    public CheckInHealthGenerator(ISymmetricEngine engine, ISqlTemplate sqlTemplate, HealthQueries queries) {
        this.engine = engine;
        this.sqlTemplate = sqlTemplate;
        this.queries = queries;
    }

    /**
     * Returns null on a node other than the registration node; otherwise the hours of the window ending at {@code windowEnd}.
     */
    public CheckInHealthSection generate(Date windowEnd) {
        if (!engine.isRegistrationNode()) {
            return null;
        }
        Object[] args = { engine.getEngineName(), AppUtils.getHostName(), new Date(windowEnd.getTime() - WINDOW.toMillis()), windowEnd };
        CheckInHealthSection section = new CheckInHealthSection();
        sqlTemplate.query(queries.int64IntervalsSql(), row -> addMetricInterval(section, row), args);
        sqlTemplate.query(queries.float64IntervalsSql(), row -> addMetricInterval(section, row), args);
        sqlTemplate.query(queries.outgoingBatchIntervalsSql(), row -> section.addOutgoingBatches(row.getDateTime("interval_start_time"),
                row.getString("batch_status"), row.getLong("max_value"), row.getLong("observation_count")), args);
        return section;
    }

    private static CheckInHealthSection addMetricInterval(CheckInHealthSection section, Row row) {
        CheckInHealthMetric.forMetricId(row.getString("metric_id")).ifPresent(metric -> section.addInterval(metric, row.getDateTime("interval_start_time"),
                toDouble(row.get("min_value")), toDouble(row.get("max_value")), row.getLong("observation_count")));
        return section;
    }

    private static double toDouble(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0;
    }
}
