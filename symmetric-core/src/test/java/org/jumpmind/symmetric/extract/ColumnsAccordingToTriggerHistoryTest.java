/**
 * Licensed to JumpMind Inc under one or more contributor
 * license agreements.  See the NOTICE file distributed
 * with this work for additional information regarding
 * copyright ownership.  JumpMind Inc licenses this file
 * to you under the GNU General Public License, version 3.0 (GPLv3)
 * (the "License"); you may not use this file except in compliance
 * with the License.
 *
 * You should have received a copy of the GNU General Public License,
 * version 3.0 (GPLv3) along with this library; if not, see
 * <http://www.gnu.org/licenses/>.
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.jumpmind.symmetric.extract;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;

import org.jumpmind.db.model.Table;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.io.data.transform.TransformPoint;
import org.jumpmind.symmetric.model.Node;
import org.jumpmind.symmetric.service.ITransformService;
import org.jumpmind.symmetric.service.impl.TransformService.TransformTableNodeGroupLink;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ColumnsAccordingToTriggerHistoryTest {
    private ITransformService transformService;
    private ColumnsAccordingToTriggerHistory columns;

    @BeforeEach
    void setUp() {
        ISymmetricEngine engine = mock(ISymmetricEngine.class);
        transformService = mock(ITransformService.class);
        when(engine.getTransformService()).thenReturn(transformService);
        when(engine.getTablePrefix()).thenReturn("sym");
        columns = new ColumnsAccordingToTriggerHistory(engine, new Node("source", "server"), new Node("target", "client"));
    }

    @Test
    void testGetTransform_matchesCatalogAndSchemaIgnoringCase() {
        TransformTableNodeGroupLink transform = saveTransform("SALES", "SYMDS");
        assertSame(transform, columns.getTransform("server", "client", newTable(), TransformPoint.EXTRACT, 0));
    }

    @Test
    void testGetTransform_returnsNullWhenSchemaIsDifferent() {
        saveTransform("SALES", "AUDIT");
        assertNull(columns.getTransform("server", "client", newTable(), TransformPoint.EXTRACT, 0));
    }

    private TransformTableNodeGroupLink saveTransform(String catalogName, String schemaName) {
        TransformTableNodeGroupLink transform = new TransformTableNodeGroupLink();
        transform.setSourceCatalogName(catalogName);
        transform.setSourceSchemaName(schemaName);
        transform.setTransformPoint(TransformPoint.EXTRACT);
        when(transformService.findTransformsFor("server", "client", "test_table", "symds", "sales"))
                .thenReturn(Collections.singletonList(transform));
        return transform;
    }

    private Table newTable() {
        return new Table("sales", "symds", "test_table");
    }
}
