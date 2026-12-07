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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;

import org.jumpmind.symmetric.io.data.MaskOptions.Mode;
import org.junit.jupiter.api.Test;

class MaskOptionsTest {
    @Test
    void fullUsesTheDefaultReplacement() {
        MaskOptions options = MaskOptions.full();
        assertEquals(Mode.FULL, options.getMode());
        assertEquals("********", options.getReplacement());
        assertNull(options.getSalt());
    }

    @Test
    void fullKeepsACustomReplacement() {
        assertEquals("[X]", MaskOptions.full("[X]").getReplacement());
    }

    @Test
    void fullTreatsNullAndEmptyReplacementAsTheDefault() {
        assertEquals(MaskOptions.DEFAULT_REPLACEMENT, MaskOptions.full(null).getReplacement());
        assertEquals(MaskOptions.DEFAULT_REPLACEMENT, MaskOptions.full("").getReplacement());
    }

    @Test
    void keepFirstSetsModeAndCount() {
        MaskOptions options = MaskOptions.keepFirst(4);
        assertEquals(Mode.FIRST, options.getMode());
        assertEquals(4, options.getKeepCount());
    }

    @Test
    void keepLastSetsModeAndCount() {
        MaskOptions options = MaskOptions.keepLast(3);
        assertEquals(Mode.LAST, options.getMode());
        assertEquals(3, options.getKeepCount());
    }

    @Test
    void keepFirstAndLastAllowZero() {
        assertEquals(0, MaskOptions.keepFirst(0).getKeepCount());
        assertEquals(0, MaskOptions.keepLast(0).getKeepCount());
    }

    @Test
    void keepFirstAndLastRejectNegativeCounts() {
        assertThrows(IllegalArgumentException.class, () -> MaskOptions.keepFirst(-1));
        assertThrows(IllegalArgumentException.class, () -> MaskOptions.keepLast(-1));
    }

    @Test
    void hashWithoutSaltHasNoSalt() {
        MaskOptions options = MaskOptions.hash();
        assertEquals(Mode.HASH, options.getMode());
        assertNull(options.getSalt());
    }

    @Test
    void hashKeepsTheSalt() {
        assertEquals("pepper", MaskOptions.hash("pepper").getSalt());
    }

    @Test
    void hashTreatsNullAndEmptySaltAsNoSalt() {
        assertNull(MaskOptions.hash(null).getSalt());
        assertNull(MaskOptions.hash("").getSalt());
    }

    @Test
    void nullValueSetsTheNullMode() {
        assertEquals(Mode.NULL, MaskOptions.nullValue().getMode());
    }

    @Test
    void parseMatchesTheFactories() {
        assertEquals(Mode.FULL, MaskOptions.parse("full").getMode());
        assertEquals("[X]", MaskOptions.parse("full,[X]").getReplacement());
        assertEquals(Mode.FIRST, MaskOptions.parse("first,4").getMode());
        assertEquals(4, MaskOptions.parse("first,4").getKeepCount());
        assertEquals(Mode.LAST, MaskOptions.parse("last,3").getMode());
        assertEquals(3, MaskOptions.parse("last,3").getKeepCount());
        assertEquals(Mode.HASH, MaskOptions.parse("hash").getMode());
        assertEquals("pepper", MaskOptions.parse("hash,pepper").getSalt());
        assertEquals(Mode.NULL, MaskOptions.parse("null").getMode());
    }

    @Test
    void parseKeepsEverythingAfterTheFirstCommaForFullAndHash() {
        assertEquals("a,b, c", MaskOptions.parse("full,a,b, c").getReplacement());
        assertEquals("s,t", MaskOptions.parse("hash,s,t").getSalt());
    }

    @Test
    void parseDoesNotTrimTheReplacementOrSalt() {
        assertEquals(" x ", MaskOptions.parse("full, x ").getReplacement());
        assertEquals(" s ", MaskOptions.parse("hash, s ").getSalt());
    }

    @Test
    void parseAllowsSpacesAroundTheCount() {
        assertEquals(4, MaskOptions.parse("first, 4 ").getKeepCount());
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
            String expression = Mode.fromToken(token) == Mode.FIRST || Mode.fromToken(token) == Mode.LAST ? token + ",1" : token;
            assertEquals(Mode.fromToken(token), MaskOptions.parse(expression).getMode());
        }
    }

    @Test
    void toStringShowsTheModeButNeverTheSaltOrReplacement() {
        assertEquals("MaskOptions[mode=HASH]", MaskOptions.hash("topsecretsalt").toString());
        assertEquals("MaskOptions[mode=FULL]", MaskOptions.full("topsecretreplacement").toString());
    }
}
