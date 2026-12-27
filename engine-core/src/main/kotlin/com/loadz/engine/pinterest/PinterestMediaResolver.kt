package com.loadz.engine.pinterest

import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.engine.UrlNormalizer
import com.loadz.engine.routing.PlatformRouter
import java.net.InetAddress
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class ResolvedPinterestUrl(
  val originalUrl: String,
  val canonicalUrl: String,
  val wasShortened: Boolean,
  val hops: Int,
)

class PinterestMediaResolver(
  private val diagnosticsLog: DiagnosticsLog,
  customHttpClient: OkHttpClient? = null,
) {

  private val redirectClient: OkHttpClient = (customHttpClient ?: OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(12, TimeUnit.SECONDS)
    .build())
    .newBuilder()
    .followRedirects(false)
    .followSslRedirects(false)
    .build()

  fun isSupportedPinterestUrl(url: String): Boolean = PlatformRouter.isPinterestUrl(url)

  suspend fun resolve(rawUrl: String): ResolvedPinterestUrl = withContext(Dispatchers.IO) {
    val normalized = UrlNormalizer.normalizeUrl(rawUrl)
      ?: throw AppError(ErrorCode.INVALID_URL, "Invalid Pinterest URL")
    val initialHost = PlatformRouter.extractHost(normalized)
      ?: throw AppError(ErrorCode.INVALID_URL, "Missing host in Pinterest URL")
    if (!PlatformRouter.isPinterestHost(initialHost)) {
      throw AppError(ErrorCode.UNSUPPORTED_SOURCE, "Not an official Pinterest host")
    }

    val upgraded = forceHttps(normalized)
    if (!isShortLinkUrl(upgraded)) {
      // A normal Pinterest link keeps the page the user pasted, but a pin goes to the engine in its
      // canonical /pin/<id>/ form so share parameters (n=, epik=, nic=) never reach yt-dlp.
      return@withContext ResolvedPinterestUrl(
        originalUrl = normalized,
        canonicalUrl = canonicalPinUrl(upgraded) ?: upgraded,
        wasShortened = false,
        hops = 0,
      )
    }

    var currentUrl = forceHttps(normalized)
    var hops = 0
    while (hops < MAX_REDIRECT_HOPS) {
      validateSafeRemoteHost(currentUrl)
      val request = Request.Builder()
        .url(currentUrl)
        .header("User-Agent", USER_AGENT)
        .get()
        .build()

      val nextLocation = redirectClient.newCall(request).execute().use { response ->
        if (response.isRedirect) {
          response.header("Location")
        } else if (response.isSuccessful) {
          val networkUrl = response.request.url.toString()
          if (PlatformRouter.isPinterestUrl(networkUrl)) null else {
            PinterestDiagnostics.logFailure(
              diagnosticsLog,
              PinterestErrorCode.PINTEREST_SHORTLINK_REDIRECT_FAILED,
              normalized,
              "non_pinterest_target",
            )
            throw AppError(ErrorCode.INVALID_URL)
          }
        } else {
          PinterestDiagnostics.logFailure(
            diagnosticsLog,
            PinterestErrorCode.PINTEREST_SHORTLINK_REDIRECT_FAILED,
            normalized,
            "http_${response.code}",
          )
          throw AppError(ErrorCode.EXTRACT_FAILED, "Short link resolution failed (${response.code})")
        }
      }

      if (nextLocation.isNullOrBlank()) {
        break
      }

      val resolvedUri = runCatching { URI(currentUrl).resolve(nextLocation) }.getOrNull()
        ?: run {
          PinterestDiagnostics.logFailure(
            diagnosticsLog,
            PinterestErrorCode.PINTEREST_SHORTLINK_REDIRECT_FAILED,
            normalized,
            "malformed_location",
          )
          throw AppError(ErrorCode.INVALID_URL, "Malformed Pinterest redirect location")
        }
      val scheme = resolvedUri.scheme?.lowercase(Locale.US)
      if (scheme != "https") {
        PinterestDiagnostics.logFailure(
          diagnosticsLog,
          PinterestErrorCode.PINTEREST_SHORTLINK_REDIRECT_FAILED,
          normalized,
          "non_https_redirect",
        )
        throw AppError(ErrorCode.INVALID_URL, "Non-HTTPS redirect blocked for Pinterest short link")
      }
      val nextUrl = resolvedUri.toString()
      val nextHost = PlatformRouter.extractHost(nextUrl)
        ?: throw AppError(ErrorCode.INVALID_URL, "Missing host in redirect target")
      validateSafeRemoteHost(nextUrl)

      currentUrl = nextUrl
      hops++

      if (!isShortLinkUrl(nextUrl)) {
        // pin.it now answers with a redirect to api.pinterest.com/url_shortener/<code>/redirect/,
        // and that hop is still a redirector, not the page. Stopping on it (the old condition: any
        // Pinterest host that is not pin.it) handed yt-dlp a url_shortener URL, which its Pinterest
        // extractor matched as a board ("url_shortener" as username, the code as board slug) and
        // answered with HTTP 404 from the board API.
        break
      }
    }

    val finalHost = PlatformRouter.extractHost(currentUrl)
    if (finalHost == null || !PlatformRouter.isPinterestHost(finalHost) || isShortLinkUrl(currentUrl)) {
      PinterestDiagnostics.logFailure(
        diagnosticsLog,
        PinterestErrorCode.PINTEREST_SHORTLINK_REDIRECT_FAILED,
        normalized,
        "unresolved_final_host",
      )
      throw AppError(ErrorCode.INVALID_URL, "Pinterest redirect did not resolve to an official pin page")
    }

    val canonical = canonicalPinUrl(currentUrl)
    if (canonical == null && isPinterestRootUrl(currentUrl)) {
      // Pinterest sends a short code it cannot match to its home page. Say that instead of handing
      // the engine a URL that can only fail with an extractor error.
      PinterestDiagnostics.logFailure(
        diagnosticsLog,
        PinterestErrorCode.PINTEREST_SHORTLINK_REDIRECT_FAILED,
        normalized,
        "short_link_landed_on_home",
      )
      throw AppError(ErrorCode.INVALID_URL, "Pinterest short link does not point to a pin")
    }

    diagnosticsLog.log("Pinterest", "Resolved short URL across $hops hop(s)")
    ResolvedPinterestUrl(
      originalUrl = normalized,
      canonicalUrl = canonical ?: currentUrl,
      wasShortened = true,
      hops = hops,
    )
  }

  /**
   * True for a URL that still has to be followed before it names a page: the pin.it short host, or the
   * api.pinterest.com/url_shortener/<code>/redirect/ hop that pin.it redirects to.
   */
  // Public so the app's unit tests can exercise it directly; not part of the engine's intended API.
  fun isShortLinkUrl(url: String): Boolean {
    val host = PlatformRouter.extractHost(url) ?: return false
    if (PlatformRouter.isPinterestShortHost(host)) return true
    if (!PlatformRouter.isPinterestHost(host)) return false
    return pathOf(url).startsWith(SHORTENER_PATH_PREFIX)
  }

  /** The canonical `https://www.pinterest.com/pin/<id>/` form, or null when the URL is not a pin. */
  // Public so the app's unit tests can exercise it directly; not part of the engine's intended API.
  fun canonicalPinUrl(url: String): String? {
    val host = PlatformRouter.extractHost(url) ?: return null
    if (!PlatformRouter.isPinterestHost(host)) return null
    val id = PIN_PATH_REGEX.find(pathOf(url))?.groupValues?.getOrNull(1) ?: return null
    return "https://www.pinterest.com/pin/$id/"
  }

  private fun isPinterestRootUrl(url: String): Boolean {
    val path = pathOf(url)
    return path.isEmpty() || path == "/"
  }

  private fun pathOf(url: String): String =
    runCatching { URI(url.trim()).path.orEmpty() }.getOrDefault("")


  private fun forceHttps(url: String): String {
    return if (url.startsWith("http://", ignoreCase = true)) {
      "https://" + url.substring(7)
    } else {
      url
    }
  }

  private fun validateSafeRemoteHost(url: String) {
    val host = PlatformRouter.extractHost(url)
      ?: throw AppError(ErrorCode.INVALID_URL, "Invalid remote host")
    if (host == "localhost" || host.endsWith(".local")) {
      throw AppError(ErrorCode.INVALID_URL, "Local hosts are not permitted")
    }
    if (host.firstOrNull()?.isDigit() == true || ':' in host) {
      val addresses = runCatching { InetAddress.getAllByName(host) }.getOrNull().orEmpty()
      if (addresses.any {
          it.isAnyLocalAddress || it.isLoopbackAddress || it.isSiteLocalAddress || it.isLinkLocalAddress
        }
      ) {
        throw AppError(ErrorCode.INVALID_URL, "Private network IP redirects are blocked")
      }
    }
  }

  companion object {
    private const val MAX_REDIRECT_HOPS = 5
    private const val SHORTENER_PATH_PREFIX = "/url_shortener/"

    /** Numeric pin ids only: that is the form the engine's Pinterest extractor accepts. */
    private val PIN_PATH_REGEX = Regex("""^/pin/(?:[\w-]+--)?(\d+)/?$""")
    private const val USER_AGENT =
      "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
  }
}
