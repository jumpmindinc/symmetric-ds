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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Process-wide switch for masking values in log output. Masking is off until a masker is installed.
 * <p>
 * Several engines can run in one JVM, so each installs under its own owner name. Masking stays on while any owner has a masker installed, so one engine turning
 * it off cannot expose values for another engine that still wants them. If owners installed different maskers, the most recently installed one is used.
 */
public final class LogMasking {
    /** What is written in place of a value when a masker fails. */
    public static final String FAILED = "********";
    private static final Map<String, ILogValueMasker> owners = new LinkedHashMap<>();
    private static volatile ILogValueMasker active;

    private LogMasking() {
    }

    public static synchronized void install(String owner, ILogValueMasker masker) {
        if (masker == null) {
            throw new IllegalArgumentException("A masker is required");
        }
        String key = String.valueOf(owner);
        owners.remove(key);
        owners.put(key, masker);
        active = masker;
    }

    /** Removes the owner's masker. Masking turns off when no owner is left. */
    public static synchronized void disable(String owner) {
        owners.remove(String.valueOf(owner));
        ILogValueMasker last = null;
        for (ILogValueMasker masker : owners.values()) {
            last = masker;
        }
        active = last;
    }

    public static boolean isEnabled() {
        return active != null;
    }

    /** @return the masker in use, or null when masking is off */
    static ILogValueMasker current() {
        return active;
    }

    /** Masks the value, or returns it as is when masking is off. */
    public static String mask(String value) {
        ILogValueMasker masker = active;
        if (masker == null) {
            return value;
        }
        try {
            return masker.mask(value);
        } catch (RuntimeException e) {
            return FAILED;
        }
    }

    public static String maskCsvRow(String csvRow) {
        ILogValueMasker masker = active;
        if (masker == null) {
            return csvRow;
        }
        try {
            return masker.maskCsvRow(csvRow);
        } catch (RuntimeException e) {
            return FAILED;
        }
    }

    /**
     * The message to log or store for an exception. When masking is on and an {@link java.sql.SQLException} is the exception or anywhere in its cause chain,
     * only the class names, SQL state and vendor code are returned, because driver messages often contain values and a wrapper copies its cause's text into its
     * own message. Any other exception keeps its message, since its text is built by code that wraps values in {@link LogData} itself.
     */
    public static String safeMessage(Throwable error) {
        if (error == null) {
            return null;
        }
        if (active != null) {
            java.sql.SQLException sql = ExceptionUtils.unwrapSqlException(error);
            if (sql != null) {
                String summary = sql.getClass().getSimpleName() + " [SQLState=" + sql.getSQLState() + " ErrorCode=" + sql.getErrorCode() + "]";
                return sql == error ? summary : error.getClass().getSimpleName() + " caused by " + summary;
            }
        }
        return error.getMessage();
    }
}
