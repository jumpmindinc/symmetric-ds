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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

class HashMaskTest {
    @Test
    void matchesTheRfc4231HmacSha256TestVector() {
        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843", new HashMask("Jefe").mask("what do ya want for nothing?"));
    }

    @Test
    void isDeterministicLowercaseHexOfSixtyFourCharacters() {
        HashMask mask = new HashMask("key");
        String first = mask.mask("secret");
        assertEquals("25cf3c44c8f39313e8cbf7c23e22fe8b2ee8b288ee5206b0a6397583a1f7f0ef", first);
        assertEquals(first, mask.mask("secret"));
        assertTrue(first.matches("[0-9a-f]{64}"));
    }

    @Test
    void differentKeysGiveDifferentHashes() {
        assertEquals("804e6d854739162fdea0d455b3aafe67f40d2919406186a27be601596ac6d306", new HashMask("pepper").mask("secret"));
        assertEquals("fbbfe29fdb6eb1ddca1733b208ad8802f65632e3835502f6a17f577ee3696ad8", new HashMask("other").mask("secret"));
    }

    @Test
    void differentValuesGiveDifferentHashes() {
        HashMask mask = new HashMask("key");
        assertNotEquals(mask.mask("secret1"), mask.mask("secret2"));
    }

    @Test
    void keyAndValueAreNotJoinedIntoOneString() {
        assertNotEquals(new HashMask("ab").mask("c"), new HashMask("a").mask("bc"));
    }

    @Test
    void doesNotContainTheInput() {
        assertFalse(new HashMask("key").mask("secret").contains("secret"));
    }

    @Test
    void hashesNonAsciiText() {
        HashMask mask = new HashMask("key");
        assertNotEquals(mask.mask("caf\u00e9"), mask.mask("cafe"));
        assertEquals(mask.mask("caf\u00e9"), mask.mask("caf\u00e9"));
    }

    @Test
    void requiresAKey() {
        assertThrows(IllegalArgumentException.class, () -> new HashMask(null));
        assertThrows(IllegalArgumentException.class, () -> new HashMask(""));
    }

    @Test
    void sharedInstanceGivesTheSameResultsFromManyThreads() throws Exception {
        HashMask mask = new HashMask("key");
        int values = 200;
        String[] expected = new String[values];
        for (int i = 0; i < values; i++) {
            expected[i] = mask.mask("value-" + i);
        }
        ExecutorService executor = Executors.newFixedThreadPool(16);
        try {
            List<Future<Boolean>> results = new ArrayList<Future<Boolean>>();
            for (int t = 0; t < 16; t++) {
                results.add(executor.submit((Callable<Boolean>) () -> {
                    for (int round = 0; round < 20; round++) {
                        for (int i = 0; i < values; i++) {
                            if (!expected[i].equals(mask.mask("value-" + i))) {
                                return false;
                            }
                        }
                    }
                    return true;
                }));
            }
            for (Future<Boolean> result : results) {
                assertTrue(result.get());
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
