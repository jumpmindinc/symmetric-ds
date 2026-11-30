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
package org.jumpmind.db.platform.h2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class H2UrlDetectorTest {
    private static final String FILE_URL = "jdbc:h2:file:./corp;LOCK_TIMEOUT=60000;WRITE_DELAY=0";
    private static final String ASYNC_URL = "jdbc:h2:async:./corp;LOCK_TIMEOUT=60000;WRITE_DELAY=0";
    private static final String MEM_URL = "jdbc:h2:mem:corp;DB_CLOSE_DELAY=-1";
    private static final String POSTGRES_URL = "jdbc:postgresql://localhost:5432/corp";

    @Test
    void testPrefixes() {
        assertEquals("jdbc:h2:file:", H2UrlDetector.H2_FILE_URL_PREFIX);
        assertEquals("jdbc:h2:async:", H2UrlDetector.H2_ASYNC_URL_PREFIX);
    }

    @Test
    void testIsH2FileUrl_matchesFileUrlOnly() {
        assertTrue(H2UrlDetector.isH2FileUrl(FILE_URL));
        assertFalse(H2UrlDetector.isH2FileUrl(ASYNC_URL));
        assertFalse(H2UrlDetector.isH2FileUrl(MEM_URL));
        assertFalse(H2UrlDetector.isH2FileUrl(POSTGRES_URL));
        assertFalse(H2UrlDetector.isH2FileUrl(null));
    }

    @Test
    void testIsH2AsyncUrl_matchesAsyncUrlOnly() {
        assertTrue(H2UrlDetector.isH2AsyncUrl(ASYNC_URL));
        assertFalse(H2UrlDetector.isH2AsyncUrl(FILE_URL));
        assertFalse(H2UrlDetector.isH2AsyncUrl(MEM_URL));
        assertFalse(H2UrlDetector.isH2AsyncUrl(POSTGRES_URL));
        assertFalse(H2UrlDetector.isH2AsyncUrl(null));
    }

    @Test
    void testIsH2Url_matchesFileAndAsyncUrls() {
        assertTrue(H2UrlDetector.isH2Url(FILE_URL));
        assertTrue(H2UrlDetector.isH2Url(ASYNC_URL));
        assertFalse(H2UrlDetector.isH2Url(MEM_URL));
        assertFalse(H2UrlDetector.isH2Url(POSTGRES_URL));
        assertFalse(H2UrlDetector.isH2Url(null));
    }
}
