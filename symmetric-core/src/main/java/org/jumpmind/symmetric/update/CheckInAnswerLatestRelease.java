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
package org.jumpmind.symmetric.update;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

/**
 * The getlatest answer: the latest version and its download link. The server's values end up in the console, so a version must look like a version and a link
 * must be an absolute http or https URI; an unaccepted link is dropped and an unaccepted version drops the whole answer. Every other top-level JSON object is
 * kept as a named section, which an edition reads in UpdateService.acceptAnswer and validates itself.
 */
public class CheckInAnswerLatestRelease {
    private static final Pattern ACCEPTED_VERSION = Pattern.compile("\\d[\\dA-Za-z.\\-]{0,49}");
    private static final String FIELD_VERSION = "version";
    private static final String FIELD_LINK = "link";
    private static final Set<String> FIELD_NAMES = Set.of(FIELD_VERSION, FIELD_LINK);
    private static final Set<String> ACCEPTED_LINK_SCHEMES = Set.of("http", "https");
    private final String version;
    private final String link;
    private final Map<String, JsonObject> sections;

    private CheckInAnswerLatestRelease(String version, String link, Map<String, JsonObject> sections) {
        this.version = version;
        this.link = link;
        this.sections = Collections.unmodifiableMap(sections);
    }

    public static Optional<CheckInAnswerLatestRelease> parse(byte[] body) throws IOException {
        String version = null;
        String link = null;
        Map<String, JsonObject> sections = new LinkedHashMap<>();
        try (JsonReader reader = new JsonReader(new StringReader(new String(body, StandardCharsets.UTF_8)))) {
            reader.beginObject();
            while (reader.hasNext()) {
                String fieldName = reader.nextName();
                if (reader.peek() == JsonToken.BEGIN_OBJECT && !FIELD_NAMES.contains(fieldName)) {
                    sections.put(fieldName, JsonParser.parseReader(reader).getAsJsonObject());
                } else if (reader.peek() != JsonToken.STRING) {
                    reader.skipValue();
                } else if (FIELD_VERSION.equals(fieldName)) {
                    version = reader.nextString();
                } else if (FIELD_LINK.equals(fieldName)) {
                    link = reader.nextString();
                } else {
                    reader.skipValue();
                }
            }
            reader.endObject();
        }
        if (!isAcceptedVersion(version)) {
            return Optional.empty();
        }
        return Optional.of(new CheckInAnswerLatestRelease(version, isAcceptedLink(link) ? link : null, sections));
    }

    public static boolean isAcceptedVersion(String version) {
        return version != null && ACCEPTED_VERSION.matcher(version).matches();
    }

    public static boolean isAcceptedLink(String link) {
        if (link == null) {
            return false;
        }
        try {
            URI uri = new URI(link);
            return uri.isAbsolute() && uri.getHost() != null && ACCEPTED_LINK_SCHEMES.contains(uri.getScheme().toLowerCase(Locale.ROOT));
        } catch (URISyntaxException e) {
            return false;
        }
    }

    public String getVersion() {
        return version;
    }

    public Optional<String> getLink() {
        return Optional.ofNullable(link);
    }

    public Optional<JsonObject> getSection(String name) {
        return Optional.ofNullable(sections.get(name)).map(JsonObject::deepCopy);
    }
}
