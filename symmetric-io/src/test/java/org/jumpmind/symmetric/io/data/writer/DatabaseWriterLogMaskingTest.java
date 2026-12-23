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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jumpmind.db.DbTestUtils;
import org.jumpmind.symmetric.io.AbstractWriterTest;
import org.jumpmind.symmetric.io.data.CsvData;
import org.jumpmind.symmetric.io.data.DataEventType;
import org.jumpmind.symmetric.io.data.MaskOptions;
import org.jumpmind.symmetric.io.data.SensitiveDataMasker;
import org.jumpmind.util.LogOutputCapture;
import org.jumpmind.util.LogMasking;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Loads a row that the database rejects and checks everything that reaches the log, so the check covers the writer's own message, the SQL, the parameters, the
 * driver's exception text and the stack trace together.
 */
public class DatabaseWriterLogMaskingTest extends AbstractWriterTest {
    private static final String OWNER = "DatabaseWriterLogMaskingTest";
    /** Longer than the 50 characters of string_value, so the database rejects the row and its own message quotes the value. */
    private static final String SECRET = "TOPSECRETCUSTOMERVALUE-".repeat(4);
    private LogOutputCapture log;

    @BeforeAll
    public static void setup() throws Exception {
        platform = DbTestUtils.createDatabasePlatform(DbTestUtils.ROOT);
        platform.createDatabase(platform.readDatabaseFromXml("/testDatabaseWriter.xml", true), true, false);
    }

    @BeforeEach
    public void captureLog() {
        setErrorExpected(true);
        log = LogOutputCapture.start();
    }

    @AfterEach
    public void releaseLog() {
        log.close();
        LogMasking.disable(OWNER);
    }

    @Test
    public void testFailedRowIsLoggedInFullWhenMaskingIsOff() {
        loadRowTheDatabaseRejects();
        String output = log.text();
        assertTrue(output.contains("Failed to process insert event"), "the failure was not logged: " + output);
        assertTrue(output.contains("Failed row data was: \""), "the row data line changed: " + output);
        // Proves the check below can see a leak: without masking the value is in the log
        assertTrue(output.contains(SECRET), "the test cannot detect a leak unless the value is logged when masking is off");
    }

    @Test
    public void testFailedRowIsMaskedWhenMaskingIsOn() {
        LogMasking.install(OWNER, new SensitiveDataMasker(MaskOptions.full()));
        loadRowTheDatabaseRejects();
        String output = log.text();
        assertTrue(output.contains("Failed to process insert event"), "the failure was not logged: " + output);
        assertFalse(output.contains("TOPSECRET"), "row data reached the log:\n" + output);
        // The part that is not row data is still there to diagnose with
        assertTrue(output.contains("Failed row data was: "), output);
        assertTrue(output.contains("Failed raw sql was: insert into"), output);
        assertTrue(output.contains("Failed sql parameters types"), output);
    }

    @Test
    public void testConflictResolutionLogIsMaskedWhenMaskingIsOn() {
        writerSettings.setLogConflictResolution(true);
        LogMasking.install(OWNER, new SensitiveDataMasker(MaskOptions.full()));
        String id = getNextId();
        loadRow(id, "first");
        // the same key again is a conflict, and the resolution is logged with the row
        loadRow(id, "TOPSECRET-conflict");
        assertTrue(log.text().contains("Conflict detected"), log.text());
        assertFalse(log.text().contains("TOPSECRET"), "row data reached the log:\n" + log.text());
    }

    @Test
    public void testConflictResolutionLogHasTheRowWhenMaskingIsOff() {
        writerSettings.setLogConflictResolution(true);
        String id = getNextId();
        loadRow(id, "first");
        loadRow(id, "TOPSECRET-conflict");
        // Proves the check above can see a leak
        assertTrue(log.text().contains("TOPSECRET-conflict"), log.text());
    }

    @Test
    public void testSqlEventIsMaskedWhenMaskingIsOn() {
        LogMasking.install(OWNER, new SensitiveDataMasker(MaskOptions.full()));
        runSqlEvent("insert into " + getTestTable() + " (id, string_value, string_required_value, char_value, char_required_value) values (" + getNextId()
                + ", 'TOPSECRET-sql', 'required', 'c', 'c')");
        assertTrue(log.text().contains("Running SQL event: insert ******** [table=" + getTestTable()), log.text());
        assertFalse(log.text().contains("TOPSECRET"), "row data reached the log:\n" + log.text());
    }

    @Test
    public void testSqlEventIsLoggedAsItIsWhenMaskingIsOff() {
        runSqlEvent("insert into " + getTestTable() + " (id, string_value, string_required_value, char_value, char_required_value) values (" + getNextId()
                + ", 'TOPSECRET-sql', 'required', 'c', 'c')");
        // Proves the check above can see a leak
        assertTrue(log.text().contains("Running SQL event: insert into " + getTestTable()), log.text());
        assertTrue(log.text().contains("TOPSECRET-sql"), log.text());
    }

    @Test
    public void testFailedSqlEventIsMaskedWhenMaskingIsOn() {
        LogMasking.install(OWNER, new SensitiveDataMasker(MaskOptions.full()));
        // the required column is left out, so the database rejects it and quotes the statement
        runSqlEvent("insert into " + getTestTable() + " (id, string_value) values (" + getNextId() + ", 'TOPSECRET-fail')");
        assertTrue(log.text().contains("Failed to run the following sql: insert ********"), log.text());
        assertFalse(log.text().contains("TOPSECRET"), "row data reached the log:\n" + log.text());
    }

    private void runSqlEvent(String sql) {
        writeData(new CsvData(DataEventType.SQL, new String[] { sql, "0" }));
    }

    private void loadRowTheDatabaseRejects() {
        loadRow(getNextId(), SECRET);
    }

    private void loadRow(String id, String stringValue) {
        String[] values = { id, stringValue, "required", "char", "char required", "2007-01-02 03:20:10.000", "2012-03-12 07:00:00.000", "0", "47", "67.89",
                "-0.0747663" };
        writeData(new CsvData(DataEventType.INSERT, values));
    }
}
