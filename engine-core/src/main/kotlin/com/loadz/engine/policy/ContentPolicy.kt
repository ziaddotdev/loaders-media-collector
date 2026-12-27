package com.loadz.engine.policy

import com.loadz.core.AppError
import com.loadz.core.ErrorCode
import java.net.URI
import java.util.Locale

/**
 * What the engine refuses to look at.
 *
 * The check runs before routing, before extraction and before a download starts, so a refused link
 * never reaches a provider, never becomes a yt-dlp argument, and never leaves the device. Keeping it
 * in the engine core is deliberate: the Android app, the desktop build and any fork inherit the same
 * rule instead of each writing its own.
 *
 * The list itself is data, not code: [AdultDomainBlocklist] reads `rocky-engine/blocked-domains.txt`
 * out of the engine's own resources, so it can be updated without touching Kotlin.
 */
data class ContentPolicyConfig(
  /** Default on. A fork that does not want this passes false and the engine behaves as before. */
  val blockAdultDomains: Boolean = true,
  /** Extra domains for a particular build, matched the same way as the shipped list. */
  val extraBlockedDomains: Set<String> = emptySet(),
)

class ContentPolicy(
  private val config: ContentPolicyConfig = ContentPolicyConfig(),
  shippedDomains: Set<String> = AdultDomainBlocklist.load(),
) {
  private val blockedDomains: Set<String> = buildSet {
    addAll(shippedDomains)
    config.extraBlockedDomains.forEach { add(normaliseDomain(it)) }
  }.filter { it.isNotEmpty() }.toSet()

  val isEnabled: Boolean get() = config.blockAdultDomains

  /** True for a blocked domain and for anything under it. */
  fun isBlockedHost(host: String): Boolean {
    if (!config.blockAdultDomains) return false
    val candidate = normaliseDomain(host)
    if (candidate.isEmpty()) return false
    if (candidate in blockedDomains) return true
    return blockedDomains.any { domain -> candidate.endsWith(".$domain") }
  }

  fun isBlocked(rawUrl: String): Boolean {
    val host = hostOf(rawUrl) ?: return false
    return isBlockedHost(host)
  }

  /**
   * The error the engine answers with when it refuses a link. It carries the same code an
   * unsupported site gets, so the app says the site is not supported, without naming the list.
   */
  fun rejection(rawUrl: String): AppError? =
    if (isBlocked(rawUrl)) AppError(ErrorCode.UNSUPPORTED_SOURCE, "domain refused by content policy") else null

  companion object {
    private val DEFAULT by lazy { ContentPolicy() }

    fun default(): ContentPolicy = DEFAULT

    private fun normaliseDomain(value: String): String =
      value.trim().lowercase(Locale.US).trimEnd('.')

    private fun hostOf(rawUrl: String): String? {
      val trimmed = rawUrl.trim()
      if (trimmed.isEmpty()) return null
      val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
      val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
      if (scheme != "http" && scheme != "https") return null
      return uri.host?.takeIf { it.isNotBlank() }
    }
  }
}

/** Reads the shipped list. The file is the source of truth; this only parses it. */
object AdultDomainBlocklist {
  const val RESOURCE_PATH: String = "/rocky-engine/blocked-domains.txt"

  fun load(resourcePath: String = RESOURCE_PATH): Set<String> {
    val stream = AdultDomainBlocklist::class.java.getResourceAsStream(resourcePath)
      ?: error("The blocked-domain list is missing from the engine resources ($resourcePath)")
    return stream.bufferedReader(Charsets.UTF_8).useLines { lines -> parse(lines) }
  }

  fun parse(lines: Sequence<String>): Set<String> = buildSet {
    lines.forEach { raw ->
      val entry = raw.substringBefore('#').trim().lowercase(Locale.US).trimEnd('.')
      if (entry.isNotEmpty()) add(entry)
    }
  }
}
