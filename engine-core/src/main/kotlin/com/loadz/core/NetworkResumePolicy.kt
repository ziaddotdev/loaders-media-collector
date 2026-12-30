package com.loadz.core

import com.loadz.domain.model.DownloadStatus

/**
 * Decides which stopped downloads a returning connection should pick up again.
 *
 * A download stopped by a dropped connection, or by the Wi-Fi-only setting, is parked with the
 * reason kept in lastErrorCode. Until now nothing brought it back: the task sat there until the
 * user pressed retry on each one. A manual pause parks the same way, so [com.loadz.download]'s
 * pause clears lastErrorCode, and the recorded reason is what tells the two apart.
 */
object NetworkResumePolicy {

  /** The reasons a task was stopped by the network rather than by the user. */
  val NETWORK_STOP_CODES = setOf(
    ErrorCode.NETWORK_LOST.name,
    ErrorCode.WIFI_REQUIRED.name,
  )

  fun shouldResume(
    status: DownloadStatus,
    lastErrorCode: String?,
    isOnline: Boolean,
    isUnmeteredWifi: Boolean,
    wifiOnlyDownloads: Boolean,
  ): Boolean {
    if (status != DownloadStatus.PAUSED && status != DownloadStatus.FAILED) return false
    val code = lastErrorCode?.takeIf { it.isNotBlank() } ?: return false
    if (code !in NETWORK_STOP_CODES) return false
    if (!isOnline) return false
    // Wi-Fi-only outranks a returned connection: coming back on mobile data is not the moment to
    // start downloading, and the task would only be parked again. With the setting off, a task
    // parked for want of Wi-Fi moves on whatever connection came back.
    if (wifiOnlyDownloads && !isUnmeteredWifi) return false
    return true
  }
}
