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
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Immutable settings for {@link SensitiveDataMasker}, built with the factory methods or parsed from a transform expression (see {@link #EXPECTED_SYNTAX}). For
 * full and hash, everything after the first comma is the replacement or salt.
 */
public class MaskOptions {
    public static final String DEFAULT_REPLACEMENT = "********";
    public static final char DEFAULT_MASK_CHAR = '*';
    public static final String EXPECTED_SYNTAX = "full[,replacement] | first,N | last,N | hash[,salt] | null";

    public enum Mode {
        FULL("full"), FIRST("first"), LAST("last"), HASH("hash"), NULL("null");

        private final String token;

        Mode(String token) {
            this.token = token;
        }

        public String getToken() {
            return token;
        }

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

    public static final List<String> MODE_TOKENS = Collections
            .unmodifiableList(Arrays.stream(Mode.values()).map(Mode::getToken).collect(Collectors.toList()));
    private final Mode mode;
    private final String replacement;
    private final int keepCount;
    private final String salt;

    private MaskOptions(Mode mode, String replacement, int keepCount, String salt) {
        this.mode = mode;
        this.replacement = replacement;
        this.keepCount = keepCount;
        this.salt = salt;
    }

    public static MaskOptions full() {
        return full(null);
    }

    public static MaskOptions full(String replacement) {
        return new MaskOptions(Mode.FULL, replacement == null || replacement.isEmpty() ? DEFAULT_REPLACEMENT : replacement, 0, null);
    }

    public static MaskOptions keepFirst(int count) {
        return partial(Mode.FIRST, count);
    }

    public static MaskOptions keepLast(int count) {
        return partial(Mode.LAST, count);
    }

    private static MaskOptions partial(Mode mode, int count) {
        if (count < 0) {
            throw new IllegalArgumentException("The number of characters to keep must be zero or greater");
        }
        return new MaskOptions(mode, null, count, null);
    }

    public static MaskOptions hash() {
        return hash(null);
    }

    public static MaskOptions hash(String salt) {
        return new MaskOptions(Mode.HASH, null, 0, salt == null || salt.isEmpty() ? null : salt);
    }

    public static MaskOptions nullValue() {
        return new MaskOptions(Mode.NULL, null, 0, null);
    }

    /**
     * Parses a mask expression. The thrown message never contains a replacement string or salt.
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
        switch (mode) {
            case FULL:
                return full(argument);
            case HASH:
                return hash(argument);
            case NULL:
                if (argument != null) {
                    throw new IllegalArgumentException("The 'null' mode does not take any options. Expected: " + EXPECTED_SYNTAX);
                }
                return nullValue();
            case FIRST:
            case LAST:
                return partial(mode, parseCount(mode.getToken(), argument));
            default:
                throw new IllegalStateException("Unsupported mask mode");
        }
    }

    private static int parseCount(String modeToken, String argument) {
        if (argument == null || argument.trim().isEmpty()) {
            throw new IllegalArgumentException("The '" + modeToken + "' mode requires the number of characters to keep, as in '" + modeToken
                    + ",4'");
        }
        try {
            int count = Integer.parseInt(argument.trim());
            if (count < 0) {
                throw new IllegalArgumentException("The number of characters to keep for '" + modeToken + "' must be zero or greater");
            }
            return count;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("The number of characters to keep for '" + modeToken + "' must be a whole number");
        }
    }

    public Mode getMode() {
        return mode;
    }

    public String getReplacement() {
        return replacement;
    }

    public int getKeepCount() {
        return keepCount;
    }

    public String getSalt() {
        return salt;
    }

    /** The salt is deliberately left out. */
    @Override
    public String toString() {
        return "MaskOptions[mode=" + mode + "]";
    }
}
