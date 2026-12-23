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
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Replaces a value with its HMAC-SHA256, written as lowercase hexadecimal. The keyed {@link Mac} is built once and never used directly, only cloned for each
 * value, so one instance can be shared by many threads.
 */
final class HashMask implements MaskStrategy {
    private static final String ALGORITHM = "HmacSHA256";
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private final Mac prototype;

    HashMask(String key) {
        if (key == null || key.isEmpty()) {
            throw new IllegalArgumentException("The 'hash' mode requires a key, as in 'hash,key'");
        }
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            mac.clone();
            this.prototype = mac;
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HMAC-SHA256 is not available", e);
        } catch (CloneNotSupportedException e) {
            throw new IllegalStateException("The security provider does not support cloning HMAC-SHA256", e);
        }
    }

    @Override
    public String mask(String value) {
        try {
            Mac mac = (Mac) prototype.clone();
            byte[] bytes = mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
            char[] hex = new char[bytes.length * 2];
            for (int i = 0; i < bytes.length; i++) {
                hex[i * 2] = HEX[(bytes[i] >> 4) & 0xF];
                hex[i * 2 + 1] = HEX[bytes[i] & 0xF];
            }
            return new String(hex);
        } catch (CloneNotSupportedException e) {
            throw new IllegalStateException("The security provider does not support cloning HMAC-SHA256", e);
        }
    }
}
