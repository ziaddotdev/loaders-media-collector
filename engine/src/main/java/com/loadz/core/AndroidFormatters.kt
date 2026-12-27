package com.loadz.core

import android.content.Context
import android.os.StatFs
import android.text.format.Formatter
import java.io.File

/**
 * The formatting that needs the platform. [Formatter] is Android's own localized file-size
 * formatter, so a size reads exactly as the rest of the system would print it; keeping it here is
 * what lets [Formatters] stay pure and testable on a JVM.
 */
object AndroidFormatters {

  fun formatBytes(context: Context, bytes: Long): String {
    if (bytes < 0L) return ""
    return Formatter.formatFileSize(context, bytes)
  }

  fun formatSpeed(context: Context, bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return ""
    return "${Formatter.formatShortFileSize(context, bytesPerSecond)}/s"
  }

  fun availableBytesInDir(dir: File): Long {
    return try {
      if (!dir.exists()) dir.mkdirs()
      val stat = StatFs(dir.absolutePath)
      stat.availableBytes
    } catch (_: Exception) {
      Long.MAX_VALUE
    }
  }
}
