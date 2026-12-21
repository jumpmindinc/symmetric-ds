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

import java.util.Arrays;
import java.util.Map;
import java.util.StringJoiner;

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
        VALUE {
            @Override
            String masked(ILogValueMasker masker, Object payload) {
                return maskOne(masker, payload);
            }
        },
        VALUES {
            @Override
            String plain(Object payload) {
                return Arrays.toString((Object[]) payload);
            }

            @Override
            String masked(ILogValueMasker masker, Object payload) {
                StringJoiner joined = new StringJoiner(", ", "[", "]");
                for (Object value : (Object[]) payload) {
                    joined.add(maskOne(masker, value));
                }
                return joined.toString();
            }
        },
        CSV {
            @Override
            String masked(ILogValueMasker masker, Object payload) {
                return masker.maskCsvRow((String) payload);
            }
        },
        ROW {
            @Override
            String masked(ILogValueMasker masker, Object payload) {
                StringJoiner joined = new StringJoiner(", ", "{", "}");
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) payload).entrySet()) {
                    joined.add(entry.getKey() + "=" + maskOne(masker, entry.getValue()));
                }
                return joined.toString();
            }
        },
        TEXT {
            @Override
            String masked(ILogValueMasker masker, Object payload) {
                return masker.mask((String) payload);
            }
        },
        SQL {
            @Override
            String plain(Object payload) {
                return ((SqlText) payload).sql();
            }

            @Override
            String masked(ILogValueMasker masker, Object payload) {
                return maskSql(masker, (SqlText) payload);
            }
        };

        /** The text when masking is off. Never called with a null payload. */
        String plain(Object payload) {
            return String.valueOf(payload);
        }

        /** The text when masking is on. Never called with a null payload. */
        abstract String masked(ILogValueMasker masker, Object payload);
    }

    /** A SQL statement and the table it is run for, which is null when it is not known. */
    private record SqlText(String sql, String tableName) {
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

    /**
     * A SQL statement that may have values written into it, such as a SQL event. Printed as it is when masking is off. When it is on, the statement verb is
     * kept, the rest of the statement is masked, and the table name is added, since neither the statement nor its values can be classified reliably.
     * 
     * @param tableName
     *            the table the statement is run for, or null
     */
    public static LogData sql(String sql, String tableName) {
        return new LogData(Kind.SQL, sql == null ? null : new SqlText(sql, tableName));
    }

    /** Never returns null, because logging and string concatenation would print it as "null" anyway. */
    @Override
    public String toString() {
        if (payload == null) {
            return "null";
        }
        ILogValueMasker masker = LogMasking.current();
        try {
            String text = masker == null ? kind.plain(payload) : kind.masked(masker, payload);
            return text == null ? "null" : text;
        } catch (RuntimeException e) {
            return masker == null ? String.valueOf(payload) : LogMasking.FAILED;
        }
    }

    private static String maskSql(ILogValueMasker masker, SqlText sqlText) {
        String sql = sqlText.sql().strip();
        int end = 0;
        while (end < sql.length() && Character.isLetter(sql.charAt(end))) {
            end++;
        }
        String verb = sql.substring(0, end);
        String rest = sql.substring(end).strip();
        String shown = verb.isEmpty() ? maskOne(masker, sql) : rest.isEmpty() ? verb : verb + " " + maskOne(masker, rest);
        return sqlText.tableName() == null ? shown : shown + " [table=" + sqlText.tableName() + "]";
    }

    private static String maskOne(ILogValueMasker masker, Object value) {
        if (value == null) {
            return "null";
        }
        String text = masker.mask(String.valueOf(value));
        return text == null ? "null" : text;
    }
}
