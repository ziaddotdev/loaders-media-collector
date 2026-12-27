package com.loadz.domain.model

enum class DownloadStatus {
  QUEUED,
  EXTRACTING,
  READY,
  DOWNLOADING,
  PAUSED,
  MERGING,
  VERIFYING,
  COMPLETED,
  FAILED,
  CANCELLED,
  RETRY_WAITING,
  RESUME_UNSUPPORTED;

  val isTerminal: Boolean
    get() = this == COMPLETED || this == FAILED || this == CANCELLED || this == RESUME_UNSUPPORTED

  val isActiveWork: Boolean
    get() = this == QUEUED || this == EXTRACTING || this == READY ||
      this == DOWNLOADING || this == MERGING || this == VERIFYING || this == RETRY_WAITING
}

enum class FormatKind {
  VIDEO_WITH_AUDIO,
  VIDEO_ONLY,
  AUDIO_ONLY,
}

enum class QualityPreset {
  BEST_AVAILABLE,
  BEST_MP4,
  AUDIO_ONLY,
  MANUAL,
}

data class MediaFormatItem(
  val formatId: String,
  val ext: String,
  val resolutionLabel: String,
  val height: Int?,
  val width: Int?,
  val fps: Int?,
  val vcodec: String?,
  val acodec: String?,
  val tbrKbps: Double?,
  val estimatedBytes: Long?,
  val kind: FormatKind,
  val formatNote: String?,
  val directUrl: String? = null,
  val abrKbps: Double? = null,
  val asrHz: Int? = null,
  val audioChannels: Int? = null,
)

data class MediaInfoResult(
  val sourceUrl: String,
  val extractorKey: String,
  val title: String,
  val uploader: String?,
  val thumbnailUrl: String?,
  val durationSeconds: Long?,
  val formats: List<MediaFormatItem>,
  val extractedAtMillis: Long = System.currentTimeMillis(),
  val providerKey: String = extractorKey,
  val hasAudioAvailable: Boolean = formats.any {
    it.kind == FormatKind.AUDIO_ONLY || it.kind == FormatKind.VIDEO_WITH_AUDIO
  },
  val hasVideoAvailable: Boolean = formats.any {
    it.kind == FormatKind.VIDEO_WITH_AUDIO || it.kind == FormatKind.VIDEO_ONLY
  },
  val requiresMergeHint: Boolean = formats.none { it.kind == FormatKind.VIDEO_WITH_AUDIO } &&
    hasVideoAvailable &&
    hasAudioAvailable,
  val subtitleInfo: SubtitleInfo = SubtitleInfo(),
  /**
   * Set when one post carries several videos and yt-dlp answered with a playlist. The screen shows
   * these entries for the user to pick from instead of downloading the first one silently.
   */
  val postPlaylist: PlaylistInfoResult? = null,
)

data class SubtitleInfo(
  val availableLanguages: List<String> = emptyList(),
  val manualLanguages: List<String> = emptyList(),
  val autoLanguages: List<String> = emptyList(),
  val hasArabic: Boolean = false,
  val hasEnglish: Boolean = false,
  val isArabicAutoOnly: Boolean = false,
  val isEnglishAutoOnly: Boolean = false,
  val preferredLanguageTag: String? = null,
) {
  val hasSupportedSubtitle: Boolean get() = hasArabic || hasEnglish
  val hasAnySubtitles: Boolean get() = hasArabic || hasEnglish || availableLanguages.isNotEmpty()
  val preferredLanguageCode: String?
    get() = when {
      hasArabic -> "ar"
      hasEnglish -> "en"
      else -> null
    }
  val isPreferredAutoOnly: Boolean
    get() = when (preferredLanguageCode) {
      "ar" -> isArabicAutoOnly
      "en" -> isEnglishAutoOnly
      else -> false
    }
}

data class SubtitleDownloadOptions(
  val enabled: Boolean,
  val mode: SubtitleMode = SubtitleMode.SIDE_CAR,
  val languageTag: String? = null,
)

data class PlaylistEntry(
  val id: String,
  val url: String,
  val title: String,
  val uploader: String? = null,
  val durationSeconds: Long? = null,
  val thumbnailUrl: String? = null,
  val index: Int = 0,
)

data class PlaylistInfoResult(
  val playlistId: String,
  val title: String,
  val uploader: String? = null,
  val sourceUrl: String,
  val entries: List<PlaylistEntry>,
)

data class PlaylistProgressSummary(
  val playlistId: String,
  val title: String,
  val total: Int,
  val completed: Int,
  val remaining: Int,
  val pausedOrStopped: Int,
  val active: Int,
  val isAnyActive: Boolean,
  val canPauseAll: Boolean,
  val canResumeAll: Boolean,
  val progressPercent: Float,
  val updatedAt: Long,
)

data class DownloadRequest(
  val taskId: String,
  val sourceUrl: String,
  val title: String,
  val extractorKey: String,
  val thumbnailUrl: String?,
  val durationSeconds: Long?,
  val preset: QualityPreset,
  val selectedFormatId: String,
  val videoFormatId: String?,
  val audioFormatId: String?,
  val container: String,
  val outputFileName: String,
  val estimatedTotalBytes: Long?,
  val requiresMerge: Boolean,
  val isAudioOnly: Boolean,
  val tempDirPath: String,
  val isResume: Boolean = false,
  val qualityLabel: String = "",
  val expectsAudio: Boolean = true,
  val audioOutputFormat: AudioOutputFormat = AudioOutputFormat.M4A,
  val audioBitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
  val audioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
  val audioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
  val downloadSubtitles: Boolean = false,
  val subtitleMode: SubtitleMode = SubtitleMode.SIDE_CAR,
  val subtitleLanguage: String? = null,
  /**
   * Which item of a multi-video post this download is. A post has no per-item URL, so the item is
   * chosen with `--playlist-items <n>` on the post URL itself.
   */
  val playlistItemIndex: Int? = null,
)

data class DownloadProgressEvent(
  val taskId: String,
  val status: DownloadStatus,
  val progressPercent: Float,
  val downloadedBytes: Long,
  val estimatedTotalBytes: Long?,
  val speedBytesPerSecond: Long?,
  val etaSeconds: Long?,
  val supportsResume: Boolean? = null,
  val message: String? = null,
)

data class DownloadTaskRecord(
  val id: String,
  val sourceUrl: String,
  val extractorKey: String,
  val title: String,
  val thumbnailUrl: String?,
  val durationSeconds: Long?,
  val selectedFormatId: String,
  val videoFormatId: String?,
  val audioFormatId: String?,
  val container: String,
  val qualityLabel: String,
  val isAudioOnly: Boolean,
  val requiresMerge: Boolean,
  val outputFileName: String,
  val temporaryFilePath: String,
  val finalUri: String?,
  val status: DownloadStatus,
  val progressPercent: Float,
  val downloadedBytes: Long,
  val estimatedTotalBytes: Long?,
  val speedBytesPerSecond: Long?,
  val etaSeconds: Long?,
  val supportsResume: Boolean,
  val createdAt: Long,
  val updatedAt: Long,
  val lastErrorCode: String?,
  val lastErrorMessage: String?,
  /** The engine's own words about the failure: shown on the details screen only. */
  val lastErrorDetail: String? = null,
  val expectsAudio: Boolean = true,
  val preset: QualityPreset = QualityPreset.BEST_AVAILABLE,
  val audioOutputFormat: AudioOutputFormat = AudioOutputFormat.M4A,
  val audioBitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
  val audioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
  val audioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
  val playlistId: String? = null,
  val playlistTitle: String? = null,
  val playlistIndex: Int? = null,
  val downloadSubtitles: Boolean = false,
  val subtitleMode: SubtitleMode = SubtitleMode.SIDE_CAR,
  val subtitleLanguage: String? = null,
  val subtitleSidecarUri: String? = null,
)

data class EngineInfo(
  val isInitialized: Boolean,
  val ytDlpVersion: String,
  val wrapperVersion: String,
  val ffmpegVersion: String,
  val jsRuntimeInfo: String,
  val initError: String? = null,
)

/** The plain, localized sentence a card shows. Older rows kept the technical detail in parentheses. */
val DownloadTaskRecord.userFacingErrorMessage: String?
  get() = lastErrorMessage
    ?.substringBefore("\n(")
    ?.trim()
    ?.takeIf { it.isNotBlank() }

/** The engine's technical detail: the stored field, or the parenthesised tail of an older row. */
val DownloadTaskRecord.technicalErrorMessage: String?
  get() = lastErrorDetail?.takeIf { it.isNotBlank() }
    ?: lastErrorMessage
      ?.takeIf { it.contains("\n(") }
      ?.substringAfter("\n(")
      ?.trim()
      ?.removeSurrounding("(", ")")
      ?.takeIf { it.isNotBlank() }
