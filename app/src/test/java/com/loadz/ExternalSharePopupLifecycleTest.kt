package com.loadz

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalSharePopupLifecycleTest {

  @Test
  fun `relaunch policy triggers when activity is finishing or destroyed`() {
    assertFalse(shouldRelaunchPopupOnNewIntent(isFinishing = false, isDestroyed = false))
    assertTrue(shouldRelaunchPopupOnNewIntent(isFinishing = true, isDestroyed = false))
    assertTrue(shouldRelaunchPopupOnNewIntent(isFinishing = false, isDestroyed = true))
    assertTrue(shouldRelaunchPopupOnNewIntent(isFinishing = true, isDestroyed = true))
  }

  @Test
  fun `relaunch flags strip history flag and preserve read grants with new multiple task`() {
    val incomingFlags =
      Intent.FLAG_GRANT_READ_URI_PERMISSION or
        Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY

    val result = buildRelaunchPopupFlags(incomingFlags)

    assertEquals(0, result and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
    assertTrue((result and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    assertTrue((result and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    assertTrue((result and Intent.FLAG_ACTIVITY_MULTIPLE_TASK) != 0)
  }
}
