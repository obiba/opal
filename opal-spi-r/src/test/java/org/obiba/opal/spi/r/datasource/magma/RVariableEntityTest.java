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

import org.easymock.Capture;
import org.junit.Test;
import org.obiba.magma.VariableEntity;
import org.obiba.magma.support.VariableEntityBean;

import java.util.List;

import static org.easymock.EasyMock.*;
import static org.fest.assertions.api.Assertions.assertThat;

public class RVariableEntityTest {

  @Test
  public void test_only_numbers_are_numeric() {
    for (String id : new String[] {"1", "-1", "1.5", "1.0E7"})
      assertThat(new RVariableEntity("Participant", id, true).isNumeric()).isTrue();
    for (String id : new String[] {"abc", "1)", "x()", "1 2"})
      assertThat(new RVariableEntity("Participant", id, true).isNumeric()).isFalse();
    assertThat(new RVariableEntity("Participant", "1", false).isNumeric()).isFalse();
    assertThat(new RVariableEntity("Participant", 12d).isNumeric()).isTrue();
  }

  @Test
  public void test_fetcher_quotes_identifier_that_is_not_a_number() {
    assertThat(fetch("12")).contains("filter(`id` == 12)");
    assertThat(fetch("x('a')")).contains("filter(`id` == 'x(\\'a\\')')");
  }

  @Test
  public void test_batch_fetcher_quotes_identifier_that_is_not_a_number() {
    Capture<String> script = newCapture();
    new RValueSetFetcher(numericIdTable(script)).getResult(List.<VariableEntity>of(
        new VariableEntityBean("Participant", "12"), new VariableEntityBean("Participant", "x()")));
    assertThat(script.getValue()).contains("%in% c(12,'x()')");
  }

  private String fetch(String id) {
    Capture<String> script = newCapture();
    new RValueSetFetcher(numericIdTable(script)).getResult(new VariableEntityBean("Participant", id));
    return script.getValue();
  }

  private TibbleTable numericIdTable(Capture<String> script) {
    TibbleTable table = createNiceMock(TibbleTable.class);
    expect(table.getSymbol()).andReturn("tbl").anyTimes();
    expect(table.getIdColumn()).andReturn("id").anyTimes();
    expect(table.getRVariableEntity(anyObject(VariableEntity.class))).andAnswer(() -> {
      VariableEntity entity = (VariableEntity) getCurrentArguments()[0];
      return new RVariableEntity(entity.getType(), entity.getIdentifier(), true);
    }).anyTimes();
    expect(table.execute(capture(script))).andReturn(null).anyTimes();
    replay(table);
    return table;
  }
}
