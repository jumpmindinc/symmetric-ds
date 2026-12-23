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
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.model.View;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.service.IParameterService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AddExtraTablesCustomizer implements IDbSchemaCustomizer {
    private static final Logger log = LoggerFactory.getLogger(AddExtraTablesCustomizer.class);
    private final IDatabasePlatform platform;
    private final IParameterService parameterService;

    public AddExtraTablesCustomizer(IDatabasePlatform platform, IParameterService parameterService) {
        this.platform = platform;
        this.parameterService = parameterService;
    }

    @Override
    public void customize(Database database) {
        String extraTablesResource = parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES);
        if (StringUtils.isBlank(extraTablesResource)) {
            return;
        }
        try {
            Database extraDatabase = new SymmetricSchemaLoader(platform).loadResource(extraTablesResource);
            for (Table table : extraDatabase.getTables()) {
                database.addTable(table);
            }
            for (View view : extraDatabase.getViews()) {
                database.addView(view);
            }
        } catch (RuntimeException ex) {
            log.error("Failed to read extra tables from {}", extraTablesResource, ex);
        }
    }

    @Override
    public List<String> getParameterNames() {
        return List.of(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES);
    }
}
