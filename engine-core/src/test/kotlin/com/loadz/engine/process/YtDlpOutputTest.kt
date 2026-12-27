package com.loadz.engine.process

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Progress is what the user watches, and it breaks silently when a line format shifts. These are
 * the shapes yt-dlp prints, including the ones with no numbers at all.
 */
class YtDlpOutputTest {

  @Test
  fun `reads the percentage and the eta from a download line`() {
    val line = "[download]  45.2% of   10.00MiB at    1.20MiB/s ETA 00:05"
    assertEquals("45.2", YtDlpOutput.percentOf(line))
    assertEquals(5L, YtDlpOutput.etaSecondsOf(line))
    assertTrue(YtDlpOutput.isProgressLine(line))
  }

  @Test
  fun `reads an eta over an hour`() {
    assertEquals(3725L, YtDlpOutput.etaSecondsOf("[download]  1.0% of 1.00GiB at 2.00MiB/s ETA 62:05"))
  }

  @Test
  fun `a hundred percent is still a percentage`() {
    assertEquals("100", YtDlpOutput.percentOf("[download] 100% of 3.00MiB in 00:01"))
  }

  @Test
  fun `log lines carry no progress`() {
    val line = "[youtube] Extracting URL: https://example.org/watch?v=1"
    assertNull(YtDlpOutput.percentOf(line))
    assertNull(YtDlpOutput.etaSecondsOf(line))
    assertFalse(YtDlpOutput.isProgressLine(line))
  }

  @Test
  fun `a download line without a percentage is not progress`() {
    assertFalse(YtDlpOutput.isProgressLine("[download] Destination: /tmp/a.mp4"))
  }
}
