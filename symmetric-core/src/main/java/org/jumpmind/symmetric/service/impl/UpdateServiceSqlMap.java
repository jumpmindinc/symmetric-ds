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
package org.jumpmind.symmetric.service.impl;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.symmetric.observability.interfaces.MetricAttributeConstants;
import org.jumpmind.symmetric.observability.interfaces.SymMetricConstants;
import org.jumpmind.symmetric.update.CheckInHealthMetric;

public class UpdateServiceSqlMap extends AbstractSqlMap {
    public UpdateServiceSqlMap(IDatabasePlatform platform, Map<String, String> replacementTokens) {
        super(platform, replacementTokens);
        // @formatter:off

        putSql("countOutgoing",
            "select count(*) as batch_count, sum(byte_count) as byte_count, sum(data_row_count) as rows_count " +
            "from $(outgoing_batch) " +
            "where status = 'OK' and channel_id not in ('config', 'heartbeat') and last_update_time >= ?");
        
        putSql("countIncoming",
            "select count(*) as batch_count, sum(byte_count) as byte_count, sum(data_row_count) as rows_count " +
            "from $(incoming_batch) " +
            "where status = 'OK' and channel_id not in ('config', 'heartbeat') and last_update_time >= ?");

        putSql("selectHealthIntervalsInt64", healthIntervalsSql("$(metric_stats_int64)"));

        putSql("selectHealthIntervalsFloat64", healthIntervalsSql("$(metric_stats_float64)"));

        putSql("selectHealthOutgoingBatchIntervals",
            "select s.interval_start_time, c.attr2_value as batch_status, s.max_value, s.observation_count " +
            "from $(metric_key) k " +
            "inner join $(metric_stats_int64) s on s.metric_key = k.metric_key " +
            "inner join $(metric_context) c on c.context_id = s.context_id " +
            "where k.engine_name = ? and k.hostname = ? and s.interval_start_time >= ? and s.interval_start_time < ? and s.observation_count > 0 " +
            "and k.metric_id = '" + SymMetricConstants.METRIC_ID_BATCHES_OUTGOING + "' " +
            "and c.attr2_name = '" + MetricAttributeConstants.BATCH_STATUS + "'");
        // @formatter:on
    }

    private static String healthIntervalsSql(String statsTable) {
        String metricIds = Arrays.stream(CheckInHealthMetric.values()).map(metric -> "'" + metric.getMetricId() + "'").collect(Collectors.joining(", "));
        return "select k.metric_id, s.interval_start_time, s.min_value, s.max_value, s.observation_count " +
                "from $(metric_key) k " +
                "inner join " + statsTable + " s on s.metric_key = k.metric_key " +
                "where k.engine_name = ? and k.hostname = ? and s.interval_start_time >= ? and s.interval_start_time < ? and s.observation_count > 0 " +
                "and k.metric_id in (" + metricIds + ")";
    }
}
