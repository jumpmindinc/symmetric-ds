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
package org.jumpmind.db.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.jumpmind.db.platform.ingres.IngresDdlBuilder;
import org.jumpmind.db.platform.mariadb.MariaDBDdlBuilder;
import org.jumpmind.db.platform.mysql.MySqlDdlBuilder;
import org.jumpmind.db.platform.raima.RaimaDdlBuilder;
import org.jumpmind.db.platform.sqlanywhere.SqlAnywhereDdlBuilder;
import org.jumpmind.db.platform.sqlanywhere.SqlAnywhereDmlStatement;
import org.jumpmind.db.sql.DmlStatement.DmlType;
import org.jumpmind.db.sql.DmlStatementOptions;
import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Table;
import org.junit.jupiter.api.Test;

class DdlBuilderFactoryTest {
    private final DdlBuilderFactory factory = new DdlBuilderFactory();

    @Test
    void testCreateReturnsMySqlDdlBuilderForMySql() {
        assertEquals(MySqlDdlBuilder.class, factory.create(DatabaseNamesConstants.MYSQL).getClass());
    }

    @Test
    void testCreateReturnsMariaDbDdlBuilderForMariaDb() {
        assertEquals(MariaDBDdlBuilder.class, factory.create(DatabaseNamesConstants.MARIADB).getClass());
    }

    @Test
    void testCreateReturnsIngresDdlBuilderForIngres() {
        assertEquals(IngresDdlBuilder.class, factory.create(DatabaseNamesConstants.INGRES).getClass());
    }

    @Test
    void testCreateReturnsRaimaDdlBuilderForRaima() {
        assertEquals(RaimaDdlBuilder.class, factory.create(DatabaseNamesConstants.RAIMA).getClass());
    }

    @Test
    void testSqlAnywhere12UsesSqlAnywhereBuilders() {
        DmlStatementOptions options = new DmlStatementOptions(DmlType.INSERT, new Table("test", new Column("id", true)));
        assertEquals(SqlAnywhereDdlBuilder.class, factory.create(DatabaseNamesConstants.SQLANYWHERE12).getClass());
        assertEquals(SqlAnywhereDmlStatement.class, new DmlStatementFactory().create(DatabaseNamesConstants.SQLANYWHERE12, options).getClass());
    }

    @Test
    void testCreateReturnsNullForUnmappedDatabase() {
        assertNull(factory.create("unmapped"));
    }

    @Test
    void testCreateRequiredReturnsBuilderForMappedDatabase() {
        assertEquals(MySqlDdlBuilder.class, factory.createRequired(DatabaseNamesConstants.MYSQL).getClass());
    }

    @Test
    void testCreateRequiredThrowsWithProHintForUnmappedDatabase() {
        DdlException exception = assertThrows(DdlException.class, () -> factory.createRequired("unmapped"));
        assertEquals("No DDL builder is available for database 'unmapped'. "
                + "Databases that are not part of SymmetricDS open source require SymmetricDS Pro.", exception.getMessage());
    }

    @Test
    void testCreateRequiredThrowsWithoutProHintWhenFactoryHasNoHint() {
        IDdlBuilderFactory factoryWithoutHint = databaseName -> null;
        DdlException exception = assertThrows(DdlException.class, () -> factoryWithoutHint.createRequired("unmapped"));
        assertEquals("No DDL builder is available for database 'unmapped'.", exception.getMessage());
    }
}
