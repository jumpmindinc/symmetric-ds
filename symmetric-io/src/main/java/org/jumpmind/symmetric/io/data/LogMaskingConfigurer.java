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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jumpmind.util.LogMasking;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns the value of the log masking parameter into a masker for {@link LogMasking}. Called whenever parameters are read, so it does nothing when the value has
 * not changed.
 */
public final class LogMaskingConfigurer {
    private static final Logger log = LoggerFactory.getLogger(LogMaskingConfigurer.class);
    private static final Map<String, String> configured = new ConcurrentHashMap<>();

    private LogMaskingConfigurer() {
    }

    /**
     * @param owner
     *            the engine name, so that engines in one JVM do not turn off each other's masking
     * @param mode
     *            a {@link MaskOptions} expression, or blank to turn masking off. An invalid expression masks every value completely and logs a warning.
     */
    public static synchronized void configure(String owner, String mode) {
        String key = String.valueOf(owner);
        String wanted = mode == null ? "" : mode.trim();
        if (wanted.equals(configured.get(key)) || (wanted.isEmpty() && !configured.containsKey(key))) {
            return;
        }
        if (wanted.isEmpty()) {
            LogMasking.disable(key);
            configured.remove(key);
            log.info("Masking of values in log output is off");
            return;
        }
        MaskOptions options;
        try {
            options = MaskOptions.parse(wanted);
        } catch (IllegalArgumentException e) {
            log.warn("Invalid log masking mode, masking every value completely. {}", e.getMessage());
            options = MaskOptions.full();
        }
        LogMasking.install(key, new SensitiveDataMasker(options));
        configured.put(key, wanted);
        log.info("Masking of values in log output is on, mode is {}", options.getMode().getToken());
    }
}
