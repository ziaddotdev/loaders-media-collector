package com.loadz

import com.loadz.support.SupportReportBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The block the GitHub button puts on the clipboard: the form's own fields, already filled in, so
 * the user pastes instead of retyping the version and the device.
 */
class SupportClipboardBlockTest {

  @Test
  fun `the block carries the version, the device and the error summary`() {
    val block = SupportReportBuilder.clipboardBlock(
      appVersion = "2.3.25 (64)",
      device = "OPPO CPH2211, Android 13 (SDK 33)",
      errorSummary = "code=SITE_REJECTED; phase=engine; http=403",
      description = "  YouTube link refuses  ",
    )
    assertEquals(
      listOf(
        "LOADERS 2.3.25 (64)",
        "Device: OPPO CPH2211, Android 13 (SDK 33)",
        "Error: code=SITE_REJECTED; phase=engine; http=403",
        "",
        "YouTube link refuses",
      ),
      block.lines(),
    )
  }

  @Test
  fun `no error summary and no words leave a clean block`() {
    val block = SupportReportBuilder.clipboardBlock(
      appVersion = "2.3.25 (64)",
      device = "Pixel 7, Android 15 (SDK 35)",
      errorSummary = null,
      description = "",
    )
    assertEquals("LOADERS 2.3.25 (64)\nDevice: Pixel 7, Android 15 (SDK 35)", block)
    assertTrue(block.lines().size == 2)
  }
}
