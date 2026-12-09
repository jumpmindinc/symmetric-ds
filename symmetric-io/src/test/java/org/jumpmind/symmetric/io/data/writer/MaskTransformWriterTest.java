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
package org.jumpmind.symmetric.io.data.writer;

import java.util.List;
import java.util.Map;

import org.jumpmind.db.DbTestUtils;
import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Table;
import org.jumpmind.symmetric.io.AbstractWriterTest;
import org.jumpmind.symmetric.io.data.CsvData;
import org.jumpmind.symmetric.io.data.DataEventType;
import org.jumpmind.symmetric.io.data.transform.IColumnTransform;
import org.jumpmind.symmetric.io.data.transform.MaskColumnTransform;
import org.jumpmind.symmetric.io.data.transform.TransformColumn;
import org.jumpmind.symmetric.io.data.transform.TransformColumnException;
import org.jumpmind.symmetric.io.data.transform.TransformPoint;
import org.jumpmind.symmetric.io.data.transform.TransformTable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Runs the mask transform through a TransformWriter pipeline. */
public class MaskTransformWriterTest extends AbstractWriterTest {
    protected MockDataWriter mockWriter = new MockDataWriter();

    @BeforeAll
    public static void setup() throws Exception {
        platform = DbTestUtils.createDatabasePlatform(DbTestUtils.ROOT);
    }

    private TransformWriter writer(String expression) {
        Map<String, IColumnTransform<?>> transforms = TransformWriterTest.buildDefaultColumnTransforms();
        TransformWriterTest.addColumnTransform(MaskColumnTransform.NAME, transforms, new MaskColumnTransform());
        TransformColumn id = new TransformColumn("id", "id", true);
        TransformColumn ssn = new TransformColumn("ssn", "ssn", false, MaskColumnTransform.NAME, expression);
        ssn.setTransformId("maskssn");
        TransformColumn name = new TransformColumn("name", "name", false);
        return new TransformWriter(platform, TransformPoint.LOAD, mockWriter, transforms, new TransformTable[] {
                new TransformTable("people", "people_masked", TransformPoint.LOAD, id, ssn, name) });
    }

    private Table table() {
        return new Table("people", new Column("id", true), new Column("ssn"), new Column("name"));
    }

    @Test
    public void testInsertIsMaskedAndOtherColumnsUntouched() {
        mockWriter.reset();
        writeData(writer("last,4"), new TableCsvData(table(),
                new CsvData(DataEventType.INSERT, new String[] { "1", "123-45-6789", "Pat" }),
                new CsvData(DataEventType.INSERT, new String[] { "2", null, "Sam" })));
        List<CsvData> datas = mockWriter.writtenDatas.get("people_masked");
        Assertions.assertEquals(2, datas.size());
        String[] row1 = datas.get(0).getParsedData(CsvData.ROW_DATA);
        Assertions.assertEquals("1", row1[0]);
        Assertions.assertEquals("*******6789", row1[1]);
        Assertions.assertEquals("Pat", row1[2]);
        String[] row2 = datas.get(1).getParsedData(CsvData.ROW_DATA);
        Assertions.assertNull(row2[1]);
    }

    @Test
    public void testHashIsStableAcrossRows() {
        mockWriter.reset();
        writeData(writer("hash,s"), new TableCsvData(table(),
                new CsvData(DataEventType.INSERT, new String[] { "1", "same", "A" }),
                new CsvData(DataEventType.INSERT, new String[] { "2", "same", "B" })));
        List<CsvData> datas = mockWriter.writtenDatas.get("people_masked");
        String h1 = datas.get(0).getParsedData(CsvData.ROW_DATA)[1];
        String h2 = datas.get(1).getParsedData(CsvData.ROW_DATA)[1];
        Assertions.assertEquals(h1, h2);
        Assertions.assertEquals(64, h1.length());
    }

    @Test
    public void testUpdateMasksOldData() {
        mockWriter.reset();
        CsvData update = new CsvData(DataEventType.UPDATE, new String[] { "1" }, new String[] { "1", "999-99-9999", "Pat" });
        update.putParsedData(CsvData.OLD_DATA, new String[] { "1", "123-45-6789", "Pat" });
        writeData(writer("full"), new TableCsvData(table(), update));
        List<CsvData> datas = mockWriter.writtenDatas.get("people_masked");
        Assertions.assertEquals("********", datas.get(0).getParsedData(CsvData.ROW_DATA)[1]);
        String[] old = datas.get(0).getParsedData(CsvData.OLD_DATA);
        Assertions.assertEquals("********", old[1]);
    }

    @Test
    public void testMaskOnAKeyColumnFailsTheBatchLoudly() {
        mockWriter.reset();
        errorExpected = false;
        Map<String, IColumnTransform<?>> transforms = TransformWriterTest.buildDefaultColumnTransforms();
        TransformWriterTest.addColumnTransform(MaskColumnTransform.NAME, transforms, new MaskColumnTransform());
        TransformColumn maskedKey = new TransformColumn("id", "id", true, MaskColumnTransform.NAME, "hash,key");
        maskedKey.setTransformId("maskkey");
        TransformWriter keyWriter = new TransformWriter(platform, TransformPoint.LOAD, mockWriter, transforms, new TransformTable[] {
                new TransformTable("people", "people_masked", TransformPoint.LOAD, maskedKey, new TransformColumn("name", "name", false)) });
        TransformColumnException e = Assertions.assertThrows(TransformColumnException.class, () -> writeData(keyWriter, new TableCsvData(table(),
                new CsvData(DataEventType.INSERT, new String[] { "1", "123-45-6789", "Pat" }))));
        Assertions.assertTrue(e.getMessage().contains("primary key"));
    }

    @Test
    public void testInvalidExpressionFailsTheBatchLoudly() {
        mockWriter.reset();
        errorExpected = false;
        Assertions.assertThrows(TransformColumnException.class, () -> writeData(writer("first,abc"), new TableCsvData(table(),
                new CsvData(DataEventType.INSERT, new String[] { "1", "123-45-6789", "Pat" }))));
    }
}
