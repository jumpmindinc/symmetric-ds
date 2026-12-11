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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
    void rejectsPrimaryKeyColumnsInEveryMode() {
        for (String expression : new String[] { "full", "first,2", "last,2", "hash,key", "null" }) {
            TransformColumn keyColumn = new TransformColumn("SRC", "TGT", true, MaskColumnTransform.NAME, expression);
            keyColumn.setTransformId("t1");
            TransformedData insertData = data(DataEventType.INSERT);
            TransformColumnException e = assertThrows(TransformColumnException.class,
                    () -> transform.transform(null, null, keyColumn, insertData, sourceValues, "SUPER-SECRET", null), expression);
            assertTrue(e.getMessage().contains("primary key"), expression);
            assertTrue(e.getMessage().contains("t1"), expression);
            assertTrue(e.getMessage().contains("TGT"), expression);
            assertFalse(e.getMessage().contains("SUPER-SECRET"), expression);
        }
    }

    @Test
    void rejectsAPrimaryKeyColumnEvenWithAnInvalidExpression() {
        TransformColumn keyColumn = new TransformColumn("SRC", "TGT", true, MaskColumnTransform.NAME, "bogus");
        TransformedData insertData = data(DataEventType.INSERT);
        TransformColumnException e = assertThrows(TransformColumnException.class,
                () -> transform.transform(null, null, keyColumn, insertData, sourceValues, "x", null));
        assertTrue(e.getMessage().contains("primary key"));
    }

    @Test
    void masksANonKeyColumnWithTheSameExpression() throws Exception {
        column.setTransformExpression("hash,key");
        NewAndOldValue result = transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, "secret", null);
        assertEquals("25cf3c44c8f39313e8cbf7c23e22fe8b2ee8b288ee5206b0a6397583a1f7f0ef", result.getNewValue());
    }

    @Test
    void masksOldAndNewValuesWithTheHashKey() throws Exception {
        column.setTransformExpression("hash,key");
        NewAndOldValue result = transform.transform(null, null, column, data(DataEventType.UPDATE), sourceValues, "secret", "secret");
        assertEquals("25cf3c44c8f39313e8cbf7c23e22fe8b2ee8b288ee5206b0a6397583a1f7f0ef", result.getNewValue());
        assertEquals(result.getNewValue(), result.getOldValue());
    }

    @Test
    void sameExpressionOnTwoColumnsGivesTheSameResult() throws Exception {
        TransformColumn other = new TransformColumn("SRC2", "TGT2", false, MaskColumnTransform.NAME, "last,2");
        other.setTransformId("t2");
        column.setTransformExpression("last,2");
        NewAndOldValue first = transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, "abcdef", null);
        NewAndOldValue second = transform.transform(null, null, other, data(DataEventType.INSERT), sourceValues, "abcdef", null);
        assertEquals("****ef", first.getNewValue());
        assertEquals(first.getNewValue(), second.getNewValue());
    }

    @Test
    void changingTheExpressionTakesEffectOnTheNextCall() throws Exception {
        column.setTransformExpression("full");
        assertEquals("********", transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, "abcdef", null).getNewValue());
        column.setTransformExpression("last,2");
        assertEquals("****ef", transform.transform(null, null, column, data(DataEventType.INSERT), sourceValues, "abcdef", null).getNewValue());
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
        TransformedData insertData = data(DataEventType.INSERT);
        TransformColumnException e = assertThrows(TransformColumnException.class,
                () -> transform.transform(null, null, column, insertData, sourceValues, "SUPER-SECRET", null));
        assertTrue(e.getMessage().contains("t1"));
        assertTrue(e.getMessage().contains("TGT"));
        assertTrue(e.getMessage().contains("mask"));
        assertFalse(e.getMessage().contains("SUPER-SECRET"));
    }

    @Test
    void invalidExpressionKeepsTheOriginalCause() {
        column.setTransformExpression("first,abc");
        TransformedData insertData = data(DataEventType.INSERT);
        TransformColumnException e = assertThrows(TransformColumnException.class,
                () -> transform.transform(null, null, column, insertData, sourceValues, "x", null));
        assertInstanceOf(IllegalArgumentException.class, e.getCause());
    }

    @Test
    void invalidExpressionFailsEveryTimeAndIsNeverCached() {
        column.setTransformExpression("first,abc");
        for (int i = 0; i < 3; i++) {
            TransformedData insertData = data(DataEventType.INSERT);
            assertThrows(TransformColumnException.class,
                    () -> transform.transform(null, null, column, insertData, sourceValues, "x", null));
        }
    }

    @Test
    void hashWithoutAKeyFailsWithClearError() {
        column.setTransformExpression("hash");
        TransformedData insertData = data(DataEventType.INSERT);
        TransformColumnException e = assertThrows(TransformColumnException.class,
                () -> transform.transform(null, null, column, insertData, sourceValues, "SUPER-SECRET", null));
        assertTrue(e.getMessage().contains("requires a key"));
        assertFalse(e.getMessage().contains("SUPER-SECRET"));
    }

    @Test
    void missingExpressionFailsWithClearError() {
        column.setTransformExpression(null);
        TransformedData insertData = data(DataEventType.INSERT);
        assertThrows(TransformColumnException.class,
                () -> transform.transform(null, null, column, insertData, sourceValues, "x", null));
        column.setTransformExpression("  ");
        assertThrows(TransformColumnException.class,
                () -> transform.transform(null, null, column, insertData, sourceValues, "x", null));
    }
}
