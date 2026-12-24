package com.loadz.browser.engine

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.loadz.domain.model.BrowserSettings

object BrowserWebViewFactory {

  const val PRIVATE_PROFILE_NAME = "LOADERS_PRIVATE_SESSION"

  fun isMultiProfileSupported(): Boolean {
    return runCatching {
      WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    }.getOrDefault(false)
  }

  @SuppressLint("SetJavaScriptEnabled")
  fun createWebView(
    context: Context,
    settings: BrowserSettings,
    isDarkTheme: Boolean,
    isIncognito: Boolean,
  ): WebView {
    val webView = WebView(context)
    webView.layoutParams = ViewGroup.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.MATCH_PARENT,
    )

    runCatching {
      webView.removeJavascriptInterface("searchBoxJavaBridge_")
      webView.removeJavascriptInterface("accessibility")
      webView.removeJavascriptInterface("accessibilityTraversal")
    }

    if (isIncognito && isMultiProfileSupported()) {
      runCatching {
        ProfileStore.getInstance().getOrCreateProfile(PRIVATE_PROFILE_NAME)
        WebViewCompat.setProfile(webView, PRIVATE_PROFILE_NAME)
      }
    }

    applySettings(webView, settings, isDarkTheme, isIncognito)
    return webView
  }

  @SuppressLint("SetJavaScriptEnabled")
  fun applySettings(
    webView: WebView,
    settings: BrowserSettings,
    isDarkTheme: Boolean,
    isIncognito: Boolean,
  ) {
    val ws = webView.settings
    ws.javaScriptEnabled = settings.javaScriptEnabled
    ws.domStorageEnabled = !isIncognito || isMultiProfileSupported()
    ws.databaseEnabled = !isIncognito || isMultiProfileSupported()
    ws.useWideViewPort = true
    ws.loadWithOverviewMode = true
    ws.builtInZoomControls = true
    ws.displayZoomControls = false
    ws.setSupportZoom(true)
    ws.mediaPlaybackRequiresUserGesture = true

    // Strict security defaults: block local file/content access and mixed content
    ws.allowFileAccess = false
    ws.allowContentAccess = false
    @Suppress("DEPRECATION")
    ws.allowFileAccessFromFileURLs = false
    @Suppress("DEPRECATION")
    ws.allowUniversalAccessFromFileURLs = false
    ws.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

    // Controlled window handling; never allow unprompted JS popups
    ws.setSupportMultipleWindows(true)
    ws.javaScriptCanOpenWindowsAutomatically = false

    // Do not persist form autofill data
    @Suppress("DEPRECATION")
    ws.saveFormData = false

    // Cookies policy (isolated profile cookie manager when multi-profile is active)
    runCatching {
      val cookieManager = if (isIncognito && isMultiProfileSupported()) {
        ProfileStore.getInstance().getOrCreateProfile(PRIVATE_PROFILE_NAME).cookieManager
      } else {
        CookieManager.getInstance()
      }
      cookieManager.setAcceptCookie(settings.cookiesEnabled)
      cookieManager.setAcceptThirdPartyCookies(webView, false)
    }

    if (runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE) }.getOrDefault(false)) {
      runCatching { WebSettingsCompat.setSafeBrowsingEnabled(ws, settings.safeBrowsingEnabled) }
    }

    if (runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING) }.getOrDefault(false)) {
      runCatching { WebSettingsCompat.setAlgorithmicDarkeningAllowed(ws, isDarkTheme) }
    }
  }

  /**
   * Clears private profile browsing data ONLY if multi-profile isolation is active.
   * Normal browsing cookies and site data are never touched here.
   */
  fun cleanupPrivateProfileIfSupported() {
    if (!isMultiProfileSupported()) return
    runCatching {
      val store = ProfileStore.getInstance()
      val profile = store.getProfile(PRIVATE_PROFILE_NAME)
      if (profile != null) {
        profile.cookieManager.removeAllCookies(null)
        profile.webStorage.deleteAllData()
        store.deleteProfile(PRIVATE_PROFILE_NAME)
      }
    }
  }

  /**
   * Explicitly clears normal browsing cookies & site storage when requested by the user in Settings.
   */
  fun clearAllSiteData(context: Context) {
    runCatching {
      CookieManager.getInstance().removeAllCookies(null)
      CookieManager.getInstance().flush()
    }
    runCatching {
      WebStorage.getInstance().deleteAllData()
    }
    runCatching {
      WebView(context.applicationContext).apply {
        clearCache(true)
        clearHistory()
        destroy()
      }
    }
  }

  fun destroyWebView(webView: WebView?) {
    if (webView == null) return
    runCatching {
      webView.stopLoading()
      webView.webChromeClient = null
      webView.setDownloadListener(null)
      (webView.parent as? android.view.ViewGroup)?.removeView(webView)
      webView.removeAllViews()
      webView.destroy()
    }
  }
}
