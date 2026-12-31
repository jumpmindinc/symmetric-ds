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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;

import org.apache.commons.jcs3.auxiliary.lateral.LateralCacheNoWait;
import org.apache.commons.jcs3.auxiliary.lateral.socket.tcp.LateralTCPService;
import org.apache.commons.jcs3.engine.CacheStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PeerConnectionTest {
    private static final String REGION = "region1";
    private LateralCacheNoWait<?, ?> noWait;
    private LateralTCPService<?, ?> service;
    private PeerConnection connection;

    @BeforeEach
    void setUp() {
        noWait = mock(LateralCacheNoWait.class);
        service = mock(LateralTCPService.class);
        when(noWait.getCacheName()).thenReturn(REGION);
        connection = new PeerConnection(noWait, service);
    }

    @Test
    void isBroken_aliveConnection_returnsFalse() {
        when(noWait.getStatus()).thenReturn(CacheStatus.ALIVE);
        assertEquals(false, connection.isBroken());
    }

    @Test
    void isBroken_connectionInError_returnsTrue() {
        when(noWait.getStatus()).thenReturn(CacheStatus.ERROR);
        assertEquals(true, connection.isBroken());
    }

    @Test
    void isBroken_failedConnection_returnsTrue() {
        assertEquals(true, PeerConnection.FAILED.isBroken());
    }

    @Test
    void closeIfBroken_connectionInError_closesService() throws IOException {
        when(noWait.getStatus()).thenReturn(CacheStatus.ERROR);
        connection.closeIfBroken();
        verify(service).dispose(REGION);
    }

    @Test
    void closeIfBroken_aliveConnection_leavesServiceOpen() throws IOException {
        when(noWait.getStatus()).thenReturn(CacheStatus.ALIVE);
        connection.closeIfBroken();
        verify(service, never()).dispose(any());
    }

    @Test
    void closeIfBroken_failedConnection_hasNothingToClose() {
        assertDoesNotThrow(PeerConnection.FAILED::closeIfBroken);
    }

    @Test
    void closeIfBroken_closeFails_doesNotThrow() throws IOException {
        when(noWait.getStatus()).thenReturn(CacheStatus.ERROR);
        doThrow(new IOException("close failed")).when(service).dispose(REGION);
        assertDoesNotThrow(connection::closeIfBroken);
        verify(service).dispose(REGION);
    }
}
