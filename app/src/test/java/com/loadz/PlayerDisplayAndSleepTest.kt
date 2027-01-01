package com.loadz

import androidx.media3.ui.AspectRatioFrameLayout
import com.loadz.ui.screens.player.DISPLAY_MODES
import com.loadz.ui.screens.player.PlayerSleepOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The display modes and the sleep timer are small, and both are easy to get subtly wrong. */
class PlayerDisplayAndSleepTest {

  @Test
  fun `the display sheet offers four distinct modes and fit comes first`() {
    assertEquals(4, DISPLAY_MODES.size)
    assertEquals(DISPLAY_MODES.size, DISPLAY_MODES.distinct().size)
    assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, DISPLAY_MODES.first())
    assertTrue(DISPLAY_MODES.contains(AspectRatioFrameLayout.RESIZE_MODE_ZOOM))
  }

  @Test
  fun `every sleep option except off counts as a timer`() {
    assertFalse(PlayerSleepOption.OFF.isTimer)
    assertTrue(PlayerSleepOption.MIN_15.isTimer)
    assertTrue(PlayerSleepOption.MIN_60.isTimer)
    assertTrue(PlayerSleepOption.END_OF_VIDEO.isTimer)
  }

  @Test
  fun `the minute options are the numbers the chip and the sheet show`() {
    assertEquals(listOf(15, 30, 45, 60), PlayerSleepOption.entries.filter { it.minutes > 0 }.map { it.minutes })
  }
}
