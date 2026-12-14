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
package org.jumpmind.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LogMaskingTest {
    private static final ILogValueMasker STARS = new ILogValueMasker() {
        public String mask(String value) {
            return value == null || value.isEmpty() ? value : "***";
        }

        public String maskCsvRow(String csvRow) {
            return "CSV";
        }
    };
    private static final ILogValueMasker FAILS = new ILogValueMasker() {
        public String mask(String value) {
            throw new IllegalStateException("boom " + value);
        }

        public String maskCsvRow(String csvRow) {
            throw new IllegalStateException("boom " + csvRow);
        }
    };

    @AfterEach
    void reset() {
        LogMasking.disable("a");
        LogMasking.disable("b");
        LogMasking.disable(null);
    }

    @Test
    void offByDefaultAndValuesPassThrough() {
        assertFalse(LogMasking.isEnabled());
        assertEquals("secret", LogMasking.mask("secret"));
        assertEquals("1,2", LogMasking.maskCsvRow("1,2"));
    }

    @Test
    void installTurnsMaskingOnAndDisableTurnsItOff() {
        LogMasking.install("a", STARS);
        assertTrue(LogMasking.isEnabled());
        assertEquals("***", LogMasking.mask("secret"));
        LogMasking.disable("a");
        assertFalse(LogMasking.isEnabled());
        assertEquals("secret", LogMasking.mask("secret"));
    }

    @Test
    void maskingStaysOnWhileAnotherOwnerStillWantsIt() {
        LogMasking.install("a", STARS);
        LogMasking.install("b", STARS);
        LogMasking.disable("a");
        assertTrue(LogMasking.isEnabled());
        assertEquals("***", LogMasking.mask("secret"));
        LogMasking.disable("b");
        assertFalse(LogMasking.isEnabled());
    }

    @Test
    void disablingAnOwnerThatNeverInstalledChangesNothing() {
        LogMasking.install("a", STARS);
        LogMasking.disable("b");
        assertTrue(LogMasking.isEnabled());
    }

    @Test
    void nullOwnerIsAllowed() {
        LogMasking.install(null, STARS);
        assertTrue(LogMasking.isEnabled());
        LogMasking.disable(null);
        assertFalse(LogMasking.isEnabled());
    }

    @Test
    void installRequiresAMasker() {
        assertThrows(IllegalArgumentException.class, () -> LogMasking.install("a", null));
    }

    @Test
    void aFailingMaskerNeverLetsTheValueThrough() {
        LogMasking.install("a", FAILS);
        assertEquals(LogMasking.FAILED, LogMasking.mask("secret"));
        assertEquals(LogMasking.FAILED, LogMasking.maskCsvRow("secret,1"));
        assertEquals(LogMasking.FAILED, LogData.value("secret").toString());
        assertEquals(LogMasking.FAILED, LogData.csv("secret,1").toString());
    }

    @Test
    void safeMessageKeepsOnlyStateAndCodeOfSqlExceptionsWhenOn() {
        SQLException e = new SQLException("duplicate key value (42)", "23505", 7);
        assertEquals("duplicate key value (42)", LogMasking.safeMessage(e));
        LogMasking.install("a", STARS);
        String safe = LogMasking.safeMessage(e);
        assertEquals("SQLException [SQLState=23505 ErrorCode=7]", safe);
        assertFalse(safe.contains("42"));
        assertEquals("plain", LogMasking.safeMessage(new IllegalStateException("plain")));
        assertEquals(null, LogMasking.safeMessage(null));
    }

    @Test
    void safeMessageHidesTheDriverTextOfAWrappedSqlException() {
        SQLException driver = new SQLException("duplicate key value (42)", "23505", 7);
        RuntimeException wrapped = new RuntimeException(driver);
        assertTrue(LogMasking.safeMessage(wrapped).contains("42"));
        LogMasking.install("a", STARS);
        String safe = LogMasking.safeMessage(wrapped);
        assertEquals("RuntimeException caused by SQLException [SQLState=23505 ErrorCode=7]", safe);
        assertFalse(safe.contains("42"));
    }

    @Test
    void safeMessageFindsASqlExceptionSeveralLevelsDown() {
        SQLException driver = new SQLException("bad value (42)", "22001", 3);
        Exception outer = new IllegalStateException("outer", new RuntimeException("middle: bad value (42)", driver));
        LogMasking.install("a", STARS);
        String safe = LogMasking.safeMessage(outer);
        assertEquals("IllegalStateException caused by SQLException [SQLState=22001 ErrorCode=3]", safe);
        assertFalse(safe.contains("42"));
    }

    @Test
    void safeMessageKeepsTheMessageWhenNoSqlExceptionIsInTheChain() {
        LogMasking.install("a", STARS);
        assertEquals("outer", LogMasking.safeMessage(new IllegalStateException("outer", new RuntimeException("inner"))));
    }

    @Test
    void safeMessageSurvivesACauseCycle() {
        Exception a = new Exception("a");
        Exception b = new Exception("b", a);
        a.initCause(b);
        LogMasking.install("a", STARS);
        assertEquals("a", LogMasking.safeMessage(a));
    }

    @Test
    void logDataPrintsPlainValuesWhenOff() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 1);
        row.put("name", "bob");
        assertEquals("bob", LogData.value("bob").toString());
        assertEquals("null", LogData.value(null).toString());
        assertEquals("[1, bob, null]", LogData.values(new Object[] { 1, "bob", null }).toString());
        assertEquals("null", LogData.values(null).toString());
        assertEquals("\"1\",\"bob\"", LogData.csv("\"1\",\"bob\"").toString());
        assertEquals("{id=1, name=bob}", LogData.row(row).toString());
        assertEquals("select 'bob'", LogData.text("select 'bob'").toString());
    }

    @Test
    void logDataMasksEachKindWhenOn() {
        LogMasking.install("a", STARS);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 1);
        row.put("name", "bob");
        row.put("note", null);
        row.put("blank", "");
        assertEquals("***", LogData.value("bob").toString());
        assertEquals("null", LogData.value(null).toString());
        assertEquals("[***, ***, null]", LogData.values(new Object[] { 1, "bob", null }).toString());
        assertEquals("null", LogData.values(null).toString());
        assertEquals("CSV", LogData.csv("\"1\",\"bob\"").toString());
        assertEquals("{id=***, name=***, note=null, blank=}", LogData.row(row).toString());
        assertEquals("***", LogData.text("select 'bob'").toString());
    }

    @Test
    void logDataFollowsTheSwitchBetweenCalls() {
        LogData data = LogData.value("bob");
        assertEquals("bob", data.toString());
        LogMasking.install("a", STARS);
        assertEquals("***", data.toString());
        LogMasking.disable("a");
        assertEquals("bob", data.toString());
    }

    @Test
    void logDataIsOnlyMaskedWhenItIsPrinted() {
        int[] calls = { 0 };
        LogMasking.install("a", new ILogValueMasker() {
            public String mask(String value) {
                calls[0]++;
                return "***";
            }

            public String maskCsvRow(String csvRow) {
                calls[0]++;
                return "CSV";
            }
        });
        LogData data = LogData.value("bob");
        assertEquals(0, calls[0]);
        data.toString();
        assertEquals(1, calls[0]);
    }
}
