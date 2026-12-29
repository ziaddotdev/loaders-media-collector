package com.loadz.domain.format

import com.loadz.core.AppError
import com.loadz.core.ErrorCode
import com.loadz.domain.model.AudioBitratePreset
import com.loadz.domain.model.AudioChannelMode
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.AudioSampleRate
import com.loadz.domain.model.ContainerPreference
import com.loadz.domain.model.FormatKind
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.QualityPreset
import java.util.Locale

data class ResolvedFormatSelection(
  val selectedFormatId: String,
  val videoFormatId: String?,
  val audioFormatId: String?,
  val container: String,
  val qualityLabel: String,
  val estimatedTotalBytes: Long?,
  val requiresMerge: Boolean,
  val isAudioOnly: Boolean,
  val expectsAudio: Boolean = true,
  val audioOutputFormat: AudioOutputFormat = AudioOutputFormat.M4A,
  val audioBitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
  val audioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
  val audioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
  val isLossyUpscale: Boolean = false,
  val isEstimatedSize: Boolean = false,
)

object FormatSelectionRules {

  private val NON_MEDIA_EXTENSIONS = setOf(
    "mhtml", "jpg", "jpeg", "webp", "png", "gif", "vtt", "srt", "ass", "lrc", "json", "txt",
  )
  private val AUDIO_ONLY_EXTENSIONS = setOf(
    "m4a", "mp3", "aac", "opus", "ogg", "oga", "flac", "wav", "weba", "mka",
  )
  private val VIDEO_CONTAINER_EXTENSIONS = setOf(
    "mp4", "m4v", "webm", "mkv", "mov", "3gp", "ts", "flv", "avi",
  )

  fun classifyFormat(
    vcodec: String?,
    acodec: String?,
    ext: String? = null,
    height: Int? = null,
    width: Int? = null,
    asr: Int? = null,
    abr: Int? = null,
    formatNote: String? = null,
  ): FormatKind? {
    val extLower = ext?.lowercase(Locale.US)?.trimStart('.').orEmpty()
    if (extLower in NON_MEDIA_EXTENSIONS || vcodec.equals("images", ignoreCase = true)) {
      return null
    }
    val hasExplicitVideo = !vcodec.isNullOrBlank() && !vcodec.equals("none", ignoreCase = true)
    val hasExplicitAudio = !acodec.isNullOrBlank() && !acodec.equals("none", ignoreCase = true)
    val videoExplicitlyNone = vcodec.equals("none", ignoreCase = true)
    val audioExplicitlyNone = acodec.equals("none", ignoreCase = true)

    when {
      hasExplicitVideo && hasExplicitAudio -> return FormatKind.VIDEO_WITH_AUDIO
      hasExplicitVideo && audioExplicitlyNone -> return FormatKind.VIDEO_ONLY
      videoExplicitlyNone && hasExplicitAudio -> return FormatKind.AUDIO_ONLY
      videoExplicitlyNone && audioExplicitlyNone -> return null
    }

    val noteLower = formatNote?.lowercase(Locale.US).orEmpty()
    val hasVideoDims = (height ?: 0) > 0 || (width ?: 0) > 0
    val hasAudioMetrics = (asr ?: 0) > 0 || (abr ?: 0) > 0

    if (extLower in AUDIO_ONLY_EXTENSIONS || "audio only" in noteLower) {
      return FormatKind.AUDIO_ONLY
    }
    if (videoExplicitlyNone) {
      // "vcodec: none" is the source saying this stream has no picture, so it is audio, even when it
      // publishes no bitrate and its note is only a quality level. Requiring one of those hints here
      // dropped Pinterest's V_HLSV3_MOBILE-audio1-1 and left the pin looking like a silent video.
      return FormatKind.AUDIO_ONLY
    }
    if (hasExplicitVideo) {
      return FormatKind.VIDEO_ONLY
    }
    if (hasExplicitAudio) {
      return if (hasVideoDims) FormatKind.VIDEO_WITH_AUDIO else FormatKind.AUDIO_ONLY
    }
    if (audioExplicitlyNone) {
      return if (hasVideoDims || extLower in VIDEO_CONTAINER_EXTENSIONS) FormatKind.VIDEO_ONLY else null
    }
    // Both vcodec and acodec omitted (common on HLS .m3u8, SoundCloud, TikTok, direct MP3/MP4 feeds)
    return when {
      hasVideoDims || extLower in VIDEO_CONTAINER_EXTENSIONS -> FormatKind.VIDEO_WITH_AUDIO
      hasAudioMetrics || "audio" in noteLower -> FormatKind.AUDIO_ONLY
      else -> null
    }
  }

  fun resolutionLabelFor(height: Int?, width: Int?, kind: FormatKind, formatNote: String?): String {
    if (kind == FormatKind.AUDIO_ONLY) {
      return formatNote?.takeIf { it.isNotBlank() } ?: "Audio"
    }
    if (height != null && height > 0) {
      return "${height}p"
    }
    if (width != null && width > 0) {
      return "${width}w"
    }
    return formatNote?.takeIf { it.isNotBlank() } ?: "Video"
  }

  fun hasAnyAudioSource(mediaInfo: MediaInfoResult): Boolean {
    return mediaInfo.formats.any {
      it.kind == FormatKind.AUDIO_ONLY || it.kind == FormatKind.VIDEO_WITH_AUDIO
    }
  }

  fun hasVideoFormats(mediaInfo: MediaInfoResult): Boolean {
    return mediaInfo.formats.any {
      it.kind == FormatKind.VIDEO_WITH_AUDIO || it.kind == FormatKind.VIDEO_ONLY
    }
  }

  fun estimateAudioBytes(durationSeconds: Long?, bitrateKbps: Double?): Long? {
    if (durationSeconds == null || durationSeconds <= 0L) return null
    if (bitrateKbps == null || bitrateKbps <= 0.0) return null
    return (durationSeconds.toDouble() * bitrateKbps * 1000.0 / 8.0).toLong().takeIf { it > 0L }
  }

  fun resolvePreset(
    mediaInfo: MediaInfoResult,
    preset: QualityPreset,
    preferredContainer: ContainerPreference,
    audioOutputFormat: AudioOutputFormat = AudioOutputFormat.M4A,
    includeAudioWithVideo: Boolean = true,
    audioBitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
    audioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
    audioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
    // When set, video streams taller than this are ignored. Audio streams are always kept.
    maxHeight: Int? = null,
  ): ResolvedFormatSelection? {
    val capped = applyHeightCap(mediaInfo, maxHeight)
    val formats = capped.formats
    if (formats.isEmpty()) return null

    return when (preset) {
      QualityPreset.AUDIO_ONLY -> resolveAudioOnlyPreset(
        formats = formats,
        preferredContainer = preferredContainer,
        audioOutputFormat = audioOutputFormat,
        audioBitratePreset = audioBitratePreset,
        audioSampleRate = audioSampleRate,
        audioChannelMode = audioChannelMode,
        durationSeconds = capped.durationSeconds,
      )

      QualityPreset.BEST_MP4 -> {
        val hasAudioOnly = formats.any { it.kind == FormatKind.AUDIO_ONLY }
        val eligibleMp4 = formats.filter { fmt ->
          fmt.ext.equals("mp4", ignoreCase = true) && (
            fmt.kind == FormatKind.VIDEO_WITH_AUDIO ||
              (fmt.kind == FormatKind.VIDEO_ONLY && (!includeAudioWithVideo || hasAudioOnly))
            )
        }
        val eligibleH264Mp4 = eligibleMp4.filter { isH264Codec(it.vcodec) || it.vcodec.isNullOrBlank() }
        val mp4Video = eligibleH264Mp4.maxWithOrNull(videoComparator)
          ?: eligibleMp4.maxWithOrNull(videoComparator)
        if (mp4Video != null) {
          resolveManualOrNull(
            mediaInfo = capped,
            chosen = mp4Video,
            preferredContainer = ContainerPreference.MP4,
            audioOutputFormat = audioOutputFormat,
            includeAudioWithVideo = includeAudioWithVideo,
            audioBitratePreset = audioBitratePreset,
            audioSampleRate = audioSampleRate,
            audioChannelMode = audioChannelMode,
          )
        } else {
          resolveBestAvailable(
            mediaInfo = capped,
            preferredContainer = ContainerPreference.MP4,
            audioOutputFormat = audioOutputFormat,
            includeAudioWithVideo = includeAudioWithVideo,
            audioBitratePreset = audioBitratePreset,
            audioSampleRate = audioSampleRate,
            audioChannelMode = audioChannelMode,
          )
        }
      }

      QualityPreset.BEST_AVAILABLE, QualityPreset.MANUAL -> {
        val effectiveContainer = if (preferredContainer == ContainerPreference.WEBM) {
          ContainerPreference.WEBM
        } else {
          ContainerPreference.MP4
        }
        resolveBestAvailable(
          mediaInfo = capped,
          preferredContainer = effectiveContainer,
          audioOutputFormat = audioOutputFormat,
          includeAudioWithVideo = includeAudioWithVideo,
          audioBitratePreset = audioBitratePreset,
          audioSampleRate = audioSampleRate,
          audioChannelMode = audioChannelMode,
        )
      }
    }
  }

  /**
   * Drops video streams taller than [maxHeight] while keeping every audio stream, so a capped
   * preset can still fall back to audio when a source has no small video. When the cap would leave
   * no video at all, the original media info is returned: a cap never makes a download impossible.
   */
  private fun applyHeightCap(mediaInfo: MediaInfoResult, maxHeight: Int?): MediaInfoResult {
    if (maxHeight == null || maxHeight <= 0) return mediaInfo
    val limited = mediaInfo.formats.filter { it.height == null || it.height <= maxHeight }
    val keepsVideo = limited.any {
      it.kind == FormatKind.VIDEO_WITH_AUDIO || it.kind == FormatKind.VIDEO_ONLY
    }
    if (limited.isEmpty() || !keepsVideo) return mediaInfo
    return mediaInfo.copy(formats = limited)
  }

  private fun resolveAudioOnlyPreset(
    formats: List<MediaFormatItem>,
    preferredContainer: ContainerPreference,
    audioOutputFormat: AudioOutputFormat,
    audioBitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
    audioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
    audioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
    durationSeconds: Long? = null,
  ): ResolvedFormatSelection? {
    val preferredExt = when {
      audioOutputFormat == AudioOutputFormat.MP3 -> "mp3"
      audioOutputFormat == AudioOutputFormat.OPUS -> "opus"
      preferredContainer == ContainerPreference.MP4 -> "m4a"
      else -> null
    }
    val bestAudio = pickBestAudio(formats, preferredExt = preferredExt)
      ?: formats.filter { it.kind == FormatKind.VIDEO_WITH_AUDIO }.maxWithOrNull(videoComparator)
      ?: return null

    return resolveAudioFormat(
      chosen = bestAudio,
      audioOutputFormat = audioOutputFormat,
      audioBitratePreset = audioBitratePreset,
      audioSampleRate = audioSampleRate,
      audioChannelMode = audioChannelMode,
      durationSeconds = durationSeconds,
    )
  }

  fun resolveManual(
    mediaInfo: MediaInfoResult,
    chosen: MediaFormatItem,
    preferredContainer: ContainerPreference,
    audioOutputFormat: AudioOutputFormat = AudioOutputFormat.M4A,
    includeAudioWithVideo: Boolean = true,
    audioBitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
    audioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
    audioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
  ): ResolvedFormatSelection {
    return resolveManualOrNull(
      mediaInfo = mediaInfo,
      chosen = chosen,
      preferredContainer = preferredContainer,
      audioOutputFormat = audioOutputFormat,
      includeAudioWithVideo = includeAudioWithVideo,
      audioBitratePreset = audioBitratePreset,
      audioSampleRate = audioSampleRate,
      audioChannelMode = audioChannelMode,
    ) ?: throw AppError(
      ErrorCode.SOURCE_NO_AUDIO,
      "No compatible audio stream found for video-only format ${chosen.formatId}",
    )
  }

  fun resolveManualOrNull(
    mediaInfo: MediaInfoResult,
    chosen: MediaFormatItem,
    preferredContainer: ContainerPreference,
    audioOutputFormat: AudioOutputFormat = AudioOutputFormat.M4A,
    includeAudioWithVideo: Boolean = true,
    audioBitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
    audioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
    audioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
  ): ResolvedFormatSelection? {
    return when (chosen.kind) {
      FormatKind.AUDIO_ONLY -> {
        resolveAudioFormat(
          chosen = chosen,
          audioOutputFormat = audioOutputFormat,
          includeBitrate = true,
          audioBitratePreset = audioBitratePreset,
          audioSampleRate = audioSampleRate,
          audioChannelMode = audioChannelMode,
          durationSeconds = mediaInfo.durationSeconds,
        )
      }

      FormatKind.VIDEO_WITH_AUDIO -> {
        val outContainer = when (preferredContainer) {
          ContainerPreference.MP4 -> "mp4"
          ContainerPreference.WEBM -> "webm"
          ContainerPreference.AUTO -> chosen.ext.ifBlank { "mp4" }
        }
        ResolvedFormatSelection(
          selectedFormatId = chosen.formatId,
          videoFormatId = chosen.formatId,
          audioFormatId = null,
          container = outContainer,
          qualityLabel = formatVideoLabel(chosen, outContainer),
          estimatedTotalBytes = chosen.estimatedBytes,
          requiresMerge = !outContainer.equals(chosen.ext, ignoreCase = true),
          isAudioOnly = false,
          expectsAudio = includeAudioWithVideo,
          audioOutputFormat = audioOutputFormat,
        )
      }

      FormatKind.VIDEO_ONLY -> {
        if (!includeAudioWithVideo) {
          val outContainer = when (preferredContainer) {
            ContainerPreference.MP4 -> "mp4"
            ContainerPreference.WEBM -> "webm"
            ContainerPreference.AUTO -> chosen.ext.ifBlank { "mp4" }
          }
          return ResolvedFormatSelection(
            selectedFormatId = chosen.formatId,
            videoFormatId = chosen.formatId,
            audioFormatId = null,
            container = outContainer,
            qualityLabel = formatVideoLabel(chosen, outContainer),
            estimatedTotalBytes = chosen.estimatedBytes,
            requiresMerge = !outContainer.equals(chosen.ext, ignoreCase = true),
            isAudioOnly = false,
            expectsAudio = false,
            audioOutputFormat = audioOutputFormat,
          )
        }

        val preferWebmAudio = preferredContainer == ContainerPreference.WEBM ||
          (preferredContainer == ContainerPreference.AUTO && chosen.ext.equals("webm", ignoreCase = true))
        val compatibleAudio = pickBestAudio(
          mediaInfo.formats,
          preferredExt = if (preferWebmAudio) "webm" else "m4a",
        ) ?: return null

        val outContainer = when (preferredContainer) {
          ContainerPreference.MP4 -> "mp4"
          ContainerPreference.WEBM -> "webm"
          ContainerPreference.AUTO -> if (chosen.ext.equals("webm", true) && compatibleAudio.ext.equals("webm", true)) "webm" else "mp4"
        }
        val combinedBytes = if (chosen.estimatedBytes != null && compatibleAudio.estimatedBytes != null) {
          chosen.estimatedBytes + compatibleAudio.estimatedBytes
        } else {
          chosen.estimatedBytes
        }
        ResolvedFormatSelection(
          selectedFormatId = "${chosen.formatId}+${compatibleAudio.formatId}",
          videoFormatId = chosen.formatId,
          audioFormatId = compatibleAudio.formatId,
          container = outContainer,
          qualityLabel = formatVideoLabel(chosen, outContainer),
          estimatedTotalBytes = combinedBytes,
          requiresMerge = true,
          isAudioOnly = false,
          expectsAudio = true,
          audioOutputFormat = audioOutputFormat,
        )
      }
    }
  }

  fun resolveAudioFormat(
    chosen: MediaFormatItem,
    audioOutputFormat: AudioOutputFormat,
    includeBitrate: Boolean = false,
    audioBitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
    audioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
    audioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
    durationSeconds: Long? = null,
  ): ResolvedFormatSelection {
    val rawExt = chosen.ext.lowercase(Locale.US).ifBlank { "m4a" }
    val forceReencode = audioBitratePreset != AudioBitratePreset.ORIGINAL ||
      audioSampleRate != AudioSampleRate.ORIGINAL ||
      audioChannelMode != AudioChannelMode.ORIGINAL

    val outContainer: String
    val needsExtractOrTranscode: Boolean

    when (audioOutputFormat) {
      AudioOutputFormat.MP3 -> {
        outContainer = "mp3"
        val alreadyPureMp3 = chosen.kind == FormatKind.AUDIO_ONLY && rawExt == "mp3" && !forceReencode
        needsExtractOrTranscode = !alreadyPureMp3
      }
      AudioOutputFormat.M4A -> {
        outContainer = "m4a"
        val alreadyPureM4a = chosen.kind == FormatKind.AUDIO_ONLY && rawExt == "m4a" && !forceReencode
        needsExtractOrTranscode = !alreadyPureM4a
      }
      AudioOutputFormat.OPUS -> {
        outContainer = "opus"
        val alreadyPureOpus = chosen.kind == FormatKind.AUDIO_ONLY &&
          (rawExt == "opus" || rawExt == "ogg") && !forceReencode
        needsExtractOrTranscode = !alreadyPureOpus
      }
    }

    val sourceAbr = chosen.abrKbps ?: chosen.tbrKbps?.takeIf { chosen.kind == FormatKind.AUDIO_ONLY }
    val targetKbps = audioBitratePreset.kbps
    val isLossyUpscale = targetKbps != null && sourceAbr != null && targetKbps.toDouble() > (sourceAbr + 8.0)

    val computedBytes = when {
      targetKbps != null -> estimateAudioBytes(durationSeconds, targetKbps.toDouble()) ?: chosen.estimatedBytes
      chosen.estimatedBytes != null -> chosen.estimatedBytes
      else -> estimateAudioBytes(durationSeconds, sourceAbr)
    }
    val isEstimated = (targetKbps != null && durationSeconds != null && durationSeconds > 0L) ||
      (chosen.estimatedBytes == null && computedBytes != null)

    val labelParts = mutableListOf(outContainer.uppercase(Locale.US))
    if (targetKbps != null) {
      labelParts += "$targetKbps kbps"
    } else if (includeBitrate && sourceAbr != null && sourceAbr > 0) {
      labelParts += "${sourceAbr.toInt()} kbps"
    }
    audioSampleRate.hz?.let { hz ->
      val khz = if (hz % 1000 == 0) "${hz / 1000} kHz" else "${hz / 1000.0} kHz"
      labelParts += khz
    }

    return ResolvedFormatSelection(
      selectedFormatId = chosen.formatId,
      videoFormatId = null,
      audioFormatId = chosen.formatId,
      container = outContainer,
      qualityLabel = labelParts.joinToString(" · "),
      estimatedTotalBytes = computedBytes,
      requiresMerge = needsExtractOrTranscode,
      isAudioOnly = true,
      expectsAudio = true,
      audioOutputFormat = audioOutputFormat,
      audioBitratePreset = audioBitratePreset,
      audioSampleRate = audioSampleRate,
      audioChannelMode = audioChannelMode,
      isLossyUpscale = isLossyUpscale,
      isEstimatedSize = isEstimated,
    )
  }

  private fun resolveBestAvailable(
    mediaInfo: MediaInfoResult,
    preferredContainer: ContainerPreference,
    audioOutputFormat: AudioOutputFormat,
    includeAudioWithVideo: Boolean,
    audioBitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
    audioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
    audioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
  ): ResolvedFormatSelection? {
    val formats = mediaInfo.formats
    val hasAudioOnly = formats.any { it.kind == FormatKind.AUDIO_ONLY }
    val eligibleVideoPool = if (includeAudioWithVideo) {
      formats.filter { fmt ->
        fmt.kind == FormatKind.VIDEO_WITH_AUDIO ||
          (fmt.kind == FormatKind.VIDEO_ONLY && hasAudioOnly)
      }
    } else {
      formats.filter { it.kind == FormatKind.VIDEO_WITH_AUDIO || it.kind == FormatKind.VIDEO_ONLY }
    }

    val bestVideo = eligibleVideoPool.maxWithOrNull(videoComparator)
    if (bestVideo != null) {
      return resolveManualOrNull(
        mediaInfo = mediaInfo,
        chosen = bestVideo,
        preferredContainer = preferredContainer,
        audioOutputFormat = audioOutputFormat,
        includeAudioWithVideo = includeAudioWithVideo,
        audioBitratePreset = audioBitratePreset,
        audioSampleRate = audioSampleRate,
        audioChannelMode = audioChannelMode,
      )
    }

    if (includeAudioWithVideo && hasVideoFormats(mediaInfo)) {
      // Source only returned silent video-only streams without any audio stream
      return null
    }

    // Fallback to audio-only if source has no video streams
    val bestAudio = pickBestAudio(
      formats,
      preferredExt = when (audioOutputFormat) {
        AudioOutputFormat.MP3 -> "mp3"
        AudioOutputFormat.OPUS -> "opus"
        AudioOutputFormat.M4A -> null
      },
    ) ?: return null
    return resolveManualOrNull(
      mediaInfo = mediaInfo,
      chosen = bestAudio,
      preferredContainer = preferredContainer,
      audioOutputFormat = audioOutputFormat,
      includeAudioWithVideo = includeAudioWithVideo,
      audioBitratePreset = audioBitratePreset,
      audioSampleRate = audioSampleRate,
      audioChannelMode = audioChannelMode,
    )
  }

  fun pickBestAudio(formats: List<MediaFormatItem>, preferredExt: String?): MediaFormatItem? {
    val audioOnly = formats.filter { it.kind == FormatKind.AUDIO_ONLY }
    if (audioOnly.isEmpty()) return null
    val preferred = if (!preferredExt.isNullOrBlank()) {
      audioOnly.filter { it.ext.equals(preferredExt, ignoreCase = true) }.ifEmpty {
        if (preferredExt.equals("m4a", ignoreCase = true)) {
          audioOnly.filter { isAacAudioFormat(it) }
        } else {
          emptyList()
        }
      }
    } else {
      emptyList()
    }
    val pool = preferred.ifEmpty { audioOnly }
    return pool.maxWithOrNull(
      compareBy<MediaFormatItem>(
        { it.tbrKbps ?: 0.0 },
        { it.estimatedBytes ?: 0L },
      ),
    )
  }

  fun isH264Codec(vcodec: String?): Boolean {
    val c = vcodec?.trim()?.lowercase(Locale.US) ?: return false
    return c == "h264" || c == "avc" || c.startsWith("avc1") || c.startsWith("avc3") || "h264" in c
  }

  fun isHevcCodec(vcodec: String?): Boolean {
    val c = vcodec?.trim()?.lowercase(Locale.US) ?: return false
    return c == "hevc" || c == "h265" || c.startsWith("hev1") || c.startsWith("hvc1") || "hevc" in c
  }

  fun isAacAudioFormat(item: MediaFormatItem): Boolean {
    val extLower = item.ext.trim().lowercase(Locale.US)
    val acodecLower = item.acodec?.trim()?.lowercase(Locale.US).orEmpty()
    return extLower in setOf("m4a", "aac") ||
      (extLower == "mp4" && acodecLower.startsWith("mp4a")) ||
      acodecLower == "aac" ||
      acodecLower.startsWith("mp4a")
  }

  fun videoCodecCompatibilityScore(item: MediaFormatItem): Int {
    val extLower = item.ext.trim().lowercase(Locale.US)
    val vcodec = item.vcodec
    return when {
      isH264Codec(vcodec) && extLower in setOf("mp4", "m4v", "mov") -> 5
      isH264Codec(vcodec) -> 4
      vcodec.isNullOrBlank() && extLower in setOf("mp4", "m4v", "mov") -> 3
      vcodec.isNullOrBlank() -> 2
      isHevcCodec(vcodec) -> 1
      else -> 0 // vp9, vp8, av01/av1, etc.
    }
  }

  private val videoComparator = compareBy<MediaFormatItem>(
    { it.height ?: 0 },
    { it.fps ?: 0 },
    { videoCodecCompatibilityScore(it) },
    { if (it.kind == FormatKind.VIDEO_WITH_AUDIO) 1 else 0 },
    { it.tbrKbps ?: 0.0 },
    { it.estimatedBytes ?: 0L },
  )

  private fun formatVideoLabel(item: MediaFormatItem, outContainer: String): String {
    return buildString {
      append(item.resolutionLabel)
      if (item.fps != null && item.fps > 30) {
        append(" ${item.fps}fps")
      }
      append(" · ${outContainer.uppercase(Locale.US)}")
    }
  }
}
