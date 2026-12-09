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
package org.jumpmind.symmetric.io.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PartialMaskTest {
    @Test
    void keepFirstMasksTheRest() {
        assertEquals("1234*******", new PartialMask(true, 4).mask("12345678901"));
    }

    @Test
    void keepLastMasksTheRest() {
        assertEquals("*******8901", new PartialMask(false, 4).mask("12345678901"));
    }

    @Test
    void valueWithExactlyTheCountOfCharactersIsReturnedAsIs() {
        assertEquals("abcd", new PartialMask(true, 4).mask("abcd"));
        assertEquals("abcd", new PartialMask(false, 4).mask("abcd"));
    }

    @Test
    void shorterValueIsReturnedAsIs() {
        assertEquals("abc", new PartialMask(true, 4).mask("abc"));
        assertEquals("abc", new PartialMask(false, 4).mask("abc"));
    }

    @Test
    void zeroCountMasksEveryCharacter() {
        assertEquals("*****", new PartialMask(true, 0).mask("abcde"));
        assertEquals("*****", new PartialMask(false, 0).mask("abcde"));
    }

    @Test
    void supplementaryCharactersCountOnce() {
        String grin = new String(Character.toChars(0x1F600));
        assertEquals(grin + "**", new PartialMask(true, 1).mask(grin + "ab"));
        assertEquals("**" + grin, new PartialMask(false, 1).mask("ab" + grin));
    }

    @Test
    void negativeCountIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new PartialMask(true, -1));
        assertThrows(IllegalArgumentException.class, () -> new PartialMask(false, -1));
    }
}
