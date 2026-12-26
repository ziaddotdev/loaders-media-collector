package com.loadz.browser.engine

import android.webkit.WebView

/**
 * The live WebViews, kept outside the browser screen.
 *
 * A WebView is expensive and carries everything the user was doing: the page, its history, its
 * scroll position and any form they filled in. Holding the pool in the screen meant every trip to
 * another tab of the app destroyed them all and the page started over, so the pool lives here for
 * as long as the app does. A tab that is closed or evicted is destroyed by the screen that owns it.
 */
object BrowserWebViewPool {

  private val views = LinkedHashMap<String, WebView>()

  operator fun get(tabId: String): WebView? = views[tabId]

  operator fun set(tabId: String, view: WebView) {
    val previous = views.put(tabId, view)
    if (previous != null && previous !== view) {
      BrowserWebViewFactory.destroyWebView(previous)
    }
  }

  fun remove(tabId: String): WebView? = views.remove(tabId)

  val values: Collection<WebView>
    get() = views.values.toList()

  fun clear() {
    views.values.forEach { BrowserWebViewFactory.destroyWebView(it) }
    views.clear()
  }
}
