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
package org.jumpmind.util;

import java.util.Map;

/**
 * Wraps a value that must not reach the log when masking is on. The text is produced when {@link #toString()} is called, so a change to {@link LogMasking}
 * applies to the next log line.
 * 
 * <pre>
 * log.warn("Failed row {} in {}", LogData.csv(rowData), tableName);
 * </pre>
 */
public final class LogData {
    private enum Kind {
        VALUE, VALUES, CSV, ROW, TEXT
    }

    private final Kind kind;
    private final Object payload;

    private LogData(Kind kind, Object payload) {
        this.kind = kind;
        this.payload = payload;
    }

    public static LogData value(Object value) {
        return new LogData(Kind.VALUE, value);
    }

    public static LogData values(Object[] values) {
        return new LogData(Kind.VALUES, values);
    }

    public static LogData csv(String csvRow) {
        return new LogData(Kind.CSV, csvRow);
    }

    /** A row or map. Keys, which are column names, are kept and values are masked. */
    public static LogData row(Map<String, ?> row) {
        return new LogData(Kind.ROW, row);
    }

    /** A string that is sensitive as a whole, such as SQL with values written into it. */
    public static LogData text(String text) {
        return new LogData(Kind.TEXT, text);
    }

    @Override
    public String toString() {
        ILogValueMasker masker = LogMasking.current();
        try {
            return masker == null ? plain() : masked(masker);
        } catch (RuntimeException e) {
            return masker == null ? String.valueOf(payload) : LogMasking.FAILED;
        }
    }

    private String plain() {
        return switch (kind) {
            case VALUES -> payload == null ? "null" : java.util.Arrays.toString((Object[]) payload);
            default -> String.valueOf(payload);
        };
    }

    private String masked(ILogValueMasker masker) {
        if (payload == null) {
            return "null";
        }
        switch (kind) {
            case CSV:
                return masker.maskCsvRow((String) payload);
            case TEXT:
                return masker.mask((String) payload);
            case VALUES: {
                StringBuilder sb = new StringBuilder("[");
                Object[] values = (Object[]) payload;
                for (int i = 0; i < values.length; i++) {
                    if (i > 0) {
                        sb.append(", ");
                    }
                    sb.append(maskOne(masker, values[i]));
                }
                return sb.append(']').toString();
            }
            case ROW: {
                StringBuilder sb = new StringBuilder("{");
                boolean first = true;
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) payload).entrySet()) {
                    if (!first) {
                        sb.append(", ");
                    }
                    first = false;
                    sb.append(entry.getKey()).append('=').append(maskOne(masker, entry.getValue()));
                }
                return sb.append('}').toString();
            }
            default:
                return maskOne(masker, payload);
        }
    }

    private static String maskOne(ILogValueMasker masker, Object value) {
        return value == null ? "null" : masker.mask(String.valueOf(value));
    }
}
