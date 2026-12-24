package com.loadz.core

import android.net.Uri
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale

/**
 * Central network, URL, and filesystem confinement guards to prevent SSRF against
 * local/private addresses, untrusted update redirects, and path traversal.
 */
object SafeNetworkGuard {

  private val BLOCKED_HOSTNAMES = setOf(
    "localhost",
    "localhost.localdomain",
    "ip6-localhost",
    "ip6-loopback",
    "0.0.0.0",
    "127.0.0.1",
    "::1",
    "metadata.google.internal",
  )

  private val BLOCKED_HOST_SUFFIXES = listOf(
    ".local",
    ".internal",
    ".localhost",
    ".localdomain",
    ".home.arpa",
  )

  private val TRUSTED_UPDATE_HOSTS = setOf(
    "github.com",
    "api.github.com",
    "raw.githubusercontent.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com",
    "github-releases.githubusercontent.com",
  )

  private val GITHUB_RELEASE_S3_REGEX =
    Regex("""^github-production-release-asset-[a-z0-9]+\.s3(?:\.[a-z0-9-]+)?\.amazonaws\.com$""")

  fun isTrustedUpdateHost(host: String?): Boolean {
    val clean = host?.trim()?.lowercase(Locale.US)?.trimEnd('.') ?: return false
    if (clean.isEmpty() || !isAllowedExternalHostString(clean)) return false
    if (clean in TRUSTED_UPDATE_HOSTS) return true
    if (clean.endsWith(".githubusercontent.com") && clean.length > ".githubusercontent.com".length) {
      return !clean.contains("..") && !clean.startsWith(".")
    }
    return GITHUB_RELEASE_S3_REGEX.matches(clean)
  }

  fun isPublicRoutableAddress(address: InetAddress): Boolean {
    if (address.isAnyLocalAddress ||
      address.isLoopbackAddress ||
      address.isLinkLocalAddress ||
      address.isSiteLocalAddress ||
      address.isMulticastAddress
    ) {
      return false
    }

    val bytes = address.address
    if (bytes.size == 4) {
      val b0 = bytes[0].toInt() and 0xFF
      val b1 = bytes[1].toInt() and 0xFF
      // Block 0.0.0.0/8 ("this network"), 100.64.0.0/10 (carrier-grade NAT), 198.18.0.0/15 (benchmark)
      if (b0 == 0) return false
      if (b0 == 100 && b1 in 64..127) return false
      if (b0 == 198 && (b1 == 18 || b1 == 19)) return false
      if (b0 >= 224) return false
    } else if (address is Inet6Address && bytes.size == 16) {
      val firstByte = bytes[0].toInt() and 0xFF
      // Unique local addresses (fc00::/7)
      if ((firstByte and 0xFE) == 0xFC) return false
    }

    return true
  }

  fun isAllowedExternalHostString(host: String?): Boolean {
    val clean = host?.trim()?.lowercase(Locale.US)?.trim('[', ']') ?: return false
    if (clean.isEmpty()) return false
    if (clean in BLOCKED_HOSTNAMES) return false
    if (BLOCKED_HOST_SUFFIXES.any { clean.endsWith(it) }) return false

    // Any numeric IPv4 literal or colon-bearing (IPv6/malformed) host must resolve cleanly to a public IP
    if (isNumericIpLiteral(clean)) {
      val ipLiteral = runCatching { InetAddress.getByName(clean) }.getOrNull() ?: return false
      return isPublicRoutableAddress(ipLiteral)
    }
    return true
  }

  fun isSafePublicHttpUrl(url: String?, requireHttps: Boolean = false): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
    if (requireHttps && scheme != "https") return false
    if (!requireHttps && scheme != "http" && scheme != "https") return false
    return isAllowedExternalHostString(uri.host)
  }

  fun isTrustedOfficialUpdateUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
    if (scheme != "https") return false
    return isTrustedUpdateHost(uri.host)
  }

  fun isTrustedOfficialUpdateHttpUrl(httpUrl: HttpUrl): Boolean {
    return httpUrl.isHttps && isTrustedUpdateHost(httpUrl.host)
  }

  /**
   * DNS resolver that rejects any hostname resolving to loopback, site-local,
   * link-local (cloud metadata), or private/multicast IP addresses.
   */
  val publicOnlyDns: Dns = object : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
      if (!isAllowedExternalHostString(hostname)) {
        throw IOException("Blocked access to restricted host: $hostname")
      }
      val resolved = Dns.SYSTEM.lookup(hostname)
      val safe = resolved.filter { isPublicRoutableAddress(it) }
      if (safe.isEmpty()) {
        throw IOException("Blocked connection to private or loopback IP address for $hostname")
      }
      return safe
    }
  }

  /**
   * OkHttp network/application interceptor verifying the target URL before request execution.
   */
  fun createUrlGuardInterceptor(
    requireHttps: Boolean = false,
    trustedHostsOnly: Boolean = false,
  ): Interceptor = Interceptor { chain ->
    val req = chain.request()
    val url = req.url
    if (trustedHostsOnly) {
      if (!isTrustedOfficialUpdateHttpUrl(url)) {
        throw IOException("Blocked untrusted update host: ${url.host}")
      }
    } else {
      if (requireHttps && !url.isHttps) {
        throw IOException("Cleartext HTTP is blocked for this transfer")
      }
      if (!isAllowedExternalHostString(url.host)) {
        throw IOException("Blocked restricted destination host: ${url.host}")
      }
    }
    chain.proceed(req)
  }

  fun sanitizeSinglePathSegment(raw: String): String {
    val clean = raw.trim().replace(Regex("""[^a-zA-Z0-9._-]"""), "")
    require(clean.isNotEmpty() && clean != "." && clean != ".." && !clean.contains("..")) {
      "Invalid path segment"
    }
    return clean
  }

  fun resolveConfinedChild(baseDir: File, segment: String): File {
    val safeSegment = sanitizeSinglePathSegment(segment)
    val baseCanonical = baseDir.canonicalFile
    val targetCanonical = File(baseCanonical, safeSegment).canonicalFile
    require(isPathConfined(baseCanonical, targetCanonical)) {
      "Path escapes base directory"
    }
    return targetCanonical
  }

  fun isPathConfined(baseDir: File, targetFile: File): Boolean {
    val basePath = baseDir.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar
    val targetPath = targetFile.canonicalPath
    return targetPath.startsWith(basePath)
  }

  private fun isNumericIpLiteral(host: String): Boolean {
    if (':' in host) return true
    return IPV4_LITERAL_REGEX.matches(host)
  }

  private val IPV4_LITERAL_REGEX = Regex("""^(\d{1,3}\.){3}\d{1,3}$""")
}
