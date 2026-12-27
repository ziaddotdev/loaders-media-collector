package com.loadz.engine.cookies

import android.content.Context
import android.net.Uri
import com.loadz.core.DiagnosticsLog
import com.loadz.engine.process.CookieProvider
import java.io.File
import java.util.Locale

/**
 * Keeps the cookies the in-app browser holds for a site in a Netscape cookie file, and hands that
 * file to yt-dlp.
 *
 * Android's [android.webkit.CookieManager] answers with the `Cookie` header of a page, which carries
 * the name/value pairs but not the domain, path or expiry of each cookie. Every cookie is therefore
 * written as a session cookie for the page's own host: yt-dlp sends it to that host, and the file is
 * dropped when the site stops returning cookies or when it has not been refreshed for a month.
 *
 * Cookie values never reach the diagnostics log: only the host and how many cookies were written.
 */
class BrowserCookieStore(
  private val appContext: Context,
  private val diagnosticsLog: DiagnosticsLog,
) : CookieProvider {

  fun cookiesDir(): File = File(appContext.filesDir, COOKIES_DIR).apply { mkdirs() }

  private fun userAgentFile(): File = File(cookiesDir(), USER_AGENT_FILE)

  fun cookieFileForHost(host: String): File = File(cookiesDir(), "${hostKey(host)}.txt")

  /**
   * Writes what the browser holds for [url]. Returns how many cookies were written; a page that
   * holds none clears the host's file instead of leaving an empty one behind.
   */
  fun saveFromBrowser(url: String, cookieHeader: String?, userAgent: String?): Int {
    val host = hostOf(url) ?: return 0
    if (host in NEVER_STORED_HOSTS) return 0
    val cookies = NetscapeCookies.parse(cookieHeader)
    if (cookies.isEmpty()) {
      val removed = cookieFileForHost(host).delete()
      if (removed) diagnosticsLog.log("Cookies", "no cookies left for $host; file removed")
      return 0
    }
    val secure = url.trim().lowercase(Locale.US).startsWith("https://")
    runCatching {
      cookieFileForHost(host).writeText(NetscapeCookies.serialize(host, cookies, secure))
      if (!userAgent.isNullOrBlank()) userAgentFile().writeText(userAgent)
    }.onFailure {
      diagnosticsLog.log("Cookies", "could not write cookies for $host: ${it.javaClass.simpleName}")
      return 0
    }
    diagnosticsLog.log("Cookies", "saved ${cookies.size} cookies for $host")
    return cookies.size
  }

  /**
   * The cookie file to hand to yt-dlp for [url], or null when the browser never held cookies for it.
   * A link on a subdomain uses the file of the site it belongs to.
   */
  override fun cookieFileForUrl(url: String): File? {
    val host = hostOf(url) ?: return null
    for (candidate in NetscapeCookies.candidateHosts(host)) {
      val file = cookieFileForHost(candidate)
      if (!file.isFile) continue
      if (NetscapeCookies.isStale(file.readText(), System.currentTimeMillis())) {
        file.delete()
        diagnosticsLog.log("Cookies", "cookies for $candidate expired; file removed")
        continue
      }
      if (NetscapeCookies.count(file.readText()) == 0) {
        file.delete()
        continue
      }
      return file
    }
    return null
  }

  /** The user agent the in-app browser used, so yt-dlp looks like the browser that signed in. */
  override fun browserUserAgent(): String? =
    runCatching { userAgentFile().takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() } }
      .getOrNull()

  override fun purgeStale(): Int = purgeStale(MAX_AGE_DAYS)

  /** Drops cookie files that no longer hold a cookie or that nobody refreshed for [maxAgeDays]. */
  fun purgeStale(maxAgeDays: Long): Int {
    val now = System.currentTimeMillis()
    var removed = 0
    cookiesDir().listFiles()?.forEach { file ->
      if (!file.name.endsWith(".txt")) return@forEach
      val text = runCatching { file.readText() }.getOrNull() ?: return@forEach
      if (NetscapeCookies.count(text) == 0 || NetscapeCookies.isStale(text, now, maxAgeDays)) {
        if (file.delete()) removed++
      }
    }
    if (removed > 0) diagnosticsLog.log("Cookies", "purged $removed stale cookie files")
    return removed
  }

  companion object {
    private const val COOKIES_DIR = "cookies"
    private const val USER_AGENT_FILE = "user-agent.txt"
    private const val MAX_AGE_DAYS = 30L

    /** Hosts whose cookies are never written to disk, whatever the browser holds. */
    private val NEVER_STORED_HOSTS = setOf("localhost", "127.0.0.1", "::1")

    fun hostOf(url: String?): String? {
      if (url.isNullOrBlank()) return null
      val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return null
      val scheme = parsed.scheme?.lowercase(Locale.US) ?: return null
      if (scheme != "http" && scheme != "https") return null
      return parsed.host?.lowercase(Locale.US)?.trimEnd('.')?.takeIf { it.isNotEmpty() }
    }

    /** A host is safe as a file name once only its own characters survive. */
    fun hostKey(host: String): String =
      host.lowercase(Locale.US).trim().replace(Regex("[^a-z0-9.-]"), "").trim('.')
        .ifEmpty { "unknown" }
  }
}

/** Reading and writing the Netscape cookie file format, kept free of Android types so it can be tested. */
object NetscapeCookies {

  private const val HEADER = "# Netscape HTTP Cookie File"
  private const val SAVED_PREFIX = "# saved: "

  data class Cookie(val name: String, val value: String)

  /** Splits a `Cookie` header ("a=1; b=2") into pairs, dropping anything that is not name=value. */
  fun parse(cookieHeader: String?): List<Cookie> {
    if (cookieHeader.isNullOrBlank()) return emptyList()
    return cookieHeader.split(';')
      .mapNotNull { part ->
        val trimmed = part.trim()
        if (trimmed.isEmpty()) return@mapNotNull null
        val separator = trimmed.indexOf('=')
        if (separator <= 0) return@mapNotNull null
        val name = trimmed.substring(0, separator).trim()
        val value = trimmed.substring(separator + 1).trim()
        if (name.isEmpty() || name.any { it == '\t' || it == '\n' || it == '\r' }) return@mapNotNull null
        Cookie(name, value.replace("\t", "").replace("\n", "").replace("\r", ""))
      }
      .distinctBy { it.name }
  }

  /**
   * The file yt-dlp reads. Each line is domain, includeSubdomains, path, secure, expiry, name, value;
   * expiry 0 is a session cookie, which is what the browser header gives us.
   */
  fun serialize(host: String, cookies: List<Cookie>, secure: Boolean, savedAt: Long = System.currentTimeMillis()): String {
    val cleanHost = host.lowercase(Locale.US).trim('.')
    val builder = StringBuilder()
    builder.append(HEADER).append('\n')
    builder.append(SAVED_PREFIX).append(savedAt).append('\n')
    val secureFlag = if (secure) "TRUE" else "FALSE"
    for (cookie in cookies) {
      builder.append(cleanHost).append('\t')
        .append("FALSE").append('\t')
        .append('/').append('\t')
        .append(secureFlag).append('\t')
        .append(0).append('\t')
        .append(sanitize(cookie.name)).append('\t')
        .append(sanitize(cookie.value)).append('\n')
    }
    return builder.toString()
  }

  /** A field that carries a tab or a newline would break the line layout of the file. */
  private fun sanitize(field: String): String =
    field.replace("\t", "").replace("\n", "").replace("\r", "")

  /** How many cookies a file holds. */
  fun count(text: String): Int =
    text.lineSequence().count { line ->
      line.isNotBlank() && !line.startsWith("#") && line.split('\t').size >= 7
    }

  fun savedAt(text: String): Long? =
    text.lineSequence().firstOrNull { it.startsWith(SAVED_PREFIX) }
      ?.removePrefix(SAVED_PREFIX)?.trim()?.toLongOrNull()

  fun isStale(text: String, now: Long, maxAgeDays: Long = 30L): Boolean {
    val saved = savedAt(text) ?: return true
    return now - saved > maxAgeDays * 24L * 60L * 60L * 1000L
  }

  /**
   * The hosts a link may use cookies from, closest first: the host itself, then each parent domain
   * down to two labels (www.x.com, x.com).
   */
  fun candidateHosts(host: String): List<String> {
    val clean = host.lowercase(Locale.US).trim('.')
    if (clean.isEmpty()) return emptyList()
    val labels = clean.split('.').filter { it.isNotEmpty() }
    if (labels.size <= 2) return listOf(clean)
    val candidates = ArrayList<String>(labels.size - 1)
    for (start in 0 until labels.size - 1) {
      candidates.add(labels.subList(start, labels.size).joinToString("."))
    }
    return candidates
  }
}
