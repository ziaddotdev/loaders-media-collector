package com.loadz.domain.model

enum class ThemeMode {
  SYSTEM,
  LIGHT,
  DARK,
}

enum class LanguagePreference(val tag: String?) {
  SYSTEM(null),
  ARABIC("ar"),
  ENGLISH("en"),
  RUSSIAN("ru"),
}

enum class SaveLocationMode {
  DOWNLOADS,
  MOVIES,
  CUSTOM_SAF,
}

/** How a saved file is filed under the LOADERS folder. */
enum class SaveFolderLayout {
  /** Everything together: Downloads/LOADERS. */
  FLAT,

  /** One folder per kind: Downloads/LOADERS/Video, /Audio, /Images. */
  BY_TYPE,
}

enum class ContainerPreference {
  AUTO,
  MP4,
  WEBM,
}

enum class SubtitleMode {
  SIDE_CAR,
  EMBED,
}

enum class AudioOutputFormat(val ext: String) {
  MP3("mp3"),
  M4A("m4a"),
  OPUS("opus"),
}

enum class AudioBitratePreset(val kbps: Int?) {
  ORIGINAL(null),
  KBPS_96(96),
  KBPS_128(128),
  KBPS_192(192),
  KBPS_256(256),
  KBPS_320(320),
}

enum class AudioSampleRate(val hz: Int?) {
  ORIGINAL(null),
  HZ_44100(44100),
  HZ_48000(48000),
}

enum class AudioChannelMode(val channels: Int?) {
  ORIGINAL(null),
  MONO(1),
  STEREO(2),
}

enum class SearchEngineOption(
  val displayName: String,
  val searchTemplate: String,
) {
  GOOGLE("Google", "https://www.google.com/search?q=%s"),
  DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
  BING("Bing", "https://www.bing.com/search?q=%s"),
  BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
}

enum class BrowserHomePageMode {
  INTERNAL_HOME,
  CUSTOM_URL,
}

enum class ExternalLinkPolicy {
  ASK,
  BLOCK,
}

data class BrowserSettings(
  val searchEngine: SearchEngineOption = SearchEngineOption.GOOGLE,
  val customSearchTemplate: String? = null,
  val homePageMode: BrowserHomePageMode = BrowserHomePageMode.INTERNAL_HOME,
  val customHomeUrl: String? = null,
  val javaScriptEnabled: Boolean = true,
  val cookiesEnabled: Boolean = true,
  val safeBrowsingEnabled: Boolean = true,
  val externalLinkPolicy: ExternalLinkPolicy = ExternalLinkPolicy.ASK,
)

/** The quality ceiling a fast-share download may use. NONE means no ceiling at all. */
enum class FastShareCap(val maxHeight: Int?) {
  P1080(1080),
  P1440(1440),
  P2160(2160),
  NONE(null),
}

data class AppSettings(
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val dynamicColor: Boolean = false,
  val language: LanguagePreference = LanguagePreference.SYSTEM,
  val saveLocationMode: SaveLocationMode = SaveLocationMode.MOVIES,
  /** Folders inside the chosen save location. Existing files are never moved. */
  val saveFolderLayout: SaveFolderLayout = SaveFolderLayout.BY_TYPE,
  val customSafTreeUri: String? = null,
  val customSafDisplayName: String? = null,
  val defaultQualityPreset: QualityPreset = QualityPreset.BEST_AVAILABLE,
  val preferredContainer: ContainerPreference = ContainerPreference.AUTO,
  val audioOutputFormat: AudioOutputFormat = AudioOutputFormat.M4A,
  val audioBitratePreset: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
  val audioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
  val audioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
  val autoSaveToDevice: Boolean = true,
  val wifiOnlyDownloads: Boolean = false,
  val concurrentDownloads: Int = 2,
  val notificationsEnabled: Boolean = true,
  /** Shaking the phone opens the report screen with a screenshot of the current screen attached. */
  val shakeToReport: Boolean = true,
  /** The floating ball over other apps: opt-in, and only while the overlay permission is granted. */
  val floatingBubble: Boolean = false,
  /** Share a link and the download starts at once, with no format screen. */
  val fastShareDownload: Boolean = true,
  /** The preset a fast-share download uses; the format screen is skipped, so this decides it. */
  val fastSharePreset: QualityPreset = QualityPreset.BEST_AVAILABLE,
  /** The quality ceiling a fast-share download uses. 1080p unless the user picks otherwise. */
  val fastShareCap: FastShareCap = FastShareCap.P1080,
  val cleanupTempFiles: Boolean = true,
  val wifiOnlyUpdates: Boolean = true,
  val autoCheckUpdates: Boolean = true,
  val autoDownloadSubtitles: Boolean = true,
  val subtitleMode: SubtitleMode = SubtitleMode.SIDE_CAR,
  val appLicenseAccepted: Boolean = false,
  /** HTTP/SOCKS proxy every engine request goes through, or null when the user has not set one. */
  val proxyUrl: String? = null,
  /** Download speed ceiling in KB/s. Zero means no ceiling, which is the default. */
  val speedLimitKbps: Int = 0,
  /** Seconds to wait before two downloads from the same site run back to back. Zero means no wait. */
  val delayBetweenDownloadsSeconds: Int = 0,
  val browser: BrowserSettings = BrowserSettings(),
)
