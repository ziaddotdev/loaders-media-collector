package com.loadz.engine.pinterest

import com.loadz.core.DiagnosticsLog
import com.loadz.engine.routing.PlatformRouter
import java.net.URI
import java.util.Locale

enum class PinterestErrorCode {
  PINTEREST_SHORTLINK_REDIRECT_FAILED,
  PINTEREST_PAGE_HTML_UNAVAILABLE,
  PINTEREST_NO_MEDIA_DATA,
  PINTEREST_NO_VIDEO_STREAM,
  PINTEREST_AUDIO_STREAM_MISSING,
  PINTEREST_SIGNED_URL_EXPIRED,
  PINTEREST_FORMAT_RESOLVE_FAILED,
  PINTEREST_DOWNLOAD_STREAM_FAILED,
  PINTEREST_FFMPEG_MERGE_FAILED,
}

object PinterestFeatureConfig {
  /**
   * Emergency stop for Pinterest support. It was set to `true` while live Pin extraction could not be
   * verified; that gate is now off because the engine's own extractor does work: yt-dlp 2025.11.12
   * (the version bundled in youtubedl-android 0.18.1) lists the real formats of a video Pin and
   * downloads a complete file with video and audio. Verified against public Pins on 26 Dec 2026.
   *
   * Flip this back to `true` only to switch Pinterest off again; it blocks extraction and downloads
   * before any network work starts.
   */
  @Volatile
  var isTemporarilyPaused: Boolean = false
}

object PinterestDiagnostics {

  fun classifyUrlType(url: String): String {
    val host = PlatformRouter.extractHost(url).orEmpty()
    val path = runCatching { URI(url.trim()).path.orEmpty().lowercase(Locale.US) }.getOrDefault("")
    return when {
      PlatformRouter.isPinterestShortHost(host) -> "pin_it_shortlink"
      host.endsWith("pinimg.com") -> "cdn_media"
      path.contains("/pin/") -> "canonical_pin"
      PlatformRouter.isPinterestHost(host) -> "other_pinterest"
      else -> "unknown"
    }
  }

  fun sanitizeUrlForLog(rawUrl: String): String {
    val uri = runCatching { URI(rawUrl.trim()) }.getOrNull()
    val host = uri?.host?.lowercase(Locale.US)
    val path = uri?.path?.takeIf { it.isNotBlank() } ?: ""
    val stripped = if (!host.isNullOrBlank()) {
      "https://$host$path"
    } else {
      rawUrl.substringBefore('?').substringBefore('#')
    }
    return DiagnosticsLog.redactSensitive(stripped).take(140)
  }

  fun logFailure(
    diagnosticsLog: DiagnosticsLog,
    errorCode: PinterestErrorCode,
    url: String,
    detail: String? = null,
  ) {
    val urlType = classifyUrlType(url)
    val safeUrl = sanitizeUrlForLog(url)
    val safeDetail = detail?.takeIf { it.isNotBlank() }
      ?.let { DiagnosticsLog.redactSensitive(it).take(120) }
    val msg = buildString {
      append("code=").append(errorCode.name)
      append(" urlType=").append(urlType)
      append(" target=").append(safeUrl)
      if (!safeDetail.isNullOrBlank()) {
        append(" detail=").append(safeDetail)
      }
    }
    diagnosticsLog.log("Pinterest", msg)
  }
}
