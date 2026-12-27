/*
 * Copyright (c) 2021 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.obiba.opal.core.service.security.realm;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OpalPermissionResolverTest {

  private final OpalPermissionResolver resolver = new OpalPermissionResolver();

  @Test
  public void test_plural_form_of_routes_is_related() {
    assertTrue(implies("/project/study:GET:GET", "/projects:GET"));
    assertTrue(implies("/datasource/study:GET:GET/GET", "/datasources/tables:GET"));
    assertTrue(implies("/datasource/study/table/t/valueSet:GET:GET/GET", "/datasource/study/table/t/valueSets:GET"));
    assertTrue(implies("/datasource/study/table/t/variables:POST:GET/*", "/datasource/study/table/t/variable/v:PUT"));
    assertTrue(implies("/project/study/resources:*:GET/*", "/project/study/resource/r:DELETE"));
    assertTrue(implies("/datashield/session:*:GET/*", "/datashield/sessions:POST"));
  }

  @Test
  public void test_names_are_never_related() {
    assertNamesUnrelated("/project/", "");
    assertNamesUnrelated("/project/", "/permissions/project");
    assertNamesUnrelated("/project/study/resource/", "");
    assertNamesUnrelated("/project/study/permissions/table/", "");
    assertNamesUnrelated("/datasource/", "/table/t/valueSets");
    assertNamesUnrelated("/datasource/study/table/", "/valueSets");
    assertNamesUnrelated("/datasource/study/view/", "/xml");
    assertNamesUnrelated("/datasource/study/table/t/variable/", "/summary");
    assertNamesUnrelated("/files/projects/", "/file.txt");
    assertNamesUnrelated("/files/home/", "/file.txt");
    assertNamesUnrelated("/datashield/profile/", "");
  }

  @Test
  public void test_limited_permission_does_not_extend_to_another_table() {
    // same depth as the values, on another table
    assertFalse(implies("/datasource/study/table/patient/index:GET", "/datasource/study/table/patients/valueSets:GET"));
    assertFalse(implies("/datasource/study/table/patient/index:GET", "/datasource/studys/table/lab/valueSets:GET"));
  }

  private void assertNamesUnrelated(String parent, String child) {
    // names can also be the ones of the routes
    for (String name : new String[] { "patient", "project", "datasource", "table", "variable", "valueSet", "resource", "session" }) {
      assertTrue(implies(parent + name + ":*:GET/*", parent + name + child + ":GET"));
      assertFalse(name, implies(parent + name + ":*:GET/*", parent + name + "s" + child + ":GET"));
      assertFalse(name, implies(parent + name + "s:*:GET/*", parent + name + child + ":GET"));
    }
  }

  private boolean implies(String granted, String requested) {
    return resolver.resolvePermission("rest:" + granted).implies(resolver.resolvePermission("rest:" + requested));
  }

}
