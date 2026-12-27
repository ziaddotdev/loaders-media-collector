package com.loadz.domain.engine

import com.loadz.domain.model.DownloadProgressEvent
import com.loadz.domain.model.DownloadRequest
import com.loadz.domain.model.EngineInfo
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.PlaylistInfoResult
import kotlinx.coroutines.flow.Flow

interface DownloadEngine {
  suspend fun initialize(): EngineInfo
  suspend fun getEngineInfo(): EngineInfo
  suspend fun refreshYtDlpVersion(): String?
  fun getCachedYtDlpVersion(): String? = null
  suspend fun extractMedia(url: String): MediaInfoResult
  suspend fun extractMediaFresh(url: String): MediaInfoResult = extractMedia(url)
  suspend fun extractPlaylist(url: String): PlaylistInfoResult =
    PlaylistInfoResult(
      playlistId = "",
      title = "",
      sourceUrl = url,
      entries = emptyList(),
    )
  fun invalidateExtractCache(url: String) {}
  suspend fun listFormats(url: String): List<MediaFormatItem>
  suspend fun startDownload(
    request: DownloadRequest,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String>
  suspend fun pause(taskId: String): Boolean
  suspend fun resume(
    request: DownloadRequest,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String>
  suspend fun cancel(taskId: String): Boolean
  fun observeProgress(taskId: String): Flow<DownloadProgressEvent>
}
