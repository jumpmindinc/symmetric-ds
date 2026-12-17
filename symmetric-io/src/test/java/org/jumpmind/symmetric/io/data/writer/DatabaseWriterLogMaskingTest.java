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
import org.jumpmind.util.LogMasking;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;

/**
 * Loads a row that the database rejects and checks everything that reaches the log, so the check covers the writer's own message, the SQL, the parameters, the
 * driver's exception text and the stack trace together.
 */
public class DatabaseWriterLogMaskingTest extends AbstractWriterTest {
    private static final String OWNER = "DatabaseWriterLogMaskingTest";
    /** Longer than the 50 characters of string_value, so the database rejects the row and its own message quotes the value. */
    private static final String SECRET = "TOPSECRETCUSTOMERVALUE-".repeat(4);
    private Logger root;
    private Level originalLevel;
    private ListAppender<ILoggingEvent> appender;

    @BeforeAll
    public static void setup() throws Exception {
        platform = DbTestUtils.createDatabasePlatform(DbTestUtils.ROOT);
        platform.createDatabase(platform.readDatabaseFromXml("/testDatabaseWriter.xml", true), true, false);
    }

    @BeforeEach
    public void captureLog() {
        setErrorExpected(true);
        root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        originalLevel = root.getLevel();
        root.setLevel(Level.DEBUG);
        appender = new ListAppender<>();
        appender.start();
        root.addAppender(appender);
    }

    @AfterEach
    public void releaseLog() {
        root.detachAppender(appender);
        root.setLevel(originalLevel);
        LogMasking.disable(OWNER);
    }

    @Test
    public void testFailedRowIsLoggedInFullWhenMaskingIsOff() {
        loadRowTheDatabaseRejects();
        String output = loggedText();
        assertTrue(output.contains("Failed to process insert event"), "the failure was not logged: " + output);
        // Proves the check below can see a leak: without masking the value is in the log
        assertTrue(output.contains(SECRET), "the test cannot detect a leak unless the value is logged when masking is off");
    }

    @Test
    public void testFailedRowIsMaskedWhenMaskingIsOn() {
        LogMasking.install(OWNER, new SensitiveDataMasker(MaskOptions.full()));
        loadRowTheDatabaseRejects();
        String output = loggedText();
        assertTrue(output.contains("Failed to process insert event"), "the failure was not logged: " + output);
        assertFalse(output.contains("TOPSECRET"), "row data reached the log:\n" + output);
        // The part that is not row data is still there to diagnose with
        assertTrue(output.contains("Failed raw sql was: insert into"), output);
        assertTrue(output.contains("Failed sql parameters types"), output);
    }

    private void loadRowTheDatabaseRejects() {
        String[] values = { getNextId(), SECRET, "required", "char", "char required", "2007-01-02 03:20:10.000", "2012-03-12 07:00:00.000", "0", "47",
                "67.89", "-0.0747663" };
        writeData(new CsvData(DataEventType.INSERT, values));
    }

    /** Every formatted message plus every stack trace, because the exception text is where a driver usually quotes the value. */
    private String loggedText() {
        StringBuilder text = new StringBuilder();
        for (ILoggingEvent event : appender.list) {
            text.append(event.getLevel()).append(' ').append(event.getFormattedMessage()).append('\n');
            if (event.getThrowableProxy() != null) {
                text.append(ThrowableProxyUtil.asString(event.getThrowableProxy())).append('\n');
            }
        }
        return text.toString();
    }
}
