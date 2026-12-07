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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.jumpmind.symmetric.io.data.DataEventType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MaskColumnTransformTest {
    private MaskColumnTransform transform;
    private TransformColumn column;
    private Map<String, String> sourceValues;

    @BeforeEach
    void setup() {
        transform = new MaskColumnTransform();
        column = new TransformColumn("SRC", "TGT", false, MaskColumnTransform.NAME, "full");
        column.setTransformId("t1");
        sourceValues = new HashMap<>();
    }

    private TransformedData data(DataEventType type) {
        return new TransformedData(null, type, null, null, null);
    }

    @Test
    void nameAndPoints() {
        assertEquals("mask", transform.getName());
        assertTrue(transform.isExtractColumnTransform());
        assertTrue(transform.isLoadColumnTransform());
    }

    @Test
    void masksNewValueOnInsert() throws Exception {
        NewAndOldValue result = transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, "secret", null);
        assertEquals("********", result.getNewValue());
        assertNull(result.getOldValue());
    }

    @Test
    void masksOldValueOnUpdate() throws Exception {
        column.setTransformExpression("last,2");
        NewAndOldValue result = transform.transform(null, null, column, data(DataEventType.UPDATE), sourceValues, "newvalue", "oldvalue");
        assertEquals("******ue", result.getNewValue());
        assertEquals("******ue", result.getOldValue());
    }

    @Test
    void masksOldValueOnUpdateOfPrimaryKey() throws Exception {
        column = new TransformColumn("SRC", "TGT", true, MaskColumnTransform.NAME, "hash");
        NewAndOldValue result = transform.transform(null, null, column, data(DataEventType.UPDATE), sourceValues, "new", "old");
        assertNotEquals(result.getOldValue(), result.getNewValue());
        assertEquals(64, result.getOldValue().length());
    }

    @Test
    void nullAndEmptyArePreserved() throws Exception {
        NewAndOldValue result = transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, null, null);
        assertNull(result.getNewValue());
        result = transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, "", null);
        assertEquals("", result.getNewValue());
    }

    @Test
    void nullModeProducesNull() throws Exception {
        column.setTransformExpression("null");
        NewAndOldValue result = transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, "secret", null);
        assertNull(result.getNewValue());
    }

    @Test
    void invalidExpressionFailsWithClearErrorAndWithoutTheValue() {
        column.setTransformExpression("first,abc");
        TransformColumnException e = assertThrows(TransformColumnException.class,
                () -> transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, "SUPER-SECRET", null));
        assertTrue(e.getMessage().contains("t1"));
        assertTrue(e.getMessage().contains("TGT"));
        assertTrue(e.getMessage().contains("mask"));
        assertFalse(e.getMessage().contains("SUPER-SECRET"));
    }

    @Test
    void missingExpressionFailsWithClearError() {
        column.setTransformExpression(null);
        assertThrows(TransformColumnException.class,
                () -> transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, "x", null));
        column.setTransformExpression("  ");
        assertThrows(TransformColumnException.class,
                () -> transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, "x", null));
    }
}
