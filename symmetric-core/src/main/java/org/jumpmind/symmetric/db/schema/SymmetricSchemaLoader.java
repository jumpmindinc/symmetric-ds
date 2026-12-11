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

import org.apache.commons.lang3.StringUtils;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.exception.IoException;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.db.OutgoingBatchStatusIndexSelector;
import org.jumpmind.symmetric.service.IParameterService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SymmetricSchemaLoader {
    public static final String SYMMETRIC_SCHEMA_RESOURCE = "/symmetric-schema.xml";
    public static final String CONSOLE_SCHEMA_RESOURCE = "/console-schema.xml";
    private static final Logger log = LoggerFactory.getLogger(SymmetricSchemaLoader.class);
    private final IDatabasePlatform platform;
    private final IParameterService parameterService;

    public SymmetricSchemaLoader(IDatabasePlatform platform, IParameterService parameterService) {
        this.platform = platform;
        this.parameterService = parameterService;
    }

    public Database load() {
        Database database = loadBase();
        OutgoingBatchStatusIndexSelector.removeUnusedStatusIndex(database, parameterService.is(ParameterConstants.SYNC_USE_READY_QUEUES));
        platform.prefixDatabase(parameterService.getTablePrefix(), database);
        return merge(database, loadExtra());
    }

    public Database loadBase() {
        return merge(loadResource(SYMMETRIC_SCHEMA_RESOURCE), loadResource(CONSOLE_SCHEMA_RESOURCE));
    }

    public Database loadExtra() {
        String extraTablesResource = parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES);
        if (StringUtils.isBlank(extraTablesResource)) {
            return new Database();
        }
        try {
            return loadResource(extraTablesResource);
        } catch (RuntimeException ex) {
            log.error("Failed to read extra tables from {}", extraTablesResource, ex);
            return new Database();
        }
    }

    public static Database merge(Database... databases) {
        Database merged = new Database();
        for (Database database : databases) {
            for (Table table : database.getTables()) {
                merged.addTable(table);
            }
        }
        return merged;
    }

    private Database loadResource(String resourceName) {
        try {
            return platform.readDatabaseFromXml(resourceName, true);
        } catch (IoException ex) {
            return new Database();
        }
    }
}
