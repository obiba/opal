/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.web.r;

import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.obiba.magma.MagmaEngine;
import org.obiba.magma.support.StaticDatasource;
import org.obiba.magma.support.StaticValueTable;
import org.obiba.opal.core.service.NoSuchResourceReferenceException;
import org.obiba.opal.core.service.ResourceReferenceService;
import org.obiba.opal.r.service.RServerSession;
import org.obiba.opal.spi.r.ROperation;

import java.net.URI;
import java.util.List;

import static org.fest.assertions.api.Assertions.assertThat;
import static org.mockito.Matchers.any;
import static org.mockito.Mockito.*;

/**
 * Permissions required to assign a table or a resource in a plain R session.
 */
public class OpalRSymbolResourceImplTest {

  private static final String VALUES = "rest:/datasource/ds/table/t/valueSet:GET";

  private static final String RESOURCE_EDIT = "rest:/project/ds/resource/r:PUT";

  private final Subject subject = mock(Subject.class);

  private final RServerSession session = mock(RServerSession.class);

  private final ResourceReferenceService resourceReferenceService = mock(ResourceReferenceService.class);

  private final UriInfo uri = mock(UriInfo.class);

  private final OpalRSymbolResourceImpl symbolResource = new OpalRSymbolResourceImpl();

  @Before
  public void setUp() {
    if (MagmaEngine.isInstantiated()) MagmaEngine.get().shutdown();
    StaticDatasource datasource = new StaticDatasource("ds");
    datasource.addValueTable(new StaticValueTable(datasource, "t", List.of("1"), "Participant"));
    new MagmaEngine().addDatasource(datasource);
    ThreadContext.bind(subject);
    when(uri.getRequestUri()).thenReturn(URI.create("http://localhost/symbol/x"));
    symbolResource.setName("x");
    symbolResource.setRServerSession(session);
    symbolResource.setResourceReferenceService(resourceReferenceService);
  }

  @After
  public void tearDown() {
    ThreadContext.unbindSubject();
    MagmaEngine.get().shutdown();
  }

  @Test
  public void tableIsRefusedWithoutTheValuesPermission() {
    assertRefused(putTable("ds.t"), 403);
    assertRefused(putTable("ds.t:v"), 403);
    assertRefused(putMagma("ds.t"), 403);
  }

  @Test
  public void tableIsAssignedWithTheValuesPermission() {
    when(subject.isPermitted(VALUES)).thenReturn(true);

    assertThat(putTable("ds.t").getStatus()).isEqualTo(201);
    assertThat(putTable("ds.t:v").getStatus()).isEqualTo(201);
    assertThat(putMagma("ds.t").getStatus()).isEqualTo(201);
    verify(session, times(3)).execute(any(ROperation.class));
  }

  @Test
  public void resourceIsRefusedWithoutTheEditPermission() {
    when(subject.isPermitted("rest:/project/ds/resource/r:GET")).thenReturn(true);

    assertRefused(symbolResource.putResource(uri, "ds.r", false), 403);
    assertRefused(symbolResource.putResource(uri, "ds.r", true), 403);
    verify(resourceReferenceService, never()).asAssignOperation(any(String.class), any(String.class), any(String.class));
  }

  @Test
  public void resourceIsAssignedWithTheEditPermission() {
    when(subject.isPermitted(RESOURCE_EDIT)).thenReturn(true);

    assertThat(symbolResource.putResource(uri, "ds.r", false).getStatus()).isEqualTo(201);
    verify(resourceReferenceService).asAssignOperation("ds", "r", "x");
  }

  @Test(expected = NoSuchResourceReferenceException.class)
  public void resourceThatIsNotVisibleIsNotFound() {
    when(resourceReferenceService.getResourceReference("ds", "r"))
        .thenThrow(new NoSuchResourceReferenceException("ds", "r"));

    symbolResource.putResource(uri, "ds.r", false);
  }

  @Test
  public void resourceWithoutProjectIsABadRequest() {
    assertRefused(symbolResource.putResource(uri, "r", false), 400);
  }

  private Response putTable(String path) {
    return symbolResource.putTable(uri, path, null, false, null, null, "data.frame", false);
  }

  private Response putMagma(String path) {
    return symbolResource.putMagma(uri, path, null, false, null, null, "data.frame", false);
  }

  private void assertRefused(Response response, int status) {
    assertThat(response.getStatus()).isEqualTo(status);
    verify(session, never()).execute(any(ROperation.class));
    verify(session, never()).executeAsync(any(ROperation.class));
  }
}
