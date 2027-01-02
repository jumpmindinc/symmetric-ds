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
package org.jumpmind.symmetric.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.slf4j.event.Level;

class LogThrottleTest {
    private static final String CONDITION = "network:peer1";
    private static final Duration INTERVAL = Duration.ofMinutes(10);
    private static final Instant START = Instant.parse("2027-01-01T00:00:00Z");
    private final LogThrottle throttle = new LogThrottle(INTERVAL);

    @Test
    void repeatedConditionIsLoggedAtNormalLevelOncePerInterval() {
        assertEquals(Level.WARN, throttle.getLevel(CONDITION, Level.WARN, START));
        assertEquals(Level.DEBUG, throttle.getLevel(CONDITION, Level.WARN, START.plusSeconds(3)));
        assertEquals(Level.WARN, throttle.getLevel(CONDITION, Level.WARN, START.plus(INTERVAL)));
    }

    @Test
    void conditionsAreLimitedSeparately() {
        assertTrue(throttle.isDue(CONDITION, START));
        assertTrue(throttle.isDue("network:peer2", START));
    }

    @Test
    void endedConditionIsDueAgain() {
        assertTrue(throttle.isDue(CONDITION, START));
        assertTrue(throttle.reset(CONDITION));
        assertFalse(throttle.reset(CONDITION));
        assertTrue(throttle.isDue(CONDITION, START.plusSeconds(1)));
    }
}
