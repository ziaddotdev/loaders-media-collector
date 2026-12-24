package com.loadz.browser.domain.usecase

import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.model.MediaInfoResult
import kotlinx.coroutines.CancellationException

class AnalyzeCurrentPageUseCase(
  private val downloadEngine: DownloadEngine,
  private val diagnosticsLog: DiagnosticsLog,
) {
  suspend operator fun invoke(url: String?): Result<MediaInfoResult> {
    val cleanUrl = url?.trim().orEmpty()
    if (!BrowserUrlPolicy.isHttpOrHttps(cleanUrl)) {
      return Result.failure(AppError(ErrorCode.INVALID_URL))
    }

    val safeLogHost = BrowserUrlPolicy.extractHost(cleanUrl) ?: "unknown"
    diagnosticsLog.log("Browser", "Analyzing media from page host=$safeLogHost")

    return try {
      val media = downloadEngine.extractMedia(cleanUrl)
      Result.success(media)
    } catch (c: CancellationException) {
      throw c
    } catch (t: Throwable) {
      val appError = AppError.fromEngineThrowable(t)
      diagnosticsLog.log("Browser", "Media analysis failed [${appError.code}]: ${appError.technicalDetail}")
      Result.failure(appError)
    }
  }
}
