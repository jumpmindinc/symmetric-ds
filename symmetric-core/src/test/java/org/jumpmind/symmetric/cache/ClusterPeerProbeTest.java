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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.Date;

import org.junit.jupiter.api.Test;

class ClusterPeerProbeTest {
    private static final long STALE_THRESHOLD_MS = 9000L;
    private static final String PEER = "peer";
    private static final String ADDRESS = "127.0.0.1";
    private static final String OWN_ADDRESS = "10.0.0.1";

    @Test
    void freshPeerIsConnectableWithoutProbe() throws IOException {
        ClusterPeerProbe probe = new ClusterPeerProbe(closedPort(), OWN_ADDRESS);
        assertTrue(probe.isConnectable(PEER, ADDRESS, new Date(), STALE_THRESHOLD_MS));
    }

    @Test
    void agedListeningPeerIsConnectable() throws IOException {
        try (ServerSocket server = openSocket()) {
            ClusterPeerProbe probe = new ClusterPeerProbe(server.getLocalPort(), OWN_ADDRESS);
            assertTrue(probe.isConnectable(PEER, ADDRESS, agedHeartbeat(), STALE_THRESHOLD_MS));
        }
    }

    @Test
    void agedSilentPeerIsSkipped() throws IOException {
        ClusterPeerProbe probe = new ClusterPeerProbe(closedPort(), OWN_ADDRESS);
        assertFalse(probe.isConnectable(PEER, ADDRESS, agedHeartbeat(), STALE_THRESHOLD_MS));
    }

    @Test
    void skippedPeerIsProbedAgainOnlyAfterNewHeartbeat() throws IOException {
        int port = closedPort();
        ClusterPeerProbe probe = new ClusterPeerProbe(port, OWN_ADDRESS);
        Date heartbeat = agedHeartbeat();
        assertFalse(probe.isConnectable(PEER, ADDRESS, heartbeat, STALE_THRESHOLD_MS));
        try (ServerSocket server = new ServerSocket(port, 1, InetAddress.getByName(ADDRESS))) {
            assertFalse(probe.isConnectable(PEER, ADDRESS, heartbeat, STALE_THRESHOLD_MS));
            assertTrue(probe.isConnectable(PEER, ADDRESS, new Date(heartbeat.getTime() + 1), STALE_THRESHOLD_MS));
        }
    }

    @Test
    void peerWithOwnAddressIsSkipped() throws IOException {
        ClusterPeerProbe probe = new ClusterPeerProbe(closedPort(), ADDRESS);
        assertFalse(probe.isConnectable(PEER, ADDRESS, new Date(), STALE_THRESHOLD_MS));
    }

    private static Date agedHeartbeat() {
        return new Date(System.currentTimeMillis() - STALE_THRESHOLD_MS * 2);
    }

    private static ServerSocket openSocket() throws IOException {
        return new ServerSocket(0, 1, InetAddress.getByName(ADDRESS));
    }

    private static int closedPort() throws IOException {
        try (ServerSocket server = openSocket()) {
            return server.getLocalPort();
        }
    }
}
