package com.loadz

import com.loadz.core.ErrorCode
import com.loadz.core.NetworkResumePolicy
import com.loadz.domain.model.DownloadStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkResumePolicyTest {

  private fun resume(
    status: DownloadStatus,
    code: String?,
    online: Boolean = true,
    wifi: Boolean = false,
    wifiOnly: Boolean = false,
  ) = NetworkResumePolicy.shouldResume(status, code, online, wifi, wifiOnly)

  @Test
  fun `a download parked by a dropped connection starts again when the network returns`() {
    assertTrue(resume(DownloadStatus.PAUSED, ErrorCode.NETWORK_LOST.name))
    assertTrue(resume(DownloadStatus.FAILED, ErrorCode.NETWORK_LOST.name))
  }

  @Test
  fun `nothing moves while the device is still offline`() {
    assertFalse(resume(DownloadStatus.PAUSED, ErrorCode.NETWORK_LOST.name, online = false))
    assertFalse(resume(DownloadStatus.FAILED, ErrorCode.NETWORK_LOST.name, online = false))
  }

  @Test
  fun `a manual pause is not undone`() {
    assertFalse(resume(DownloadStatus.PAUSED, null))
    assertFalse(resume(DownloadStatus.PAUSED, ""))
  }

  @Test
  fun `a task stopped for another reason is left alone`() {
    assertFalse(resume(DownloadStatus.FAILED, ErrorCode.EXTRACT_FAILED.name))
    assertFalse(resume(DownloadStatus.COMPLETED, ErrorCode.NETWORK_LOST.name))
    assertFalse(resume(DownloadStatus.CANCELLED, ErrorCode.NETWORK_LOST.name))
    assertFalse(resume(DownloadStatus.DOWNLOADING, ErrorCode.NETWORK_LOST.name))
  }

  @Test
  fun `wifi only keeps waiting for wifi`() {
    assertFalse(resume(DownloadStatus.PAUSED, ErrorCode.WIFI_REQUIRED.name, wifi = false, wifiOnly = true))
    assertTrue(resume(DownloadStatus.PAUSED, ErrorCode.WIFI_REQUIRED.name, wifi = true, wifiOnly = true))
    // Wi-Fi-only was switched back off, so mobile data is enough now.
    assertTrue(resume(DownloadStatus.PAUSED, ErrorCode.WIFI_REQUIRED.name, wifi = false, wifiOnly = false))
    // A connection came back on mobile data while Wi-Fi-only is on: wait for the Wi-Fi.
    assertFalse(resume(DownloadStatus.FAILED, ErrorCode.NETWORK_LOST.name, wifi = false, wifiOnly = true))
  }
}
