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

import java.net.URISyntaxException;
import java.sql.SQLException;
import java.text.ParseException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Process-wide switch for masking values in log output. Masking is off until a masker is installed.
 * <p>
 * Several engines can run in one JVM, so each installs under its own owner name. Masking stays on while any owner has a masker installed, so one engine turning
 * it off cannot expose values for another engine that still wants them. If owners installed different maskers, the strictest is used for all of them, and the
 * most recently installed of equals.
 */
public final class LogMasking {
    /** What is written in place of a value when a masker fails. */
    public static final String FAILED = "********";
    private static final Map<String, Entry> owners = new LinkedHashMap<>();
    private static volatile ILogValueMasker active;

    private record Entry(String mode, ILogValueMasker masker, Instant since) {
    }

    private LogMasking() {
    }

    /** Same as {@link #install(String, String, ILogValueMasker)} with no mode text. */
    public static synchronized void install(String owner, ILogValueMasker masker) {
        install(owner, null, masker);
    }

    /**
     * @param mode
     *            the setting the masker was built from, so a caller can ask with {@link #modeOf(String)} whether the setting has changed
     */
    public static synchronized void install(String owner, String mode, ILogValueMasker masker) {
        if (masker == null) {
            throw new IllegalArgumentException("A masker is required");
        }
        String key = String.valueOf(owner);
        Entry previous = owners.remove(key);
        // changing the mode of an owner that is already masking does not restart the clock, because what matters is when masking began
        owners.put(key, new Entry(mode, masker, previous == null ? Instant.now() : previous.since()));
        recompute();
    }

    /** @return the other owners whose installed mode text is different from this one */
    public static synchronized List<String> ownersWithOtherMode(String owner, String mode) {
        String key = String.valueOf(owner);
        List<String> others = new ArrayList<>();
        for (Map.Entry<String, Entry> e : owners.entrySet()) {
            if (!e.getKey().equals(key) && e.getValue().mode() != null && !e.getValue().mode().equals(mode)) {
                others.add(e.getKey());
            }
        }
        return others;
    }

    /** @return the mode text the owner's masker was installed with, or null when the owner has no masker or none was given */
    public static synchronized String modeOf(String owner) {
        Entry entry = owners.get(String.valueOf(owner));
        return entry == null ? null : entry.mode();
    }

    /**
     * @return when the owner started masking, or null when it is not masking. This is the time the owner went from off to on, so a log file or stored error
     *         message written before it can hold values.
     */
    public static synchronized Instant maskingStartedAt(String owner) {
        Entry entry = owners.get(String.valueOf(owner));
        return entry == null ? null : entry.since();
    }

    /** Removes the owner's masker. Masking turns off when no owner is left. */
    public static synchronized void disable(String owner) {
        owners.remove(String.valueOf(owner));
        recompute();
    }

    /** The strictest masker wins, and the most recently installed of equals. Owners are kept in install order. */
    private static void recompute() {
        ILogValueMasker best = null;
        for (Entry entry : owners.values()) {
            if (best == null || entry.masker().strictness() >= best.strictness()) {
                best = entry.masker();
            }
        }
        active = best;
    }

    public static boolean isEnabled() {
        return active != null;
    }

    /** @return the masker in use, or null when masking is off */
    static ILogValueMasker current() {
        return active;
    }

    /** Masks the value, or returns it as is when masking is off. Code outside this package uses {@link LogData}. */
    static String mask(String value) {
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

    static String maskCsvRow(String csvRow) {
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
     * The message to log or store for an exception. When masking is on and the exception, or anything in its cause chain, is of a type that copies values into
     * its message (a {@link SQLException}, {@link ParseException}, {@link NumberFormatException}, {@link DateTimeParseException} or
     * {@link URISyntaxException}), only the class names are returned, plus the SQL state and vendor code for a SQL exception. A wrapper copies its cause's text
     * into its own message, so it is reduced too. Any other exception keeps its message, since its text is built by code that wraps values in {@link LogData}
     * itself.
     */
    public static String safeMessage(Throwable error) {
        if (error == null) {
            return null;
        }
        if (active != null) {
            Throwable carrier = valueCarrier(error);
            if (carrier != null) {
                String summary = describe(carrier);
                return carrier == error ? summary : error.getClass().getSimpleName() + " caused by " + summary;
            }
        }
        return error.getMessage();
    }

    /** @return the first throwable in the chain, starting with the error itself, whose type copies values into its message, or null */
    private static Throwable valueCarrier(Throwable error) {
        for (Throwable t : org.apache.commons.lang3.exception.ExceptionUtils.getThrowableList(error)) {
            if (t instanceof SQLException || t instanceof ParseException || t instanceof NumberFormatException
                    || t instanceof DateTimeParseException || t instanceof URISyntaxException) {
                return t;
            }
        }
        return null;
    }

    /** The class name, plus SQL state and vendor code for a SQL exception. Never the message. */
    private static String describe(Throwable t) {
        if (t instanceof SQLException sql) {
            return t.getClass().getSimpleName() + " [SQLState=" + sql.getSQLState() + " ErrorCode=" + sql.getErrorCode() + "]";
        }
        return t.getClass().getSimpleName();
    }

    /**
     * The throwable to pass to a logger, as in {@code log.warn("Failed", LogMasking.safeThrowable(e))}. A logger prints the whole cause chain with every
     * message, so with masking on this returns a copy whose messages are made safe and whose stack traces are the originals. The copy keeps each original class
     * name in its message. A {@link SQLException} is reduced to its SQL state and vendor code, the other value-carrying types of
     * {@link #safeMessage(Throwable)} to their class name, and a wrapper of any of them keeps only its class name. Other messages are kept, as in
     * {@link #safeMessage(Throwable)}. Suppressed exceptions are dropped. With masking off the throwable is returned as is.
     */
    public static Throwable safeThrowable(Throwable error) {
        if (error == null || active == null) {
            return error;
        }
        return sanitize(error, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    /**
     * The message of this exception alone, without its causes, for code that joins the messages of a chain itself. With masking on, a {@link SQLException}
     * gives its SQL state and vendor code, the other value-carrying types and the wrappers of any of them give null, and any other exception keeps its message.
     * With masking off it is {@link Throwable#getMessage()}.
     */
    public static String safeOwnMessage(Throwable error) {
        if (error == null) {
            return null;
        }
        return active == null ? error.getMessage() : ownText(error);
    }

    private static String ownText(Throwable error) {
        Throwable carrier = valueCarrier(error);
        if (carrier == error) {
            return error instanceof SQLException sql ? "SQLState=" + sql.getSQLState() + " ErrorCode=" + sql.getErrorCode() : null;
        }
        return carrier != null ? null : error.getMessage();
    }

    private static Throwable sanitize(Throwable error, Set<Throwable> seen) {
        if (error == null || !seen.add(error)) {
            return null;
        }
        if (error instanceof Sanitized) {
            // already safe, as when the code that logged it sanitized it too
            return error;
        }
        String text = ownText(error);
        Sanitized copy = new Sanitized(error.getClass().getName() + (text == null ? "" : ": " + text), sanitize(error.getCause(), seen));
        copy.setStackTrace(error.getStackTrace());
        return copy;
    }

    /** Printed by a logger as its own class name followed by the message, which holds the original class name. */
    private static final class Sanitized extends Exception {
        private static final long serialVersionUID = 1L;

        Sanitized(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
