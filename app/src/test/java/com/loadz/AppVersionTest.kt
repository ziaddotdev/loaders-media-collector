package com.loadz

import com.loadz.domain.updates.app.AppVersion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The banner lives or dies by this comparison, so it is worth pinning down. */
class AppVersionTest {

  @Test
  fun `a newer release is newer, including across double digits`() {
    assertTrue(AppVersion.isNewer("1.3.10", "1.3.9"))
    assertTrue(AppVersion.isNewer("1.3.14", "1.3.9"))
    assertTrue(AppVersion.isNewer("1.4.0", "1.3.99"))
    assertTrue(AppVersion.isNewer("2.0", "1.99.99"))
    assertTrue(AppVersion.isNewer("v1.3.15", "1.3.14"))
  }

  @Test
  fun `the installed build and anything older are not offered`() {
    assertFalse(AppVersion.isNewer("1.3.14", "1.3.14"))
    assertFalse(AppVersion.isNewer("1.3.9", "1.3.14"))
    assertFalse(AppVersion.isNewer("1.2.99", "1.3.0"))
  }

  @Test
  fun `a tag that is not a version is never treated as an update`() {
    assertFalse(AppVersion.isNewer("nightly", "1.3.14"))
    assertFalse(AppVersion.isNewer("", "1.3.14"))
  }
}
