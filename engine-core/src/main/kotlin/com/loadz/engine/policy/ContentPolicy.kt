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
 * Two lists, matched differently on purpose:
 *
 *  - [AdultDomainBlocklist] is the UT1 adult category (CC BY-SA 4.0), shipped as a plain
 *    newline-separated conversion of their file. It is matched **exactly**: no suffix, no wildcard.
 *    The list already carries the subdomains it means to carry, and suffix matching would turn one
 *    entry into a whole family of hosts.
 *  - [LocalBlocklist] is our own short list of sites whose subdomains all serve the same thing. We
 *    own it, so it is matched by suffix: a site cannot be reached through "cdn." or "m.".
 */
data class ContentPolicyConfig(
  /** Default on. A fork that does not want this passes false and the engine behaves as before. */
  val blockAdultDomains: Boolean = true,
  /** Extra domains for a particular build, matched by suffix like [LocalBlocklist]. */
  val extraBlockedDomains: Set<String> = emptySet(),
)

class ContentPolicy(
  private val config: ContentPolicyConfig = ContentPolicyConfig(),
  adultHosts: Set<String> = AdultDomainBlocklist.load(),
  localDomains: Set<String> = LocalBlocklist.load(),
) {
  private val exactHosts: Set<String> =
    adultHosts.mapNotNullTo(HashSet()) { normaliseHost(it).takeIf(String::isNotEmpty) }

  private val suffixDomains: Set<String> = buildSet {
    addAll(localDomains)
    config.extraBlockedDomains.forEach { add(it) }
  }.mapNotNullTo(HashSet()) { normaliseHost(it).takeIf(String::isNotEmpty) }

  val isEnabled: Boolean get() = config.blockAdultDomains

  /** True when the host is on either list. Subdomains only count for our own list. */
  fun isBlockedHost(host: String): Boolean {
    if (!config.blockAdultDomains) return false
    val candidate = normaliseHost(host)
    if (candidate.isEmpty()) return false
    if (candidate in exactHosts) return true
    return suffixDomains.any { domain -> candidate == domain || candidate.endsWith(".$domain") }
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

    private fun normaliseHost(value: String): String = value.trim().lowercase(Locale.US).trimEnd('.')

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

/**
 * The UT1 adult category, converted line for line by `scripts/blocklist/build_ut1_adult.py`.
 *
 * Source: Fabrice Prigent, Université Toulouse Capitole — http://dsi.ut-capitole.fr/blacklists/ —
 * licensed CC BY-SA 4.0. We modified it: dropped the blogspot, tumblr and x.com subdomain families,
 * rejected entries that are not valid hostnames, and subtracted the sexual_education category.
 * Those modifications are stated where the list is shipped; see THIRD-PARTY-NOTICES.md.
 *
 * The file is optional at runtime: without it the engine falls back to [LocalBlocklist] alone
 * instead of refusing every link.
 */
object AdultDomainBlocklist {
  const val RESOURCE_PATH: String = "/rocky-engine/ut1-adult-hosts.txt"

  // The shipped file is hundreds of thousands of lines; parse it once per process.
  private val shipped: Set<String> by lazy { read(RESOURCE_PATH) }

  fun load(resourcePath: String = RESOURCE_PATH): Set<String> =
    if (resourcePath == RESOURCE_PATH) shipped else read(resourcePath)

  private fun read(resourcePath: String): Set<String> {
    val stream = AdultDomainBlocklist::class.java.getResourceAsStream(resourcePath) ?: return emptySet()
    return stream.bufferedReader(Charsets.UTF_8).useLines { lines -> parse(lines) }
  }

  fun parse(lines: Sequence<String>): Set<String> = buildSet {
    lines.forEach { raw ->
      val entry = raw.substringBefore('#').trim().lowercase(Locale.US).trimEnd('.')
      if (entry.isNotEmpty()) add(entry)
    }
  }
}

/** Our own list: the sites whose subdomains all serve the same thing. Matched by suffix. */
object LocalBlocklist {
  const val RESOURCE_PATH: String = "/rocky-engine/blocked-domains.txt"

  fun load(resourcePath: String = RESOURCE_PATH): Set<String> {
    val stream = LocalBlocklist::class.java.getResourceAsStream(resourcePath)
      ?: error("The local blocked-domain list is missing from the engine resources ($resourcePath)")
    return stream.bufferedReader(Charsets.UTF_8).useLines { lines -> parse(lines) }
  }

  fun parse(lines: Sequence<String>): Set<String> = buildSet {
    lines.forEach { raw ->
      val entry = raw.substringBefore('#').trim().lowercase(Locale.US).trimEnd('.')
      if (entry.isNotEmpty()) add(entry)
    }
  }
}
