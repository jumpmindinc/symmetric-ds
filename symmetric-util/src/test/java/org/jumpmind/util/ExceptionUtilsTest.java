package org.jumpmind.util;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.SQLException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ExceptionUtilsTest {
    @Test
    void getRootMessageReturnsMessageWhenNoCause() {
        Throwable ex = new RuntimeException("boom");
        assertEquals("boom", ExceptionUtils.getRootMessage(ex));
    }

    @Test
    void getRootMessageReturnsDeepestCauseMessage() {
        Throwable ex = new RuntimeException("outer", new IllegalStateException("inner"));
        assertEquals("inner", ExceptionUtils.getRootMessage(ex));
    }

    @Test
    void unwrapMessagesJoinsTheChain() {
        Throwable ex = new RuntimeException("outer", new IllegalStateException("inner"));
        String result = ExceptionUtils.unwrapMessages(ex);
        assertEquals("RuntimeException: outer\nIllegalStateException: inner", result);
    }

    @Test
    void unwrapMessagesOmitsBlankMessage() {
        Throwable ex = new RuntimeException(); // no message -> getMessage() is null
        assertEquals("RuntimeException", ExceptionUtils.unwrapMessages(ex));
    }

    @Test
    void isReturnsTrueWhenTopLevelMatches() {
        Throwable ex = new IllegalStateException("x");
        assertTrue(ExceptionUtils.is(ex, IllegalStateException.class));
    }

    @Test
    void isReturnsTrueWhenRootCauseMatches() {
        Throwable ex = new RuntimeException("outer", new IllegalArgumentException("inner"));
        assertTrue(ExceptionUtils.is(ex, IllegalArgumentException.class)); // matches the ROOT
    }

    @Test
    void isReturnsFalseWhenNoMatch() {
        Throwable ex = new RuntimeException("x");
        assertFalse(ExceptionUtils.is(ex, IllegalStateException.class));
    }

    @Test
    void isReturnsFalseForNullException() {
        assertFalse(ExceptionUtils.is(null, RuntimeException.class));
    }

    @AfterEach
    void turnMaskingOff() {
        LogMasking.disable("ExceptionUtilsTest");
    }

    @Test
    void getRootMessageHidesTheDriverTextWhenMaskingIsOn() {
        LogMasking.install("ExceptionUtilsTest", TestMaskers.STARS);
        Exception ex = new RuntimeException("outer", new SQLException("Key (email)=(secret42) already exists", "23505", 7));
        assertEquals("SQLException [SQLState=23505 ErrorCode=7]", ExceptionUtils.getRootMessage(ex));
        String joined = ExceptionUtils.unwrapMessages(ex);
        assertFalse(joined.contains("secret42"), joined);
        assertTrue(joined.contains("SQLException: SQLState=23505 ErrorCode=7"), joined);
        assertTrue(joined.startsWith("RuntimeException\n"), joined);
    }

    @Test
    void getRootMessageNamesTheExceptionWhenMaskingHidesItsMessage() {
        LogMasking.install("ExceptionUtilsTest", TestMaskers.STARS);
        Exception ex = new RuntimeException("outer", new NumberFormatException("For input string: \"secret42\""));
        // the message holds the value, so the class name is all that is shown, never null
        assertEquals("NumberFormatException", ExceptionUtils.getRootMessage(ex));
    }

    @Test
    void getRootMessageKeepsTheMessageOfAValueCarrierWhenMaskingIsOff() {
        Exception ex = new RuntimeException("outer", new NumberFormatException("For input string: \"abc\""));
        assertEquals("For input string: \"abc\"", ExceptionUtils.getRootMessage(ex));
    }
}
