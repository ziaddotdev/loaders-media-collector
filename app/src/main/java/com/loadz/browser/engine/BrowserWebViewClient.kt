package com.loadz.browser.engine

import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.core.SafeNetworkGuard
import com.loadz.domain.model.ExternalLinkPolicy
import com.loadz.engine.policy.ContentPolicy
import com.loadz.engine.policy.ContentRefusal
import java.util.Locale

class BrowserWebViewClient(
  private val externalLinkPolicyProvider: () -> ExternalLinkPolicy,
  private val onPageStartedCallback: (url: String) -> Unit,
  private val onPageFinishedCallback: (url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
  private val onHistoryUpdatedCallback: (url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
  private val onExternalSchemeRequested: (url: String, scheme: String) -> Unit,
  private val onBlockedSchemeCallback: (scheme: String) -> Unit,
  private val onSslErrorCallback: (host: String) -> Unit,
  private val onPageErrorCallback: (description: String) -> Unit,
  private val onRenderProcessGoneCallback: (didCrash: Boolean) -> Unit,
  private val onPageCookiesCallback: (url: String, cookieHeader: String?, userAgent: String?) -> Unit = { _, _, _ -> },
  private val contentPolicy: ContentPolicy = ContentPolicy.default(),
  private val onContentBlockedCallback: (ContentRefusal) -> Unit = {},
) : WebViewClient() {

  override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
    val uri = request?.url ?: return false
    val url = uri.toString()
    val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()

    if (scheme == "http" || scheme == "https") {
      // Before anything is fetched. This is also the redirect path: WebView reports the redirect
      // target here first, so a redirect from an allowed host to a blocked one stops at this line
      // and the blocked host is never requested.
      contentPolicy.refusal(url)?.let { refusal ->
        onContentBlockedCallback(refusal)
        return true
      }
      if (!SafeNetworkGuard.isSafePublicHttpUrl(url)) {
        onBlockedSchemeCallback(uri.host ?: scheme)
        return true
      }
      return false
    }

    if (BrowserUrlPolicy.isBlockedDangerousScheme(url) || scheme.isBlank()) {
      onBlockedSchemeCallback(scheme.ifBlank { "unknown" })
      return true
    }

    // External schemes (mailto:, tel:, intent:, market:, etc.): never launch silently
    when (externalLinkPolicyProvider()) {
      ExternalLinkPolicy.BLOCK -> {
        onBlockedSchemeCallback(scheme)
      }
      ExternalLinkPolicy.ASK -> {
        onExternalSchemeRequested(url, scheme)
      }
    }
    return true
  }

  override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
    super.onPageStarted(view, url, favicon)
    if (!url.isNullOrBlank() && BrowserUrlPolicy.isHttpOrHttps(url)) {
      onPageStartedCallback(url)
    }
  }

  override fun onPageFinished(view: WebView?, url: String?) {
    super.onPageFinished(view, url)
    val safeUrl = url?.takeIf { BrowserUrlPolicy.isHttpOrHttps(it) } ?: return
    // The page the user is on is the page whose cookies are worth keeping: after a sign-in this is
    // what makes the downloader see the same session the browser does.
    runCatching {
      val cookieHeader = android.webkit.CookieManager.getInstance().getCookie(safeUrl)
      onPageCookiesCallback(safeUrl, cookieHeader, view?.settings?.userAgentString)
    }
    onPageFinishedCallback(
      safeUrl,
      view?.title,
      view?.canGoBack() == true,
      view?.canGoForward() == true,
    )
  }

  override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
    super.doUpdateVisitedHistory(view, url, isReload)
    val safeUrl = url?.takeIf { BrowserUrlPolicy.isHttpOrHttps(it) } ?: return
    onHistoryUpdatedCallback(
      safeUrl,
      view?.title,
      view?.canGoBack() == true,
      view?.canGoForward() == true,
    )
  }

  override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
    // Strictly cancel on any SSL error; never bypass certificate verification
    handler?.cancel()
    view?.stopLoading()
    val host = BrowserUrlPolicy.extractHost(error?.url) ?: error?.url ?: "unknown"
    onSslErrorCallback(host)
  }

  override fun onReceivedError(
    view: WebView?,
    request: WebResourceRequest?,
    error: WebResourceError?,
  ) {
    super.onReceivedError(view, request, error)
    if (request?.isForMainFrame == true) {
      val desc = error?.description?.toString()?.takeIf { it.isNotBlank() } ?: "Page failed to load"
      onPageErrorCallback(desc)
    }
  }

  override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
    val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      detail?.didCrash() == true
    } else {
      true
    }
    onRenderProcessGoneCallback(didCrash)
    return true
  }
}
