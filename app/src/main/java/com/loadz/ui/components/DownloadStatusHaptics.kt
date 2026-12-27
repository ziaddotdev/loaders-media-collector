package com.loadz.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord

/**
 * One short buzz when a download starts, finishes or fails, and the same buzz for all three so the
 * phone speaks with one voice. The first list is only a starting point: work that was already
 * running when the app opened stays silent instead of buzzing all at once.
 */
@Composable
fun DownloadStatusHaptics(tasks: List<DownloadTaskRecord>) {
  val haptics = LocalHapticFeedback.current
  val lastStatuses = remember { HashMap<String, DownloadStatus>() }
  val primed = remember { booleanArrayOf(false) }

  LaunchedEffect(tasks) {
    val current = tasks.associate { it.id to it.status }
    if (!primed[0]) {
      primed[0] = true
      lastStatuses.putAll(current)
      return@LaunchedEffect
    }

    var started = false
    var finished = false
    var failed = false
    current.forEach { (id, status) ->
      val previous = lastStatuses[id]
      if (previous != status) {
        when {
          status == DownloadStatus.COMPLETED -> finished = true
          status == DownloadStatus.FAILED -> failed = true
          status.isActiveWork && (
            previous == null ||
              previous == DownloadStatus.QUEUED ||
              previous == DownloadStatus.PAUSED ||
              previous == DownloadStatus.RETRY_WAITING
            ) -> started = true
        }
      }
    }

    lastStatuses.clear()
    lastStatuses.putAll(current)

    if (started || finished || failed) {
      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
  }
}
