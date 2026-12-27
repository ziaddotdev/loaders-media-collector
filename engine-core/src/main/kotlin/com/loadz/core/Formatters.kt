package com.loadz.core

import java.net.URI
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

object Formatters {

  private val URL_EXTRACT_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

  fun extractFirstHttpUrl(text: String?): String? {
    if (text.isNullOrBlank()) return null
    val match = URL_EXTRACT_REGEX.find(text.trim()) ?: return null
    val candidate = match.value.trimEnd('.', ',', ';', ')', ']')
    return if (isValidHttpUrl(candidate)) candidate else null
  }

  fun extractFirstAnyHttpLikeUrl(text: String?): String? {
    if (text.isNullOrBlank()) return null
    val match = URL_EXTRACT_REGEX.find(text.trim()) ?: return null
    return match.value.trimEnd('.', ',', ';', ')', ']')
  }

  fun isValidHttpUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return false
    return try {
      val uri = URI(trimmed)
      val scheme = uri.scheme?.lowercase(Locale.US)
      (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    } catch (_: Exception) {
      false
    }
  }

  fun sanitizeFileName(raw: String, fallback: String = "media"): String {
    val cleaned = raw
      .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
      .replace(Regex("""\s+"""), " ")
      .trim()
      .trim('.')
    val safe = if (cleaned.isBlank()) fallback else cleaned
    return safe.take(120)
  }





  fun formatDurationSeconds(totalSeconds: Long?): String {
    if (totalSeconds == null || totalSeconds <= 0L) return ""
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val nf = NumberFormat.getIntegerInstance(Locale.getDefault())
    nf.minimumIntegerDigits = 2
    return if (hours > 0) {
      "$hours:${nf.format(minutes)}:${nf.format(seconds)}"
    } else {
      "$minutes:${nf.format(seconds)}"
    }
  }

  fun formatTimestamp(epochMillis: Long): String {
    if (epochMillis <= 0L) return ""
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
      .format(Date(epochMillis))
  }


}
