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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Masks sensitive data values. Works on plain values so that it can be used by column transforms, log output and support snapshots. Instances are immutable and
 * thread safe.
 * <p>
 * Null values stay null and empty strings stay empty in every mode. The masker never logs, and its exception messages never contain a value.
 */
public class SensitiveDataMasker {
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private final MaskOptions options;

    public SensitiveDataMasker(MaskOptions options) {
        if (options == null) {
            throw new IllegalArgumentException("Mask options are required");
        }
        this.options = options;
    }

    public MaskOptions getOptions() {
        return options;
    }

    public String mask(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        switch (options.getMode()) {
            case FULL:
                return options.getReplacement();
            case FIRST:
                return maskPartial(value, true);
            case LAST:
                return maskPartial(value, false);
            case HASH:
                return hash(value);
            case NULL:
                return null;
            default:
                throw new IllegalStateException("Unsupported mask mode");
        }
    }

    public String[] mask(String[] values) {
        if (values == null) {
            return null;
        }
        String[] masked = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            masked[i] = mask(values[i]);
        }
        return masked;
    }

    /**
     * Masks every column of a SymmetricDS CSV row such as sym_data.row_data. The column count, nulls and empty strings are preserved and the result is valid
     * CSV. A non-empty row that cannot be split into columns is masked as a single value, so it is never returned as is.
     */
    public String maskCsvRow(String csvRow) {
        return maskCsvRow(csvRow, (int[]) null);
    }

    /**
     * @param columns
     *            zero-based indexes of the columns to mask, or null or empty to mask all. Indexes past the end of the row are ignored.
     */
    public String maskCsvRow(String csvRow, int... columns) {
        if (csvRow == null || csvRow.isEmpty()) {
            return csvRow;
        }
        String[] tokens = CsvUtils.tokenizeCsvData(csvRow);
        if (tokens == null) {
            return mask(csvRow);
        }
        if (columns == null || columns.length == 0) {
            tokens = mask(tokens);
        } else {
            for (int column : columns) {
                if (column < 0) {
                    throw new IllegalArgumentException("Column indexes must be zero or greater");
                }
                if (column < tokens.length) {
                    tokens[column] = mask(tokens[column]);
                }
            }
        }
        return CsvUtils.escapeCsvData(tokens);
    }

    private String maskPartial(String value, boolean keepFirst) {
        int length = value.codePointCount(0, value.length());
        int keep = options.getKeepCount();
        if (length <= keep) {
            return value;
        }
        StringBuilder sb = new StringBuilder(value.length());
        int hidden = length - keep;
        if (keepFirst) {
            sb.append(value, 0, value.offsetByCodePoints(0, keep));
            appendMask(sb, hidden);
        } else {
            appendMask(sb, hidden);
            sb.append(value, value.offsetByCodePoints(0, hidden), value.length());
        }
        return sb.toString();
    }

    private void appendMask(StringBuilder sb, int count) {
        for (int i = 0; i < count; i++) {
            sb.append(MaskOptions.DEFAULT_MASK_CHAR);
        }
    }

    private String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String salt = options.getSalt();
            if (salt != null) {
                digest.update(salt.getBytes(StandardCharsets.UTF_8));
            }
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            char[] hex = new char[bytes.length * 2];
            for (int i = 0; i < bytes.length; i++) {
                hex[i * 2] = HEX[(bytes[i] >> 4) & 0xF];
                hex[i * 2 + 1] = HEX[bytes[i] & 0xF];
            }
            return new String(hex);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available");
        }
    }
}
