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
package org.jumpmind.symmetric.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.jumpmind.db.platform.DatabaseInfo;
import org.jumpmind.db.platform.IDatabasePlatform;
import org.jumpmind.symmetric.ISymmetricEngine;
import org.jumpmind.symmetric.common.ParameterConstants;
import org.jumpmind.symmetric.db.ISymmetricDialect;
import org.jumpmind.symmetric.model.Node;
import org.jumpmind.symmetric.model.NodeSecurity;
import org.jumpmind.symmetric.service.IExtensionService;
import org.jumpmind.symmetric.service.INodeService.AuthenticationStatus;
import org.jumpmind.symmetric.service.IParameterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NodeServiceAuthenticationTest {
    private static final String CLIENT_NODE_ID = "client-1";
    private static final String SERVER_NODE_ID = "server-1";
    private static final String PASSWORD = "correct-password";
    private static final String WRONG_PASSWORD = "wrong-password";
    private static final int MAX_FAILED_LOGINS = 5;
    private final Map<String, NodeSecurity> cachedSecurities = new HashMap<>();
    private IParameterService parameterService;
    private NodeService nodeService;

    @BeforeEach
    void setUp() {
        ISymmetricEngine engine = mock(ISymmetricEngine.class);
        parameterService = mock(IParameterService.class);
        ISymmetricDialect symmetricDialect = mock(ISymmetricDialect.class);
        IExtensionService extensionService = mock(IExtensionService.class);
        IDatabasePlatform platform = mock(IDatabasePlatform.class);
        when(engine.getParameterService()).thenReturn(parameterService);
        when(engine.getSymmetricDialect()).thenReturn(symmetricDialect);
        when(engine.getExtensionService()).thenReturn(extensionService);
        when(parameterService.getTablePrefix()).thenReturn("sym");
        when(parameterService.getInt(ParameterConstants.NODE_PASSWORD_FAILED_ATTEMPTS)).thenReturn(MAX_FAILED_LOGINS);
        when(symmetricDialect.getPlatform()).thenReturn(platform);
        when(platform.getDatabaseInfo()).thenReturn(new DatabaseInfo());
        nodeService = spy(new NodeService(engine));
        doReturn(SERVER_NODE_ID).when(nodeService).findIdentityNodeId();
        doReturn(cachedSecurities).when(nodeService).findAllNodeSecurity(true);
        doReturn(null).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        givenNode(true);
    }

    @Test
    void isNodeAuthorized_acceptsMatchingPasswordFromCache() {
        givenCachedSecurity(createSecurity(CLIENT_NODE_ID, PASSWORD));
        assertEquals(true, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
        verify(nodeService, never()).findNodeSecurity(CLIENT_NODE_ID);
    }

    @Test
    void isNodeAuthorized_refusesWrongPassword() {
        givenCachedSecurity(createSecurity(CLIENT_NODE_ID, PASSWORD));
        assertEquals(false, nodeService.isNodeAuthorized(CLIENT_NODE_ID, WRONG_PASSWORD));
    }

    @Test
    void isNodeAuthorized_refusesBlankStoredPassword() {
        givenCachedSecurity(createSecurity(CLIENT_NODE_ID, ""));
        assertEquals(false, nodeService.isNodeAuthorized(CLIENT_NODE_ID, ""));
    }

    @Test
    void isNodeAuthorized_refusesOwnNodeId() {
        givenCachedSecurity(createSecurity(SERVER_NODE_ID, PASSWORD));
        assertEquals(false, nodeService.isNodeAuthorized(SERVER_NODE_ID, PASSWORD));
    }

    @Test
    void isNodeAuthorized_acceptsAnyPasswordWhileRegistrationIsEnabled() {
        NodeSecurity security = createSecurity(CLIENT_NODE_ID, PASSWORD);
        security.setRegistrationEnabled(true);
        givenCachedSecurity(security);
        assertEquals(true, nodeService.isNodeAuthorized(CLIENT_NODE_ID, WRONG_PASSWORD));
    }

    @Test
    void isNodeAuthorized_readsDatabaseWhenCacheHasNoRow() {
        doReturn(createSecurity(CLIENT_NODE_ID, PASSWORD)).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertEquals(true, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
        assertEquals(false, nodeService.isNodeAuthorized(CLIENT_NODE_ID, WRONG_PASSWORD));
    }

    @Test
    void isNodeAuthorized_refusesNodeWithoutSecurityRow() {
        assertEquals(false, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
    }

    @Test
    void isNodeAuthorized_acceptsLastAttemptBelowFailedLoginLimit() {
        givenCachedSecurity(createSecurityWithFailedLogins(MAX_FAILED_LOGINS - 1));
        assertEquals(true, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
    }

    @Test
    void isNodeAuthorized_refusesAtFailedLoginLimit() {
        givenCachedSecurity(createSecurityWithFailedLogins(MAX_FAILED_LOGINS));
        assertEquals(false, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
    }

    @Test
    void isNodeAuthorized_ignoresFailedLoginsWhenLimitIsDisabled() {
        when(parameterService.getInt(ParameterConstants.NODE_PASSWORD_FAILED_ATTEMPTS)).thenReturn(0);
        givenCachedSecurity(createSecurityWithFailedLogins(MAX_FAILED_LOGINS));
        assertEquals(true, nodeService.isNodeAuthorized(CLIENT_NODE_ID, PASSWORD));
        assertStatus(AuthenticationStatus.FORBIDDEN, WRONG_PASSWORD);
    }

    @Test
    void getAuthenticationStatus_requiresRegistrationForUnknownNode() {
        doReturn(null).when(nodeService).findNode(CLIENT_NODE_ID, true);
        doReturn(null).when(nodeService).findNode(CLIENT_NODE_ID, false);
        assertStatus(AuthenticationStatus.REGISTRATION_REQUIRED, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_acceptsNodeRegisteredThroughAnotherClusterMember() {
        Node node = nodeService.findNode(CLIENT_NODE_ID, true);
        doReturn(null).when(nodeService).findNode(CLIENT_NODE_ID, true);
        doReturn(node).when(nodeService).findNode(CLIENT_NODE_ID, false);
        doReturn(createSecurity(CLIENT_NODE_ID, PASSWORD)).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.ACCEPTED, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_reportsSyncDisabled() {
        givenNode(false);
        doReturn(createSecurity(CLIENT_NODE_ID, PASSWORD)).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.SYNC_DISABLED, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_requiresRegistrationWhenDisabledNodeHasOpenRegistration() {
        givenNode(false);
        NodeSecurity security = createSecurity(CLIENT_NODE_ID, PASSWORD);
        security.setRegistrationEnabled(true);
        doReturn(security).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.REGISTRATION_REQUIRED, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_forbidsWrongPassword() {
        givenCachedSecurity(createSecurity(CLIENT_NODE_ID, PASSWORD));
        assertStatus(AuthenticationStatus.FORBIDDEN, WRONG_PASSWORD);
    }

    @Test
    void getAuthenticationStatus_forbidsNodeWithoutSecurityRow() {
        assertStatus(AuthenticationStatus.FORBIDDEN, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_reportsLockedFromCacheAndDatabase() {
        NodeSecurity security = createSecurityWithFailedLogins(MAX_FAILED_LOGINS);
        doReturn(security).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.LOCKED, PASSWORD);
        givenCachedSecurity(security);
        assertStatus(AuthenticationStatus.LOCKED, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_reportsFailedDecryptFromCacheAndDatabase() {
        NodeSecurity security = createSecurity(CLIENT_NODE_ID, null);
        doReturn(security).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.FAILED_DECRYPT, PASSWORD);
        givenCachedSecurity(security);
        assertStatus(AuthenticationStatus.FAILED_DECRYPT, PASSWORD);
    }

    @Test
    void getAuthenticationStatus_readsSecurityRowOnceWhenRefusingUncachedNode() {
        doReturn(createSecurity(CLIENT_NODE_ID, PASSWORD)).when(nodeService).findNodeSecurity(CLIENT_NODE_ID);
        assertStatus(AuthenticationStatus.FORBIDDEN, WRONG_PASSWORD);
        verify(nodeService, times(1)).findNodeSecurity(CLIENT_NODE_ID);
    }

    @Test
    void getAuthenticationStatus_skipsSecurityLookupForUnknownNode() {
        doReturn(null).when(nodeService).findNode(CLIENT_NODE_ID, true);
        doReturn(null).when(nodeService).findNode(CLIENT_NODE_ID, false);
        assertStatus(AuthenticationStatus.REGISTRATION_REQUIRED, PASSWORD);
        verify(nodeService, never()).findNodeSecurity(CLIENT_NODE_ID);
    }

    private void assertStatus(AuthenticationStatus expected, String password) {
        assertEquals(expected, nodeService.getAuthenticationStatus(CLIENT_NODE_ID, password));
    }

    private void givenNode(boolean isSyncEnabled) {
        Node node = new Node(CLIENT_NODE_ID, "client");
        node.setSyncEnabled(isSyncEnabled);
        doReturn(node).when(nodeService).findNode(CLIENT_NODE_ID, true);
    }

    private void givenCachedSecurity(NodeSecurity security) {
        cachedSecurities.put(security.getNodeId(), security);
    }

    private NodeSecurity createSecurityWithFailedLogins(int failedLogins) {
        NodeSecurity security = createSecurity(CLIENT_NODE_ID, PASSWORD);
        security.setFailedLogins(failedLogins);
        return security;
    }

    private NodeSecurity createSecurity(String nodeId, String password) {
        NodeSecurity security = new NodeSecurity();
        security.setNodeId(nodeId);
        security.setNodePassword(password);
        return security;
    }
}
