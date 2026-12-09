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
package org.jumpmind.symmetric.io.data.transform;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.commons.lang3.StringUtils;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.extension.IBuiltInExtensionPoint;
import org.jumpmind.symmetric.io.data.DataContext;
import org.jumpmind.symmetric.io.data.MaskOptions;
import org.jumpmind.symmetric.io.data.SensitiveDataMasker;

/**
 * Masks the column value using {@link SensitiveDataMasker}. The transform expression holds the mode and options, such as <code>full</code>,
 * <code>first,4</code>, <code>last,4</code>, <code>hash,key</code> or <code>null</code>. Both the new and old values are masked. Primary key columns are
 * rejected, because masking can make different keys equal or remove them.
 */
public class MaskColumnTransform implements ISingleNewAndOldValueColumnTransform, IBuiltInExtensionPoint {
    public static final String NAME = "mask";
    private final Map<String, SensitiveDataMasker> maskers = new ConcurrentHashMap<String, SensitiveDataMasker>();

    public String getName() {
        return NAME;
    }

    public boolean isExtractColumnTransform() {
        return true;
    }

    public boolean isLoadColumnTransform() {
        return true;
    }

    public NewAndOldValue transform(IDatabasePlatform platform, DataContext context, TransformColumn column, TransformedData data,
            Map<String, String> sourceValues, String newValue, String oldValue) throws IgnoreColumnException, IgnoreRowException {
        if (column.isPk()) {
            throw new TransformColumnException(String.format("The '%s' transform cannot be used on a primary key column. Transform '%s' column '%s'",
                    NAME, column.getTransformId(), column.getTargetColumnName()));
        }
        SensitiveDataMasker masker = getMasker(column);
        NewAndOldValue result = new NewAndOldValue(column, data, masker.mask(newValue));
        if (oldValue != null) {
            result.setOldValue(masker.mask(oldValue));
        }
        return result;
    }

    private SensitiveDataMasker getMasker(TransformColumn column) {
        String expression = column.getTransformExpression();
        if (StringUtils.isBlank(expression)) {
            return createMasker(column);
        }
        return maskers.computeIfAbsent(expression, key -> createMasker(column));
    }

    private SensitiveDataMasker createMasker(TransformColumn column) {
        try {
            return new SensitiveDataMasker(MaskOptions.parse(column.getTransformExpression()));
        } catch (IllegalArgumentException e) {
            throw new TransformColumnException(String.format("Invalid '%s' transform expression for transform '%s' column '%s': %s", NAME,
                    column.getTransformId(), column.getTargetColumnName(), e.getMessage()), e);
        }
    }
}
