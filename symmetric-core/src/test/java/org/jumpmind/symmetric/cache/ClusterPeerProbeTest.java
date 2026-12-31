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

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;

import java.time.Instant;
import org.junit.jupiter.api.Test;

import ch.qos.logback.classic.Level;

class ClusterPeerProbeTest {
    private static final long STALE_THRESHOLD_MS = 9000L;
    private static final long NO_RETRY_DELAY = 0L;
    private static final String PEER = "peer";
    private static final String ADDRESS = "127.0.0.1";
    private static final String OWN_ADDRESS = "10.0.0.1";

    @Test
    void freshSilentPeerIsSkipped() throws IOException {
        ClusterPeerProbe probe = new ClusterPeerProbe(closedPort(), OWN_ADDRESS);
        assertFalse(probe.isReachable(PEER, ADDRESS, Instant.now(), STALE_THRESHOLD_MS));
    }

    @Test
    void agedListeningPeerIsReachable() throws IOException {
        try (ServerSocket server = openSocket()) {
            ClusterPeerProbe probe = new ClusterPeerProbe(server.getLocalPort(), OWN_ADDRESS);
            assertTrue(probe.isReachable(PEER, ADDRESS, agedHeartbeat(), STALE_THRESHOLD_MS));
        }
    }

    @Test
    void skippedPeerIsProbedAgainOnlyAfterNewHeartbeat() throws IOException {
        int port = closedPort();
        ClusterPeerProbe probe = new ClusterPeerProbe(port, OWN_ADDRESS);
        Instant heartbeat = agedHeartbeat();
        assertFalse(probe.isReachable(PEER, ADDRESS, heartbeat, NO_RETRY_DELAY));
        try (ServerSocket server = openSocket(port)) {
            assertFalse(probe.isReachable(PEER, ADDRESS, heartbeat, NO_RETRY_DELAY));
            assertTrue(probe.isReachable(PEER, ADDRESS, heartbeat.plusMillis(1), NO_RETRY_DELAY));
        }
    }

    @Test
    void recoveredPeerIsLoggedOnce() throws IOException {
        int port = closedPort();
        ClusterPeerProbe probe = new ClusterPeerProbe(port, OWN_ADDRESS);
        Instant heartbeat = agedHeartbeat();
        assertFalse(probe.isReachable(PEER, ADDRESS, heartbeat, NO_RETRY_DELAY));
        try (LogCapture logs = new LogCapture(ClusterPeerProbe.class); ServerSocket server = openSocket(port)) {
            assertTrue(probe.isReachable(PEER, ADDRESS, heartbeat.plusMillis(1), NO_RETRY_DELAY));
            assertTrue(probe.isReachable(PEER, ADDRESS, heartbeat.plusMillis(2), NO_RETRY_DELAY));
            assertEquals(1, logs.count(Level.INFO, "reachable again"));
        }
    }

    @Test
    void skippedPeerWithNewHeartbeatWaitsForRetryInterval() throws IOException {
        int port = closedPort();
        ClusterPeerProbe probe = new ClusterPeerProbe(port, OWN_ADDRESS);
        Instant heartbeat = agedHeartbeat();
        assertFalse(probe.isReachable(PEER, ADDRESS, heartbeat, STALE_THRESHOLD_MS));
        try (ServerSocket server = openSocket(port)) {
            assertFalse(probe.isReachable(PEER, ADDRESS, heartbeat.plusMillis(1), STALE_THRESHOLD_MS));
        }
    }

    @Test
    void skippedPeerIsProbedOncePerEngineHeartbeat() throws IOException {
        int port = closedPort();
        ClusterPeerProbe probe = new ClusterPeerProbe(port, OWN_ADDRESS);
        Instant firstEngineHeartbeat = agedHeartbeat();
        Instant secondEngineHeartbeat = firstEngineHeartbeat.plusMillis(20);
        assertFalse(probe.isReachable(PEER, ADDRESS, firstEngineHeartbeat, NO_RETRY_DELAY));
        assertFalse(probe.isReachable(PEER, ADDRESS, secondEngineHeartbeat, NO_RETRY_DELAY));
        try (ServerSocket server = openSocket(port)) {
            assertFalse(probe.isReachable(PEER, ADDRESS, firstEngineHeartbeat, NO_RETRY_DELAY));
            assertFalse(probe.isReachable(PEER, ADDRESS, secondEngineHeartbeat, NO_RETRY_DELAY));
        }
    }

    @Test
    void peerWithNewAddressIsProbedImmediately() throws IOException {
        int port = closedPort();
        ClusterPeerProbe probe = new ClusterPeerProbe(port, OWN_ADDRESS);
        Instant heartbeat = agedHeartbeat();
        assertFalse(probe.isReachable(PEER, "127.0.0.2", heartbeat, STALE_THRESHOLD_MS));
        try (ServerSocket server = openSocket(port)) {
            assertTrue(probe.isReachable(PEER, ADDRESS, heartbeat, STALE_THRESHOLD_MS));
        }
    }

    @Test
    void peerWithOwnOrMissingAddressIsSkipped() throws IOException {
        try (ServerSocket server = openSocket()) {
            ClusterPeerProbe probe = new ClusterPeerProbe(server.getLocalPort(), ADDRESS);
            assertFalse(probe.isReachable(PEER, ADDRESS, Instant.now(), STALE_THRESHOLD_MS));
            assertFalse(probe.isReachable(PEER, null, Instant.now(), STALE_THRESHOLD_MS));
        }
    }

    private static Instant agedHeartbeat() {
        return Instant.now().minusMillis(STALE_THRESHOLD_MS * 2);
    }

    private static ServerSocket openSocket() throws IOException {
        return openSocket(0);
    }

    private static ServerSocket openSocket(int port) throws IOException {
        return new ServerSocket(port, 1, InetAddress.getByName(ADDRESS));
    }

    private static int closedPort() throws IOException {
        try (ServerSocket server = openSocket()) {
            return server.getLocalPort();
        }
    }
}
