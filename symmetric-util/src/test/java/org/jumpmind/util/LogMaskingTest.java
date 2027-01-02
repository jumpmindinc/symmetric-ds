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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.SQLException;
import java.time.Instant;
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

    @Test
    void maskingStartTimeIsKnownOnlyWhileTheOwnerIsMasking() throws InterruptedException {
        assertNull(LogMasking.maskingStartedAt("a"));
        Instant before = Instant.now();
        LogMasking.install("a", TestMaskers.STARS);
        Instant started = LogMasking.maskingStartedAt("a");
        assertNotNull(started);
        assertFalse(started.isBefore(before));
        assertNull(LogMasking.maskingStartedAt("b"));
        LogMasking.disable("a");
        assertNull(LogMasking.maskingStartedAt("a"));
    }

    @Test
    void changingTheModeOfAnOwnerThatIsMaskingKeepsTheStartTime() throws InterruptedException {
        LogMasking.install("a", "full", TestMaskers.STARS);
        Instant started = LogMasking.maskingStartedAt("a");
        Thread.sleep(5);
        LogMasking.install("a", "last,2", TestMaskers.STARS);
        assertEquals(started, LogMasking.maskingStartedAt("a"));
    }

    @Test
    void turningMaskingOffAndOnAgainStartsANewTime() throws InterruptedException {
        LogMasking.install("a", TestMaskers.STARS);
        Instant first = LogMasking.maskingStartedAt("a");
        LogMasking.disable("a");
        Thread.sleep(5);
        LogMasking.install("a", TestMaskers.STARS);
        assertTrue(LogMasking.maskingStartedAt("a").isAfter(first));
    }

    @Test
    void anInvalidUriIsNotQuotedInTheMessageWhenMaskingIsOn() {
        Throwable error = new java.net.URISyntaxException("jdbc:duckdb:md:db?motherduck_token=TOPSECRETTOKEN", "bad");
        assertTrue(LogMasking.safeMessage(error).contains("TOPSECRETTOKEN"));
        LogMasking.install("a", TestMaskers.STARS);
        assertFalse(LogMasking.safeMessage(error).contains("TOPSECRETTOKEN"));
        assertFalse(LogMasking.safeThrowable(error).getMessage().contains("TOPSECRETTOKEN"));
    }

    @AfterEach
    void reset() {
        LogMasking.disable("a");
        LogMasking.disable("b");
        LogMasking.disable("c");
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

    @Test
    void modeIsRememberedPerOwner() {
        assertEquals(null, LogMasking.modeOf("a"));
        LogMasking.install("a", "full", STARS);
        assertEquals("full", LogMasking.modeOf("a"));
        LogMasking.disable("a");
        assertEquals(null, LogMasking.modeOf("a"));
    }

    @Test
    void logDataNeverReturnsNullEvenWhenTheMaskerDoes() {
        LogMasking.install("a", new ILogValueMasker() {
            public String mask(String value) {
                return null;
            }

            public String maskCsvRow(String csvRow) {
                return null;
            }
        });
        assertEquals("null", LogData.value("x").toString());
        assertEquals("null", LogData.text("x").toString());
        assertEquals("null", LogData.csv("x,y").toString());
        assertEquals("[null, null]", LogData.values(new Object[] { "x", "y" }).toString());
    }

    @Test
    void safeThrowableIsTheSameObjectWhenOff() {
        Exception e = new RuntimeException("secret 42");
        assertSame(e, LogMasking.safeThrowable(e));
        assertNull(LogMasking.safeThrowable(null));
    }

    @Test
    void safeThrowableHidesDriverTextAnywhereInThePrintedChain() {
        SQLException driver = new SQLException("duplicate key value (42)", "23505", 7);
        Exception outer = new IllegalStateException("outer copies: duplicate key value (42)", new RuntimeException("mid", driver));
        LogMasking.install("a", STARS);
        Throwable safe = LogMasking.safeThrowable(outer);
        StringWriter out = new StringWriter();
        safe.printStackTrace(new PrintWriter(out));
        String printed = out.toString();
        assertFalse(printed.contains("42"), printed);
        assertTrue(printed.contains("java.lang.IllegalStateException"), printed);
        assertTrue(printed.contains("java.sql.SQLException: SQLState=23505 ErrorCode=7"), printed);
        assertTrue(printed.contains("safeThrowableHidesDriverTextAnywhereInThePrintedChain"), "keeps the original stack trace");
    }

    @Test
    void safeThrowableKeepsMessagesThatHoldNoDriverText() {
        LogMasking.install("a", STARS);
        Throwable safe = LogMasking.safeThrowable(new IllegalStateException("outer", new RuntimeException("inner")));
        assertTrue(safe.getMessage().endsWith(": outer"));
        assertTrue(safe.getCause().getMessage().endsWith(": inner"));
    }

    @Test
    void safeThrowableSurvivesACauseCycle() {
        Exception a = new Exception("a");
        Exception b = new Exception("b", a);
        a.initCause(b);
        LogMasking.install("a", STARS);
        assertNotNull(LogMasking.safeThrowable(a).getCause());
    }

    private static ILogValueMasker strictness(int level, String output) {
        return new ILogValueMasker() {
            public String mask(String value) {
                return output;
            }

            public String maskCsvRow(String csvRow) {
                return output;
            }

            public int strictness() {
                return level;
            }
        };
    }

    @Test
    void strictestMaskerWinsWhateverTheInstallOrder() {
        LogMasking.install("a", strictness(3, "strict"));
        LogMasking.install("b", strictness(1, "loose"));
        assertEquals("strict", LogData.value("x").toString());
        LogMasking.disable("a");
        LogMasking.disable("b");
        LogMasking.install("b", strictness(1, "loose"));
        LogMasking.install("a", strictness(3, "strict"));
        assertEquals("strict", LogData.value("x").toString());
    }

    @Test
    void theLooserMaskerAppliesOnceTheStrictOwnerIsRemoved() {
        LogMasking.install("a", strictness(3, "strict"));
        LogMasking.install("b", strictness(1, "loose"));
        LogMasking.disable("a");
        assertEquals("loose", LogData.value("x").toString());
    }

    @Test
    void equallyStrictMaskersUseTheMostRecentlyInstalled() {
        LogMasking.install("a", strictness(2, "first"));
        LogMasking.install("b", strictness(2, "second"));
        assertEquals("second", LogData.value("x").toString());
    }

    @Test
    void ownersWithOtherModeListsOnlyTheDifferingOnes() {
        LogMasking.install("a", "full", STARS);
        LogMasking.install("b", "full", STARS);
        LogMasking.install("c", "last,2", STARS);
        assertEquals(java.util.List.of("c"), LogMasking.ownersWithOtherMode("a", "full"));
        assertTrue(LogMasking.ownersWithOtherMode("a", "last,2").containsAll(java.util.List.of("b")));
    }

    @Test
    void safeMessageHidesTheInputOfParseAndNumberExceptions() throws Exception {
        Exception number = null;
        try {
            Integer.parseInt("secret42");
        } catch (NumberFormatException e) {
            number = e;
        }
        Exception date = new java.text.ParseException("Unparseable date: \"secret42\"", 0);
        Exception time = null;
        try {
            java.time.LocalDate.parse("secret42");
        } catch (java.time.format.DateTimeParseException e) {
            time = e;
        }
        assertTrue(LogMasking.safeMessage(number).contains("secret42"));
        LogMasking.install("a", STARS);
        assertEquals("NumberFormatException", LogMasking.safeMessage(number));
        assertEquals("ParseException", LogMasking.safeMessage(date));
        assertEquals("DateTimeParseException", LogMasking.safeMessage(time));
        assertEquals("RuntimeException caused by ParseException", LogMasking.safeMessage(new RuntimeException(date)));
    }

    @Test
    void safeThrowableHidesTheInputOfAWrappedParseException() {
        Exception wrapped = new RuntimeException(new java.text.ParseException("Unparseable date: \"secret42\"", 0));
        LogMasking.install("a", STARS);
        StringWriter out = new StringWriter();
        LogMasking.safeThrowable(wrapped).printStackTrace(new PrintWriter(out));
        String printed = out.toString();
        assertFalse(printed.contains("secret42"), printed);
        assertTrue(printed.contains("java.text.ParseException"), printed);
    }

    @Test
    void safeOwnMessageIsTheMessageWhenOff() {
        assertEquals("secret42", LogMasking.safeOwnMessage(new SQLException("secret42", "23505")));
        assertNull(LogMasking.safeOwnMessage(null));
    }

    @Test
    void safeOwnMessageKeepsStateAndCodeOfASqlExceptionWhenOn() {
        LogMasking.install("a", STARS);
        assertEquals("SQLState=23505 ErrorCode=7", LogMasking.safeOwnMessage(new SQLException("secret42", "23505", 7)));
    }

    @Test
    void safeOwnMessageOfAWrapperOfASqlExceptionIsNullWhenOn() {
        LogMasking.install("a", STARS);
        assertNull(LogMasking.safeOwnMessage(new RuntimeException("wrapped secret42", new SQLException("secret42", "23505"))));
    }

    @Test
    void safeOwnMessageKeepsTheMessageOfOtherExceptionsWhenOn() {
        LogMasking.install("a", STARS);
        assertEquals("not row data", LogMasking.safeOwnMessage(new IllegalStateException("not row data")));
    }

    @Test
    void sqlIsPrintedAsItIsWhenMaskingIsOff() {
        assertEquals("update orders set name='secret42'", LogData.sql("update orders set name='secret42'", "ORDERS").toString());
    }

    @Test
    void sqlKeepsTheVerbAndTheTableAndMasksTheRestWhenOn() {
        LogMasking.install("a", STARS);
        assertEquals("update *** [table=ORDERS]", LogData.sql("  update orders set name='secret42'", "ORDERS").toString());
        assertEquals("insert *** [table=ORDERS]", LogData.sql("insert into orders values ('secret42')", "ORDERS").toString());
    }

    @Test
    void sqlWithoutATableOrWithOnlyAVerbIsShownWithoutThem() {
        LogMasking.install("a", STARS);
        assertEquals("delete ***", LogData.sql("delete from orders where id='secret42'", null).toString());
        assertEquals("commit", LogData.sql("commit", null).toString());
    }

    @Test
    void sqlWithoutALeadingVerbIsMaskedWhole() {
        LogMasking.install("a", STARS);
        assertEquals("***", LogData.sql("/* secret42 */ update orders set a=1", null).toString());
        assertEquals("***", LogData.sql("(select 'secret42')", null).toString());
    }

    @Test
    void nullSqlIsNull() {
        LogMasking.install("a", STARS);
        assertEquals("null", LogData.sql(null, "ORDERS").toString());
    }
}
