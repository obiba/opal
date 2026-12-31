/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.obiba.opal.datashield;

import org.apache.shiro.SecurityUtils;
import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.InOrder;
import org.obiba.datashield.core.DSMethodType;
import org.obiba.datashield.core.impl.DefaultDSMethod;
import org.obiba.opal.core.cfg.OpalConfiguration;
import org.obiba.opal.core.cfg.OpalConfigurationService;
import org.obiba.opal.datashield.cfg.DataShieldProfile;
import org.obiba.opal.datashield.cfg.DataShieldROptionsService;
import org.obiba.opal.spi.r.RRuntimeException;
import org.obiba.opal.spi.r.RSerialize;
import org.obiba.opal.spi.r.RServerConnection;
import org.obiba.opal.spi.r.RServerException;

import java.util.Map;

import static org.fest.assertions.api.Assertions.assertThat;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.*;

/**
 * R cannot lock options: the ones of the profile are set again before each restricted script, so that a change made by
 * one evaluation does not last until the next.
 */
public class DataShieldROptionsTest {

  private final RServerConnection connection = mock(RServerConnection.class);

  private DataShieldProfile profile;

  private DataShieldROptionsService service;

  @Before
  public void setUp() {
    DefaultSecurityManager securityManager = new DefaultSecurityManager();
    SecurityUtils.setSecurityManager(securityManager);
    ThreadContext.bind(new Subject.Builder(securityManager)
        .principals(new SimplePrincipalCollection("jsmith", "test")).authenticated(true).buildSubject());

    OpalConfiguration configuration = mock(OpalConfiguration.class);
    when(configuration.getSecretKey()).thenReturn("secret");
    OpalConfigurationService configurationService = mock(OpalConfigurationService.class);
    when(configurationService.getOpalConfiguration()).thenReturn(configuration);
    service = new DataShieldROptionsService(configurationService, 1);

    profile = new DataShieldProfile("default");
    for (DSMethodType type : DSMethodType.values())
      profile.getEnvironment(type).addOrUpdate(new DefaultDSMethod("c", "base::c", "base", "4.0.0"));
    profile.addOrUpdateOption("datashield.privacyLevel", "5");
  }

  @After
  public void tearDown() {
    ThreadContext.unbindSubject();
    ThreadContext.unbindSecurityManager();
    SecurityUtils.setSecurityManager(null);
  }

  @Test
  public void scriptSetsProfileOptionsThenSeedFromTheBaseNamespace() {
    assertThat(service.getScript(profile)).matches(
        "base::evalq\\(\\{options\\(datashield.privacyLevel=5\\); options\\('datashield.seed' = \\d+\\); TRUE\\}, envir = base::\\.BaseNamespaceEnv\\)");
  }

  @Test
  public void scriptOnlySetsSeedWhenProfileHasNoOptions() {
    profile.removeOption("datashield.privacyLevel");
    assertThat(service.getScript(profile)).startsWith("base::evalq({options('datashield.seed' = ");
  }

  @Test
  public void overrideOfADefaultIsUnsetWhenNotInTheProfile() {
    profile.addOrUpdateOption("default.nfilter.subset", "3");
    assertThat(service.getScript(profile)).contains("default.nfilter.subset=3,nfilter.subset=NULL");
  }

  @Test
  public void overrideOfADefaultIsKeptWhenInTheProfile() {
    profile.addOrUpdateOption("default.nfilter.subset", "3");
    profile.addOrUpdateOption("nfilter.subset", "10");
    assertThat(service.getScript(profile)).contains("nfilter.subset=10").doesNotContain("NULL");
  }

  @Test
  public void optionsAreSetBeforeEachAggregate() throws Exception {
    DataShieldContext context = context(DSMethodType.AGGREGATE);
    new RestrictedRScriptROperation("c(1)", context, RSerialize.RAW).doWithConnection(connection);
    new RestrictedRScriptROperation("c(2)", context, RSerialize.RAW).doWithConnection(connection);

    InOrder order = inOrder(connection);
    order.verify(connection).eval(context.getROptionsScript(), RSerialize.RAW);
    order.verify(connection).eval("base::c(1)", RSerialize.RAW);
    order.verify(connection).eval(context.getROptionsScript(), RSerialize.RAW);
    order.verify(connection).eval("base::c(2)", RSerialize.RAW);
    order.verifyNoMoreInteractions();
  }

  @Test
  public void optionsAreSetBeforeAnAssignment() throws Exception {
    DataShieldContext context = context(DSMethodType.ASSIGN);
    new RestrictedAssignmentROperation("x", "c(1)", context).doWithConnection(connection);

    InOrder order = inOrder(connection);
    order.verify(connection).eval(context.getROptionsScript(), RSerialize.RAW);
    order.verify(connection).eval("is.null(base::assign('x', value={base::c(1)}))", RSerialize.RAW);
    order.verifyNoMoreInteractions();
  }

  @Test
  public void scriptIsNotEvaluatedWhenOptionsCannotBeSet() throws Exception {
    DataShieldContext context = context(DSMethodType.AGGREGATE);
    String script = context.getROptionsScript();
    when(connection.eval(script, RSerialize.RAW)).thenThrow(new RServerException("Error while evaluating '" + script + "'") {
      @Override
      public boolean isClientError() {
        return true;
      }
    });
    try {
      new RestrictedRScriptROperation("c(1)", context, RSerialize.RAW).doWithConnection(connection);
      fail("the failure should have propagated");
    } catch (RRuntimeException e) {
      assertThat(e.getMessage()).doesNotContain("seed");
      assertThat(e.getCause()).isNull();
    }
    verify(connection, times(1)).eval(anyString(), any(RSerialize.class));
  }

  private DataShieldContext context(DSMethodType type) {
    return new DataShieldContext(profile.getEnvironment(type), "rid", "default", "v2", service.getScript(profile), Map.of());
  }
}
