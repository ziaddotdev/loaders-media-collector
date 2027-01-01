package com.loadz.download

import com.loadz.domain.model.DownloadStatus

/** What a task's new status deserves, given the status it had before. */
enum class DownloadResult { SAVED, FAILED }

/**
 * Decides when a finished download earns a notification. The rule is a transition, not a state:
 * a task that is already COMPLETED on the first emission (a restart, a resubscribe) is not news,
 * and one that was never active in this session is not either.
 */
object DownloadResultRules {

  fun resultFor(previous: DownloadStatus?, current: DownloadStatus): DownloadResult? {
    if (previous == null || !previous.isActiveWork) return null
    return when (current) {
      DownloadStatus.COMPLETED -> DownloadResult.SAVED
      DownloadStatus.FAILED, DownloadStatus.RESUME_UNSUPPORTED -> DownloadResult.FAILED
      else -> null
    }
  }
}
