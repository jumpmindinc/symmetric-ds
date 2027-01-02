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

class SilentPeerTrackerTest {
    private static final String ENGINE = "engine";
    private static final String OTHER_ENGINE = "other-engine";
    private static final String PEER = "peer";
    private static final Duration MAX_PAUSE = Duration.ofSeconds(9);
    private static final Instant START = Instant.parse("2027-01-01T00:00:00Z");
    private static final Instant HEARTBEAT = START.minusSeconds(60);
    private final SilentPeerTracker tracker = new SilentPeerTracker();

    @Test
    void unchangedHeartbeatIsMeasuredFromFirstObservation() {
        assertEquals(Duration.ZERO, observe(HEARTBEAT, 0));
        assertEquals(Duration.ofSeconds(5), observe(HEARTBEAT, 5));
        assertEquals(Duration.ofSeconds(10), observe(HEARTBEAT, 10));
    }

    @Test
    void newHeartbeatRestartsMeasurementAndResetsHandled() {
        observe(HEARTBEAT, 0);
        tracker.markHandled(ENGINE, PEER);
        assertTrue(tracker.isHandled(ENGINE, PEER));
        assertEquals(Duration.ZERO, observe(HEARTBEAT.plusSeconds(3), 5));
        assertFalse(tracker.isHandled(ENGINE, PEER));
    }

    @Test
    void longPauseRestartsMeasurementAndKeepsHandled() {
        observe(HEARTBEAT, 0);
        tracker.markHandled(ENGINE, PEER);
        assertEquals(Duration.ZERO, observe(HEARTBEAT, 10));
        assertEquals(Duration.ofSeconds(3), observe(HEARTBEAT, 13));
        assertTrue(tracker.isHandled(ENGINE, PEER));
    }

    @Test
    void enginesAreTrackedSeparately() {
        observe(HEARTBEAT, 0);
        tracker.observe(OTHER_ENGINE, PEER, HEARTBEAT, START, MAX_PAUSE);
        tracker.markHandled(ENGINE, PEER);
        assertFalse(tracker.isHandled(OTHER_ENGINE, PEER));
    }

    @Test
    void unknownPeerIsNotHandled() {
        tracker.markHandled(ENGINE, PEER);
        assertFalse(tracker.isHandled(ENGINE, PEER));
    }

    @Test
    void peerNotSeenSinceCutoffIsRemoved() {
        observe(HEARTBEAT, 0);
        tracker.markHandled(ENGINE, PEER);
        tracker.removeNotSeenSince(START);
        assertTrue(tracker.isHandled(ENGINE, PEER));
        tracker.removeNotSeenSince(START.plusSeconds(1));
        assertFalse(tracker.isHandled(ENGINE, PEER));
    }

    @Test
    void activeTimeCoversRegularHeartbeats() {
        for (int seconds = 0; seconds <= 12; seconds += 3) {
            observe(HEARTBEAT.plusSeconds(seconds), seconds);
        }
        assertEquals(Duration.ofSeconds(12), tracker.getActiveTime(ENGINE, PEER, START.plusSeconds(12)));
    }

    @Test
    void activeTimeRestartsWhenHeartbeatResumesAfterSilence() {
        observe(HEARTBEAT, 0);
        observe(HEARTBEAT, 8);
        observe(HEARTBEAT.plusSeconds(3), 12);
        assertEquals(Duration.ZERO, tracker.getActiveTime(ENGINE, PEER, START.plusSeconds(12)));
    }

    @Test
    void activeTimeOfUnknownPeerIsZero() {
        assertEquals(Duration.ZERO, tracker.getActiveTime(ENGINE, PEER, START));
    }

    private Duration observe(Instant heartbeatTime, long secondsAfterStart) {
        return tracker.observe(ENGINE, PEER, heartbeatTime, START.plusSeconds(secondsAfterStart), MAX_PAUSE);
    }
}
