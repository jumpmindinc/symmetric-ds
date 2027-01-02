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

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Guards against a log call that passes row data without {@code LogData}. It reads the source of the modules that handle row data and fails for a log call that
 * uses a method returning row data or a where clause without wrapping it, so a new call cannot leak the data when log masking is on.
 */
class LogCallsMaskRowDataTest {
    private static final List<String> MODULES = List.of("symmetric-util", "symmetric-db", "symmetric-jdbc", "symmetric-io", "symmetric-core",
            "symmetric-client");
    private static final Pattern LOG_CALL = Pattern.compile("\\blog(?:ger)?\\.(?:trace|debug|info|warn|error)\\(");
    /** Methods whose result is row data, or a where clause that holds it. */
    private static final Pattern ROW_DATA = Pattern.compile(
            "\\.(?:getCsvData|getParsedData|getPkData|getRowData|getOldData|getResolvedData|toColumnNameValuePairs|toKeyColumnValuePairs|getWhereSql|getKeyValues|getColumnValues|getObjectValues)\\(");
    private static final Pattern MASKED = Pattern.compile("LogData\\.|LogMasking\\.|sqlForLog\\(");

    @Test
    void logCallsDoNotPassRowDataWithoutMasking() throws IOException {
        List<String> found = new ArrayList<>();
        for (String module : MODULES) {
            Path root = Paths.get("..", module, "src", "main", "java");
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                    check(file, found);
                }
            }
        }
        assertTrue(found.isEmpty(), "Log calls that pass row data without LogData. Wrap the value, as in LogData.csv(...) or LogData.text(...):\n"
                + String.join("\n", found));
    }

    private void check(Path file, List<String> found) throws IOException {
        String source = Files.readString(file);
        Matcher call = LOG_CALL.matcher(source);
        while (call.find()) {
            String statement = statementFrom(source, call.end());
            if (ROW_DATA.matcher(statement).find() && !MASKED.matcher(statement).find()) {
                int line = (int) source.substring(0, call.start()).chars().filter(c -> c == '\n').count() + 1;
                found.add(file.getFileName() + ":" + line);
            }
        }
    }

    /** The text of the call up to its closing parenthesis. */
    private String statementFrom(String source, int start) {
        int depth = 1;
        int i = start;
        boolean inString = false;
        while (i < source.length() && depth > 0) {
            char c = source.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            }
            i++;
        }
        return source.substring(start, Math.min(i, source.length()));
    }
}
