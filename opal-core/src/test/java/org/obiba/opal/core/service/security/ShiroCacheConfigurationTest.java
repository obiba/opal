/*
 * Copyright (c) 2026 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.obiba.opal.core.service.security;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.Duration;

import javax.cache.Cache;
import javax.cache.CacheManager;
import javax.cache.Caching;

import org.apache.shiro.cache.jcache.JCacheManager;
import org.apache.shiro.subject.ImmutablePrincipalCollection;
import org.apache.shiro.subject.PrincipalCollection;
import org.ehcache.config.CacheRuntimeConfiguration;
import org.ehcache.config.ResourceType;
import org.ehcache.config.SizedResourcePool;
import org.ehcache.config.units.EntryUnit;
import org.ehcache.jsr107.Eh107Configuration;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.obiba.opal.core.service.security.realm.BackgroundJobRealm;

import static org.fest.assertions.api.Assertions.assertThat;

/**
 * The realm caches that ehcache-shiro.xml does not declare are created by Shiro on first use: they must be bounded,
 * expire when not used, and find their entries again when asked with an equal principal collection.
 */
public class ShiroCacheConfigurationTest {

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  private String opalHome;

  private CacheManager jCacheManager;

  @Before
  public void setUp() throws Exception {
    opalHome = System.getProperty("OPAL_HOME");
    System.setProperty("OPAL_HOME", folder.getRoot().getAbsolutePath());
    // loaded as in OpalSecurityManagerFactory
    jCacheManager = Caching.getCachingProvider()
        .getCacheManager(getClass().getResource("/ehcache-shiro.xml").toURI(), getClass().getClassLoader());
  }

  @After
  public void tearDown() {
    jCacheManager.close();
    if (opalHome == null) System.clearProperty("OPAL_HOME");
    else System.setProperty("OPAL_HOME", opalHome);
  }

  @Test
  public void test_undeclared_cache_uses_default_template() {
    JCacheManager shiroManager = new JCacheManager();
    shiroManager.setCacheManager(jCacheManager);
    shiroManager.getCache("some.realm.authorizationCache");

    CacheRuntimeConfiguration<Object, Object> configuration = runtimeConfiguration("some.realm.authorizationCache");
    SizedResourcePool heap = configuration.getResourcePools().getPoolForResource(ResourceType.Core.HEAP);
    assertThat(heap.getSize()).isEqualTo(10000L);
    assertThat(heap.getUnit()).isEqualTo(EntryUnit.ENTRIES);
    assertThat(configuration.getExpiryPolicy().getExpiryForAccess(null, () -> null)).isEqualTo(Duration.ofSeconds(120));
  }

  @Test
  public void test_background_job_authorization_is_cached_once() throws Exception {
    JCacheManager shiroManager = new JCacheManager();
    shiroManager.setCacheManager(jCacheManager);
    BackgroundJobRealm realm = new BackgroundJobRealm();
    realm.setCacheManager(shiroManager);

    for (int i = 0; i < 5; i++) {
      // each background job authenticates again and gets a new principal collection
      PrincipalCollection principals = (PrincipalCollection) copy(ImmutablePrincipalCollection
          .ofSinglePrincipal(BackgroundJobRealm.SystemPrincipal.INSTANCE, realm.getName()));
      assertThat(realm.isPermitted(principals, "rest:/datasources:GET")).isTrue();
    }

    assertThat(realm.getAuthorizationCache().size()).isEqualTo(1);
  }

  @SuppressWarnings("unchecked")
  private CacheRuntimeConfiguration<Object, Object> runtimeConfiguration(String cacheName) {
    Cache<Object, Object> cache = jCacheManager.getCache(cacheName);
    assertThat(cache).isNotNull();
    Eh107Configuration<Object, Object> configuration = cache.getConfiguration(Eh107Configuration.class);
    return configuration.unwrap(CacheRuntimeConfiguration.class);
  }

  private static Object copy(Object object) throws IOException, ClassNotFoundException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
      out.writeObject(object);
    }
    try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      return in.readObject();
    }
  }
}
