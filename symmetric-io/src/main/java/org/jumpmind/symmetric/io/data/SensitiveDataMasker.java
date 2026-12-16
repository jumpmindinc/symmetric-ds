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

import org.jumpmind.util.ILogValueMasker;

/**
 * Masks sensitive data values. Works on plain values so that it can be used by column transforms, log output and support snapshots. Instances are immutable and
 * thread safe. The masking itself is done by the strategy for the mode in the options.
 * <p>
 * Null values stay null and empty strings stay empty in every mode. The masker never logs, and its exception messages never contain a value.
 */
public class SensitiveDataMasker implements ILogValueMasker {
    private final MaskOptions options;
    private final MaskStrategy strategy;

    public SensitiveDataMasker(MaskOptions options) {
        if (options == null) {
            throw new IllegalArgumentException("Mask options are required");
        }
        this.options = options;
        this.strategy = options.getStrategy();
    }

    public MaskOptions getOptions() {
        return options;
    }

    @Override
    public int strictness() {
        return options.getMode().getStrictness();
    }

    @Override
    public String mask(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        return strategy.mask(value);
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
    @Override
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
}
