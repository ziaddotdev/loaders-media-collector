package com.loadz.browser.engine

import android.webkit.WebView

/**
 * Holds one live [WebView] per browser tab outside the Compose tree.
 *
 * The pool is owned by the Activity's composition, not by the browser destination, so moving
 * between screens (Home, Downloads, Settings, History, Bookmarks) no longer destroys the
 * WebViews and forces the page to reload when the browser comes back.
 *
 * A WebView is only destroyed when its tab is closed, when it is replaced, or when the owning
 * Activity goes away, which is what keeps the Activity context from leaking.
 *
 * All members must be called on the main thread; every call site is either composition or a
 * main-dispatcher coroutine.
 */
class BrowserWebViewPool {

  private val webViews = LinkedHashMap<String, WebView>()

  fun get(tabId: String): WebView? = webViews[tabId]

  fun put(tabId: String, webView: WebView) {
    val previous = webViews.put(tabId, webView)
    if (previous != null && previous !== webView) {
      BrowserWebViewFactory.destroyWebView(previous)
    }
  }

  fun destroy(tabId: String) {
    BrowserWebViewFactory.destroyWebView(webViews.remove(tabId))
  }

  /** Drops any WebView whose tab no longer exists, so closed tabs do not stay in memory. */
  fun retainOnly(tabIds: Set<String>) {
    if (webViews.isEmpty()) return
    webViews.keys.filterNot { it in tabIds }.forEach { destroy(it) }
  }

  fun destroyAll() {
    if (webViews.isEmpty()) return
    webViews.values.forEach { BrowserWebViewFactory.destroyWebView(it) }
    webViews.clear()
  }
}
