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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.jumpmind.db.sql.ISqlRowMapper;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.Row;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.util.AppUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;

class CheckInHealthGeneratorTest {
    private static final String INT64_SQL = "int64";
    private static final String FLOAT64_SQL = "float64";
    private static final String OUTGOING_BATCHES_SQL = "outgoingBatches";
    private static final Date WINDOW_END = Date.from(Instant.parse("2026-12-03T16:00:00Z"));
    private ISymmetricEngine engine;
    private ISqlTemplate sqlTemplate;
    private CheckInHealthGenerator generator;

    @BeforeEach
    void setUp() {
        engine = mock(ISymmetricEngine.class, RETURNS_DEEP_STUBS);
        when(engine.getEngineName()).thenReturn("corp-000");
        when(engine.isRegistrationNode()).thenReturn(true);
        sqlTemplate = mock(ISqlTemplate.class);
        generator = new CheckInHealthGenerator(engine, sqlTemplate, new CheckInHealthGenerator.HealthQueries(INT64_SQL, FLOAT64_SQL, OUTGOING_BATCHES_SQL));
    }

    @Test
    void testReturnsNullOnANodeOtherThanTheRegistrationNode() {
        when(engine.isRegistrationNode()).thenReturn(false);
        assertNull(generator.generate(WINDOW_END));
        verify(sqlTemplate, never()).query(anyString(), any(ISqlRowMapper.class), any(Object[].class));
    }

    @Test
    void testQueriesTheLast24HoursOfThisEngineOnThisHost() {
        List<Object[]> argsSeen = new ArrayList<>();
        doAnswer(invocation -> {
            argsSeen.add((Object[]) invocation.getRawArguments()[2]);
            return new ArrayList<>();
        }).when(sqlTemplate).query(anyString(), any(ISqlRowMapper.class), any(Object[].class));
        generator.generate(WINDOW_END);
        assertEquals(3, argsSeen.size());
        Object[] args = argsSeen.get(0);
        assertEquals("corp-000", args[0]);
        assertEquals(AppUtils.getHostName(), args[1]);
        assertEquals(Date.from(Instant.parse("2026-12-02T16:00:00Z")), args[2]);
        assertEquals(WINDOW_END, args[3]);
    }

    @Test
    void testMapsTheRowsOfAllThreeQueries() {
        answer(INT64_SQL, metricRow("rows.sent.count", "2026-12-03T14:05:00Z", 30L, 42L, 3), metricRow("rows.create.time.max", "2026-12-03T14:05:00Z", 9L, 9L,
                1));
        answer(FLOAT64_SQL, metricRow("server.connections.utilization", "2026-12-03T14:10:00Z", 20.0, 40.5, 2));
        answer(OUTGOING_BATCHES_SQL, batchRow("2026-12-03T14:00:00Z", "ER", 2L));
        JsonObject hour = generator.generate(WINDOW_END).toJsonObject().getAsJsonArray("hours").get(0).getAsJsonObject();
        assertEquals(12, hour.get("rowsSent").getAsLong());
        assertEquals(40.5, hour.get("serverConnectionsUtilizationMax").getAsDouble());
        assertEquals(2, hour.get("batchesErrorMax").getAsLong());
        assertEquals(5, hour.size());
    }

    @SuppressWarnings("unchecked")
    private void answer(String sql, Row... rows) {
        doAnswer(invocation -> {
            ISqlRowMapper<Object> mapper = invocation.getArgument(1);
            List<Object> mapped = new ArrayList<>();
            for (Row row : rows) {
                mapped.add(mapper.mapRow(row));
            }
            return mapped;
        }).when(sqlTemplate).query(eq(sql), any(ISqlRowMapper.class), any(Object[].class));
    }

    private static Row metricRow(String metricId, String intervalStart, Number min, Number max, long observationCount) {
        Row row = new Row(5);
        row.put("metric_id", metricId);
        row.put("interval_start_time", Date.from(Instant.parse(intervalStart)));
        row.put("min_value", min);
        row.put("max_value", max);
        row.put("observation_count", observationCount);
        return row;
    }

    private static Row batchRow(String intervalStart, String batchStatus, long batchCount) {
        Row row = new Row(4);
        row.put("interval_start_time", Date.from(Instant.parse(intervalStart)));
        row.put("batch_status", batchStatus);
        row.put("max_value", batchCount);
        row.put("observation_count", 1L);
        return row;
    }
}
