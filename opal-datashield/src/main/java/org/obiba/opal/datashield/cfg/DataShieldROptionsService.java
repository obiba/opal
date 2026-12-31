/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.datashield.cfg;

import org.apache.shiro.crypto.hash.Sha512Hash;
import org.obiba.datashield.core.DSOption;
import org.obiba.datashield.core.impl.DefaultDSOption;
import org.obiba.opal.core.cfg.OpalConfigurationService;
import org.obiba.opal.web.datashield.support.DataShieldROptionsScriptBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Makes the R script that sets the R options of a DataSHIELD session: the ones of its profile and the seed. It is
 * applied when the session is opened and again before each restricted script, as R has no means of locking options.
 */
@Component
public class DataShieldROptionsService {

  private static final Logger log = LoggerFactory.getLogger(DataShieldROptionsService.class);

  private static final String DEFAULT_PREFIX = "default.";

  private final OpalConfigurationService configurationService;

  private final int nbHashIterations;

  /**
   * Hashing is slow on purpose and the secret key does not change: computed once, at first use.
   */
  private Long seed;

  @Autowired
  public DataShieldROptionsService(OpalConfigurationService configurationService,
      @Value("${org.obiba.opal.security.password.nbHashIterations}") int nbHashIterations) {
    this.configurationService = configurationService;
    this.nbHashIterations = nbHashIterations;
  }

  /**
   * The option values are R expressions. They are evaluated from the base namespace, so that a symbol assigned by the
   * user ('T' for instance) cannot stand for the base one. What is not in base is still found, as the global
   * environment and the attached packages come next in the lookup.
   * <p>
   * An option 'x' takes precedence over 'default.x' in the DataSHIELD packages: when the profile only has the default,
   * 'x' is unset, otherwise setting it would be enough to override the profile.
   */
  public String getScript(DataShieldProfile profile) {
    List<DSOption> rOptions = new ArrayList<>();
    for (DSOption option : profile.getOptions()) {
      rOptions.add(option);
      if (option.getName().startsWith(DEFAULT_PREFIX)) {
        String override = option.getName().substring(DEFAULT_PREFIX.length());
        if (!override.isEmpty() && !profile.hasOption(override)) rOptions.add(new DefaultDSOption(override, "NULL"));
      }
    }
    String options = rOptions.isEmpty()
        ? ""
        : DataShieldROptionsScriptBuilder.newBuilder().setROptions(rOptions).build() + "; ";
    return String.format("base::evalq({%soptions('datashield.seed' = %s); TRUE}, envir = base::.BaseNamespaceEnv)", options, getSeed());
  }

  /**
   * Large seed value, should be smaller than R maximum integer value: .Machine$integer.max.
   */
  private synchronized long getSeed() {
    if (seed == null) {
      String secretKey = configurationService.getOpalConfiguration().getSecretKey();
      String digits = new Sha512Hash(secretKey, secretKey, nbHashIterations).toString()
          .chars().mapToObj(String::valueOf).collect(Collectors.joining()).substring(0, 9);
      seed = Long.parseLong(digits) * 2;
      log.info("datashield.seed = {}", seed);
    }
    return seed;
  }
}
