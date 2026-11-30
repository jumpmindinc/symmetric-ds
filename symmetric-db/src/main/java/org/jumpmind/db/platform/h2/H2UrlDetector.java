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
package org.jumpmind.db.platform.h2;

public final class H2UrlDetector {
    public static final String H2_FILE_URL_PREFIX = "jdbc:h2:file:";
    public static final String H2_ASYNC_URL_PREFIX = "jdbc:h2:async:";

    private H2UrlDetector() {
    }

    public static boolean isH2FileUrl(String url) {
        return url != null && url.startsWith(H2_FILE_URL_PREFIX);
    }

    public static boolean isH2AsyncUrl(String url) {
        return url != null && url.startsWith(H2_ASYNC_URL_PREFIX);
    }

    public static boolean isH2DbUrl(String url) {
        return isH2FileUrl(url) || isH2AsyncUrl(url);
    }
}
