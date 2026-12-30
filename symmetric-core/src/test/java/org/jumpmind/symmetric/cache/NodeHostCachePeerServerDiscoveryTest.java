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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.apache.commons.jcs3.auxiliary.lateral.LateralCacheNoWait;
import org.apache.commons.jcs3.auxiliary.lateral.LateralCacheNoWaitFacade;
import org.apache.commons.jcs3.auxiliary.lateral.socket.tcp.LateralTCPCacheFactory;
import org.apache.commons.jcs3.auxiliary.lateral.socket.tcp.LateralTCPService;
import org.apache.commons.jcs3.auxiliary.lateral.socket.tcp.TCPLateralCacheAttributes;
import org.apache.commons.jcs3.auxiliary.lateral.socket.tcp.behavior.ITCPLateralCacheAttributes;
import org.apache.commons.jcs3.engine.CacheElement;
import org.apache.commons.jcs3.engine.CacheStatus;
import org.apache.commons.jcs3.engine.control.CompositeCache;
import org.apache.commons.jcs3.engine.control.CompositeCacheManager;
import org.jumpmind.symmetric.cache.IClusterCacheCoordinator.CacheCoordinatorNetworkSettings;
import org.jumpmind.symmetric.common.ServerConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class NodeHostCachePeerServerDiscoveryTest {
    @Test
    void factory_dbMode_returnsNodeHostCachePeerServerDiscovery() {
        ICachePeerServerDiscovery discovery = new CachePeerServerDiscoveryFactory().create(ServerConstants.CLUSTER_PEER_DISCOVERY_DB);
        assertInstanceOf(NodeHostCachePeerServerDiscovery.class, discovery);
    }

    @Test
    void announcePeer_behavesIdenticallyToInheritedBaseClass() {
        NodeHostCachePeerServerDiscovery discovery = new NodeHostCachePeerServerDiscovery();
        assertFalse(discovery.announcePeer("server2", "10.0.0.2:4001"));
        CompositeCacheManager jcsManager = mock(CompositeCacheManager.class);
        discovery.start(new DiscoveryContext(jcsManager, 4001, List.of("region1"), "server1"));
        assertTrue(discovery.announcePeer("server2", "10.0.0.2:4001"));
    }

    @Test
    @Timeout(value = 20, unit = TimeUnit.SECONDS)
    void brokenConnection_isReportedAndReplacedAtSameAddress() throws Exception {
        CompositeCacheManager jcsManager = CompositeCacheManager.getUnconfiguredInstance();
        int peerPort = findFreePort();
        String address = "127.0.0.1:" + peerPort;
        NodeHostCachePeerServerDiscovery discovery = new NodeHostCachePeerServerDiscovery();
        try {
            int port = findFreePort();
            jcsManager.configure(JcsPropertiesBuilder.build(new CacheCoordinatorNetworkSettings("server1", "inst1", port, "db", 3000L), Collections
                    .emptySet()));
            discovery.start(new DiscoveryContext(jcsManager, port, List.of(JcsPropertiesBuilder.PEER_REGION), "server1"));
            assertFalse(discovery.isPeerConnected("server2", address));
            try (ServerSocket peer = new ServerSocket(peerPort, 5, InetAddress.getLoopbackAddress())) {
                assertTrue(discovery.announcePeer("server2", address));
                assertTrue(discovery.isPeerConnected("server2", address));
                assertFalse(discovery.isPeerConnected("server2", "127.0.0.2:" + peerPort));
                resetConnection(peer.accept());
            }
            CompositeCache<String, String> cache = jcsManager.getCache(JcsPropertiesBuilder.PEER_REGION);
            cache.update(new CacheElement<>(JcsPropertiesBuilder.PEER_REGION, "key", "value"));
            while (discovery.isPeerConnected("server2", address)) {
                Thread.onSpinWait();
            }
            try (ServerSocket peer = new ServerSocket(peerPort, 5, InetAddress.getLoopbackAddress())) {
                assertTrue(discovery.announcePeer("server2", address));
                assertTrue(discovery.isPeerConnected("server2", address));
                assertTrue(peer.accept().isConnected());
            }
            assertTrue(discovery.retractPeer("server2"));
            assertFalse(discovery.isPeerConnected("server2", address));
        } finally {
            discovery.stop();
            jcsManager.shutDown();
        }
    }

    @Test
    @Timeout(value = 20, unit = TimeUnit.SECONDS)
    void refusedConnection_isReportedAsNotConnected() throws Exception {
        CompositeCacheManager jcsManager = CompositeCacheManager.getUnconfiguredInstance();
        NodeHostCachePeerServerDiscovery discovery = new NodeHostCachePeerServerDiscovery();
        try {
            int port = findFreePort();
            jcsManager.configure(JcsPropertiesBuilder.build(new CacheCoordinatorNetworkSettings("server1", "inst1", port, "db", 3000L), Collections
                    .emptySet()));
            discovery.start(new DiscoveryContext(jcsManager, port, List.of(JcsPropertiesBuilder.PEER_REGION), "server1"));
            String address = "127.0.0.1:" + findFreePort();
            discovery.announcePeer("server2", address);
            assertFalse(discovery.isPeerConnected("server2", address));
        } finally {
            discovery.stop();
            jcsManager.shutDown();
        }
    }

    @Test
    void stop_closesBrokenConnection() throws Exception {
        CompositeCacheManager jcsManager = CompositeCacheManager.getUnconfiguredInstance();
        LateralCacheNoWait<?, ?> noWait = mock(LateralCacheNoWait.class);
        LateralTCPService<?, ?> service = mock(LateralTCPService.class);
        when(noWait.getStatus()).thenReturn(CacheStatus.ERROR);
        when(noWait.getCacheName()).thenReturn(JcsPropertiesBuilder.PEER_REGION);
        NodeHostCachePeerServerDiscovery discovery = new NodeHostCachePeerServerDiscovery() {
            @Override
            protected <K, V> PeerConnection connect(LateralCacheNoWaitFacade<K, V> facade, LateralTCPCacheFactory factory, ITCPLateralCacheAttributes lca) {
                return new PeerConnection(noWait, service);
            }
        };
        try {
            int port = findFreePort();
            jcsManager.configure(JcsPropertiesBuilder.build(new CacheCoordinatorNetworkSettings("server1", "inst1", port, "db", 3000L), Collections
                    .emptySet()));
            discovery.start(new DiscoveryContext(jcsManager, port, List.of(JcsPropertiesBuilder.PEER_REGION), "server1"));
            discovery.announcePeer("server2", "127.0.0.1");
            discovery.stop();
            verify(service).dispose(JcsPropertiesBuilder.PEER_REGION);
        } finally {
            jcsManager.shutDown();
        }
    }

    @Test
    @Timeout(value = 20, unit = TimeUnit.SECONDS)
    @SuppressWarnings("unchecked")
    void connect_registrationFails_closesSocket() throws Exception {
        LateralCacheNoWaitFacade<String, String> facade = mock(LateralCacheNoWaitFacade.class);
        IllegalStateException registrationFailure = new IllegalStateException("registration failed");
        when(facade.addNoWait(any())).thenThrow(registrationFailure);
        try (ServerSocket peer = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            TCPLateralCacheAttributes attributes = new TCPLateralCacheAttributes();
            attributes.setCacheName(JcsPropertiesBuilder.PEER_REGION);
            attributes.setTcpServer("127.0.0.1:" + peer.getLocalPort());
            NodeHostCachePeerServerDiscovery discovery = new NodeHostCachePeerServerDiscovery();
            LateralTCPCacheFactory factory = new LateralTCPCacheFactory();
            IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> discovery.connect(facade, factory, attributes));
            assertSame(registrationFailure, thrown);
            try (Socket accepted = peer.accept()) {
                accepted.setSoTimeout(5000);
                InputStream input = accepted.getInputStream();
                input.readAllBytes();
                assertEquals(-1, input.read());
            }
        }
    }

    /** Closes with a TCP reset, so that the next write to the connection fails. */
    private static void resetConnection(Socket socket) throws IOException {
        socket.setSoLinger(true, 0);
        socket.close();
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
