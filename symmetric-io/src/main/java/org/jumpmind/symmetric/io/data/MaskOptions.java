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

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Immutable settings for {@link SensitiveDataMasker}, built with the factory methods or parsed from a transform expression (see {@link #EXPECTED_SYNTAX}). For
 * full and hash, everything after the first comma is the replacement or key.
 */
public class MaskOptions {
    public static final String DEFAULT_REPLACEMENT = "********";
    public static final char DEFAULT_MASK_CHAR = '*';
    public static final String EXPECTED_SYNTAX = "full[,replacement] | first,N | last,N | hash,key | null";

    public enum Mode {
        FULL("full", 3) {
            @Override
            MaskStrategy create(String argument) {
                return new FullMask(argument);
            }
        },
        FIRST("first", 0) {
            @Override
            MaskStrategy create(String argument) {
                return new PartialMask(true, parseCount(getToken(), argument));
            }
        },
        LAST("last", 1) {
            @Override
            MaskStrategy create(String argument) {
                return new PartialMask(false, parseCount(getToken(), argument));
            }
        },
        HASH("hash", 2) {
            @Override
            MaskStrategy create(String argument) {
                return new HashMask(argument);
            }
        },
        NULL("null", 3) {
            @Override
            MaskStrategy create(String argument) {
                if (argument != null) {
                    throw new IllegalArgumentException("The 'null' mode does not take any options. Expected: " + EXPECTED_SYNTAX);
                }
                return new NullMask();
            }
        };

        private final String token;
        private final int strictness;

        Mode(String token, int strictness) {
            this.token = token;
            this.strictness = strictness;
        }

        /** How little the mode reveals, higher is stricter: full and null hide everything, hash reveals which values are equal, last and first reveal part. */
        public int getStrictness() {
            return strictness;
        }

        public String getToken() {
            return token;
        }

        abstract MaskStrategy create(String argument);

        /**
         * @return the mode for the token, ignoring case and surrounding spaces, or null if there is none
         */
        public static Mode fromToken(String token) {
            if (token != null) {
                String trimmed = token.trim();
                for (Mode mode : values()) {
                    if (mode.token.equalsIgnoreCase(trimmed)) {
                        return mode;
                    }
                }
            }
            return null;
        }
    }

    public static final List<String> MODE_TOKENS = Arrays.stream(Mode.values()).map(Mode::getToken).toList();
    private final Mode mode;
    private final MaskStrategy strategy;

    private MaskOptions(Mode mode, MaskStrategy strategy) {
        this.mode = mode;
        this.strategy = strategy;
    }

    public static MaskOptions full() {
        return full(null);
    }

    public static MaskOptions full(String replacement) {
        return new MaskOptions(Mode.FULL, new FullMask(replacement));
    }

    public static MaskOptions keepFirst(int count) {
        return new MaskOptions(Mode.FIRST, new PartialMask(true, count));
    }

    public static MaskOptions keepLast(int count) {
        return new MaskOptions(Mode.LAST, new PartialMask(false, count));
    }

    public static MaskOptions hash(String key) {
        return new MaskOptions(Mode.HASH, new HashMask(key));
    }

    public static MaskOptions nullValue() {
        return new MaskOptions(Mode.NULL, new NullMask());
    }

    /**
     * Parses a mask expression. The thrown message never contains a replacement string or key.
     * 
     * @throws IllegalArgumentException
     *             if the expression is blank or invalid
     */
    public static MaskOptions parse(String expression) {
        if (expression == null || expression.trim().isEmpty()) {
            throw new IllegalArgumentException("A mask expression is required. Expected: " + EXPECTED_SYNTAX);
        }
        int comma = expression.indexOf(',');
        String modeToken = (comma < 0 ? expression : expression.substring(0, comma)).trim().toLowerCase(Locale.ROOT);
        String argument = comma < 0 ? null : expression.substring(comma + 1);
        Mode mode = Mode.fromToken(modeToken);
        if (mode == null) {
            throw new IllegalArgumentException("Unknown mask mode '" + modeToken + "'. Expected: " + EXPECTED_SYNTAX);
        }
        return new MaskOptions(mode, mode.create(argument));
    }

    private static int parseCount(String modeToken, String argument) {
        if (argument == null || argument.trim().isEmpty()) {
            throw new IllegalArgumentException("The '" + modeToken + "' mode requires the number of characters to keep, as in '" + modeToken
                    + ",4'");
        }
        try {
            return Integer.parseInt(argument.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("The number of characters to keep for '" + modeToken + "' must be a whole number", e);
        }
    }

    public Mode getMode() {
        return mode;
    }

    MaskStrategy getStrategy() {
        return strategy;
    }

    /** The replacement and key are deliberately left out. */
    @Override
    public String toString() {
        return "MaskOptions[mode=" + mode + "]";
    }
}
