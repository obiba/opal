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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;

import org.apache.shiro.subject.ImmutablePrincipalCollection;
import org.apache.shiro.subject.PrincipalCollection;
import org.junit.Test;
import org.obiba.opal.core.service.security.realm.BackgroundJobRealm.SystemPrincipal;

import static org.fest.assertions.api.Assertions.assertThat;

/**
 * The authorization cache stores serialized copies of its keys: a copy of the system principal
 * must find the cached entry, or each authorization check adds a new one.
 */
public class BackgroundJobRealmTest {

  @Test
  public void test_system_principal_copy_is_the_instance() throws Exception {
    Object copy = copy(SystemPrincipal.INSTANCE);
    assertThat(copy).isSameAs(SystemPrincipal.INSTANCE);
  }

  @Test
  public void test_principal_collection_copy_is_equal() throws Exception {
    PrincipalCollection principals = ImmutablePrincipalCollection.ofSinglePrincipal(SystemPrincipal.INSTANCE,
        new BackgroundJobRealm().getName());
    Object copy = copy(principals);
    assertThat(copy).isNotSameAs(principals);
    assertThat(copy).isEqualTo(principals);
    assertThat(copy.hashCode()).isEqualTo(principals.hashCode());
  }

  private static Object copy(Object object) throws IOException, ClassNotFoundException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
      out.writeObject(object);
    }
    try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      return in.readObject();
    }
  }
}
