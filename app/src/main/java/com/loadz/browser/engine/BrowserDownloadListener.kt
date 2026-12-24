package com.loadz.browser.engine

import android.webkit.DownloadListener
import android.webkit.URLUtil
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.core.Formatters

data class PendingDirectDownload(
  val url: String,
  val fileName: String,
  val mimeType: String,
  val contentLength: Long,
  val userAgent: String?,
)

class BrowserDownloadListener(
  private val onDirectDownloadPrompt: (PendingDirectDownload) -> Unit,
  private val onUnsupportedDownloadUrl: (String) -> Unit,
) : DownloadListener {

  override fun onDownloadStart(
    url: String?,
    userAgent: String?,
    contentDisposition: String?,
    mimetype: String?,
    contentLength: Long,
  ) {
    val cleanUrl = url?.trim().orEmpty()
    if (!BrowserUrlPolicy.isHttpOrHttps(cleanUrl)) {
      onUnsupportedDownloadUrl(cleanUrl)
      return
    }
    val guessed = runCatching {
      URLUtil.guessFileName(cleanUrl, contentDisposition, mimetype)
    }.getOrNull().orEmpty()
    val safeName = sanitizeDownloadedFileName(guessed)
    val cleanMime = mimetype?.trim()?.takeIf { it.isNotBlank() } ?: "application/octet-stream"

    onDirectDownloadPrompt(
      PendingDirectDownload(
        url = cleanUrl,
        fileName = safeName,
        mimeType = cleanMime,
        contentLength = contentLength,
        userAgent = userAgent,
      ),
    )
  }

  companion object {
    fun sanitizeDownloadedFileName(rawName: String): String {
      val baseOnly = rawName
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .replace("..", "")
        .trim('.', '_', ' ')
      if (baseOnly.isBlank()) return "download"
      val dotIdx = baseOnly.lastIndexOf('.')
      return if (dotIdx in 1 until baseOnly.lastIndex) {
        val stem = Formatters.sanitizeFileName(baseOnly.substring(0, dotIdx), fallback = "download")
        val ext = baseOnly.substring(dotIdx + 1)
          .replace(Regex("[^a-zA-Z0-9]"), "")
          .lowercase()
          .take(10)
        if (ext.isNotEmpty()) "$stem.$ext" else stem
      } else {
        Formatters.sanitizeFileName(baseOnly, fallback = "download")
      }
    }
  }
}
