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

import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Database;
import org.jumpmind.db.model.Table;

public abstract class ColumnMappingCustomizer implements IDbSchemaCustomizer {
    protected abstract List<ColumnMapping> getColumnMappings();

    @Override
    public final void customize(Database database) {
        for (ColumnMapping mapping : getColumnMappings()) {
            Table table = database.findTable(mapping.tableName());
            if (table != null) {
                apply(mapping, table.findColumn(mapping.columnName()));
            }
        }
    }

    private void apply(ColumnMapping mapping, Column column) {
        if (column == null) {
            return;
        }
        if (mapping.mappedType() != null) {
            column.setMappedType(mapping.mappedType());
        }
        if (mapping.size() != null) {
            column.setSize(mapping.size());
        }
    }
}
