package com.loadz.download

import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps a gap between two downloads from the same site.
 *
 * Downloading ten clips from one host in a row is how a temporary block starts, and the app has no
 * other pacing. The gate remembers when each host last started a download and reports how long the
 * next one has to wait. Zero means the feature is off, which is the default: nothing changes for a
 * user who never opens Advanced settings.
 *
 * The clock is injected so a test can move time instead of sleeping through it.
 */
class HostDelayGate(
  private val clock: () -> Long = System::currentTimeMillis,
) {

  private val lastStartAt = ConcurrentHashMap<String, Long>()

  /** The site a link belongs to, without `www.`, or an empty string when the link has no host. */
  fun hostOf(url: String): String = runCatching {
    URI(url).host?.lowercase()?.removePrefix("www.").orEmpty()
  }.getOrDefault("")

  /**
   * How long a download for [url] still has to wait, in milliseconds.
   *
   * Zero when the delay is off, when the link has no host, or when this site has not run a download
   * yet. The wait never exceeds the configured delay, so a long idle gap resets it to zero.
   */
  fun waitMillis(url: String, delaySeconds: Int, now: Long = clock()): Long {
    if (delaySeconds <= 0) return 0
    val host = hostOf(url)
    if (host.isEmpty()) return 0
    val last = lastStartAt[host] ?: return 0
    val due = last + delaySeconds * 1000L
    return (due - now).coerceAtLeast(0L)
  }

  /** Records that a download for [url] started now, which starts the gap for the next one. */
  fun recordStart(url: String, now: Long = clock()) {
    val host = hostOf(url)
    if (host.isNotEmpty()) lastStartAt[host] = now
  }
}
