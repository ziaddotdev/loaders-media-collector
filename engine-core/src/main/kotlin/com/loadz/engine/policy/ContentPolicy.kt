package com.loadz.engine.policy

import com.loadz.core.AppError
import com.loadz.core.ErrorCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.net.URI
import java.util.Locale
import java.util.zip.GZIPInputStream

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

/**
 * Why a link was refused, as a stable, locale-independent token.
 *
 * The engine never writes the sentence a person reads: it names the reason, and the app looks the
 * wording up by code. The codes are part of the contract, so they do not change once shipped.
 * A child-abuse category gets its own code, `csam_blocked`, when such a list ships; the two stay
 * distinguishable in logs and in the wording.
 */
enum class ContentPolicyReason(
  val code: String,
  val category: String,
  val detail: String,
  /** Which list refused it, for the log line. */
  val source: String,
) {
  ADULT_CONTENT_BLOCKED(
    code = "adult_content_blocked",
    category = "content_policy",
    detail = "domain matched bundled adult blocklist",
    source = "adult_blocklist",
  ),
}

/**
 * A refused link, in the shape the app and the logs consume:
 * `{"code":"adult_content_blocked","category":"content_policy","detail":"domain matched bundled adult blocklist"}`.
 */
@Serializable
data class ContentRefusal(
  val code: String,
  val category: String,
  val detail: String,
  @Transient val source: String = "",
  @Transient val host: String = "",
) {
  /** The line the engine writes when it refuses: reason=... source=... host=... */
  fun logLine(): String = "reason=$code source=$source host=$host"
}

class ContentPolicy(
  private val config: ContentPolicyConfig = ContentPolicyConfig(),
  private val adultHosts: SortedHostIndex = AdultDomainBlocklist.load(),
  localDomains: Set<String> = LocalBlocklist.load(),
) {
  private val suffixDomains: Set<String> = buildSet {
    addAll(localDomains)
    config.extraBlockedDomains.forEach { add(it) }
  }.mapNotNullTo(HashSet()) { normaliseHost(it).takeIf(String::isNotEmpty) }

  val isEnabled: Boolean get() = config.blockAdultDomains

  /** True when the host is on either list. Subdomains only count for our own list. */
  fun isBlockedHost(host: String): Boolean = refusalReason(host) != null

  fun isBlocked(rawUrl: String): Boolean {
    val host = hostOf(rawUrl) ?: return false
    return isBlockedHost(host)
  }

  /**
   * The refusal as a structured payload, or null when the link passes. This is what a caller logs
   * and what the app keys its wording off; [ContentRefusal.host] stays out of the serialized form.
   */
  fun refusal(rawUrl: String): ContentRefusal? {
    val host = hostOf(rawUrl) ?: return null
    val reason = refusalReason(host) ?: return null
    return ContentRefusal(reason.code, reason.category, reason.detail, reason.source, normaliseHost(host))
  }

  /** Which list refused this host, or null when neither did. */
  fun refusalReason(host: String): ContentPolicyReason? {
    if (!config.blockAdultDomains) return null
    val candidate = normaliseHost(host)
    if (candidate.isEmpty()) return null
    if (adultHosts.contains(candidate)) return ContentPolicyReason.ADULT_CONTENT_BLOCKED
    val local = suffixDomains.any { domain -> candidate == domain || candidate.endsWith(".$domain") }
    return if (local) ContentPolicyReason.ADULT_CONTENT_BLOCKED else null
  }

  fun refusalReasonForUrl(rawUrl: String): ContentPolicyReason? {
    val host = hostOf(rawUrl) ?: return null
    return refusalReason(host)
  }

  /**
   * The error the engine answers with when it refuses a link. The wording shown to the user lives
   * in the app, keyed by the reason token in the technical detail; the engine does not write copy.
   */
  fun rejection(rawUrl: String): AppError? {
    val reason = refusalReasonForUrl(rawUrl) ?: return null
    return AppError(ErrorCode.ADULT_CONTENT_BLOCKED, reason.detail)
  }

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
 * A sorted, newline-separated list of hostnames searched in place.
 *
 * The adult list is about 800,000 lines. Reading it into a HashSet of Strings costs tens of
 * megabytes of heap on a phone, which is the wrong trade for a check that runs once per link. The
 * file is kept as bytes — 16MB, or 5MB gzipped in the APK, decompressed once — and searched with a
 * binary search over line boundaries. Nothing is allocated per lookup.
 */
class SortedHostIndex private constructor(private val bytes: ByteArray) {

  val size: Int get() = lineCount

  private val lineCount: Int by lazy {
    if (bytes.isEmpty()) 0 else {
      var count = 0
      for (b in bytes) if (b == NEWLINE) count++
      if (bytes[bytes.size - 1] != NEWLINE) count++
      count
    }
  }

  /** The binary search below is only correct on a sorted file; the build asserts this in a test. */
  fun isSorted(): Boolean {
    var previous: String? = null
    var start = 0
    var i = 0
    while (i <= bytes.size) {
      if (i == bytes.size || bytes[i] == NEWLINE) {
        if (i > start) {
          val line = String(bytes, start, i - start, Charsets.UTF_8)
          if (previous != null && previous >= line) return false
          previous = line
        }
        start = i + 1
      }
      i++
    }
    return true
  }

  fun contains(host: String): Boolean {
    if (bytes.isEmpty() || host.isEmpty()) return false
    var lo = 0
    var hi = bytes.size - 1
    while (lo <= hi) {
      var start = (lo + hi) ushr 1
      while (start > 0 && bytes[start - 1] != NEWLINE) start--
      var p = start
      var i = 0
      var comparison = 0
      while (p < bytes.size && bytes[p] != NEWLINE) {
        val c = bytes[p].toInt() and 0xFF
        if (i >= host.length) {
          comparison = 1
          break
        }
        val target = host[i].code
        if (c != target) {
          comparison = if (c < target) -1 else 1
          break
        }
        p++
        i++
      }
      if (comparison == 0 && i < host.length) comparison = -1
      when {
        comparison == 0 -> return true
        comparison < 0 -> {
          // This line is before the host: resume just past the end of it.
          var next = start
          while (next < bytes.size && bytes[next] != NEWLINE) next++
          lo = next + 1
        }
        else -> hi = start - 1
      }
    }
    return false
  }

  companion object {
    private const val NEWLINE = '\n'.code.toByte()

    fun fromText(text: String): SortedHostIndex = SortedHostIndex(text.toByteArray(Charsets.UTF_8))

    fun fromBytes(bytes: ByteArray): SortedHostIndex = SortedHostIndex(bytes)

    fun empty(): SortedHostIndex = SortedHostIndex(ByteArray(0))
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
  const val RESOURCE_PATH: String = "/rocky-engine/ut1-adult-hosts.txt.gz"

  private val shipped: SortedHostIndex by lazy { read(RESOURCE_PATH) }

  fun load(resourcePath: String = RESOURCE_PATH): SortedHostIndex =
    if (resourcePath == RESOURCE_PATH) shipped else read(resourcePath)

  private fun read(resourcePath: String): SortedHostIndex {
    val stream = AdultDomainBlocklist::class.java.getResourceAsStream(resourcePath)
      ?: return SortedHostIndex.empty()
    return stream.use { raw ->
      val bytes = if (resourcePath.endsWith(".gz")) {
        GZIPInputStream(raw).use { gz -> gz.readBytes() }
      } else {
        raw.readBytes()
      }
      SortedHostIndex.fromBytes(bytes)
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
