package com.loadz.engine.pinterest

import com.loadz.core.AppError
import com.loadz.core.ErrorCode
import com.loadz.domain.format.FormatSelectionRules
import com.loadz.domain.format.ResolvedFormatSelection
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.ContainerPreference
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.QualityPreset

object PinterestFormatSelector {

  fun selectBestPlayable(
    mediaInfo: MediaInfoResult,
    preset: QualityPreset = QualityPreset.BEST_AVAILABLE,
    preferredContainer: ContainerPreference = ContainerPreference.MP4,
    audioOutputFormat: AudioOutputFormat = AudioOutputFormat.M4A,
    expectsAudio: Boolean = true,
  ): ResolvedFormatSelection {
    if (expectsAudio && !FormatSelectionRules.hasAnyAudioSource(mediaInfo)) {
      throw AppError(
        ErrorCode.SOURCE_NO_AUDIO,
        "Source does not provide an available audio track",
      )
    }

    return FormatSelectionRules.resolvePreset(
      mediaInfo = mediaInfo,
      preset = preset,
      preferredContainer = preferredContainer,
      audioOutputFormat = audioOutputFormat,
      includeAudioWithVideo = expectsAudio,
    ) ?: throw AppError(
      if (expectsAudio && FormatSelectionRules.hasVideoFormats(mediaInfo)) {
        ErrorCode.SOURCE_NO_AUDIO
      } else {
        ErrorCode.NO_SUITABLE_FORMAT
      },
      "No playable format available for Pinterest pin",
    )
  }
}
