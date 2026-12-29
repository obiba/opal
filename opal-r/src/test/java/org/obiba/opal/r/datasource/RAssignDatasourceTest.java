/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.r.datasource;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.obiba.magma.Category;
import org.obiba.magma.MagmaEngine;
import org.obiba.magma.ValueTableWriter;
import org.obiba.magma.ValueType;
import org.obiba.magma.Variable;
import org.obiba.magma.type.BooleanType;
import org.obiba.magma.type.IntegerType;
import org.obiba.magma.type.TextType;
import org.obiba.opal.spi.r.RServerConnection;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;

import static org.fest.assertions.api.Assertions.assertThat;

public class RAssignDatasourceTest {

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  @Before
  public void before() {
    MagmaEngine.get(); // may be left by another test
  }

  @After
  public void after() {
    MagmaEngine.get().shutdown();
  }

  @Test
  public void test_integer_categories_not_valid_are_ignored() throws Exception {
    assertThat(attributes(variable("v", IntegerType.get(), "1", "-9", "NA", "Inf", "TRUE", "x()")))
        .contains("<- c('1'=1L, '-9'=-9L)\n");
  }

  @Test
  public void test_boolean_categories_not_valid_are_ignored() throws Exception {
    assertThat(attributes(variable("v", BooleanType.get(), "true", "x()"))).contains("<- c('true'=TRUE)\n");
  }

  @Test
  public void test_names_and_texts_are_escaped() throws Exception {
    assertThat(attributes(variable("a\\'b", TextType.get(), "c\\'d").unit("e\\'f")))
        .contains("labelled::val_labels(`s\\`y`[['a\\\\\\'b']]) <- c('c\\\\\\'d'='c\\\\\\'d')\n")
        .contains("'opal.unit' = 'e\\\\\\'f'");
  }

  @Test
  public void test_blanks_around_numeric_categories_are_ignored() throws Exception {
    assertThat(attributes(variable("v", IntegerType.get(), " 1", "2 "))).contains("=1L, ").contains("=2L)\n");
  }

  private Variable.Builder variable(String name, ValueType type, String... categories) {
    Variable.Builder builder = Variable.Builder.newVariable(name, type, "Participant");
    for (String category : categories) builder.addCategory(Category.Builder.newCategory(category).build());
    return builder;
  }

  /**
   * Get the script that applies the variable attributes in R.
   */
  private String attributes(Variable.Builder variable) throws Exception {
    File workDir = folder.newFolder();
    RAssignDatasource datasource = new RAssignDatasource("ds", "s`y", (RServerConnection) null) {
      @Override
      protected void onInitialise() {
        // the default work directory is in OPAL_HOME
      }
    };
    Field field = RAssignDatasource.class.getDeclaredField("workDir");
    field.setAccessible(true);
    field.set(datasource, workDir);
    datasource.initialise();
    try (ValueTableWriter.VariableWriter writer = datasource.createWriter("t", "Participant").writeVariables()) {
      writer.writeVariable(variable.build());
    }
    return Files.readString(new File(workDir, "t/.variable-attributes.R").toPath()).replace("\r\n", "\n");
  }
}
