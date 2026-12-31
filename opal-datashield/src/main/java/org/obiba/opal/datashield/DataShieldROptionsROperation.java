/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.obiba.opal.datashield;

import org.obiba.opal.spi.r.RRuntimeException;
import org.obiba.opal.spi.r.RScriptROperation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sets the R options of a DataSHIELD session.
 */
public class DataShieldROptionsROperation extends RScriptROperation {

  private static final Logger log = LoggerFactory.getLogger(DataShieldROptionsROperation.class);

  public DataShieldROptionsROperation(String script) {
    super(script);
  }

  /**
   * The evaluation error quotes the script, which holds the seed: it goes to the log and not to the user.
   */
  @Override
  public void doWithConnection() {
    try {
      super.doWithConnection();
    } catch (RRuntimeException e) {
      log.error("Failed setting the R options of the DataSHIELD session: {}", e.getMessage());
      throw new RRuntimeException("Failed setting the R options of the DataSHIELD session");
    }
  }
}
