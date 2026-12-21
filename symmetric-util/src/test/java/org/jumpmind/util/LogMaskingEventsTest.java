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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.rolling.FixedWindowRollingPolicy;
import ch.qos.logback.core.rolling.SizeBasedTriggeringPolicy;

class LogMaskingEventsTest {
    private static final String SECRET = "TOPSECRET-jane.doe@example.com";
    private final LoggerContext context = new LoggerContext();

    @AfterEach
    void turnMaskingOff() {
        LogMasking.disable("events");
    }

    private ILoggingEvent errorWithAValueInTheDriverMessage() {
        Throwable driver = new SQLException("Key (email)=(" + SECRET + ") already exists.", "23505", 7);
        Throwable wrapper = new RuntimeException("Failed to execute insert", driver);
        Logger logger = context.getLogger("test");
        LoggingEvent event = new LoggingEvent(Logger.class.getName(), logger, Level.ERROR, "Failed to load batch 5", wrapper, null);
        event.setMDCPropertyMap(Map.of("engineName", "engine-1"));
        return event;
    }

    @Test
    void theEventIsUntouchedWhenMaskingIsOff() {
        ILoggingEvent event = errorWithAValueInTheDriverMessage();
        assertSame(event, LogMaskingEvents.maskThrowable(event));
    }

    @Test
    void theEventIsUntouchedWhenItHasNoException() {
        LogMasking.install("events", TestMaskers.STARS);
        LoggingEvent event = new LoggingEvent(Logger.class.getName(), context.getLogger("test"), Level.INFO, "no exception", null, null);
        assertSame(event, LogMaskingEvents.maskThrowable(event));
    }

    @Test
    void theExceptionOfTheEventIsMadeSafeWhenMaskingIsOn() {
        LogMasking.install("events", TestMaskers.STARS);
        ILoggingEvent masked = LogMaskingEvents.maskThrowable(errorWithAValueInTheDriverMessage());
        String text = ThrowableProxyUtil.asString(masked.getThrowableProxy());
        assertFalse(text.contains("TOPSECRET"), text);
        assertTrue(text.contains("SQLState=23505 ErrorCode=7"), text);
        // everything else about the event is as it was
        assertEquals("Failed to load batch 5", masked.getFormattedMessage());
        assertEquals(Level.ERROR, masked.getLevel());
    }

    @Test
    void anExceptionThatWasAlreadyMadeSafeIsNotNestedAgain() {
        LogMasking.install("events", TestMaskers.STARS);
        Throwable once = LogMasking.safeThrowable(new SQLException("Key (email)=(" + SECRET + ")", "23505", 7));
        assertSame(once, LogMasking.safeThrowable(once));
        Logger logger = context.getLogger("test");
        ILoggingEvent masked = LogMaskingEvents.maskThrowable(new LoggingEvent(Logger.class.getName(), logger, Level.ERROR, "x", once, null));
        String text = ThrowableProxyUtil.asString(masked.getThrowableProxy());
        assertFalse(text.contains("TOPSECRET"), text);
        assertTrue(text.contains("Sanitized"), text);
        assertEquals(text.indexOf("Sanitized"), text.lastIndexOf("Sanitized"), "class names were nested:\n" + text);
    }

    @Test
    void theLogSummaryKeepsTheStackTraceAndMessageWithoutTheValue() {
        LogMasking.install("events", TestMaskers.STARS);
        LogSummaryAppender appender = new LogSummaryAppender("summary");
        appender.setContext(context);
        appender.start();
        appender.doAppend(errorWithAValueInTheDriverMessage());
        List<LogSummary> summaries = appender.getLogSummaries("engine-1", Level.ERROR);
        assertEquals(1, summaries.size());
        String stackTrace = summaries.get(0).getStackTrace();
        assertFalse(stackTrace.contains("TOPSECRET"), stackTrace);
        assertTrue(stackTrace.contains("23505"), stackTrace);
        assertFalse(summaries.get(0).getMessage().contains("TOPSECRET"), summaries.get(0).getMessage());
    }

    @Test
    void theLogFileDoesNotHaveTheValue(@TempDir File dir) throws Exception {
        LogMasking.install("events", TestMaskers.STARS);
        File logFile = new File(dir, "symmetric.log");
        SymRollingFileAppender appender = new SymRollingFileAppender();
        appender.setContext(context);
        appender.setFile(logFile.getAbsolutePath());
        FixedWindowRollingPolicy rolling = new FixedWindowRollingPolicy();
        rolling.setContext(context);
        rolling.setParent(appender);
        rolling.setFileNamePattern(new File(dir, "symmetric.log.%i").getAbsolutePath());
        rolling.setMinIndex(1);
        rolling.setMaxIndex(1);
        rolling.start();
        appender.setRollingPolicy(rolling);
        SizeBasedTriggeringPolicy<ILoggingEvent> trigger = new SizeBasedTriggeringPolicy<>();
        trigger.setContext(context);
        trigger.start();
        appender.setTriggeringPolicy(trigger);
        PatternLayoutEncoder encoder = new PatternLayoutEncoder();
        encoder.setContext(context);
        encoder.setPattern("%m%n");
        encoder.start();
        appender.setEncoder(encoder);
        appender.start();
        appender.doAppend(errorWithAValueInTheDriverMessage());
        appender.stop();
        String written = Files.readString(logFile.toPath());
        assertTrue(written.contains("Failed to load batch 5"), written);
        assertFalse(written.contains("TOPSECRET"), written);
        assertTrue(written.contains("23505"), written);
    }
}
