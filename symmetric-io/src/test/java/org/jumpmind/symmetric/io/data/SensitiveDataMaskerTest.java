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

import org.junit.jupiter.api.Test;

class SensitiveDataMaskerTest {
    private static SensitiveDataMasker masker(String expression) {
        return new SensitiveDataMasker(MaskOptions.parse(expression));
    }

    @Test
    void numbersDatesAndBinaryAreMaskedAsText() {
        assertEquals("***45", masker("last,2").mask("12345"));
        assertEquals("********14", masker("last,2").mask("2026-12-14"));
        assertEquals("2026" + "*".repeat(6), masker("first,4").mask("2026-12-14"));
        assertEquals("********", masker("full").mask("2026-12-14 10:11:12.123"));
        assertEquals("SGVs" + "*".repeat(12), masker("first,4").mask("SGVsbG8gV29ybGQ="));
        assertEquals("********", masker("full").mask("SGVsbG8="));
        assertEquals(64, masker("hash,key").mask("SGVsbG8=").length());
    }

    @Test
    void nullStaysNullAndEmptyStaysEmptyInEveryMode() {
        for (String expression : new String[] { "full", "full,X", "first,2", "last,2", "first,0", "hash,key", "null" }) {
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
        SensitiveDataMasker m = masker("full");
        assertThrows(IllegalArgumentException.class, () -> m.maskCsvRow(row, -1));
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
        String[] a = CsvUtils.tokenizeCsvData(masker("hash,key").maskCsvRow(rowA));
        String[] b = CsvUtils.tokenizeCsvData(masker("hash,key").maskCsvRow(rowB));
        assertEquals(a[0], b[0]);
        assertNotEquals(a[1], b[1]);
    }

    @Test
    void getOptionsReturnsTheOptionsTheMaskerWasBuiltWith() {
        MaskOptions options = MaskOptions.keepLast(2);
        assertSame(options, new SensitiveDataMasker(options).getOptions());
    }

    @Test
    void maskerRequiresOptions() {
        assertThrows(IllegalArgumentException.class, () -> new SensitiveDataMasker(null));
    }

    @Test
    void negativeColumnIndexErrorDoesNotContainRowValues() {
        String value = "SUPER-SECRET-VALUE";
        SensitiveDataMasker m = masker("full");
        String row = CsvUtils.escapeCsvData(new String[] { value });
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> m.maskCsvRow(row, -1));
        assertFalse(String.valueOf(e.getMessage()).contains(value));
    }
}
