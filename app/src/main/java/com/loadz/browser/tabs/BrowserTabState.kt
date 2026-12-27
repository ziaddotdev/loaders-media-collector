package com.loadz.browser.tabs

data class BrowserTabState(
  val id: String,
  val url: String? = null,
  val title: String? = null,
  val isLoading: Boolean = false,
  val progress: Int = 0,
  val isIncognito: Boolean = false,
  val canGoBack: Boolean = false,
  val canGoForward: Boolean = false,
  val isMediaDetected: Boolean = false,
  val errorDescription: String? = null,
  val sslErrorHost: String? = null,
  val rendererCrashed: Boolean = false,
  /** The content policy refused this page. Set before any load, so nothing was fetched. */
  val contentBlocked: Boolean = false,
  val blockedHost: String? = null,
)
