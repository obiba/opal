/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.r.magma;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.obiba.magma.Datasource;
import org.obiba.magma.MagmaEngine;
import org.obiba.magma.Timestamps;
import org.obiba.magma.ValueTable;
import org.obiba.magma.type.DateTimeType;
import org.obiba.opal.core.service.DataExportService;
import org.obiba.opal.r.service.RCacheHelper;
import org.obiba.opal.spi.r.RRuntimeException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.fest.assertions.api.Assertions.assertThat;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.*;

public class ValueTableTibbleRConverterTest {

  private final List<String> events = new ArrayList<>();

  private final RCacheHelper cache = mock(RCacheHelper.class);

  private ValueTable table;

  @Before
  public void before() {
    MagmaEngine.get(); // may be left by another test
    Datasource datasource = mock(Datasource.class);
    when(datasource.getName()).thenReturn("ds");
    Timestamps timestamps = mock(Timestamps.class);
    when(timestamps.getLastUpdate()).thenReturn(DateTimeType.get().now());
    table = mock(ValueTable.class);
    when(table.getName()).thenReturn("empty");
    when(table.getDatasource()).thenReturn(datasource);
    when(table.getTimestamps()).thenReturn(timestamps);
    when(table.getVariables()).thenReturn(Collections.emptyList());
  }

  @After
  public void after() {
    Thread.interrupted();
    MagmaEngine.get().shutdown();
  }

  @Test
  public void test_previous_value_is_removed_before_the_copy() {
    assign(false);
    assertThat(events.get(0)).isEqualTo("base::is.null(base::assign('D', NULL))");
    assertThat(events.get(1)).isEqualTo("copy");
    assertThat(events.get(2)).startsWith("saveRDS(`D`, ");
  }

  @Test
  public void test_interrupted_copy_is_not_cached() throws Exception {
    try {
      assign(true);
      fail("Interruption must be reported");
    } catch (RRuntimeException e) {
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }
    assertThat(events).containsExactly("base::is.null(base::assign('D', NULL))", "copy");
    verify(cache, never()).newRDSOutputStream(anyString());
  }

  private void assign(boolean interrupted) {
    DataExportService export = mock(DataExportService.class, (org.mockito.stubbing.Answer<Object>) invocation -> {
      if (!invocation.getMethod().getName().equals("exportTablesToDatasource")) return null;
      events.add("copy");
      if (interrupted) throw new InterruptedException();
      return null;
    });
    MagmaAssignROperation operation = new MagmaAssignROperation("D", table, export, cache, "id") {
      @Override
      void doEval(String script) {
        events.add(script);
      }

      @Override
      void doReadFile(String fileName, java.io.OutputStream out) {
      }
    };
    new ValueTableTibbleRConverter(operation).doAssign("D", "");
  }
}
