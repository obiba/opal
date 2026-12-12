/*
 * Copyright (c) 2021 OBiBa. All rights reserved.
 *
 * This program and the accompanying materials
 * are made available under the terms of the GNU Public License v3.0.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.obiba.opal.core.domain;

import com.google.common.base.Function;
import com.google.common.base.Strings;
import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.obiba.opal.core.domain.converter.LocaleListConverter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The one general configuration of this Opal. It is a single row, and the only one of these classes that has never had
 * a unique key: there is nothing to be unique about.
 */
@Entity
@Table(name = "opal_general_config")
public class OpalGeneralConfig extends AbstractTimestamped {

  public static final String DEFAULT_NAME = "Opal";

  public static final Locale DEFAULT_LOCALE = Locale.ENGLISH;

  public static final String DEFAULT_CHARSET = "ISO-8859-1";

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @NotNull
  @NotBlank
  private String name = DEFAULT_NAME;

  @Lob
  @Convert(converter = LocaleListConverter.class)
  private List<Locale> locales = new ArrayList<>();

  @Column(name = "default_character_set")
  private String defaultCharacterSet = DEFAULT_CHARSET;

  @Column(name = "public_url")
  private String publicUrl;

  @Column(name = "logout_url")
  private String logoutUrl;

  // One time password strategy
  @Column(name = "otp_strategy")
  private String otpStrategy = "TOTP";

  @Column(name = "enforced_2fa", nullable = false)
  private boolean enforced2FA = false;

  @Column(name = "allow_r_package_management", nullable = false)
  private boolean allowRPackageManagement = false;

  // Allow only Personal Access Token for R/Datashield sessions
  @Column(name = "allow_r_pat_only", nullable = false)
  private boolean allowRPatOnly = false;

  // Projects may store their data in a database of their own, embedded in Opal
  @Column(name = "allow_internal_database", nullable = false)
  private boolean allowInternalDatabase = true;

  @NotNull
  public String getName() {
    return name;
  }

  public void setName(@NotNull String name) {
    this.name = name;
  }

  public List<Locale> getLocales() {
    return locales;
  }

  public List<String> getLocalesAsString() {
    return Lists.newArrayList(Iterables.transform(getLocales(), new Function<Locale, String>() {
      @Override
      public String apply(Locale locale) {
        return locale.getLanguage();
      }
    }));
  }

  public void setLocales(List<Locale> locales) {
    this.locales = locales;
  }

  public String getDefaultCharacterSet() {
    return defaultCharacterSet;
  }

  public void setDefaultCharacterSet(String defaultCharacterSet) {
    this.defaultCharacterSet = defaultCharacterSet;
  }

  public String getPublicUrl() {
    return publicUrl;
  }

  public void setPublicUrl(String publicUrl) {
    this.publicUrl = publicUrl;
  }

  public String getLogoutUrl() {
    return logoutUrl;
  }

  public void setLogoutUrl(String logoutUrl) {
    this.logoutUrl = logoutUrl;
  }

  public String getOtpStrategy() {
    return otpStrategy;
  }

  public void setOtpStrategy(String otpStrategy) {
    this.otpStrategy = otpStrategy;
  }

  public boolean hasOtpStrategy() {
    return !Strings.isNullOrEmpty(otpStrategy);
  }

  public void setEnforced2FA(boolean enforced2FA) {
    this.enforced2FA = enforced2FA;
  }

  public boolean isEnforced2FA() {
    return enforced2FA;
  }

  public boolean isAllowRPackageManagement() {
    return allowRPackageManagement;
  }

  public void setAllowRPackageManagement(boolean allowRPackageManagement) {
    this.allowRPackageManagement = allowRPackageManagement;
  }

  public boolean isAllowRPatOnly() {
    return allowRPatOnly;
  }

  public void setAllowRPatOnly(boolean allowRPatOnly) {
    this.allowRPatOnly = allowRPatOnly;
  }

  public boolean isAllowInternalDatabase() {
    return allowInternalDatabase;
  }

  public void setAllowInternalDatabase(boolean allowInternalDatabase) {
    this.allowInternalDatabase = allowInternalDatabase;
  }

  @Override
  public boolean equals(Object o) {
    if(this == o) return true;
    //noinspection SimplifiableIfStatement
    if(!(o instanceof OpalGeneralConfig)) return false;
    return name.equals(((OpalGeneralConfig) o).name);
  }

  @Override
  public int hashCode() {
    return name.hashCode();
  }
}
