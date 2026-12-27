package com.loadz.engine.process

import com.loadz.domain.model.DownloadProgressEvent
import com.loadz.domain.model.DownloadStatus

/**
 * Turns one line of the extractor's output into the progress a screen shows.
 *
 * It used to live on the Android engine, where only a device could exercise it. The rule is pure:
 * a percentage, a size, a speed, an ETA and a couple of markers that mean "merging now" or
 * "resuming". A wrong parse is silent, so it is tested here on a JVM instead.
 */
object YtDlpProgress {

  private val TOTAL_SIZE_REGEX = Regex("""of\s+~?\s*([0-9]+(?:\.[0-9]+)?\s*[KMG]?i?B)""", RegexOption.IGNORE_CASE)
  private val SPEED_REGEX = Regex("""at\s+([0-9]+(?:\.[0-9]+)?\s*[KMG]?i?B)/s""", RegexOption.IGNORE_CASE)
  private val SIZE_VALUE_REGEX = Regex("""([0-9]+(?:\.[0-9]+)?)\s*([KMG]?i?B)""", RegexOption.IGNORE_CASE)

  fun parse(
    taskId: String,
    rawPercent: String?,
    rawEta: Long?,
    line: String,
    fallbackTotalBytes: Long? = null,
  ): DownloadProgressEvent {
    val lower = line.lowercase()
    val status = when {
      "[merger]" in lower || "[extractaudio]" in lower || "[fixup" in lower || "merging formats" in lower ->
        DownloadStatus.MERGING
      else -> DownloadStatus.DOWNLOADING
    }

    val percent = rawPercent?.toFloatOrNull()?.takeIf { it in 0f..100f } ?: 0f
    val totalBytes = parseBytesToken(TOTAL_SIZE_REGEX.find(line)?.groupValues?.getOrNull(1))
      ?: fallbackTotalBytes
    val speedBps = parseBytesToken(SPEED_REGEX.find(line)?.groupValues?.getOrNull(1))
    val downloadedBytes = if (totalBytes != null && totalBytes > 0L && percent > 0f) {
      ((totalBytes.toDouble() * percent.toDouble()) / 100.0).toLong()
    } else {
      0L
    }

    return DownloadProgressEvent(
      taskId = taskId,
      status = status,
      progressPercent = percent,
      downloadedBytes = downloadedBytes,
      estimatedTotalBytes = totalBytes,
      speedBytesPerSecond = speedBps,
      etaSeconds = rawEta?.takeIf { it > 0L },
      supportsResume = if ("resuming download at byte" in lower) true else null,
    )
  }

  fun parseBytesToken(token: String?): Long? {
    if (token.isNullOrBlank()) return null
    val match = SIZE_VALUE_REGEX.find(token.trim()) ?: return null
    val num = match.groupValues[1].toDoubleOrNull() ?: return null
    val unit = match.groupValues[2].lowercase()
    val multiplier = when (unit) {
      "b" -> 1.0
      "k", "kb" -> 1000.0
      "kib" -> 1024.0
      "m", "mb" -> 1000.0 * 1000.0
      "mib" -> 1024.0 * 1024.0
      "g", "gb" -> 1000.0 * 1000.0 * 1000.0
      "gib" -> 1024.0 * 1024.0 * 1024.0
      else -> 1.0
    }
    return (num * multiplier).toLong()
  }
}
