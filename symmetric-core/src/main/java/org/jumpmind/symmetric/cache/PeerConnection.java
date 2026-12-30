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

import org.apache.commons.jcs3.auxiliary.lateral.LateralCacheNoWait;
import org.apache.commons.jcs3.auxiliary.lateral.socket.tcp.LateralTCPService;
import org.apache.commons.jcs3.engine.CacheStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Outbound JCS connection to one peer for one cache region.
 */
record PeerConnection(LateralCacheNoWait<?, ?> noWait, LateralTCPService<?, ?> service) {
    static final PeerConnection FAILED = new PeerConnection(null, null);
    private static final Logger log = LoggerFactory.getLogger(PeerConnection.class);

    boolean isBroken() {
        return noWait == null || noWait.getStatus() == CacheStatus.ERROR;
    }

    /** JCS closes a working connection itself after it sends the queued messages, but leaves the socket of a broken one open. */
    void closeIfBroken() {
        if (service == null || !isBroken()) {
            return;
        }
        try {
            service.dispose(noWait.getCacheName());
        } catch (IOException ex) {
            log.debug("Failed to close broken peer connection. address={}", noWait.getIdentityKey(), ex);
        }
    }
}
