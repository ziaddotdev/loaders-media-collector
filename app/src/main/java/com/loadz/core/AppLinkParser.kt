package com.loadz.core

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import com.loadz.browser.domain.BrowserUrlPolicy
import java.util.Locale

sealed interface IncomingNavigationTarget {
  data class AnalyzeMediaUrl(val url: String) : IncomingNavigationTarget
  data class OpenBrowserUrl(val url: String) : IncomingNavigationTarget
  data class SearchInBrowser(val query: String) : IncomingNavigationTarget
  data object OpenBrowserHome : IncomingNavigationTarget
  data class SharedLocalVideos(val uris: List<Uri>, val mimeType: String?) : IncomingNavigationTarget
  data class InvalidShareInput(val isBlockedUnsafe: Boolean, val rawText: String? = null) : IncomingNavigationTarget
  data class UnsupportedSharedFile(val mimeType: String? = null) : IncomingNavigationTarget
}

object AppLinkParser {

  private val OWN_APP_LINK_HOSTS =
    setOf("ziad.devs.li", "loaders.ziad.devs.li", "loaders.ziadev.com", "ziadev.com")
  private const val MAX_SHARED_VIDEO_COUNT = 20

  fun parseIncomingIntent(intent: Intent?): IncomingNavigationTarget? {
    if (intent == null) return null
    if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null

    return when (intent.action) {
      Intent.ACTION_SEND -> parseSingleShareIntent(intent)
      Intent.ACTION_SEND_MULTIPLE -> parseMultipleShareIntent(intent)
      Intent.ACTION_VIEW -> parseAppLinkUri(intent.data)
      else -> null
    }
  }

  private fun parseSingleShareIntent(intent: Intent): IncomingNavigationTarget {
    val mime = intent.type?.lowercase(Locale.US)?.trim()
    val sharedText = extractSharedText(intent)

    if (mime == null || mime.startsWith("text/")) {
      if (!sharedText.isNullOrBlank()) {
        return parseSharedLinkText(sharedText)
      }
      val fallbackUris = collectSafeContentUris(intent, isMultiple = false)
      if (fallbackUris.isNotEmpty()) {
        return IncomingNavigationTarget.SharedLocalVideos(fallbackUris, mime)
      }
      return IncomingNavigationTarget.InvalidShareInput(isBlockedUnsafe = false, rawText = null)
    }

    if (mime.startsWith("video/")) {
      val contentUris = collectSafeContentUris(intent, isMultiple = false)
      return if (contentUris.isNotEmpty()) {
        IncomingNavigationTarget.SharedLocalVideos(contentUris, mime)
      } else {
        IncomingNavigationTarget.UnsupportedSharedFile(mime)
      }
    }

    // Fallback: some apps attach a URL in EXTRA_TEXT even with a non-text MIME header
    if (!sharedText.isNullOrBlank()) {
      val parsedText = parseSharedLinkText(sharedText)
      if (parsedText is IncomingNavigationTarget.AnalyzeMediaUrl) {
        return parsedText
      }
    }

    return IncomingNavigationTarget.UnsupportedSharedFile(mime)
  }

  private fun parseMultipleShareIntent(intent: Intent): IncomingNavigationTarget {
    val mime = intent.type?.lowercase(Locale.US)?.trim()
    if (mime != null && !mime.startsWith("video/") && mime != "*/*") {
      return IncomingNavigationTarget.UnsupportedSharedFile(mime)
    }

    val uris = collectSafeContentUris(intent, isMultiple = true)
    if (uris.isNotEmpty()) {
      return IncomingNavigationTarget.SharedLocalVideos(uris, mime)
    }

    val sharedText = extractSharedText(intent)
    if (!sharedText.isNullOrBlank()) {
      return parseSharedLinkText(sharedText)
    }

    return IncomingNavigationTarget.UnsupportedSharedFile(mime)
  }

  private fun extractSharedText(intent: Intent): String? {
    val direct = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
    if (direct != null) return direct
    val clip = intent.clipData ?: return null
    for (i in 0 until clip.itemCount) {
      val text = clip.getItemAt(i).text?.toString()?.takeIf { it.isNotBlank() }
      if (text != null) return text
    }
    return null
  }

  private fun parseSharedLinkText(rawText: String): IncomingNavigationTarget {
    val trimmed = rawText.trim()
    if (BrowserUrlPolicy.isBlockedDangerousScheme(trimmed)) {
      return IncomingNavigationTarget.InvalidShareInput(isBlockedUnsafe = true, rawText = trimmed)
    }

    val rawCandidate = Formatters.extractFirstAnyHttpLikeUrl(trimmed)
      ?: BrowserUrlPolicy.normalizeWebLinkOrNull(trimmed)
      ?: return IncomingNavigationTarget.InvalidShareInput(isBlockedUnsafe = false, rawText = trimmed)

    if (BrowserUrlPolicy.isBlockedDangerousScheme(rawCandidate)) {
      return IncomingNavigationTarget.InvalidShareInput(isBlockedUnsafe = true, rawText = rawCandidate)
    }
    if (!SafeNetworkGuard.isSafePublicHttpUrl(rawCandidate)) {
      return IncomingNavigationTarget.InvalidShareInput(isBlockedUnsafe = true, rawText = rawCandidate)
    }
    return IncomingNavigationTarget.AnalyzeMediaUrl(rawCandidate)
  }

  private fun collectSafeContentUris(intent: Intent, isMultiple: Boolean): List<Uri> {
    val seen = LinkedHashSet<String>()
    val result = mutableListOf<Uri>()

    fun addIfSafeContentUri(uri: Uri?) {
      if (uri == null || result.size >= MAX_SHARED_VIDEO_COUNT) return
      val raw = uri.toString().trim()
      if (raw.isEmpty() || BrowserUrlPolicy.isBlockedDangerousScheme(raw)) return
      if (!uri.scheme.equals("content", ignoreCase = true)) return
      if (uri.authority.isNullOrBlank()) return
      if (seen.add(raw)) {
        result += uri
      }
    }

    if (isMultiple) {
      IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        ?.forEach(::addIfSafeContentUri)
    } else {
      addIfSafeContentUri(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
    }

    val clip = intent.clipData
    if (clip != null) {
      for (i in 0 until clip.itemCount) {
        addIfSafeContentUri(clip.getItemAt(i).uri)
      }
    }
    return result
  }

  fun parseAppLinkUri(uri: Uri?): IncomingNavigationTarget? {
    if (uri == null) return null
    val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
    val rawString = uri.toString()

    // Reject dangerous or internal schemes immediately
    if (BrowserUrlPolicy.isBlockedDangerousScheme(rawString)) return null

    if (scheme == "loaders") {
      val host = uri.host?.lowercase(Locale.US) ?: return null
      if (host != "open" && host != "search") return null

      val nestedUrl = uri.getQueryParameter("url")?.trim()
      if (!nestedUrl.isNullOrBlank()) {
        if (BrowserUrlPolicy.isBlockedDangerousScheme(nestedUrl)) return null
        if (!BrowserUrlPolicy.isHttpOrHttps(nestedUrl) || !SafeNetworkGuard.isSafePublicHttpUrl(nestedUrl)) {
          return null
        }
        return IncomingNavigationTarget.AnalyzeMediaUrl(nestedUrl)
      }

      val query = uri.getQueryParameter("q")?.trim()
      if (!query.isNullOrBlank()) {
        return IncomingNavigationTarget.SearchInBrowser(query)
      }
      return IncomingNavigationTarget.OpenBrowserHome
    }

    if (scheme == "https" || scheme == "http") {
      val host = uri.host?.lowercase(Locale.US) ?: return null
      if (!SafeNetworkGuard.isAllowedExternalHostString(host)) return null

      if (host in OWN_APP_LINK_HOSTS) {
        val nestedUrl = uri.getQueryParameter("url")?.trim()
        if (!nestedUrl.isNullOrBlank()) {
          if (BrowserUrlPolicy.isBlockedDangerousScheme(nestedUrl)) return null
          if (!BrowserUrlPolicy.isHttpOrHttps(nestedUrl) || !SafeNetworkGuard.isSafePublicHttpUrl(nestedUrl)) {
            return null
          }
          return IncomingNavigationTarget.AnalyzeMediaUrl(nestedUrl)
        }
        val query = uri.getQueryParameter("q")?.trim()
        if (!query.isNullOrBlank()) {
          return IncomingNavigationTarget.SearchInBrowser(query)
        }
        return IncomingNavigationTarget.OpenBrowserHome
      }

      // Direct media/web URL opened via App Link / Open-with
      if (BrowserUrlPolicy.isHttpOrHttps(rawString) && SafeNetworkGuard.isSafePublicHttpUrl(rawString)) {
        return IncomingNavigationTarget.AnalyzeMediaUrl(rawString.trim())
      }
    }

    return null
  }
}
