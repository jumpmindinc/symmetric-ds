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

/**
 * Tracks how long SYM_NODE_HOST.heartbeat_time of a cluster peer has stayed unchanged for each local engine. Time is measured with the local clock, so a clock
 * difference between servers has no effect.
 */
class SilentPeerTracker {
    private final Map<PeerKey, Observation> observations = new ConcurrentHashMap<>();

    private record PeerKey(String engineName, String serverId) {
    }

    private record Observation(Instant heartbeatTime, Instant firstSeen, Instant lastSeen, Instant activeSince, boolean isHandled) {
    }

    /**
     * Records the current heartbeat of a peer. A pause between two calls longer than maxPause restarts the measurement, because the peer had no chance to show
     * a newer heartbeat, for example while the database was down for all servers.
     *
     * @return how long the heartbeat has stayed unchanged
     */
    Duration observe(String engineName, String serverId, Instant heartbeatTime, Instant now, Duration maxPause) {
        Observation observation = observations.compute(new PeerKey(engineName, serverId), (key, previous) -> {
            if (previous == null) {
                return new Observation(heartbeatTime, now, now, now, false);
            }
            if (!previous.heartbeatTime().equals(heartbeatTime)) {
                boolean isResumed = Duration.between(previous.firstSeen(), now).compareTo(maxPause) > 0;
                return new Observation(heartbeatTime, now, now, isResumed ? now : previous.activeSince(), false);
            }
            boolean isPaused = Duration.between(previous.lastSeen(), now).compareTo(maxPause) > 0;
            return new Observation(heartbeatTime, isPaused ? now : previous.firstSeen(), now, isPaused ? now : previous.activeSince(),
                    previous.isHandled());
        });
        return Duration.between(observation.firstSeen(), now);
    }

    /**
     * @return how long the peer has been refreshing its heartbeat without a gap longer than maxPause
     */
    Duration getActiveTime(String engineName, String serverId, Instant now) {
        Observation observation = observations.get(new PeerKey(engineName, serverId));
        return observation != null ? Duration.between(observation.activeSince(), now) : Duration.ZERO;
    }

    boolean isHandled(String engineName, String serverId) {
        Observation observation = observations.get(new PeerKey(engineName, serverId));
        return observation != null && observation.isHandled();
    }

    /**
     * Remembers that the locks of this peer were released, until the peer shows a new heartbeat.
     */
    void markHandled(String engineName, String serverId) {
        observations.computeIfPresent(new PeerKey(engineName, serverId),
                (key, current) -> new Observation(current.heartbeatTime(), current.firstSeen(), current.lastSeen(), current.activeSince(), true));
    }

    void removeNotSeenSince(Instant cutoff) {
        observations.values().removeIf(observation -> observation.lastSeen().isBefore(cutoff));
    }
}
