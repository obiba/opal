/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.core.service.security.realm;

import org.apache.shiro.authc.AuthenticationInfo;
import org.apache.shiro.authc.AuthenticationToken;
import org.apache.shiro.authz.AuthorizationInfo;
import org.apache.shiro.authz.SimpleAuthorizationInfo;
import org.apache.shiro.realm.AuthorizingRealm;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.junit.Test;
import org.obiba.opal.core.domain.security.SubjectToken;
import org.obiba.opal.core.service.SubjectTokenService;

import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class OpalModularRealmAuthorizerTest {

  private static final String ADMINISTRATE = "rest:/project/p:POST";

  private static final String BACKUP = "rest:/project/p/commands/_backup:POST";

  private static final String RESTORE = "rest:/project/p/commands/_restore:POST";

  private final SubjectToken token = new SubjectToken("tk", "user", "test");

  @Test
  public void test_token_of_project_administrator_can_backup_and_restore() {
    token.setCommands(Set.of("backup", "restore"));
    assertTrue(isPermitted(ADMINISTRATE, "rest:/project/p:*:GET/*"));
    assertTrue(isPermitted(BACKUP, "rest:/project/p:*:GET/*"));
    assertTrue(isPermitted(RESTORE, "rest:/project/p:*:GET/*"));
    // that does not allow to modify the project
    assertFalse(isPermitted("rest:/project/p:PUT", "rest:/project/p:*:GET/*"));
    assertFalse(isPermitted("rest:/project/p:DELETE", "rest:/project/p:*:GET/*"));
    assertFalse(isPermitted("rest:/datasource/p:POST", "rest:/datasource/p:*:GET/*"));
  }

  @Test
  public void test_read_token_of_project_administrator_can_only_backup() {
    token.setCommands(Set.of("backup", "restore"));
    token.setAccess("READ");
    assertTrue(isPermitted(ADMINISTRATE, "rest:/project/p:*:GET/*"));
    assertTrue(isPermitted(BACKUP, "rest:/project/p:*:GET/*"));
    assertFalse(isPermitted(RESTORE, "rest:/project/p:*:GET/*"));
  }

  @Test
  public void test_token_does_not_administrate_more_than_its_user_and_projects() {
    // as granted by DATASOURCE_ALL
    assertFalse(isPermitted(ADMINISTRATE, "rest:/project/p:GET:GET", "rest:/project/p/command:*:GET/*"));
    token.setProjects(Set.of("other"));
    assertFalse(isPermitted(ADMINISTRATE, "rest:/project/p:*:GET/*"));
  }

  private boolean isPermitted(String permission, String... grants) {
    AuthorizingRealm realm = new AuthorizingRealm() {
      @Override
      protected AuthorizationInfo doGetAuthorizationInfo(PrincipalCollection principals) {
        SimpleAuthorizationInfo info = new SimpleAuthorizationInfo();
        info.addStringPermissions(List.of(grants));
        return info;
      }

      @Override
      protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken authenticationToken) {
        return null;
      }
    };
    realm.setPermissionResolver(new OpalPermissionResolver());
    SubjectTokenService tokens = mock(SubjectTokenService.class);
    when(tokens.getToken("tk", "user")).thenReturn(token);
    SimplePrincipalCollection principals = new SimplePrincipalCollection("user", "opal-user-realm");
    principals.add("tk", OpalTokenRealm.TOKEN_REALM);
    return new OpalModularRealmAuthorizer(List.of(realm), tokens).isPermitted(principals, permission);
  }
}
