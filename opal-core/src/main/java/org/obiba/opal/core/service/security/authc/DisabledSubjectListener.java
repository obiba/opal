/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.core.service.security.authc;

import com.google.common.collect.Lists;
import com.google.common.eventbus.Subscribe;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.mgt.SessionsSecurityManager;
import org.apache.shiro.session.InvalidSessionException;
import org.apache.shiro.session.Session;
import org.apache.shiro.session.mgt.DefaultSessionKey;
import org.apache.shiro.session.mgt.DefaultSessionManager;
import org.apache.shiro.subject.PrincipalCollection;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.subject.support.DefaultSubjectContext;
import org.obiba.opal.core.service.security.event.SubjectCredentialsDisabledEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Ends the open sessions of a subject, whatever the way it logged in, when its credentials are disabled.
 */
@Component
public class DisabledSubjectListener {

  private static final Logger log = LoggerFactory.getLogger(DisabledSubjectListener.class);

  private final SessionsSecurityManager securityManager;

  @Autowired
  public DisabledSubjectListener(SessionsSecurityManager securityManager) {
    this.securityManager = securityManager;
  }

  // ponytail: a login being processed at this very moment can still open a session, check on each request if it matters
  @Subscribe
  public void onSubjectCredentialsDisabled(SubjectCredentialsDisabledEvent event) {
    String name = event.getCredentials().getName();

    // subject disabling itself: log out, so that the current request does not end with an invalid session
    Subject current = SecurityUtils.getSubject();
    if (current.getPrincipal() != null && name.equals(current.getPrincipal().toString())) {
      current.logout();
    }

    DefaultSessionManager sessionManager = (DefaultSessionManager) securityManager.getSessionManager();
    for (Session session : Lists.newArrayList(sessionManager.getSessionDAO().getActiveSessions())) {
      try {
        if (session.getAttribute(DefaultSubjectContext.PRINCIPALS_SESSION_KEY) instanceof PrincipalCollection principals
            && name.equals(String.valueOf(principals.getPrimaryPrincipal()))) {
          sessionManager.stop(new DefaultSessionKey(session.getId()));
          log.info("Session of disabled subject '{}' ended", name);
        }
      } catch (InvalidSessionException e) {
        // already ended
      }
    }
  }
}
