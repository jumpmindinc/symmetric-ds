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
package org.jumpmind.symmetric.db.interbase;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.model.Database;
import java.util.Arrays;
import java.util.ArrayList;
import org.jumpmind.symmetric.db.schema.InterbaseTriggerDescriptionCustomizer;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.jumpmind.symmetric.db.schema.IDbSchemaCustomizer;
import java.util.List;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.platform.IDdlBuilder;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.symmetric.service.IParameterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InterbaseSymmetricDialectTest {
    private IParameterService parameterService;
    private IDatabasePlatform platform;
    private ISqlTemplate sqlTemplate;

    @BeforeEach
    void setUp() {
        parameterService = mock(IParameterService.class);
        platform = mock(IDatabasePlatform.class);
        sqlTemplate = mock(ISqlTemplate.class);
        DatabaseInfo databaseInfo = new DatabaseInfo();
        IDdlBuilder ddlBuilder = mock(IDdlBuilder.class);
        when(ddlBuilder.getDatabaseInfo()).thenReturn(databaseInfo);
        when(parameterService.getTablePrefix()).thenReturn("sym");
        when(platform.getSqlTemplate()).thenReturn(sqlTemplate);
        when(platform.getDdlBuilder()).thenReturn(ddlBuilder);
        when(platform.getDatabaseInfo()).thenReturn(databaseInfo);
    }

    @Test
    void testTruncateTable() {
        new InterbaseSymmetricDialect(parameterService, platform).truncateTable("item");
        verify(sqlTemplate).update("delete from item");
    }

    @Test
    void testTruncateTable_keepsQuotedQualifiedName() {
        new InterbaseSymmetricDialect(parameterService, platform).truncateTable("\"APP\".\"item\"");
        verify(sqlTemplate).update("delete from \"APP\".\"item\"");
    }

    @Test
    void testTruncateTable_stripsStatementCharacters() {
        new InterbaseSymmetricDialect(parameterService, platform).truncateTable("\"item\";drop table x'");
        verify(sqlTemplate).update("delete from \"item\"drop table x");
    }

    @Test
    void testCreateSchemaCustomizers() {
        List<IDbSchemaCustomizer> customizers = new InterbaseSymmetricDialect(parameterService, platform).createSchemaCustomizers();
        assertEquals(List.<Class<?>> of(InterbaseTriggerDescriptionCustomizer.class),
                customizers.stream().<Class<?>> map(Object::getClass).toList());
    }

    @Test
    void testOnlyFinalSchemaCustomizersSeeExtraTables() {
        when(platform.readDatabaseFromXml(anyString(), eq(true))).thenAnswer(invocation -> new Database());
        Database extraDatabase = new Database();
        extraDatabase.addTable(new Table("extra"));
        when(platform.readDatabaseFromXml("/extra.xml", true)).thenReturn(extraDatabase);
        when(parameterService.getString(ParameterConstants.AUTO_CONFIGURE_EXTRA_TABLES)).thenReturn("/extra.xml");
        List<String> dialectTableNames = new ArrayList<>();
        List<String> finalTableNames = new ArrayList<>();
        InterbaseSymmetricDialect dialect = new InterbaseSymmetricDialect(parameterService, platform) {
            @Override
            protected List<IDbSchemaCustomizer> createSchemaCustomizers() {
                return List.of(recordTableNames(dialectTableNames, "first.parameter"));
            }

            @Override
            protected List<IDbSchemaCustomizer> createFinalSchemaCustomizers() {
                return List.of(recordTableNames(finalTableNames, "final.parameter"));
            }
        };
        dialect.readSymmetricSchemaFromXml();
        assertEquals(List.of(), dialectTableNames);
        assertEquals(List.of("extra"), finalTableNames);
        assertTrue(dialect.getSchemaParameterNames().containsAll(List.of("first.parameter", "final.parameter")));
    }

    private static IDbSchemaCustomizer recordTableNames(List<String> tableNames, String parameterName) {
        return new IDbSchemaCustomizer() {
            @Override
            public void customize(Database database) {
                Arrays.stream(database.getTables()).map(Table::getName).forEach(tableNames::add);
            }

            @Override
            public List<String> getParameterNames() {
                return List.of(parameterName);
            }
        };
    }
}
