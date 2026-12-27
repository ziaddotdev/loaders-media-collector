package com.loadz.engine.process

import com.loadz.domain.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a screen shows while a download runs, parsed from the extractor's own line. A wrong parse
 * is invisible to the build and obvious to the user, so each shape is pinned here.
 */
class YtDlpProgressTest {

  @Test
  fun `a download line becomes percent, size, speed and eta`() {
    val line = "[download]  45.2% of   10.00MiB at    1.20MiB/s ETA 00:05"
    val event = YtDlpProgress.parse(
      taskId = "t1",
      rawPercent = YtDlpOutput.percentOf(line),
      rawEta = YtDlpOutput.etaSecondsOf(line),
      line = line,
    )

    assertEquals("t1", event.taskId)
    assertEquals(DownloadStatus.DOWNLOADING, event.status)
    assertEquals(45.2f, event.progressPercent, 0.01f)
    assertEquals(10L * 1024 * 1024, event.estimatedTotalBytes)
    assertEquals((1.2 * 1024 * 1024).toLong(), event.speedBytesPerSecond)
    assertEquals(5L, event.etaSeconds)
    assertTrue(event.downloadedBytes in 4_700_000L..4_800_000L)
  }

  @Test
  fun `a merge line reports merging, not downloading`() {
    val line = "[Merger] Merging formats into \"/tmp/out.mp4\""
    val event = YtDlpProgress.parse("t2", null, null, line)
    assertEquals(DownloadStatus.MERGING, event.status)
  }

  @Test
  fun `a line with no numbers keeps the fallback total and zero progress`() {
    val event = YtDlpProgress.parse("t3", null, null, "[download] Destination: /tmp/a.mp4", 5_000_000L)
    assertEquals(0f, event.progressPercent, 0.001f)
    assertEquals(5_000_000L, event.estimatedTotalBytes)
    assertNull(event.etaSeconds)
  }

  @Test
  fun `a resumed download says so`() {
    val line = "[download] Resuming download at byte 12345"
    val event = YtDlpProgress.parse("t4", "10", null, line)
    assertEquals(true, event.supportsResume)
  }

  @Test
  fun `sizes parse in both binary and decimal units`() {
    assertEquals(1024L, YtDlpProgress.parseBytesToken("1KiB"))
    assertEquals(1000L, YtDlpProgress.parseBytesToken("1kB"))
    assertEquals(1024L * 1024 * 1024, YtDlpProgress.parseBytesToken("1GiB"))
    assertNull(YtDlpProgress.parseBytesToken("not a size"))
  }
}
