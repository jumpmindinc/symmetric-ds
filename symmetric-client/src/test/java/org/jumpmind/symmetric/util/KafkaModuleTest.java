/**
 * Licensed to Jumpmind Inc under one or more contributor
 * license agreements.  See the NOTICE file distributed
 * with this work for additional information regarding
 * copyright ownership.  Jumpmind Inc licenses this file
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
package org.jumpmind.symmetric.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.lang.module.ModuleDescriptor.Version;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

class KafkaModuleTest {
    private static final String FIRST_PATCHED_SNAPPY_VERSION = "1.1.10.9";

    @Test
    void testModuleInstallsPatchedSnappy() throws Exception {
        Properties modules = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/symmetric-modules.properties")) {
            assertNotNull(in);
            modules.load(in);
        }
        List<String> snappyVersions = MavenArtifact.parseCsv(modules.getProperty("kafka"), "").stream()
                .filter(artifact -> "snappy-java".equals(artifact.getArtifactId()))
                .map(MavenArtifact::getVersion).collect(Collectors.toList());
        assertEquals(1, snappyVersions.size());
        String snappyVersion = snappyVersions.get(0);
        assertTrue(Version.parse(snappyVersion).compareTo(Version.parse(FIRST_PATCHED_SNAPPY_VERSION)) >= 0,
                "snappy-java " + snappyVersion + " is older than " + FIRST_PATCHED_SNAPPY_VERSION);
    }
}
