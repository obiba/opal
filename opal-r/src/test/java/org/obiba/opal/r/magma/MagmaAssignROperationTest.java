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

import org.junit.Test;
import org.obiba.magma.ValueTable;

import static org.fest.assertions.api.Assertions.assertThat;

public class MagmaAssignROperationTest {

  @Test
  public void test_names() {
    // without an identifier column name, the default one is used
    assertThat(new MagmaAssignROperation("D", (ValueTable) null, null, null, null).getIdColumnName()).isEqualTo("_id");
    assertThat(new MagmaAssignROperation("my table", (ValueTable) null, null, null, "Année de naissance").getIdColumnName())
        .isEqualTo("Année de naissance");
  }

  @Test(expected = IllegalArgumentException.class)
  public void test_symbol_with_line_break() {
    new MagmaAssignROperation("D\nE", (ValueTable) null, null, null, null);
  }

  @Test(expected = IllegalArgumentException.class)
  public void test_id_column_name_with_line_break() {
    new MagmaAssignROperation("D", (ValueTable) null, null, null, "id\nname");
  }

  @Test(expected = IllegalArgumentException.class)
  public void test_symbol_with_direction_mark() {
    new MagmaAssignROperation("D\u202eE", (ValueTable) null, null, null, null);
  }

}
