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
package org.jumpmind.db.schema;

import java.util.List;

import org.jumpmind.db.io.DatabaseXmlParseException;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.model.View;
import org.jumpmind.db.platform.IDatabasePlatform;

public abstract class AbstractDbSchemaLoader implements IDbSchemaLoader {
    protected final IDatabasePlatform platform;

    protected AbstractDbSchemaLoader(IDatabasePlatform platform) {
        this.platform = platform;
    }

    protected abstract List<String> getSchemaResourceNames();

    @Override
    public Database load() {
        Database database = new Database();
        for (String resourceName : getSchemaResourceNames()) {
            addRelations(database, loadResource(resourceName));
        }
        return database;
    }

    protected void addRelations(Database database, Database source) {
        for (Table table : source.getTables()) {
            database.addTable(table);
        }
        for (View view : source.getViews()) {
            database.addView(view);
        }
    }

    /** Override to read from another kind of source or to tolerate a missing resource. */
    protected Database loadResource(String resourceName) {
        try {
            return platform.readDatabaseFromXml(resourceName, true);
        } catch (DatabaseXmlParseException ex) {
            throw new DatabaseXmlParseException("Unable to parse schema resource " + resourceName + ". " + ex.getMessage(), ex);
        }
    }
}
