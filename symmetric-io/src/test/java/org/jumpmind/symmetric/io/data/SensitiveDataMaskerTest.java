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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SensitiveDataMaskerTest {
    private static SensitiveDataMasker masker(String expression) {
        return new SensitiveDataMasker(MaskOptions.parse(expression));
    }

    @Test
    void fullMaskUsesDefaultReplacement() {
        assertEquals("********", masker("full").mask("secret"));
    }

    @Test
    void fullMaskUsesCustomReplacement() {
        assertEquals("[X]", masker("full,[X]").mask("secret"));
    }

    @Test
    void fullMaskReplacementMayContainCommas() {
        assertEquals("a,b, c", masker("full,a,b, c").mask("secret"));
    }

    @Test
    void fullMaskWithEmptyReplacementUsesDefault() {
        assertEquals("********", masker("full,").mask("secret"));
    }

    @Test
    void modeIsCaseInsensitiveAndTrimmed() {
        assertEquals("********", masker("  FULL ").mask("secret"));
    }

    @Test
    void keepFirstMasksTheRest() {
        assertEquals("1234*******", masker("first,4").mask("12345678901"));
    }

    @Test
    void keepLastMasksTheRest() {
        assertEquals("*******8901", masker("last,4").mask("12345678901"));
    }

    @Test
    void partialLongerThanKeepIsMasked() {
        assertEquals("ab***", masker("first,2").mask("abcde"));
    }

    @Test
    void partialExactlyKeepLengthIsUnchanged() {
        assertEquals("abcd", masker("first,4").mask("abcd"));
        assertEquals("abcd", masker("last,4").mask("abcd"));
    }

    @Test
    void partialShorterThanKeepIsUnchanged() {
        assertEquals("abc", masker("first,4").mask("abc"));
        assertEquals("abc", masker("last,4").mask("abc"));
    }

    @Test
    void partialZeroMasksEveryCharacter() {
        assertEquals("*****", masker("first,0").mask("abcde"));
        assertEquals("*****", masker("last,0").mask("abcde"));
    }

    @Test
    void partialCountsSupplementaryCharactersOnce() {
        String grin = new String(Character.toChars(0x1F600));
        assertEquals(grin + "**", masker("first,1").mask(grin + "ab"));
        assertEquals("**" + grin, masker("last,1").mask("ab" + grin));
    }

    @Test
    void hashIsDeterministicLowercaseHexSha256() {
        SensitiveDataMasker m = masker("hash");
        String first = m.mask("secret");
        assertEquals(first, m.mask("secret"));
        assertEquals("2bb80d537b1da3e38bd30361aa855686bde0eacd7162fef6a25fe97bf527a25b", first);
    }

    @Test
    void hashDiffersForDifferentInputsAndDoesNotContainInput() {
        SensitiveDataMasker m = masker("hash");
        assertNotEquals(m.mask("secret1"), m.mask("secret2"));
        assertFalse(m.mask("secret").contains("secret"));
    }

    @Test
    void hashSaltChangesOutputAndIsDeterministic() {
        String unsalted = masker("hash").mask("secret");
        String salted = masker("hash,pepper").mask("secret");
        assertNotEquals(unsalted, salted);
        assertEquals(salted, masker("hash,pepper").mask("secret"));
        assertNotEquals(salted, masker("hash,other").mask("secret"));
    }

    @Test
    void nullModeReturnsNull() {
        assertNull(masker("null").mask("secret"));
    }

    @Test
    void numbersDatesAndBinaryAreMaskedAsText() {
        assertEquals("***45", masker("last,2").mask("12345"));
        assertEquals("********14", masker("last,2").mask("2026-12-14"));
        assertEquals("2026" + "*".repeat(6), masker("first,4").mask("2026-12-14"));
        assertEquals("********", masker("full").mask("2026-12-14 10:11:12.123"));
        assertEquals("SGVs" + "*".repeat(12), masker("first,4").mask("SGVsbG8gV29ybGQ="));
        assertEquals("********", masker("full").mask("SGVsbG8="));
        assertEquals(64, masker("hash").mask("SGVsbG8=").length());
    }

    @Test
    void nullStaysNullAndEmptyStaysEmptyInEveryMode() {
        for (String expression : new String[] { "full", "full,X", "first,2", "last,2", "first,0", "hash", "hash,salt", "null" }) {
            SensitiveDataMasker m = masker(expression);
            assertNull(m.mask((String) null), expression);
            assertEquals("", m.mask(""), expression);
        }
    }

    @Test
    void arrayMaskingKeepsLengthAndNulls() {
        String[] masked = masker("full").mask(new String[] { "a", null, "", "b" });
        assertArrayEquals(new String[] { "********", null, "", "********" }, masked);
    }

    @Test
    void nullArrayReturnsNull() {
        assertNull(masker("full").mask((String[]) null));
    }

    @Test
    void arrayMaskingDoesNotModifyInput() {
        String[] input = { "a", "b" };
        masker("full").mask(input);
        assertArrayEquals(new String[] { "a", "b" }, input);
    }

    @Test
    void csvRowKeepsColumnCountNullsAndEmpty() {
        String row = CsvUtils.escapeCsvData(new String[] { "1", null, "", "abc" });
        String masked = masker("full").maskCsvRow(row);
        String[] tokens = CsvUtils.tokenizeCsvData(masked);
        assertArrayEquals(new String[] { "********", null, "", "********" }, tokens);
    }

    @Test
    void csvRowHandlesCommasQuotesAndNewlines() {
        String[] original = { "a,b", "say \"hi\"", "line1\nline2", "back\\slash", "plain" };
        String row = CsvUtils.escapeCsvData(original);
        String masked = masker("first,1").maskCsvRow(row);
        String[] tokens = CsvUtils.tokenizeCsvData(masked);
        assertEquals(original.length, tokens.length);
        assertEquals("a" + "*".repeat(original[0].length() - 1), tokens[0]);
        assertEquals("s" + "*".repeat(original[1].length() - 1), tokens[1]);
        assertEquals("l" + "*".repeat(original[2].length() - 1), tokens[2]);
        assertEquals("b" + "*".repeat(original[3].length() - 1), tokens[3]);
        assertEquals("p" + "*".repeat(original[4].length() - 1), tokens[4]);
    }

    @Test
    void csvRowWithFullMaskedValuesContainingSpecialCharsStaysValid() {
        String row = CsvUtils.escapeCsvData(new String[] { "x", "y" });
        String masked = masker("full,a\"b,c\nd").maskCsvRow(row);
        assertArrayEquals(new String[] { "a\"b,c\nd", "a\"b,c\nd" }, CsvUtils.tokenizeCsvData(masked));
    }

    @Test
    void csvRowSelectedColumnsOnly() {
        String row = CsvUtils.escapeCsvData(new String[] { "a", "b", "c" });
        String masked = masker("full").maskCsvRow(row, 1, 7);
        assertArrayEquals(new String[] { "a", "********", "c" }, CsvUtils.tokenizeCsvData(masked));
    }

    @Test
    void csvRowNegativeColumnIndexIsRejected() {
        String row = CsvUtils.escapeCsvData(new String[] { "a" });
        assertThrows(IllegalArgumentException.class, () -> masker("full").maskCsvRow(row, -1));
    }

    @Test
    void csvRowThatCannotBeSplitIsMaskedAsOneValueAndNeverReturnedAsIs() {
        String row = "\n";
        assertEquals("********", masker("full").maskCsvRow(row));
        assertEquals("********", masker("full").maskCsvRow(row, 0));
    }

    @Test
    void csvRowNullAndEmptyAreReturnedAsIs() {
        assertNull(masker("full").maskCsvRow(null));
        assertEquals("", masker("full").maskCsvRow(""));
    }

    @Test
    void csvRowNullModeGivesNullColumns() {
        String row = CsvUtils.escapeCsvData(new String[] { "a", "b" });
        assertArrayEquals(new String[] { null, null }, CsvUtils.tokenizeCsvData(masker("null").maskCsvRow(row)));
    }

    @Test
    void csvRowHashIsStablePerValue() {
        String rowA = CsvUtils.escapeCsvData(new String[] { "same", "x" });
        String rowB = CsvUtils.escapeCsvData(new String[] { "same", "y" });
        String[] a = CsvUtils.tokenizeCsvData(masker("hash").maskCsvRow(rowA));
        String[] b = CsvUtils.tokenizeCsvData(masker("hash").maskCsvRow(rowB));
        assertEquals(a[0], b[0]);
        assertNotEquals(a[1], b[1]);
    }

    @Test
    void invalidExpressionsAreRejected() {
        for (String expression : new String[] { null, "", "   ", "bogus", "first", "first,", "first,abc", "first,-1", "last,1.5", "null,x", "last,,4" }) {
            assertThrows(IllegalArgumentException.class, () -> MaskOptions.parse(expression), String.valueOf(expression));
        }
    }

    @Test
    void invalidExpressionMessageNamesTheModeAndToStringOmitsTheSalt() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> MaskOptions.parse("first,abc"));
        assertTrue(e.getMessage().contains("first"));
        assertEquals("MaskOptions[mode=HASH]", MaskOptions.parse("hash,topsecretsalt").toString());
    }

    @Test
    void getOptionsReturnsTheOptionsTheMaskerWasBuiltWith() {
        MaskOptions options = MaskOptions.keepLast(2);
        assertSame(options, new SensitiveDataMasker(options).getOptions());
    }

    @Test
    void maskerBuiltFromFactoriesMasksLikeOneBuiltFromAnExpression() {
        assertEquals("********", new SensitiveDataMasker(MaskOptions.full()).mask("secret"));
        assertEquals("[X]", new SensitiveDataMasker(MaskOptions.full("[X]")).mask("secret"));
        assertEquals("se****", new SensitiveDataMasker(MaskOptions.keepFirst(2)).mask("secret"));
        assertEquals("****et", new SensitiveDataMasker(MaskOptions.keepLast(2)).mask("secret"));
        assertEquals(masker("hash").mask("secret"), new SensitiveDataMasker(MaskOptions.hash()).mask("secret"));
        assertEquals(masker("hash,pepper").mask("secret"), new SensitiveDataMasker(MaskOptions.hash("pepper")).mask("secret"));
        assertNull(new SensitiveDataMasker(MaskOptions.nullValue()).mask("secret"));
    }

    @Test
    void maskerRequiresOptions() {
        assertThrows(IllegalArgumentException.class, () -> new SensitiveDataMasker(null));
    }

    @Test
    void negativeColumnIndexErrorDoesNotContainRowValues() {
        String value = "SUPER-SECRET-VALUE";
        SensitiveDataMasker m = masker("full");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> m.maskCsvRow(CsvUtils.escapeCsvData(new String[] { value }), -1));
        assertFalse(String.valueOf(e.getMessage()).contains(value));
    }
}
