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
package org.jumpmind.symmetric.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.jumpmind.symmetric.io.data.MaskOptions;
import org.jumpmind.symmetric.io.data.SensitiveDataMasker;
import org.jumpmind.util.LogMasking;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns the value of the log masking parameter into a masker for {@link LogMasking}. Called whenever parameters are read, so it does nothing when the value has
 * not changed.
 */
public final class LogMaskingConfigurer {
    private static final Logger log = LoggerFactory.getLogger(LogMaskingConfigurer.class);
    /** The owners whose state has been written to the log, so that the state at startup is logged once even when masking is off. */
    private static final Set<String> reported = new HashSet<>();

    private LogMaskingConfigurer() {
    }

    /** Forgets that the state of the owner was logged, so that an engine that starts again logs its state at startup. */
    public static synchronized void forget(String owner) {
        reported.remove(String.valueOf(owner));
    }

    /** Applies a mode that has no key, see {@link #configure(String, String, String)}. */
    public static synchronized void configure(String owner, String mode) {
        apply(owner, mode, null);
    }

    /**
     * Applies the mode read from all parameters, including the database ones.
     * 
     * @param owner
     *            the engine name, so that engines in one JVM do not turn off each other's masking
     * @param mode
     *            a {@link MaskOptions} expression without a key, or blank to turn masking off. An invalid expression masks every value completely and logs a
     *            warning.
     * @param key
     *            the key of the {@code hash} mode, ignored by the other modes
     */
    public static synchronized void configure(String owner, String mode, String key) {
        apply(owner, mode, key);
    }

    /** Applies a mode that has no key, see {@link #configureFromPropertiesOnly(String, String, String)}. */
    public static synchronized void configureFromPropertiesOnly(String owner, String mode) {
        configureFromPropertiesOnly(owner, mode, null);
    }

    /**
     * Applies the mode read from the properties files only, as when the database parameters are not available, for example while an engine shuts down. The mode
     * saved in the database is then unknown and could be stricter, so a mode the engine already has is kept. The mode only applies when the engine has none
     * yet, which is how it is set at startup. The parameters are those of {@link #configure(String, String, String)}.
     */
    public static synchronized void configureFromPropertiesOnly(String owner, String mode, String key) {
        if (LogMasking.modeOf(owner) != null) {
            return;
        }
        apply(owner, mode, key);
    }

    /**
     * What identifies a setting, to tell whether it has changed. The key is joined with a character that cannot be typed into a parameter, so a mode that holds
     * a comma is never taken for a mode and key. Only a digest of the key is kept, so the key is not in what {@link LogMasking#modeOf(String)} returns.
     */
    private static String identity(String mode, String key) {
        String wanted = mode == null ? "" : mode.trim();
        if (!MaskOptions.Mode.HASH.getToken().equalsIgnoreCase(wanted) || key == null || key.isEmpty()) {
            return wanted;
        }
        return wanted + '\u0000' + digest(key);
    }

    /** The mode and key as the one expression that {@link MaskOptions#parse(String)} reads. */
    private static String expression(String mode, String key) {
        String trimmed = mode.trim();
        boolean hasKey = MaskOptions.Mode.HASH.getToken().equalsIgnoreCase(trimmed) && key != null && !key.isEmpty();
        return hasKey ? trimmed + "," + key : trimmed;
    }

    private static String digest(String key) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The key of the hash mode is only read from its own parameter, so that it is not also kept in the mode. */
    private static void requireKeyInItsOwnParameter(String mode, String key) {
        String token = mode.trim().toLowerCase(Locale.ROOT);
        if (token.startsWith(MaskOptions.Mode.HASH.getToken() + ",")) {
            throw new IllegalArgumentException("The key of the 'hash' mode is set in " + ParameterConstants.LOG_MASK_KEY + ", not in "
                    + ParameterConstants.LOG_MASK_MODE);
        }
        if (token.equals(MaskOptions.Mode.HASH.getToken()) && (key == null || key.isEmpty())) {
            throw new IllegalArgumentException("The 'hash' mode requires a key in " + ParameterConstants.LOG_MASK_KEY);
        }
    }

    private static void apply(String owner, String mode, String key) {
        String wanted = identity(mode, key);
        String current = LogMasking.modeOf(owner);
        boolean firstTime = reported.add(String.valueOf(owner));
        if (!firstTime && wanted.equals(current == null ? "" : current)) {
            return;
        }
        if (wanted.isEmpty()) {
            LogMasking.disable(owner);
            log.info("Masking of values in log output is off");
            return;
        }
        MaskOptions options;
        try {
            requireKeyInItsOwnParameter(mode, key);
            options = MaskOptions.parse(expression(mode, key));
        } catch (IllegalArgumentException e) {
            log.warn("Invalid log masking mode, masking every value completely. {}", e.getMessage());
            options = MaskOptions.full();
        }
        LogMasking.install(owner, wanted, new SensitiveDataMasker(options));
        List<String> others = LogMasking.ownersWithOtherMode(owner, wanted);
        if (!others.isEmpty()) {
            log.warn("The log masking mode of {} differs from the mode of {}. Masking is one setting for the whole JVM, so the strictest mode is used for all.",
                    owner, others);
        }
        log.info("Masking of values in log output is on since {}, mode is {}", LogMasking.maskingStartedAt(owner), options.getMode().getToken());
    }
}
