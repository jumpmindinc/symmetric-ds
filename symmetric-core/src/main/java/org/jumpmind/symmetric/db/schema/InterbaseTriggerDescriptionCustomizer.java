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

import java.sql.Types;

import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.model.TypeMap;
import org.jumpmind.symmetric.common.TableConstants;

/** Keeps the trigger row width below the Interbase limit of 64K characters. */
public class InterbaseTriggerDescriptionCustomizer implements IDbSchemaCustomizer {
    static final String DESCRIPTION_SIZE = "1024";

    @Override
    public void customize(Database database) {
        Table table = database.findTable(TableConstants.SYM_TRIGGER);
        if (table != null) {
            Column description = table.findColumn("description");
            description.setJdbcTypeCode(Types.VARCHAR);
            description.setMappedType(TypeMap.VARCHAR);
            description.setSize(DESCRIPTION_SIZE);
        }
    }
}
