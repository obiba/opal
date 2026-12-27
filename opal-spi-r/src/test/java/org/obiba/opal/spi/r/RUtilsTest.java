package org.obiba.opal.spi.r;

import org.junit.Test;

import static org.fest.assertions.api.Assertions.assertThat;

public class RUtilsTest {

  @Test
  public void testLocale() {
    assertThat(RUtils.isLocaleValid("en")).isTrue();
    assertThat(RUtils.isLocaleValid("xx")).isFalse();
  }

  @Test
  public void testValidSymbol() {
    assertThat(RUtils.getValidSymbol("1000G_covarsView")).isEqualTo("table_1000G_covarsView");
    assertThat(RUtils.getValidSymbol("NA")).isEqualTo("table_NA");
    assertThat(RUtils.getValidSymbol("my-table (v1.2)")).isEqualTo("table_my_table__v1.2_");
  }

  @Test
  public void testNormalizeLabel() {
    assertThat(RUtils.normalizeLabel("I don't know")).isEqualTo("I don\\'t know");
    assertThat(RUtils.normalizeLabel("I don't know, I'm not sure")).isEqualTo("I don\\'t know, I\\'m not sure");
    assertThat(RUtils.normalizeLabel("Total BMD (g\\c)")).isEqualTo("Total BMD (g\\\\c)");
    assertThat(RUtils.normalizeLabel("I don't know\\nI'm not sure")).isEqualTo("I don\\'t know\\\\nI\\'m not sure");
  }

  @Test
  public void testNormalizeLabelEscapesBackslashBeforeQuote() {
    assertThat(RUtils.normalizeLabel("a\\'b")).isEqualTo("a\\\\\\'b");
    assertThat(RUtils.normalizeLabel("a\\")).isEqualTo("a\\\\");
  }

  @Test
  public void testNormalizeName() {
    assertThat(RUtils.normalizeName("my var's")).isEqualTo("my var's");
    assertThat(RUtils.normalizeName("a`b")).isEqualTo("a\\`b");
    assertThat(RUtils.normalizeName("a\\`b")).isEqualTo("a\\\\\\`b");
  }

  @Test
  public void testIsLiteral() {
    for (String value : new String[] {"1", "-9", "007", "1.5", "5.", ".5", "1e-3", "NA", "-Inf", "TRUE"})
      assertThat(RUtils.isLiteral(value)).isTrue();
    for (String value : new String[] {"", "abc", "1 2", "1,2", "'1'", "1)", "1\n", "true", "x()"})
      assertThat(RUtils.isLiteral(value)).isFalse();
  }
}
