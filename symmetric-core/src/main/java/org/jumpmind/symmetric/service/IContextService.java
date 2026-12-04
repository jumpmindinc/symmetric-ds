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
package org.jumpmind.symmetric.service;

import java.util.Map;

import org.jumpmind.db.sql.ISqlTransaction;

public interface IContextService {
    public boolean is(String key);

    public int getInt(String key);

    public int getInt(String name, int defaultVal);

    public long getLong(String key);

    public long getLong(String name, long defaultVal);

    public String getString(String key);

    /**
     * @return the values of all names that start with the prefix, by name
     */
    public Map<String, String> getStrings(String namePrefix);

    public int insert(ISqlTransaction transaction, String name, String value);

    public int update(ISqlTransaction transaction, String name, String value);

    public int delete(ISqlTransaction transaction, String name);

    /**
     * Deletes the value only while it is still the expected value, so a value that was replaced meanwhile is kept.
     * 
     * @return the number of rows deleted
     */
    public int delete(ISqlTransaction transaction, String name, String expectedValue);

    public int delete(String name);

    public void save(String name, String value);

    public void save(ISqlTransaction transaction, String name, String value);

    /**
     * Saves the value only while the stored value is still the expected one, as a single atomic statement.
     * 
     * @param expectedValue
     *            the value read earlier, or null when the name was not stored yet
     * @return false when another writer changed or created the value first, so the caller can read it again and retry
     */
    public boolean saveIfUnchanged(String name, String expectedValue, String value);
}