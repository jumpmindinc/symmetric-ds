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
import java.io.UncheckedIOException;

import org.apache.commons.jcs3.auxiliary.lateral.LateralCache;
import org.apache.commons.jcs3.auxiliary.lateral.LateralCacheMonitor;
import org.apache.commons.jcs3.auxiliary.lateral.LateralCacheNoWait;
import org.apache.commons.jcs3.auxiliary.lateral.LateralCacheNoWaitFacade;
import org.apache.commons.jcs3.auxiliary.lateral.socket.tcp.LateralTCPCacheFactory;
import org.apache.commons.jcs3.auxiliary.lateral.socket.tcp.LateralTCPService;
import org.apache.commons.jcs3.auxiliary.lateral.socket.tcp.behavior.ITCPLateralCacheAttributes;
import org.apache.commons.jcs3.utils.serialization.StandardSerializer;

/**
 * Database-based discovery: mode "db". Populated by AbstractSymmetricEngine.refreshClusterPeers from SYM_NODE_HOST.
 */
public class NodeHostCachePeerServerDiscovery extends BaseCachePeerServerDiscovery {
    /**
     * Opens a new connection outside of the JCS factory, which keeps reusing a broken connection to the same address and keeps retrying connections that were
     * already removed. A broken connection is repaired by announcing the peer again, which happens on every cluster heartbeat.
     */
    @Override
    protected <K, V> PeerConnection connect(LateralCacheNoWaitFacade<K, V> facade, LateralTCPCacheFactory factory, ITCPLateralCacheAttributes lca) {
        StandardSerializer serializer = new StandardSerializer();
        LateralTCPService<K, V> service = openService(lca, serializer);
        try {
            return register(facade, factory, lca, service, serializer);
        } catch (RuntimeException ex) {
            closeAfterFailure(service, lca.getCacheName(), ex);
            throw ex;
        }
    }

    private <K, V> LateralTCPService<K, V> openService(ITCPLateralCacheAttributes lca, StandardSerializer serializer) {
        try {
            return new LateralTCPService<>(lca, serializer);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to connect to cluster peer " + lca.getTcpServer(), ex);
        }
    }

    private <K, V> PeerConnection register(LateralCacheNoWaitFacade<K, V> facade, LateralTCPCacheFactory factory, ITCPLateralCacheAttributes lca,
            LateralTCPService<K, V> service, StandardSerializer serializer) {
        LateralCache<K, V> lateralCache = new LateralCache<>(lca, service, new LateralCacheMonitor(factory));
        lateralCache.setElementSerializer(serializer);
        LateralCacheNoWait<K, V> noWait = new LateralCacheNoWait<>(lateralCache);
        noWait.setIdentityKey(lca.getTcpServer());
        facade.addNoWait(noWait);
        return new PeerConnection(noWait, service);
    }

    private void closeAfterFailure(LateralTCPService<?, ?> service, String cacheName, RuntimeException failure) {
        try {
            service.dispose(cacheName);
        } catch (IOException ex) {
            failure.addSuppressed(ex);
        }
    }
}
