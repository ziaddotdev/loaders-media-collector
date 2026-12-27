package com.loadz.engine.routing

import com.loadz.domain.model.DownloadProgressEvent
import com.loadz.domain.model.DownloadRequest
import com.loadz.domain.model.MediaInfoResult

enum class PlatformType {
  YOUTUBE,
  PINTEREST,
  GENERIC,
}

interface PlatformDownloadProvider {
  val providerKey: String
  val platformType: PlatformType

  fun supports(url: String): Boolean

  suspend fun extractMedia(url: String, forceRefresh: Boolean = false): MediaInfoResult

  fun invalidateCache(url: String) {}

  suspend fun startDownload(
    request: DownloadRequest,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String>

  suspend fun resume(
    request: DownloadRequest,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String>

  suspend fun pause(taskId: String): Boolean

  suspend fun cancel(taskId: String): Boolean
}
