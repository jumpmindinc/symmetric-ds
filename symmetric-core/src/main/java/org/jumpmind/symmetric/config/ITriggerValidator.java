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
package org.jumpmind.symmetric.config;

import java.util.Optional;

import org.jumpmind.db.model.Relation;
import org.jumpmind.extension.IExtensionPoint;
import org.jumpmind.symmetric.io.data.DataEventType;
import org.jumpmind.symmetric.model.Trigger;

/**
 * An {@link IExtensionPoint} that tells trigger synchronization that a trigger can't capture a kind of change on a relation, for a source whose triggers are
 * not created in a database. The history of the trigger is then marked with the problem as the error message and made inactive, in the same way as when a
 * database fails to create a trigger.
 */
public interface ITriggerValidator extends IExtensionPoint {
    /**
     * @param dmlType
     *            the kind of change that the trigger is to capture, which is only asked for when the trigger syncs it and the runtime database supports
     *            triggers
     * @return what is wrong with capturing the kind of change on the relation, or empty when nothing is
     */
    Optional<String> findProblem(Trigger trigger, DataEventType dmlType, Relation relation);
}
