package com.loadz.domain.media

import com.loadz.domain.model.AudioBitratePreset
import com.loadz.domain.model.AudioChannelMode
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.AudioSampleRate
import java.io.File

data class AudioConversionOptions(
  val targetFormat: AudioOutputFormat = AudioOutputFormat.M4A,
  val bitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
  val sampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
  val channelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
) {
  val requiresReencode: Boolean
    get() = bitratePreset != AudioBitratePreset.ORIGINAL ||
      sampleRate != AudioSampleRate.ORIGINAL ||
      channelMode != AudioChannelMode.ORIGINAL
}

data class MediaInspectionResult(
  val isValid: Boolean,
  val hasVideoTrack: Boolean,
  val hasAudioTrack: Boolean,
  val durationMillis: Long?,
  val mimeType: String?,
  val width: Int?,
  val height: Int?,
  val detail: String? = null,
  val audioCodec: String? = null,
  val audioBitrateKbps: Int? = null,
  val sampleRateHz: Int? = null,
  val audioChannels: Int? = null,
  val videoCodec: String? = null,
  val pixelFormat: String? = null,
  val containerFormat: String? = null,
)

interface MediaMerger {
  suspend fun merge(videoFile: File, audioFile: File, outputFile: File): Result<File>
  suspend fun extractAudio(sourceFile: File, outputFile: File): Result<File>
  suspend fun extractAudio(
    sourceFile: File,
    outputFile: File,
    options: AudioConversionOptions,
  ): Result<File> = extractAudio(sourceFile, outputFile)

  suspend fun supportedAudioOutputFormats(): Set<AudioOutputFormat> =
    setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A)

  suspend fun inspect(file: File): MediaInspectionResult

  suspend fun isWhatsAppCompatibleVideo(file: File): Boolean = true

  suspend fun ensureWhatsAppCompatibleMp4(
    sourceFile: File,
    outputFile: File,
    expectsAudio: Boolean = true,
  ): Result<File> = Result.success(sourceFile)

  suspend fun cleanupTemporaryFiles(taskTempDir: File)
}
