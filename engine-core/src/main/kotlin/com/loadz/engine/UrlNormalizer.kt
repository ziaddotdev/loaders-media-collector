package com.loadz.engine

import com.loadz.core.Formatters
import java.net.URI
import java.util.Locale

/**
 * The one rule for what a link looks like by the time the engine sees it.
 *
 * It lives here, not on the yt-dlp engine, because every provider needs it before it decides
 * anything: Pinterest canonicalises a pin, the router classifies a host, and the engine itself
 * caches by the result. Keeping it out of the Android class is what lets the routing rules be
 * tested on a JVM.
 */
object UrlNormalizer {

  /**
   * Normalizes HTTP/HTTPS URLs (trimming whitespace and lowercasing scheme + host)
   * while preserving path, query parameters, and fragments needed by extractors.
   */
  fun normalizeUrl(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (!Formatters.isValidHttpUrl(trimmed)) return null
    return try {
      val uri = URI(trimmed)
      val scheme = uri.scheme?.lowercase(Locale.US) ?: return trimmed
      val host = uri.host?.lowercase(Locale.US) ?: return trimmed
      val userInfo = uri.rawUserInfo?.let { "$it@" } ?: ""
      val ipv6Host = if (':' in host && !host.startsWith("[")) "[$host]" else host
      val portPart = when {
        uri.port == -1 -> ""
        uri.port == 80 && scheme == "http" -> ""
        uri.port == 443 && scheme == "https" -> ""
        else -> ":${uri.port}"
      }
      val pathPart = uri.rawPath.orEmpty()
      val queryPart = uri.rawQuery?.let { "?$it" }.orEmpty()
      val fragmentPart = uri.rawFragment?.let { "#$it" }.orEmpty()
      "$scheme://$userInfo$ipv6Host$portPart$pathPart$queryPart$fragmentPart"
    } catch (_: Exception) {
      trimmed
    }
  }
}
