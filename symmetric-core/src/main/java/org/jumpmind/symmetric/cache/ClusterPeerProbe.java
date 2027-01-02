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

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decides whether to open a JCS connection to a peer found in SYM_NODE_HOST. JCS keeps retrying a connection once it has been added, so a peer with an aged
 * heartbeat has to answer on the cluster port first.
 */
class ClusterPeerProbe {
    private static final Logger log = LoggerFactory.getLogger(ClusterPeerProbe.class);
    private static final int CONNECT_TIMEOUT_MS = 500;
    private final int port;
    private final String ownAddress;
    private final Map<String, FailedProbe> failedProbes = new ConcurrentHashMap<>();

    private record FailedProbe(String address, Instant heartbeatTime, long probedAtMs) {
    }

    ClusterPeerProbe(int port, String ownAddress) {
        this.port = port;
        this.ownAddress = ownAddress;
    }

    boolean isReachable(String serverId, String address, Instant heartbeatTime, long retryIntervalMs) {
        if (address == null || address.equals(ownAddress)) {
            log.debug("Skipping cluster peer because its address is missing or is the address of this server. serverId={}, address={}, ownAddress={}",
                    serverId, address, ownAddress);
            return false;
        }
        FailedProbe lastFailure = failedProbes.get(serverId);
        boolean isSameAddress = lastFailure != null && address.equals(lastFailure.address());
        if (isSameAddress && (!heartbeatTime.isAfter(lastFailure.heartbeatTime())
                || System.currentTimeMillis() - lastFailure.probedAtMs() < retryIntervalMs)) {
            return false;
        }
        if (isListening(address)) {
            if (failedProbes.remove(serverId) != null) {
                log.info("Cluster peer is reachable again. serverId={}, address={}:{}, lastHeartbeat={}", serverId, address, port, heartbeatTime);
            }
            return true;
        }
        failedProbes.put(serverId, new FailedProbe(address, heartbeatTime, System.currentTimeMillis()));
        if (isSameAddress) {
            log.debug("Cluster peer is still unreachable. serverId={}, address={}:{}, lastHeartbeat={}", serverId, address, port, heartbeatTime);
        } else {
            log.info("Skipping unreachable cluster peer. serverId={}, address={}:{}, lastHeartbeat={}", serverId, address, port, heartbeatTime);
        }
        return false;
    }

    private boolean isListening(String address) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(address, port), CONNECT_TIMEOUT_MS);
            return true;
        } catch (IOException e) {
            log.debug("Cluster peer probe failed. address={}:{}", address, port, e);
            return false;
        }
    }
}
