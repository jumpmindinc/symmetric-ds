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

/**
 * Keeps the first or last characters of a value and replaces the rest. A value with no more characters than the count is returned as is.
 */
final class PartialMask implements MaskStrategy {
    private final boolean keepFirst;
    private final int count;

    PartialMask(boolean keepFirst, int count) {
        if (count < 0) {
            throw new IllegalArgumentException("The number of characters to keep must be zero or greater");
        }
        this.keepFirst = keepFirst;
        this.count = count;
    }

    @Override
    public String mask(String value) {
        int length = value.codePointCount(0, value.length());
        if (length <= count) {
            return value;
        }
        StringBuilder sb = new StringBuilder(value.length());
        int hidden = length - count;
        if (keepFirst) {
            sb.append(value, 0, value.offsetByCodePoints(0, count));
            appendMask(sb, hidden);
        } else {
            appendMask(sb, hidden);
            sb.append(value, value.offsetByCodePoints(0, hidden), value.length());
        }
        return sb.toString();
    }

    private void appendMask(StringBuilder sb, int hiddenCount) {
        for (int i = 0; i < hiddenCount; i++) {
            sb.append(MaskOptions.DEFAULT_MASK_CHAR);
        }
    }
}
