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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.jumpmind.symmetric.io.data.MaskOptions.Mode;
import org.junit.jupiter.api.Test;

class MaskOptionsTest {
    private static String mask(MaskOptions options, String value) {
        return new SensitiveDataMasker(options).mask(value);
    }

    @Test
    void fullUsesTheDefaultReplacement() {
        MaskOptions options = MaskOptions.full();
        assertEquals(Mode.FULL, options.getMode());
        assertEquals("********", mask(options, "secret"));
    }

    @Test
    void fullKeepsACustomReplacement() {
        assertEquals("[X]", mask(MaskOptions.full("[X]"), "secret"));
    }

    @Test
    void fullTreatsNullAndEmptyReplacementAsTheDefault() {
        assertEquals(MaskOptions.DEFAULT_REPLACEMENT, mask(MaskOptions.full(null), "secret"));
        assertEquals(MaskOptions.DEFAULT_REPLACEMENT, mask(MaskOptions.full(""), "secret"));
    }

    @Test
    void keepFirstSetsModeAndCount() {
        MaskOptions options = MaskOptions.keepFirst(4);
        assertEquals(Mode.FIRST, options.getMode());
        assertEquals("abcd****", mask(options, "abcdefgh"));
    }

    @Test
    void keepLastSetsModeAndCount() {
        MaskOptions options = MaskOptions.keepLast(3);
        assertEquals(Mode.LAST, options.getMode());
        assertEquals("*****fgh", mask(options, "abcdefgh"));
    }

    @Test
    void keepFirstAndLastAllowZero() {
        assertEquals("***", mask(MaskOptions.keepFirst(0), "abc"));
        assertEquals("***", mask(MaskOptions.keepLast(0), "abc"));
    }

    @Test
    void keepFirstAndLastRejectNegativeCounts() {
        assertThrows(IllegalArgumentException.class, () -> MaskOptions.keepFirst(-1));
        assertThrows(IllegalArgumentException.class, () -> MaskOptions.keepLast(-1));
    }

    @Test
    void hashSetsTheModeAndUsesTheKey() {
        MaskOptions options = MaskOptions.hash("key");
        assertEquals(Mode.HASH, options.getMode());
        assertEquals("25cf3c44c8f39313e8cbf7c23e22fe8b2ee8b288ee5206b0a6397583a1f7f0ef", mask(options, "secret"));
    }

    @Test
    void hashRequiresAKey() {
        assertThrows(IllegalArgumentException.class, () -> MaskOptions.hash(null));
        assertThrows(IllegalArgumentException.class, () -> MaskOptions.hash(""));
        assertThrows(IllegalArgumentException.class, () -> MaskOptions.parse("hash"));
        assertThrows(IllegalArgumentException.class, () -> MaskOptions.parse("hash,"));
    }

    @Test
    void nullValueSetsTheNullMode() {
        MaskOptions options = MaskOptions.nullValue();
        assertEquals(Mode.NULL, options.getMode());
        assertNull(mask(options, "secret"));
    }

    @Test
    void modeTokensAreTheLowercaseExpressionNamesInOrder() {
        assertEquals(Arrays.asList("full", "first", "last", "hash", "null"), MaskOptions.MODE_TOKENS);
    }

    @Test
    void modeTokensAreUnmodifiable() {
        assertThrows(UnsupportedOperationException.class, () -> MaskOptions.MODE_TOKENS.add("other"));
    }

    @Test
    void eachModeHasATokenThatMapsBackToIt() {
        for (Mode mode : Mode.values()) {
            assertEquals(mode, Mode.fromToken(mode.getToken()));
        }
    }

    @Test
    void fromTokenIgnoresCaseAndSurroundingSpaces() {
        assertEquals(Mode.FIRST, Mode.fromToken("FIRST"));
        assertEquals(Mode.HASH, Mode.fromToken("  Hash "));
    }

    @Test
    void fromTokenReturnsNullForUnknownBlankOrNull() {
        assertNull(Mode.fromToken("bogus"));
        assertNull(Mode.fromToken(""));
        assertNull(Mode.fromToken(null));
    }

    @Test
    void parseAcceptsEveryModeToken() {
        for (String token : MaskOptions.MODE_TOKENS) {
            Mode mode = Mode.fromToken(token);
            String expression = mode == Mode.FIRST || mode == Mode.LAST ? token + ",1" : mode == Mode.HASH ? token + ",key" : token;
            assertEquals(mode, MaskOptions.parse(expression).getMode());
        }
    }

    @Test
    void parseMatchesTheFactories() {
        assertEquals("[X]", mask(MaskOptions.parse("full,[X]"), "secret"));
        assertEquals("se****", mask(MaskOptions.parse("first,2"), "secret"));
        assertEquals("****et", mask(MaskOptions.parse("last,2"), "secret"));
        assertEquals(mask(MaskOptions.hash("key"), "secret"), mask(MaskOptions.parse("hash,key"), "secret"));
        assertNull(mask(MaskOptions.parse("null"), "secret"));
    }

    @Test
    void parseKeepsEverythingAfterTheFirstCommaForFullAndHash() {
        assertEquals("a,b, c", mask(MaskOptions.parse("full,a,b, c"), "secret"));
        assertEquals("29ad0ec2ca5041f8c5366a9b92bfb562c20243abf7ddd17d90a6d2f2ac0faa24", mask(MaskOptions.parse("hash,a,b"), "hello"));
    }

    @Test
    void parseDoesNotTrimTheReplacementOrKey() {
        assertEquals(" x ", mask(MaskOptions.parse("full, x "), "secret"));
        assertNotEquals(mask(MaskOptions.parse("hash,k"), "secret"), mask(MaskOptions.parse("hash, k "), "secret"));
    }

    @Test
    void parseAllowsSpacesAroundTheCount() {
        assertEquals("abcd****", mask(MaskOptions.parse("first, 4 "), "abcdefgh"));
    }

    @Test
    void parseRejectsAMissingNonNumericOrNegativeCount() {
        for (String expression : new String[] { "first", "first,", "first,abc", "first,1.5", "first,-1", "last,-1" }) {
            assertThrows(IllegalArgumentException.class, () -> MaskOptions.parse(expression), expression);
        }
    }

    @Test
    void parseIgnoresCaseAndSpacesAroundTheMode() {
        assertEquals(Mode.FULL, MaskOptions.parse("  FULL ").getMode());
        assertEquals(Mode.FIRST, MaskOptions.parse("First,2").getMode());
    }

    @Test
    void parseRejectsBlankNullUnknownAndNullWithOptions() {
        for (String expression : new String[] { null, "", "   ", "bogus", "null,x" }) {
            assertThrows(IllegalArgumentException.class, () -> MaskOptions.parse(expression), String.valueOf(expression));
        }
    }

    @Test
    void parseErrorsNameTheModeAndTheExpectedSyntax() {
        IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class, () -> MaskOptions.parse("bogus"));
        assertTrue(unknown.getMessage().contains("bogus"));
        assertTrue(unknown.getMessage().contains(MaskOptions.EXPECTED_SYNTAX));
        IllegalArgumentException count = assertThrows(IllegalArgumentException.class, () -> MaskOptions.parse("first,abc"));
        assertTrue(count.getMessage().contains("first"));
        IllegalArgumentException key = assertThrows(IllegalArgumentException.class, () -> MaskOptions.parse("hash"));
        assertTrue(key.getMessage().contains("requires a key"));
    }

    @Test
    void parseKeepsTheCauseOfAnUnreadableCount() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> MaskOptions.parse("first,abc"));
        assertEquals(NumberFormatException.class, e.getCause().getClass());
    }

    @Test
    void toStringShowsTheModeButNeverTheKeyOrReplacement() {
        assertEquals("MaskOptions[mode=HASH]", MaskOptions.hash("topsecretkey").toString());
        assertEquals("MaskOptions[mode=FULL]", MaskOptions.full("topsecretreplacement").toString());
    }
}
