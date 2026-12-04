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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class CheckInAnswerLatestReleaseTest {
    @Test
    void testParseReadsVersionAndLink() throws IOException {
        CheckInAnswerLatestRelease answer = parse(
                "{\"version\":\"3.19.4\",\"link\":\"https://example.com/d\",\"name\":\"x.jar\",\"publishedDate\":\"2026-11-30\",\"sizeBytes\":-1}")
                .orElseThrow();
        assertEquals("3.19.4", answer.getVersion());
        assertEquals(Optional.of("https://example.com/d"), answer.getLink());
    }

    @Test
    void testParseSkipsBooleanNullAndNestedValues() throws IOException {
        CheckInAnswerLatestRelease answer = parse("{\"beta\":true,\"notes\":null,\"build\":12345,\"mirrors\":[\"a\",\"b\"],"
                + "\"meta\":{\"x\":1},\"version\":\"3.18.6\",\"link\":\"https://example.com/d\"}").orElseThrow();
        assertEquals("3.18.6", answer.getVersion());
        assertEquals(Optional.of("https://example.com/d"), answer.getLink());
    }

    @Test
    void testParseKeepsTopLevelObjectsAsSections() throws IOException {
        CheckInAnswerLatestRelease answer = parse("{\"version\":\"3.19.4\",\"notice\":{\"level\":\"info\"},\"build\":12345,\"mirrors\":[\"a\"]}")
                .orElseThrow();
        assertEquals("info", answer.getSection("notice").orElseThrow().get("level").getAsString());
        assertEquals(Optional.empty(), answer.getSection("build"));
        assertEquals(Optional.empty(), answer.getSection("mirrors"));
        assertEquals(Optional.empty(), answer.getSection("missing"));
    }

    @Test
    void testParseIgnoresObjectsInPlaceOfVersionOrLink() throws IOException {
        CheckInAnswerLatestRelease answer = parse("{\"link\":{\"href\":\"https://example.com/d\"},\"version\":\"3.19.4\"}").orElseThrow();
        assertEquals(Optional.empty(), answer.getLink());
        assertEquals(Optional.empty(), answer.getSection("link"));
    }

    @Test
    void testGetSectionReturnsACopy() throws IOException {
        CheckInAnswerLatestRelease answer = parse("{\"version\":\"3.19.4\",\"notice\":{\"level\":\"info\"}}").orElseThrow();
        answer.getSection("notice").orElseThrow().addProperty("level", "changed");
        assertEquals("info", answer.getSection("notice").orElseThrow().get("level").getAsString());
    }

    @Test
    void testParseDropsLinkWithUnacceptedScheme() throws IOException {
        CheckInAnswerLatestRelease answer = parse("{\"version\":\"3.19.1\",\"link\":\"javascript:alert(1)\"}").orElseThrow();
        assertEquals("3.19.1", answer.getVersion());
        assertEquals(Optional.empty(), answer.getLink());
    }

    @Test
    void testParseKeepsPlainHttpLink() throws IOException {
        String link = "http://localhost:7703/files/symmetricds/releases/3.18.3/symmetric-pro-3.18.3-setup.jar";
        assertEquals(Optional.of(link), parse("{\"version\":\"3.18.3\",\"link\":\"" + link + "\"}").orElseThrow().getLink());
    }

    @Test
    void testParseRejectsAnswerWithMarkupInVersion() throws IOException {
        assertEquals(Optional.empty(), parse("{\"version\":\"<img src=x onerror=alert(1)>\",\"link\":\"https://example.com/d\"}"));
    }

    @Test
    void testParseRejectsAnswerWithoutVersion() throws IOException {
        assertEquals(Optional.empty(), parse("{\"link\":\"https://example.com/d\"}"));
    }

    @Test
    void testParseFailsOnBodyThatIsNotAnObject() {
        assertThrows(IllegalStateException.class, () -> parse("[\"3.19.4\"]"));
    }

    @Test
    void testIsAcceptedLink() {
        assertTrue(CheckInAnswerLatestRelease.isAcceptedLink("https://sourceforge.net/projects/symmetricds/files/x.zip/download"));
        assertTrue(CheckInAnswerLatestRelease.isAcceptedLink("HTTPS://example.com/x"));
        assertFalse(CheckInAnswerLatestRelease.isAcceptedLink("/relative/path"));
        assertFalse(CheckInAnswerLatestRelease.isAcceptedLink("file:///etc/passwd"));
        assertFalse(CheckInAnswerLatestRelease.isAcceptedLink("data:text/html,x"));
        assertFalse(CheckInAnswerLatestRelease.isAcceptedLink("https://exa mple.com/x"));
        assertFalse(CheckInAnswerLatestRelease.isAcceptedLink(null));
    }

    @Test
    void testIsAcceptedVersion() {
        assertTrue(CheckInAnswerLatestRelease.isAcceptedVersion("3.19.4"));
        assertTrue(CheckInAnswerLatestRelease.isAcceptedVersion("3.20.0-SNAPSHOT"));
        assertFalse(CheckInAnswerLatestRelease.isAcceptedVersion("v3.19"));
        assertFalse(CheckInAnswerLatestRelease.isAcceptedVersion("3.19 <b>"));
        assertFalse(CheckInAnswerLatestRelease.isAcceptedVersion(""));
    }

    private static Optional<CheckInAnswerLatestRelease> parse(String json) throws IOException {
        return CheckInAnswerLatestRelease.parse(json.getBytes(StandardCharsets.UTF_8));
    }
}
