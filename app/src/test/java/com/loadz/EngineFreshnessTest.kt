package com.loadz

import com.loadz.updates.EngineFreshness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

/** The engine-age warning reads the release date out of the version string, so pin that parsing. */
class EngineFreshnessTest {

  private fun utcMs(year: Int, month: Int, day: Int): Long {
    val calendar = GregorianCalendar(TimeZone.getTimeZone("UTC"))
    calendar.clear()
    calendar.set(year, month - 1, day)
    return calendar.timeInMillis
  }

  @Test
  fun `age counts whole days from the release date in the version string`() {
    val now = utcMs(2027, 1, 1)
    assertEquals(50L, EngineFreshness.ageInDays("2026.11.12", now))
    assertEquals(0L, EngineFreshness.ageInDays("2027.01.01", now))
  }

  @Test
  fun `a version with no date is never called old`() {
    val now = utcMs(2027, 1, 1)
    assertNull(EngineFreshness.ageInDays("bundled", now))
    assertNull(EngineFreshness.ageInDays("unavailable", now))
    assertNull(EngineFreshness.ageInDays(null, now))
    assertFalse(EngineFreshness.isStale("bundled", now))
    assertFalse(EngineFreshness.isStale(null, now))
  }

  @Test
  fun `an impossible date falls back to unknown instead of a wrong age`() {
    assertNull(EngineFreshness.ageInDays("2026.02.31", utcMs(2027, 1, 1)))
  }

  @Test
  fun `the warning starts after the threshold and not before`() {
    val now = utcMs(2027, 1, 1)
    assertFalse(EngineFreshness.isStale("2026.10.04", now)) // 89 days
    assertTrue(EngineFreshness.isStale("2026.10.02", now)) // 91 days
  }

  @Test
  fun `the version shipped today is inside the threshold`() {
    // If this ever fails, the bundled engine has aged out and needs a real look, not a bigger number.
    assertFalse(EngineFreshness.isStale("2026.10.21", utcMs(2027, 1, 1)))
  }
}
