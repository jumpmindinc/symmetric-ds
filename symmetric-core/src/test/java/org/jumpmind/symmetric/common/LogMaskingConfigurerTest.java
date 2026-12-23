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
package org.jumpmind.symmetric.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jumpmind.util.LogData;
import org.jumpmind.util.LogMasking;
import org.jumpmind.util.LogOutputCapture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LogMaskingConfigurerTest {
    @AfterEach
    void reset() {
        LogMaskingConfigurer.configure("engine-a", null);
        LogMaskingConfigurer.configure("engine-b", null);
        LogMaskingConfigurer.forget("engine-a");
        LogMaskingConfigurer.forget("engine-b");
    }

    @Test
    void blankModeLeavesMaskingOff() {
        LogMaskingConfigurer.configure("engine-a", "");
        LogMaskingConfigurer.configure("engine-a", "  ");
        LogMaskingConfigurer.configure("engine-a", null);
        assertFalse(LogMasking.isEnabled());
    }

    @Test
    void fullModeMasksValuesAndCsvRows() {
        LogMaskingConfigurer.configure("engine-a", "full");
        assertTrue(LogMasking.isEnabled());
        assertEquals("********", LogData.value("secret").toString());
        assertEquals("\"********\",\"********\"", LogData.csv("\"secret\",\"other\"").toString());
    }

    @Test
    void modeArgumentsAreHonored() {
        LogMaskingConfigurer.configure("engine-a", "last,2");
        assertEquals("****et", LogData.value("secret").toString());
        LogMaskingConfigurer.configure("engine-a", "full,<hidden>");
        assertEquals("<hidden>", LogData.value("secret").toString());
    }

    @Test
    void changingTheModeReplacesTheMasker() {
        LogMaskingConfigurer.configure("engine-a", "full");
        LogMaskingConfigurer.configure("engine-a", "null");
        assertEquals("null", LogData.value("secret").toString());
    }

    @Test
    void propertiesOnlyDoesNotTurnMaskingOffOrChangeTheMode() {
        LogMaskingConfigurer.configure("engine-a", "full");
        LogMaskingConfigurer.configureFromPropertiesOnly("engine-a", "");
        assertTrue(LogMasking.isEnabled());
        LogMaskingConfigurer.configureFromPropertiesOnly("engine-a", null);
        assertTrue(LogMasking.isEnabled());
        LogMaskingConfigurer.configure("engine-a", null);
        assertFalse(LogMasking.isEnabled());
    }

    @Test
    void propertiesOnlyCannotWeakenTheModeFromTheDatabase() {
        LogMaskingConfigurer.configure("engine-a", "full");
        LogMaskingConfigurer.configureFromPropertiesOnly("engine-a", "last,2");
        assertEquals("********", LogData.value("secret").toString());
    }

    @Test
    void propertiesOnlyAppliesWhenTheEngineHasNoModeYet() {
        LogMaskingConfigurer.configureFromPropertiesOnly("engine-a", "last,2");
        assertEquals("****et", LogData.value("secret").toString());
    }

    @Test
    void propertiesOnlyBlankAtStartupLeavesMaskingOff() {
        LogMaskingConfigurer.configureFromPropertiesOnly("engine-a", "");
        assertFalse(LogMasking.isEnabled());
    }

    @Test
    void blankAfterAModeTurnsMaskingOff() {
        LogMaskingConfigurer.configure("engine-a", "full");
        LogMaskingConfigurer.configure("engine-a", "");
        assertFalse(LogMasking.isEnabled());
        assertEquals("secret", LogData.value("secret").toString());
    }

    @Test
    void invalidModeMasksEverythingInsteadOfNothing() {
        LogMaskingConfigurer.configure("engine-a", "bogus,1");
        assertTrue(LogMasking.isEnabled());
        assertEquals("********", LogData.value("secret").toString());
    }

    @Test
    void theStrictestModeAppliesToAllEnginesWhateverTheOrder() {
        LogMaskingConfigurer.configure("engine-a", "first,2");
        LogMaskingConfigurer.configure("engine-b", "full");
        assertEquals("********", LogData.value("secret").toString());
        LogMaskingConfigurer.configure("engine-a", "");
        LogMaskingConfigurer.configure("engine-b", "");
        LogMaskingConfigurer.configure("engine-b", "full");
        LogMaskingConfigurer.configure("engine-a", "first,2");
        assertEquals("********", LogData.value("secret").toString());
    }

    @Test
    void theLooserModeAppliesAgainWhenTheStricterEngineIsRemoved() {
        LogMaskingConfigurer.configure("engine-a", "first,2");
        LogMaskingConfigurer.configure("engine-b", "full");
        LogMaskingConfigurer.configure("engine-b", null);
        assertEquals("se****", LogData.value("secret").toString());
    }

    @Test
    void hashIsStricterThanPartialAndLessStrictThanFull() {
        LogMaskingConfigurer.configure("engine-a", "last,2");
        LogMaskingConfigurer.configure("engine-b", "hash", "k");
        assertFalse(LogData.value("secret").toString().endsWith("et"));
        LogMaskingConfigurer.configure("engine-a", "full");
        assertEquals("********", LogData.value("secret").toString());
    }

    @Test
    void invalidModeIsRememberedSoItIsNotHandledAgain() {
        LogMaskingConfigurer.configure("engine-a", "bogus,1");
        assertEquals("bogus,1", LogMasking.modeOf("engine-a"));
    }

    @Test
    void modeWithoutItsRequiredArgumentIsInvalidToo() {
        LogMaskingConfigurer.configure("engine-a", "first");
        assertEquals("********", LogData.value("secret").toString());
    }

    @Test
    void oneEngineTurningItOffDoesNotUnmaskAnother() {
        LogMaskingConfigurer.configure("engine-a", "full");
        LogMaskingConfigurer.configure("engine-b", "full");
        LogMaskingConfigurer.configure("engine-a", "");
        assertTrue(LogMasking.isEnabled());
        LogMaskingConfigurer.configure("engine-b", "");
        assertFalse(LogMasking.isEnabled());
    }

    @Test
    void sameModeAgainKeepsTheInstalledMasker() {
        LogMaskingConfigurer.configure("engine-a", "hash", "k");
        String first = LogData.value("secret").toString();
        LogMaskingConfigurer.configure("engine-a", "hash", "k");
        assertEquals(first, LogData.value("secret").toString());
    }

    @Test
    void aNewKeyReplacesTheMasker() {
        LogMaskingConfigurer.configure("engine-a", "hash", "k1");
        String first = LogData.value("secret").toString();
        LogMaskingConfigurer.configure("engine-a", "hash", "k2");
        assertNotEquals(first, LogData.value("secret").toString());
    }

    @Test
    void hashWithoutAKeyMasksEverythingCompletely() {
        LogMaskingConfigurer.configure("engine-a", "hash", "");
        assertEquals("********", LogData.value("secret").toString());
        LogMaskingConfigurer.configure("engine-b", "hash", null);
        assertEquals("********", LogData.value("secret").toString());
    }

    @Test
    void theKeyInsideTheModeIsNotAccepted() {
        LogMaskingConfigurer.configure("engine-a", "hash,k", "k");
        assertEquals("********", LogData.value("secret").toString());
    }

    @Test
    void aKeyInsideTheModeIsStillRejectedAfterTheSameTextWasValid() {
        LogMaskingConfigurer.configure("engine-a", "hash", "k");
        LogMaskingConfigurer.configure("engine-a", "hash,k", "anything");
        assertEquals("********", LogData.value("secret").toString());
    }

    @Test
    void aValidKeyReplacesTheRejectedKeyInsideTheMode() {
        LogMaskingConfigurer.configure("engine-a", "hash,k", "anything");
        LogMaskingConfigurer.configure("engine-a", "hash", "k");
        assertNotEquals("********", LogData.value("secret").toString());
    }

    @Test
    void theKeyIsNotInTheModeThatIsKept() {
        LogMaskingConfigurer.configure("engine-a", "hash", "TOPSECRETKEY");
        assertFalse(LogMasking.modeOf("engine-a").contains("TOPSECRETKEY"));
    }

    @Test
    void theKeyIsIgnoredByTheOtherModes() {
        LogMaskingConfigurer.configure("engine-a", "last,2", "k");
        assertEquals("****et", LogData.value("secret").toString());
    }

    @Test
    void theKeyNeverReachesTheLog() {
        try (LogOutputCapture capture = LogOutputCapture.start()) {
            LogMaskingConfigurer.configure("engine-a", "hash", "TOPSECRETKEY");
            LogMaskingConfigurer.configure("engine-b", "hash,TOPSECRETKEY", "x");
            assertFalse(capture.text().contains("TOPSECRETKEY"), capture.text());
        }
    }

    @Test
    void theStateAtStartupIsLoggedOnceEvenWhenMaskingIsOff() {
        try (LogOutputCapture capture = LogOutputCapture.start()) {
            LogMaskingConfigurer.configure("engine-a", "");
            LogMaskingConfigurer.configure("engine-a", "");
            LogMaskingConfigurer.configure("engine-a", null);
            assertEquals(1, count(capture.text(), "Masking of values in log output is off"), capture.text());
        }
    }

    @Test
    void theStateIsLoggedAgainWhenAnEngineStartsAgain() {
        try (LogOutputCapture capture = LogOutputCapture.start()) {
            LogMaskingConfigurer.configure("engine-a", "");
            LogMaskingConfigurer.forget("engine-a");
            LogMaskingConfigurer.configure("engine-a", "");
            assertEquals(2, count(capture.text(), "Masking of values in log output is off"), capture.text());
        }
    }

    @Test
    void turningMaskingOnLogsTheTimeItStartedAndTurningItOffLogsThat() {
        try (LogOutputCapture capture = LogOutputCapture.start()) {
            LogMaskingConfigurer.configure("engine-a", "full");
            assertTrue(capture.text().contains("is on since " + LogMasking.maskingStartedAt("engine-a") + ", mode is full"), capture.text());
            LogMaskingConfigurer.configure("engine-a", "");
            assertEquals(1, count(capture.text(), "Masking of values in log output is off"), capture.text());
        }
    }

    private static int count(String text, String what) {
        return text.split(java.util.regex.Pattern.quote(what), -1).length - 1;
    }
}
