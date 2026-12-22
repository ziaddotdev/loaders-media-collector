package com.loadz

import com.loadz.core.AppLicenseInfo
import com.loadz.core.AppLicenseVariant
import com.loadz.domain.model.LanguagePreference
import org.junit.Assert.assertEquals
import org.junit.Test

class AppLicenseTest {

  @Test
  fun `app license and repository constants match official github endpoints`() {
    assertEquals(
      "https://github.com/ziad-developer-test/loaders-media-collector/",
      AppLicenseInfo.REPO_URL,
    )
    assertEquals(
      "https://raw.githubusercontent.com/ziad-developer-test/loaders-media-collector/refs/heads/main/LICENSE",
      AppLicenseInfo.LICENSE_EN_RAW_URL,
    )
    assertEquals(
      "https://raw.githubusercontent.com/ziad-developer-test/loaders-media-collector/refs/heads/main/LICENSE-ar.md",
      AppLicenseInfo.LICENSE_AR_RAW_URL,
    )
    assertEquals(AppLicenseInfo.LICENSE_EN_RAW_URL, AppLicenseVariant.ENGLISH.url)
    assertEquals(AppLicenseInfo.LICENSE_AR_RAW_URL, AppLicenseVariant.ARABIC.url)
  }

  @Test
  fun `defaultVariantFor picks Arabic or English license based on app and system locale`() {
    assertEquals(
      AppLicenseVariant.ARABIC,
      AppLicenseInfo.defaultVariantFor(LanguagePreference.ARABIC, "en"),
    )
    assertEquals(
      AppLicenseVariant.ENGLISH,
      AppLicenseInfo.defaultVariantFor(LanguagePreference.ENGLISH, "ar"),
    )
    assertEquals(
      AppLicenseVariant.ARABIC,
      AppLicenseInfo.defaultVariantFor(LanguagePreference.SYSTEM, "ar"),
    )
    assertEquals(
      AppLicenseVariant.ENGLISH,
      AppLicenseInfo.defaultVariantFor(LanguagePreference.SYSTEM, "en"),
    )
  }
}
