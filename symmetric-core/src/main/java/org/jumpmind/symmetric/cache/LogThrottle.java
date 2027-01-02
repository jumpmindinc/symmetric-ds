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

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.event.Level;

/**
 * Limits how often a repeating condition is logged at its normal level. The cluster heartbeat runs every few seconds, so a lasting problem would otherwise fill
 * the log files and push out the messages that explain how it started. Repetitions in between are logged at debug level.
 */
class LogThrottle {
    static final Duration DEFAULT_INTERVAL = Duration.ofMinutes(10);
    private final Duration interval;
    private final Map<String, Instant> lastLoggedTimes = new ConcurrentHashMap<>();

    LogThrottle() {
        this(DEFAULT_INTERVAL);
    }

    LogThrottle(Duration interval) {
        this.interval = interval;
    }

    Level getLevel(String condition, Level normalLevel, Instant now) {
        return isDue(condition, now) ? normalLevel : Level.DEBUG;
    }

    boolean isDue(String condition, Instant now) {
        Instant cutoff = now.minus(interval);
        lastLoggedTimes.values().removeIf(lastLoggedTime -> !lastLoggedTime.isAfter(cutoff));
        return lastLoggedTimes.putIfAbsent(condition, now) == null;
    }

    /**
     * Makes the condition due again, because it ended.
     *
     * @return true if the condition was logged recently
     */
    boolean reset(String condition) {
        return lastLoggedTimes.remove(condition) != null;
    }
}
