package com.loadz

import com.loadz.domain.model.DownloadStatus
import com.loadz.download.DownloadResult
import com.loadz.download.DownloadResultRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The result notification fires on a transition, so a finished task that was already finished when
 * the app started does not pop up an old "Saved" alert.
 */
class DownloadResultRulesTest {

  @Test
  fun `finishing from active work is news`() {
    assertEquals(DownloadResult.SAVED, DownloadResultRules.resultFor(DownloadStatus.DOWNLOADING, DownloadStatus.COMPLETED))
    assertEquals(DownloadResult.SAVED, DownloadResultRules.resultFor(DownloadStatus.MERGING, DownloadStatus.COMPLETED))
  }

  @Test
  fun `failing from active work is news`() {
    assertEquals(DownloadResult.FAILED, DownloadResultRules.resultFor(DownloadStatus.DOWNLOADING, DownloadStatus.FAILED))
    assertEquals(DownloadResult.FAILED, DownloadResultRules.resultFor(DownloadStatus.QUEUED, DownloadStatus.RESUME_UNSUPPORTED))
  }

  @Test
  fun `a task first seen already finished stays quiet`() {
    assertNull(DownloadResultRules.resultFor(null, DownloadStatus.COMPLETED))
    assertNull(DownloadResultRules.resultFor(null, DownloadStatus.FAILED))
  }

  @Test
  fun `cancelling is not a result the user needs to hear about`() {
    assertNull(DownloadResultRules.resultFor(DownloadStatus.DOWNLOADING, DownloadStatus.CANCELLED))
    assertNull(DownloadResultRules.resultFor(DownloadStatus.PAUSED, DownloadStatus.COMPLETED))
  }
}
