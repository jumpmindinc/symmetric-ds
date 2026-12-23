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
package org.jumpmind.symmetric.db.schema;

import java.util.List;

import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.exception.IoException;

public class SymmetricSchemaLoader {
    public static final String SYMMETRIC_SCHEMA_RESOURCE = "/symmetric-schema.xml";
    public static final String CONSOLE_SCHEMA_RESOURCE = "/console-schema.xml";
    private final IDatabasePlatform platform;
    private final List<IDbSchemaCustomizer> customizers;

    public SymmetricSchemaLoader(IDatabasePlatform platform, List<IDbSchemaCustomizer> customizers) {
        this.platform = platform;
        this.customizers = customizers;
    }

    public Database load() {
        Database database = loadBase();
        customizers.forEach(customizer -> customizer.customize(database));
        return database;
    }

    private Database loadBase() {
        Database database = new Database();
        for (String resourceName : List.of(SYMMETRIC_SCHEMA_RESOURCE, CONSOLE_SCHEMA_RESOURCE)) {
            for (Table table : loadResource(platform, resourceName).getTables()) {
                database.addTable(table);
            }
        }
        return database;
    }

    static Database loadResource(IDatabasePlatform platform, String resourceName) {
        try {
            return platform.readDatabaseFromXml(resourceName, true);
        } catch (IoException ex) {
            return new Database();
        }
    }
}
