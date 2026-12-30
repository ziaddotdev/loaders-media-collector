package com.loadz.engine.network

import com.loadz.engine.process.YtDlpRequest

/**
 * What the user asked the engine to do about the network: route every request through a proxy, and
 * cap how fast a download may run.
 *
 * Both are off by default. An untouched install therefore sends yt-dlp exactly the command line it
 * sent before these settings existed, which is what keeps the feature from changing anyone's
 * current behaviour.
 */
data class EngineNetworkPolicy(
  /** A validated `http(s)://`, `socks4://`, `socks4a://`, `socks5://` or `socks5h://` URL, or null. */
  val proxyUrl: String? = null,
  /** Ceiling in KB/s for a download. Zero means no ceiling. */
  val limitRateKbps: Int = 0,
) {

  /** The proxy as yt-dlp should receive it, or null when the user has not set one. */
  val proxy: String?
    get() = proxyUrl?.trim()?.takeIf { it.isNotEmpty() }

  /** The value for `--limit-rate`, or null when there is no ceiling. */
  val limitRateArgument: String?
    get() = if (limitRateKbps > 0) "${limitRateKbps}K" else null

  companion object {
    val OFF = EngineNetworkPolicy()
  }
}

/** Reads the policy at the moment a request is built, so a settings change lands on the next run. */
fun interface EngineNetworkPolicyProvider {
  fun current(): EngineNetworkPolicy

  companion object {
    val Off = EngineNetworkPolicyProvider { EngineNetworkPolicy.OFF }
  }
}

/**
 * Adds the network options to one request. Extraction only carries the proxy: a speed ceiling is a
 * download setting, and applying it to a metadata request would just make the format list slow.
 */
fun YtDlpRequest.withNetworkPolicy(
  policy: EngineNetworkPolicy,
  download: Boolean,
): YtDlpRequest {
  policy.proxy?.let { addOption("--proxy", it) }
  if (download) policy.limitRateArgument?.let { addOption("--limit-rate", it) }
  return this
}

/**
 * Turns what a person typed into a proxy URL the engine can use, or null when it is not one.
 *
 * A bare `host:port` is accepted and read as HTTP, because that is what people paste. Anything else
 * that is not a proxy URL is rejected here rather than handed to yt-dlp, where a bad proxy shows up
 * as a network failure on every download.
 */
object ProxyUrl {

  private val SCHEME = Regex("^(https?|socks4a?|socks5h?)://", RegexOption.IGNORE_CASE)

  /** `user:pass@host:port`, `[v6]:port`, `host:port`, with an optional trailing path. */
  private val AUTHORITY = Regex("^([^/?#]+):(\\d{1,5})(/.*)?$")

  fun normalize(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val withScheme = if (SCHEME.containsMatchIn(text)) text else "http://$text"
    val scheme = withScheme.substringBefore("://").lowercase()
    val rest = withScheme.substringAfter("://")
    val match = AUTHORITY.matchEntire(rest) ?: return null
    val hostPart = match.groupValues[1]
    if (hostPart.isBlank() || hostPart.contains(' ')) return null
    val port = match.groupValues[2].toIntOrNull() ?: return null
    if (port !in 1..65535) return null
    val path = match.groupValues[3]
    return "$scheme://$hostPart:$port$path"
  }
}
