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

import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authc.AuthenticationException;
import org.apache.shiro.authc.DisabledAccountException;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.realm.SimpleAccountRealm;
import org.apache.shiro.session.mgt.DefaultSessionManager;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.obiba.opal.core.domain.security.SubjectCredentials;
import org.obiba.opal.core.domain.security.SubjectProfile;
import org.obiba.opal.core.domain.security.SubjectToken;
import org.obiba.opal.core.security.OpalKeyStore;
import org.obiba.opal.core.service.SubjectProfileService;
import org.obiba.opal.core.service.SubjectTokenService;
import org.obiba.opal.core.service.security.CredentialsKeyStoreService;
import org.obiba.opal.core.service.security.SubjectCredentialsService;
import org.obiba.opal.core.service.security.authc.DisabledSubjectListener;
import org.obiba.opal.core.service.security.event.SubjectCredentialsDisabledEvent;
import org.obiba.shiro.authc.HttpHeaderAuthenticationToken;
import org.obiba.shiro.authc.X509CertificateAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.InputStream;
import java.io.Serializable;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Map;

import static org.fest.assertions.api.Assertions.assertThat;
import static org.fest.assertions.api.Assertions.fail;
import static org.mockito.Matchers.any;
import static org.mockito.Mockito.*;

/**
 * Disabling the credentials applies to every way of being authenticated, not only to the password.
 */
public class DisabledSubjectTest {

  private final SubjectCredentialsService credentialsService = mock(SubjectCredentialsService.class);

  @Before
  @After
  public void clearThread() {
    ThreadContext.remove();
    SecurityUtils.setSecurityManager(null);
  }

  @Test
  public void token() {
    SubjectToken subjectToken = mock(SubjectToken.class);
    when(subjectToken.getPrincipal()).thenReturn("jdoe");
    SubjectTokenService tokenService = mock(SubjectTokenService.class);
    when(tokenService.getToken("abc")).thenReturn(subjectToken);
    when(tokenService.getTokenTimestamps(subjectToken)).thenReturn(new SubjectTokenService.SubjectTokenTimestamps(null, null));
    SubjectProfileService profileService = mock(SubjectProfileService.class);
    when(profileService.getProfile("jdoe")).thenReturn(new SubjectProfile("jdoe", OpalUserRealm.OPAL_REALM));
    OpalTokenRealm realm = new OpalTokenRealm(tokenService, profileService, credentialsService);
    HttpHeaderAuthenticationToken token = new HttpHeaderAuthenticationToken("abc");

    // external user, without credentials
    assertThat(realm.doGetAuthenticationInfo(token)).isNotNull();

    when(credentialsService.getSubjectCredentials("jdoe")).thenReturn(credentials("jdoe", true));
    assertThat(realm.doGetAuthenticationInfo(token)).isNotNull();

    when(credentialsService.getSubjectCredentials("jdoe")).thenReturn(credentials("jdoe", false));
    try {
      realm.doGetAuthenticationInfo(token);
      fail("expected DisabledAccountException");
    } catch (DisabledAccountException e) {
      // expected
    }
    verify(tokenService, times(2)).touchToken(any(SubjectToken.class));
  }

  @Test
  public void certificate() throws Exception {
    X509Certificate certificate;
    try (InputStream in = SubjectCredentialsService.class.getResourceAsStream("test-certificate-public.pem")) {
      certificate = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in);
    }
    OpalKeyStore keyStore = mock(OpalKeyStore.class);
    when(keyStore.getCertificates()).thenReturn(Map.<String, Certificate>of("app", certificate));
    CredentialsKeyStoreService keyStoreService = mock(CredentialsKeyStoreService.class);
    when(keyStoreService.getKeyStore()).thenReturn(keyStore);
    OpalApplicationRealm realm = new OpalApplicationRealm();
    ReflectionTestUtils.setField(realm, "credentialsKeyStoreService", keyStoreService);
    ReflectionTestUtils.setField(realm, "subjectCredentialsService", credentialsService);
    X509CertificateAuthenticationToken token = mock(X509CertificateAuthenticationToken.class);
    when(token.getCredentials()).thenReturn(certificate);
    when(token.getPrincipal()).thenReturn(certificate.getSubjectX500Principal());

    when(credentialsService.getSubjectCredentialsByCertificateAlias("app")).thenReturn(credentials("app", true));
    assertThat(realm.doGetAuthenticationInfo(token)).isNotNull();

    when(credentialsService.getSubjectCredentialsByCertificateAlias("app")).thenReturn(credentials("app", false));
    try {
      realm.doGetAuthenticationInfo(token);
      fail("expected AuthenticationException");
    } catch (AuthenticationException e) {
      // expected
    }
  }

  @Test
  public void openSessions() {
    SimpleAccountRealm accounts = new SimpleAccountRealm();
    accounts.addAccount("jdoe", "pwd");
    accounts.addAccount("other", "pwd");
    DefaultSecurityManager securityManager = new DefaultSecurityManager(accounts);
    SecurityUtils.setSecurityManager(securityManager);
    Subject first = login("jdoe");
    Serializable secondId = login("jdoe").getSession().getId();
    Serializable otherId = login("other").getSession().getId();
    DisabledSubjectListener listener = new DisabledSubjectListener(securityManager);

    // one of the sessions is the current one
    ThreadContext.bind(first);
    listener.onSubjectCredentialsDisabled(new SubjectCredentialsDisabledEvent(credentials("jdoe", false)));

    assertThat(first.isAuthenticated()).isFalse();
    assertThat(((DefaultSessionManager) securityManager.getSessionManager()).getSessionDAO().getActiveSessions())
        .hasSize(1);
    assertThat(new Subject.Builder(securityManager).sessionId(secondId).buildSubject()
        .isAuthenticated()).isFalse();
    assertThat(new Subject.Builder(securityManager).sessionId(otherId).buildSubject()
        .isAuthenticated()).isTrue();
  }

  private Subject login(String name) {
    Subject subject = new Subject.Builder(SecurityUtils.getSecurityManager()).buildSubject();
    subject.login(new UsernamePasswordToken(name, "pwd"));
    return subject;
  }

  private SubjectCredentials credentials(String name, boolean enabled) {
    return SubjectCredentials.Builder.create().name(name)
        .authenticationType(SubjectCredentials.AuthenticationType.PASSWORD).enabled(enabled).build();
  }
}
