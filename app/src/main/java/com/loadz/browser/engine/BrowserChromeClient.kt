package com.loadz.browser.engine

import android.net.Uri
import android.os.Message
import android.webkit.ValueCallback
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import com.loadz.browser.domain.BrowserUrlPolicy

class BrowserChromeClient(
  private val onProgressChangedCallback: (Int) -> Unit,
  private val onTitleChangedCallback: (String?) -> Unit,
  private val onOpenNewTabRequested: (String) -> Unit,
  private val onFileChooserRequested: (ValueCallback<Array<Uri>>, FileChooserParams?) -> Boolean,
  private val onShowFullscreenCallback: (View, CustomViewCallback) -> Unit = { _, _ -> },
  private val onHideFullscreenCallback: () -> Unit = {},
) : WebChromeClient() {

  /** A page video going full screen: the screen shows the view and keeps the callback to leave. */
  override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
    if (view == null || callback == null) return
    onShowFullscreenCallback(view, callback)
  }

  override fun onHideCustomView() {
    onHideFullscreenCallback()
  }

  override fun onProgressChanged(view: WebView?, newProgress: Int) {
    super.onProgressChanged(view, newProgress)
    onProgressChangedCallback(newProgress.coerceIn(0, 100))
  }

  override fun onReceivedTitle(view: WebView?, title: String?) {
    super.onReceivedTitle(view, title)
    onTitleChangedCallback(title)
  }

  override fun onCreateWindow(
    view: WebView?,
    isDialog: Boolean,
    isUserGesture: Boolean,
    resultMsg: Message?,
  ): Boolean {
    // Only consider user-initiated popup navigation; open safe HTTP/HTTPS links in a new managed tab
    if (!isUserGesture) return false
    val hitTestResult = view?.hitTestResult
    val extraUrl = hitTestResult?.extra
    if (!extraUrl.isNullOrBlank() && BrowserUrlPolicy.isHttpOrHttps(extraUrl)) {
      onOpenNewTabRequested(extraUrl)
      return false
    }
    return false
  }

  override fun onShowFileChooser(
    webView: WebView?,
    filePathCallback: ValueCallback<Array<Uri>>?,
    fileChooserParams: FileChooserParams?,
  ): Boolean {
    if (filePathCallback == null) return false
    return onFileChooserRequested(filePathCallback, fileChooserParams)
  }
}
