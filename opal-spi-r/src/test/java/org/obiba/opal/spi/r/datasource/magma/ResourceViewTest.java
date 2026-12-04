/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.spi.r.datasource.magma;

import org.junit.Test;
import org.obiba.magma.ValueTableStatus;
import org.obiba.opal.spi.r.resource.IRTabularResourceConnector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.easymock.EasyMock.*;
import static org.fest.assertions.api.Assertions.assertThat;

public class ResourceViewTest {

  @Test
  public void test_initialise_with_executor_is_deferred() {
    IRTabularResourceConnector connector = createNiceMock(IRTabularResourceConnector.class);
    expect(connector.getColumns()).andReturn(Collections.emptyList()).anyTimes();
    replay(connector);
    ResourceView view = new ResourceView();
    view.setName("view");
    view.setConnector(connector);
    List<Runnable> tasks = new ArrayList<>();
    view.initialiseWith(tasks::add);

    view.initialise();
    assertThat(view.getStatus()).isEqualTo(ValueTableStatus.LOADING);
    assertThat(tasks).hasSize(1);
    // reading the view does not initialise it meanwhile
    assertThat(view.getVariableEntities()).isEmpty();
    assertThat(view.getStatus()).isEqualTo(ValueTableStatus.LOADING);

    tasks.get(0).run();
    assertThat(view.getStatus()).isEqualTo(ValueTableStatus.READY);

    // the executor is for one initialisation only
    view.dispose();
    view.initialise();
    assertThat(tasks).hasSize(1);
    assertThat(view.getStatus()).isEqualTo(ValueTableStatus.READY);
  }

  @Test
  public void test_disposed_before_deferred_initialisation() {
    ResourceView view = new ResourceView();
    view.setConnector(createNiceMock(IRTabularResourceConnector.class));
    List<Runnable> tasks = new ArrayList<>();
    view.initialiseWith(tasks::add);
    view.initialise();
    view.dispose();
    tasks.get(0).run();
    assertThat(view.getStatus()).isEqualTo(ValueTableStatus.CLOSED);
  }

  @Test
  public void test_readers_not_blocked_and_dispose_while_initialising() throws Exception {
    CountDownLatch evaluating = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    IRTabularResourceConnector connector = createNiceMock(IRTabularResourceConnector.class);
    connector.initialise();
    expectLastCall().andAnswer(() -> {
      evaluating.countDown();
      release.await();
      return null;
    });
    connector.dispose();
    expectLastCall().times(2); // by dispose, then by the initialisation that ended on a disposed view
    // calls from two threads, one blocked in initialise
    makeThreadSafe(connector, false);
    replay(connector);
    ResourceView view = new ResourceView();
    view.setName("view");
    view.setConnector(connector);
    view.initialiseWith(task -> new Thread(task).start());
    view.initialise();
    assertThat(evaluating.await(5, TimeUnit.SECONDS)).isTrue();

    // the resource is being evaluated: readers do not wait for it
    assertThat(view.getVariableEntityCount()).isEqualTo(0);
    assertThat(view.getVariables()).isEmpty();
    view.dispose();
    release.countDown();

    long deadline = System.currentTimeMillis() + 5000;
    while (System.currentTimeMillis() < deadline) {
      try {
        verify(connector);
        break;
      } catch (AssertionError e) {
        Thread.sleep(20);
      }
    }
    verify(connector);
    assertThat(view.getStatus()).isEqualTo(ValueTableStatus.CLOSED);
  }
}
