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

import org.junit.Test;

import static org.fest.assertions.api.Assertions.assertThat;

public class DataShieldProfileTest {

  @Test
  public void test_missing_cluster_does_not_change_enabled_state() {
    DataShieldProfile profile = new DataShieldProfile("omop");
    profile.setEnabled(true);

    profile.setClusterMissing(true);
    assertThat(profile.isEnabled()).isFalse();

    // cluster registered later: the profile is enabled again
    profile.setClusterMissing(false);
    assertThat(profile.isEnabled()).isTrue();
  }
}
