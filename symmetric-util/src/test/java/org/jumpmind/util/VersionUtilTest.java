/**
 * Licensed to Jumpmind Inc under one or more contributor
 * license agreements.  See the NOTICE file distributed
 * with this work for additional information regarding
 * copyright ownership.  Jumpmind Inc licenses this file
 * to you under the GNU General Public License, version 3.0 (GPLv3)
 * (the "License"); you may not use this file except in compliance
 * with the License.
 *
 * You should have received a copy of the GNU General Public License,
 * version 3.0 (GPLv3) along with this library; if not, see
 * <http://www.gnu.org/licenses/>.
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.jumpmind.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VersionUtilTest {
    @Test
    void testParseVersion_withReleaseLineSuffix() {
        assertArrayEquals(new int[] { 3, 16, 23 }, VersionUtil.parseVersion("3.16.23-jdk21"));
        assertArrayEquals(new int[] { 3, 16, 23 }, VersionUtil.parseVersion("3.16.23.1-jdk21"));
        assertArrayEquals(new int[] { 3, 16, 23 }, VersionUtil.parseVersion("3.16.23-jdk21-SNAPSHOT"));
    }

    @Test
    void testParseVersion_withoutReleaseLineSuffix() {
        assertArrayEquals(new int[] { 3, 16, 23 }, VersionUtil.parseVersion("3.16.23"));
        assertArrayEquals(new int[] { 3, 16, 23 }, VersionUtil.parseVersion("3.16.23-SNAPSHOT"));
        assertArrayEquals(new int[] { 3, 16, 0 }, VersionUtil.parseVersion("3.16.x-SNAPSHOT"));
        assertArrayEquals(new int[] { 3, 16, 23 }, VersionUtil.parseVersion("3.16.23.RC1"));
    }

    @Test
    void testIsOlderThanVersion_withReleaseLineSuffix() {
        assertTrue(VersionUtil.isOlderThanVersion("3.16.3-jdk21", "3.16.4"));
        assertTrue(VersionUtil.isOlderThanVersion("3.16.23-jdk21", "3.16.24"));
        assertFalse(VersionUtil.isOlderThanVersion("3.16.23-jdk21", "3.16.23"));
        assertFalse(VersionUtil.isOlderThanVersion("3.16.24", "3.16.23-jdk21"));
    }
}
