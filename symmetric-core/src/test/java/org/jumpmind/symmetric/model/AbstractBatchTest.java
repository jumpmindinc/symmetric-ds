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
package org.jumpmind.symmetric.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.sql.SQLException;

import org.jumpmind.util.LogMasking;
import org.jumpmind.util.TestMaskers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AbstractBatchTest {
    private static final String OWNER = "AbstractBatchTest";

    @AfterEach
    void tearDown() {
        LogMasking.disable(OWNER);
    }

    @Test
    void setSqlMessageWithNullClearsTheMessage() {
        AbstractBatch batch = new AbstractBatch();
        batch.setSqlMessage("old");
        batch.setSqlMessage((Throwable) null);
        assertNull(batch.getSqlMessage());
    }

    @Test
    void setSqlMessageKeepsTheMessageWhenMaskingIsOff() {
        AbstractBatch batch = new AbstractBatch();
        batch.setSqlMessage(new IllegalStateException("boom"));
        assertEquals("boom", batch.getSqlMessage());
    }

    @Test
    void setSqlMessageFallsBackToTheClassNameWithoutAMessage() {
        AbstractBatch batch = new AbstractBatch();
        batch.setSqlMessage(new IllegalStateException());
        assertEquals("java.lang.IllegalStateException", batch.getSqlMessage());
    }

    @Test
    void setSqlMessageHidesTheDriverTextWhenMaskingIsOn() {
        LogMasking.install(OWNER, TestMaskers.STARS);
        AbstractBatch batch = new AbstractBatch();
        batch.setSqlMessage(new SQLException("Key (email)=(secret42) already exists", "23505", 7));
        assertEquals("SQLException [SQLState=23505 ErrorCode=7]", batch.getSqlMessage());
    }
}
