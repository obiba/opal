/*
 * Copyright (c) 2021 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.obiba.opal.datashield;

import org.obiba.opal.spi.r.RUtils;
import com.google.common.base.Preconditions;
import org.obiba.datashield.r.expr.ParseException;
import org.slf4j.MDC;

/**
 * Parses a restricted R script, executes it and assigns the result to a symbol.
 */
public class RestrictedAssignmentROperation extends AbstractRestrictedRScriptROperation {

  private final String symbol;

  public RestrictedAssignmentROperation(String symbol, String script, DataShieldContext context) throws ParseException {
    super(script, context, DataShieldLog.Action.ASSIGN, requireSymbol(symbol));
    this.symbol = symbol;
  }

  @Override
  protected void doWithConnection() {
    super.doWithConnection();
    setResult(null);
    String script = restrictedScript();
    String escapedSymbol = RUtils.normalizeLabel(symbol);
    evaluate(() -> setResult(eval(String.format("is.null(base::assign('%s', value={%s}))", escapedSymbol, script))));
  }

  private static String requireSymbol(String symbol) {
    Preconditions.checkArgument(symbol != null, "symbol cannot be null");
    return symbol;
  }

  @Override
  public boolean isIgnoreResult() {
    return true;
  }

  @Override
  protected void beforeLog(String restricted) {
    super.beforeLog(restricted);
    MDC.put("ds_symbol", symbol);
  }
}
