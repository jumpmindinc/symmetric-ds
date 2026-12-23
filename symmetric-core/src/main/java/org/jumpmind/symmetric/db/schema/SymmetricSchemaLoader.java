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

import org.apache.commons.lang3.StringUtils;
import org.jumpmind.db.io.DatabaseXmlParseException;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.schema.AbstractDbSchemaLoader;
import org.jumpmind.exception.IoException;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.service.IParameterService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SymmetricSchemaLoader extends AbstractDbSchemaLoader {
    public static final String SYMMETRIC_SCHEMA_RESOURCE = "/symmetric-schema.xml";
    public static final String CONSOLE_SCHEMA_RESOURCE = "/console-schema.xml";
    private static final Logger log = LoggerFactory.getLogger(SymmetricSchemaLoader.class);
    private final IParameterService parameterService;

    /** Loads the schema with unprefixed table names and without extra tables. */
    public SymmetricSchemaLoader(IDatabasePlatform platform) {
        this(platform, null);
    }

    public SymmetricSchemaLoader(IDatabasePlatform platform, IParameterService parameterService) {
        super(platform);
        this.parameterService = parameterService;
    }

    @Override
    public Database load() {
        Database database = super.load();
        if (parameterService != null) {
            platform.prefixDatabase(parameterService.getTablePrefix(), database);
            addExtraTables(database);
        }
        return database;
    }

    @Override
    protected List<String> getSchemaResourceNames() {
        return List.of(SYMMETRIC_SCHEMA_RESOURCE, CONSOLE_SCHEMA_RESOURCE);
    }

    @Override
    protected Database loadResource(String resourceName) {
        try {
            return super.loadResource(resourceName);
        } catch (DatabaseXmlParseException ex) {
            throw ex;
        } catch (IoException ex) {
            if (!CONSOLE_SCHEMA_RESOURCE.equals(resourceName)) {
                throw ex;
            }
            log.debug("Skipping optional schema resource {}", resourceName, ex);
            return new Database();
        }
    }

    private void addExtraTables(Database database) {
        String extraTablesResource = parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES);
        if (StringUtils.isBlank(extraTablesResource)) {
            return;
        }
        try {
            addRelations(database, super.loadResource(extraTablesResource));
        } catch (RuntimeException ex) {
            log.error("Failed to read extra tables from {}", extraTablesResource, ex);
        }
    }
}
