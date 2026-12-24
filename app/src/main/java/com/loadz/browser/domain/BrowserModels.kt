package com.loadz.browser.domain

import android.net.Uri
import com.loadz.core.Formatters
import com.loadz.domain.model.BrowserSettings
import com.loadz.domain.model.SearchEngineOption
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class BrowserHistoryItem(
  val id: String,
  val url: String,
  val title: String?,
  val visitedAt: Long,
  val visitCount: Int,
)

data class BrowserBookmarkItem(
  val id: String,
  val url: String,
  val title: String,
  val createdAt: Long,
  val updatedAt: Long,
)

object BrowserUrlPolicy {
  private val ALLOWED_SCHEMES = setOf("http", "https")
  private val BLOCKED_NON_NAVIGABLE_SCHEMES = setOf(
    "javascript",
    "data",
    "file",
    "content",
    "blob",
    "about",
    "vbscript",
    "intent",
    "android-app",
  )
  private val DOMAIN_OR_HOST_REGEX = Regex(
    """^([a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}(:\d{1,5})?(/.*)?$""",
  )
  private val IPV4_REGEX = Regex(
    """^(\d{1,3}\.){3}\d{1,3}(:\d{1,5})?(/.*)?$""",
  )
  private val SENSITIVE_QUERY_KEYS = setOf(
    "token",
    "access_token",
    "refresh_token",
    "id_token",
    "auth",
    "authorization",
    "key",
    "api_key",
    "apikey",
    "secret",
    "client_secret",
    "password",
    "passwd",
    "pwd",
    "session",
    "session_id",
    "sessionid",
    "sid",
    "sig",
    "signature",
    "code",
    "jwt",
    "cookie",
    "credential",
    "credentials",
  )

  fun isHttpOrHttps(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
    val scheme = parsed.scheme?.lowercase(Locale.US) ?: return false
    return scheme in ALLOWED_SCHEMES && !parsed.host.isNullOrBlank()
  }

  fun isBlockedDangerousScheme(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val scheme = runCatching { Uri.parse(url.trim()).scheme?.lowercase(Locale.US) }.getOrNull() ?: return false
    return scheme in BLOCKED_NON_NAVIGABLE_SCHEMES
  }

  fun isLikelyWebLink(rawInput: String?): Boolean {
    val trimmed = rawInput?.trim().orEmpty()
    if (trimmed.isEmpty()) return false
    if (isBlockedDangerousScheme(trimmed)) return false
    if (isHttpOrHttps(trimmed)) return true
    val explicitScheme = runCatching { Uri.parse(trimmed).scheme }.getOrNull()
    if (!explicitScheme.isNullOrBlank() && trimmed.contains("://")) return false
    return !trimmed.contains(' ') && (DOMAIN_OR_HOST_REGEX.matches(trimmed) || IPV4_REGEX.matches(trimmed))
  }

  fun normalizeWebLinkOrNull(rawInput: String?): String? {
    val trimmed = rawInput?.trim().orEmpty()
    if (!isLikelyWebLink(trimmed)) return null
    if (isHttpOrHttps(trimmed)) return trimmed
    val withHttps = "https://$trimmed"
    return withHttps.takeIf { Formatters.isValidHttpUrl(it) }
  }

  fun extractHost(url: String?): String? {
    if (!isHttpOrHttps(url)) return null
    return runCatching { Uri.parse(url!!.trim()).host?.lowercase(Locale.US) }.getOrNull()
  }

  fun resolveAddressInput(
    rawInput: String,
    settings: BrowserSettings,
  ): String? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null

    // Reject dangerous schemes explicitly
    if (isBlockedDangerousScheme(trimmed)) return null

    if (isHttpOrHttps(trimmed)) {
      return trimmed
    }

    // If user typed a scheme like ftp:// or intent://, do not treat as plain web URL
    val explicitScheme = runCatching { Uri.parse(trimmed).scheme }.getOrNull()
    if (!explicitScheme.isNullOrBlank() && trimmed.contains("://")) {
      return null
    }

    // Check if input looks like a domain/host without scheme (no spaces)
    val normalizedHostUrl = normalizeWebLinkOrNull(trimmed)
    if (normalizedHostUrl != null) {
      return normalizedHostUrl
    }

    // Otherwise treat as a search query using configured search engine
    return buildSearchUrl(trimmed, settings)
  }

  fun buildSearchUrl(query: String, settings: BrowserSettings): String {
    val encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
    val custom = settings.customSearchTemplate?.trim()?.takeIf {
      it.isNotEmpty() && isHttpOrHttps(it.replace("%s", "query")) && "%s" in it
    }
    val template = custom ?: settings.searchEngine.searchTemplate
    return template.replace("%s", encoded)
  }

  /**
   * Redacts sensitive query parameters before saving history or logging URLs.
   */
  fun sanitizeUrlForHistory(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (!isHttpOrHttps(trimmed)) return null
    val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
    val queryNames = runCatching { uri.queryParameterNames }.getOrNull()
    if (queryNames.isNullOrEmpty()) return trimmed

    val hasSensitive = queryNames.any { key ->
      val lower = key.lowercase(Locale.US)
      lower in SENSITIVE_QUERY_KEYS ||
        lower.contains("token") ||
        lower.contains("secret") ||
        lower.contains("password") ||
        lower.contains("auth")
    }
    if (!hasSensitive) return trimmed

    val builder = uri.buildUpon().clearQuery()
    for (key in queryNames) {
      val lower = key.lowercase(Locale.US)
      val sensitive = lower in SENSITIVE_QUERY_KEYS ||
        lower.contains("token") ||
        lower.contains("secret") ||
        lower.contains("password") ||
        lower.contains("auth")
      if (sensitive) {
        builder.appendQueryParameter(key, "REDACTED")
      } else {
        uri.getQueryParameters(key).forEach { value ->
          builder.appendQueryParameter(key, value)
        }
      }
    }
    return builder.build().toString()
  }
}
