/*
 * Copyright (c) 2021 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.spi.r;

import org.apache.commons.lang3.LocaleUtils;

import java.io.File;
import java.util.Locale;
import java.util.regex.Pattern;

public class RUtils {

  private static final Pattern LITERAL = Pattern.compile(
      "[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?|[+-]?Inf|NaN|NA|TRUE|FALSE|T|F");

  /**
   * Make the R symbol corresponding to the provided string.
   *
   * @param name
   * @return
   */
  public static String getSymbol(String name) {
    String symbol = name.replaceAll(" ", "_");
    int suffix = symbol.lastIndexOf(".");
    if (suffix > 0) {
      symbol = symbol.substring(0, suffix);
    }
    return symbol;
  }

  /**
   * Make the R symbol that will refer to the data file.
   *
   * @param file
   * @return
   */
  public static String getSymbol(File file) {
    return getSymbol(file.getName());
  }

  /**
   * Make a syntactically valid R name from a table name, safe to be used unquoted in R code. The constant prefix
   * covers the names that start with a digit and the R reserved words.
   *
   * @param tableName
   * @return
   */
  public static String getValidSymbol(String tableName) {
    return "table_" + tableName.replaceAll("[^A-Za-z0-9._]", "_");
  }

  /**
   * Validate locale 2-letters string extracted from label.
   *
   * @param localeStr
   * @return
   */
  public static boolean isLocaleValid(String localeStr) {
    try {
      Locale locale = Locale.forLanguageTag(localeStr);
      return LocaleUtils.isAvailableLocale(locale);
    } catch (Exception e) {
      return false;
    }
  }

  /**
   * Escape a text to be inserted in a single-quoted R string.
   *
   * @param label
   * @return
   */
  public static String normalizeLabel(String label) {
    return label.replace("\\", "\\\\").replace("'", "\\'");
  }

  /**
   * Escape a name to be inserted between backticks in R code.
   *
   * @param name
   * @return
   */
  public static String normalizeName(String name) {
    return name.replace("\\", "\\\\").replace("`", "\\`");
  }

  /**
   * Check that a text can be inserted unquoted in R code, as a number or a logical.
   *
   * @param value
   * @return
   */
  public static boolean isLiteral(String value) {
    return LITERAL.matcher(value).matches();
  }

  /**
   * Write a text as a single-quoted R string, to be included in R code.
   */
  public static String toRString(String text) {
    return quote(text, '\'');
  }

  /**
   * Write a name between backticks, to be included in R code.
   */
  public static String toRName(String name) {
    return quote(name, '`');
  }

  private static String quote(String text, char quote) {
    StringBuilder sb = new StringBuilder().append(quote);
    for (char c : String.valueOf(text).toCharArray()) {
      if (c == 0) throw new IllegalArgumentException("A text with a NUL character cannot be written in R code");
      // R does not read text direction marks as they are: in a string they are written as an escape
      if ((c >= '\u202a' && c <= '\u202e') || (c >= '\u2066' && c <= '\u2069')) {
        if (quote == '`') throw new IllegalArgumentException("A name with a text direction mark cannot be written in R code");
        sb.append(String.format("\\u%04x", (int) c));
      } else if (c == '\\' || c == quote) sb.append('\\').append(c);
      else if (c == '\n') sb.append("\\n");
      else if (c == '\r') sb.append("\\r");
      else if (c == '\t') sb.append("\\t");
      else sb.append(c);
    }
    return sb.append(quote).toString();
  }
}
