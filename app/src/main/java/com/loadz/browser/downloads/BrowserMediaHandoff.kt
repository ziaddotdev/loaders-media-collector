package com.loadz.browser.downloads

import com.loadz.domain.format.ResolvedFormatSelection
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.QualityPreset
import com.loadz.download.DownloadQueueManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BrowserMediaHandoff(
  private val queueManager: DownloadQueueManager,
  private val mediaMerger: MediaMerger,
) {
  suspend fun supportedAudioOutputFormats(): Set<AudioOutputFormat> = withContext(Dispatchers.IO) {
    runCatching { mediaMerger.supportedAudioOutputFormats() }
      .getOrDefault(setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A))
  }

  suspend fun enqueueMediaDownload(
    mediaInfo: MediaInfoResult,
    selection: ResolvedFormatSelection,
    preset: QualityPreset,
  ): Result<String> {
    return queueManager.enqueueDownload(
      mediaInfo = mediaInfo,
      selection = selection,
      preset = preset,
    )
  }
}
