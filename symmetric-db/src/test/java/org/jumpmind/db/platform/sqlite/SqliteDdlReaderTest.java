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
package org.jumpmind.db.platform.sqlite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;

import org.jumpmind.db.model.Column;
import org.jumpmind.db.model.Table;
import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.db.sql.ISqlRowMapper;
import org.jumpmind.db.sql.ISqlTemplate;
import org.jumpmind.db.sql.Row;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SqliteDdlReaderTest {
    private static final String TABLE_XINFO_SQL = "pragma table_xinfo(\"item\")";
    private SqliteDdlReader reader;
    private ISqlTemplate sqlTemplate;

    @BeforeEach
    void setUp() {
        IDatabasePlatform platform = mock(IDatabasePlatform.class);
        DatabaseInfo databaseInfo = mock(DatabaseInfo.class);
        when(databaseInfo.getDelimiterToken()).thenReturn("\"");
        when(platform.getDatabaseInfo()).thenReturn(databaseInfo);
        sqlTemplate = mock(ISqlTemplate.class);
        when(platform.getSqlTemplate()).thenReturn(sqlTemplate);
        reader = new SqliteDdlReader(platform);
    }

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void testReadTable_groupsForeignKeyColumnsById() {
        mockColumnQuery(TABLE_XINFO_SQL, Arrays.asList(new Column("a"), new Column("b"), new Column("c")));
        when(sqlTemplate.query(eq("pragma foreign_key_list(\"item\")"), any(ISqlRowMapper.class)))
                .thenReturn((List) Arrays.asList(foreignKeyRow(0, "parent", "a", "x"), foreignKeyRow(0, "parent", "b", "y"),
                        foreignKeyRow(1, "other", "c", "z")));
        Table table = reader.readTable(null, null, "item");
        assertEquals(2, table.getForeignKeyCount());
        assertEquals("parent", table.getForeignKey(0).getForeignTableName());
        assertEquals(2, table.getForeignKey(0).getReferenceCount());
        assertEquals("b", table.getForeignKey(0).getReference(1).getLocalColumnName());
        assertEquals("y", table.getForeignKey(0).getReference(1).getForeignColumnName());
        assertEquals("other", table.getForeignKey(1).getForeignTableName());
        assertEquals(1, table.getForeignKey(1).getReferenceCount());
    }

    private Row foreignKeyRow(int id, String foreignTableName, String localColumnName, String foreignColumnName) {
        Row row = new Row(4);
        row.put("id", id);
        row.put("table", foreignTableName);
        row.put("from", localColumnName);
        row.put("to", foreignColumnName);
        return row;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private void mockColumnQuery(String sql, List<Column> columns) {
        when(sqlTemplate.query(eq(sql), any(ISqlRowMapper.class))).thenReturn((List) columns);
    }
}
