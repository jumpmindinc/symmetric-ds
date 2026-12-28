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
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import org.jumpmind.symmetric.common.TableConstants;

public class ShortFileNameColumnsCustomizer extends ColumnMappingCustomizer {
    static final String SHORT_SIZE = "55";
    private final BooleanSupplier isShortNameRequired;

    public ShortFileNameColumnsCustomizer(BooleanSupplier isShortNameRequired) {
        this.isShortNameRequired = isShortNameRequired;
    }

    @Override
    protected List<ColumnMapping> getColumnMappings() {
        if (!isShortNameRequired.getAsBoolean()) {
            return List.of();
        }
        return Stream.of(TableConstants.SYM_FILE_SNAPSHOT, TableConstants.SYM_FILE_INCOMING)
                .flatMap(tableName -> Stream.of("relative_dir", "file_name")
                        .map(columnName -> new ColumnMapping(tableName, columnName, null, SHORT_SIZE)))
                .toList();
    }
}
