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
    private final Map<String, Instant> unreachableHeartbeats = new ConcurrentHashMap<>();

    ClusterPeerProbe(int port, String ownAddress) {
        this.port = port;
        this.ownAddress = ownAddress;
    }

    boolean isConnectable(String serverId, String address, Instant heartbeatTime, long staleThresholdMs) {
        if (address.equals(ownAddress)) {
            return false;
        }
        if (System.currentTimeMillis() - heartbeatTime.toEpochMilli() <= staleThresholdMs) {
            return true;
        }
        if (heartbeatTime.equals(unreachableHeartbeats.get(serverId))) {
            return false;
        }
        if (isListening(address)) {
            unreachableHeartbeats.remove(serverId);
            return true;
        }
        unreachableHeartbeats.put(serverId, heartbeatTime);
        log.info("Skipping unreachable cluster peer. serverId={}, address={}:{}, lastHeartbeat={}", serverId, address, port, heartbeatTime);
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
