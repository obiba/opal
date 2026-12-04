/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.core.service.security.realm;

import javax.cache.Caching;

import org.apache.shiro.cache.Cache;
import org.apache.shiro.cache.jcache.JCacheManager;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.ehcache.config.ResourceType;
import org.ehcache.config.units.EntryUnit;
import org.ehcache.jsr107.Eh107Configuration;
import org.ehcache.config.CacheRuntimeConfiguration;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.fest.assertions.api.Assertions.assertThat;

public class ShiroCacheTest {

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  private String opalHome;

  @Before
  public void setUp() {
    opalHome = System.getProperty("OPAL_HOME");
    System.setProperty("OPAL_HOME", folder.getRoot().getAbsolutePath());
  }

  @After
  public void tearDown() {
    if (opalHome == null) System.clearProperty("OPAL_HOME");
    else System.setProperty("OPAL_HOME", opalHome);
  }

  @Test
  public void test_background_job_authorization_is_cached_once_in_a_bounded_cache() throws Exception {
    javax.cache.CacheManager jcache = Caching.getCachingProvider()
        .getCacheManager(getClass().getResource("/ehcache-shiro.xml").toURI(), getClass().getClassLoader());
    try {
      JCacheManager shiroManager = new JCacheManager();
      shiroManager.setCacheManager(jcache);
      String name = BackgroundJobRealm.class.getName() + ".authorizationCache";
      Cache<Object, Object> cache = shiroManager.getCache(name);

      for (int i = 0; i < 3; i++) {
        Object key = new SimplePrincipalCollection(BackgroundJobRealm.SystemPrincipal.INSTANCE, "background");
        if (cache.get(key) == null) cache.put(key, "info");
      }
      assertThat(cache.size()).isEqualTo(1);

      CacheRuntimeConfiguration<?, ?> config = (CacheRuntimeConfiguration<?, ?>) jcache.getCache(name)
          .getConfiguration(Eh107Configuration.class).unwrap(CacheRuntimeConfiguration.class);
      assertThat(config.getResourcePools().getPoolForResource(ResourceType.Core.HEAP).getSize()).isEqualTo(10000L);
      assertThat(config.getResourcePools().getPoolForResource(ResourceType.Core.HEAP).getUnit()).isEqualTo(EntryUnit.ENTRIES);
    } finally {
      jcache.close();
    }
  }
}
