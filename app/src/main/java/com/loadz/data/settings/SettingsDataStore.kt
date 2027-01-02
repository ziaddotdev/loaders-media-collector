package com.loadz.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.loadz.domain.model.AppSettings
import com.loadz.engine.network.ProxyUrl
import com.loadz.domain.model.FastShareCap
import com.loadz.domain.model.AudioBitratePreset
import com.loadz.domain.model.AudioChannelMode
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.AudioSampleRate
import com.loadz.domain.model.BrowserHomePageMode
import com.loadz.domain.model.BrowserSettings
import com.loadz.domain.model.ContainerPreference
import com.loadz.domain.model.ExternalLinkPolicy
import com.loadz.domain.model.LanguagePreference
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SaveFolderLayout
import com.loadz.domain.model.SaveLocationMode
import com.loadz.domain.model.SearchEngineOption
import com.loadz.domain.model.SubtitleMode
import com.loadz.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "loaders_settings")

/** A ceiling above 100 MB/s is not a ceiling anyone means; it is a typo. */
internal const val MAX_SPEED_LIMIT_KBPS = 100_000

/** Ten minutes is already far more than a polite gap between two downloads from one site. */
internal const val MAX_DELAY_SECONDS = 600

class SettingsDataStore(private val context: Context) {

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val LANGUAGE = stringPreferencesKey("language")
    val SAVE_LOCATION_MODE = stringPreferencesKey("save_location_mode")
    val SAVE_FOLDER_LAYOUT = stringPreferencesKey("save_folder_layout")
    val CUSTOM_SAF_URI = stringPreferencesKey("custom_saf_uri")
    val CUSTOM_SAF_NAME = stringPreferencesKey("custom_saf_name")
    val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
    val PREFERRED_CONTAINER = stringPreferencesKey("preferred_container")
    val AUDIO_OUTPUT_FORMAT = stringPreferencesKey("audio_output_format")
    val AUDIO_BITRATE_PRESET = stringPreferencesKey("audio_bitrate_preset")
    val AUDIO_SAMPLE_RATE = stringPreferencesKey("audio_sample_rate")
    val AUDIO_CHANNEL_MODE = stringPreferencesKey("audio_channel_mode")
    val AUTO_SAVE_TO_DEVICE = booleanPreferencesKey("auto_save_to_device")
    val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
    val CONCURRENT_DOWNLOADS = intPreferencesKey("concurrent_downloads")
    val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
    val SHAKE_TO_REPORT = booleanPreferencesKey("shake_to_report")
    val FLOATING_BUBBLE = booleanPreferencesKey("floating_bubble")
    val FAST_SHARE_DOWNLOAD = booleanPreferencesKey("fast_share_download")
    val FAST_SHARE_PRESET = stringPreferencesKey("fast_share_preset")
    val FAST_SHARE_CAP = stringPreferencesKey("fast_share_cap")
    val CLEANUP_TEMP_FILES = booleanPreferencesKey("cleanup_temp_files")
    val WIFI_ONLY_UPDATES = booleanPreferencesKey("wifi_only_updates")
    val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
    val AUTO_DOWNLOAD_SUBTITLES = booleanPreferencesKey("auto_download_subtitles")
    val SUBTITLE_MODE = stringPreferencesKey("subtitle_mode")
    val APP_LICENSE_ACCEPTED = booleanPreferencesKey("app_license_accepted")
    val BROWSER_SEARCH_ENGINE = stringPreferencesKey("browser_search_engine")
    val BROWSER_CUSTOM_SEARCH_TEMPLATE = stringPreferencesKey("browser_custom_search_template")
    val BROWSER_HOME_MODE = stringPreferencesKey("browser_home_mode")
    val BROWSER_CUSTOM_HOME_URL = stringPreferencesKey("browser_custom_home_url")
    val BROWSER_JS_ENABLED = booleanPreferencesKey("browser_js_enabled")
    val BROWSER_COOKIES_ENABLED = booleanPreferencesKey("browser_cookies_enabled")
    val BROWSER_SAFE_BROWSING_ENABLED = booleanPreferencesKey("browser_safe_browsing_enabled")
    val BROWSER_EXTERNAL_LINK_POLICY = stringPreferencesKey("browser_external_link_policy")
    val PROXY_URL = stringPreferencesKey("engine_proxy_url")
    val SPEED_LIMIT_KBPS = intPreferencesKey("engine_speed_limit_kbps")
    val DELAY_BETWEEN_DOWNLOADS_SECONDS = intPreferencesKey("engine_delay_between_downloads_seconds")
  }

  val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
    AppSettings(
      themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
      dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
      language = prefs[Keys.LANGUAGE]?.let { runCatching { LanguagePreference.valueOf(it) }.getOrNull() } ?: LanguagePreference.SYSTEM,
      saveLocationMode = prefs[Keys.SAVE_LOCATION_MODE]?.let { runCatching { SaveLocationMode.valueOf(it) }.getOrNull() } ?: SaveLocationMode.MOVIES,
      saveFolderLayout = prefs[Keys.SAVE_FOLDER_LAYOUT]?.let { runCatching { SaveFolderLayout.valueOf(it) }.getOrNull() } ?: SaveFolderLayout.BY_TYPE,
      customSafTreeUri = prefs[Keys.CUSTOM_SAF_URI],
      customSafDisplayName = prefs[Keys.CUSTOM_SAF_NAME],
      defaultQualityPreset = prefs[Keys.DEFAULT_QUALITY]?.let { runCatching { QualityPreset.valueOf(it) }.getOrNull() } ?: QualityPreset.BEST_AVAILABLE,
      preferredContainer = prefs[Keys.PREFERRED_CONTAINER]?.let { runCatching { ContainerPreference.valueOf(it) }.getOrNull() } ?: ContainerPreference.AUTO,
      audioOutputFormat = prefs[Keys.AUDIO_OUTPUT_FORMAT]?.let { runCatching { AudioOutputFormat.valueOf(it) }.getOrNull() } ?: AudioOutputFormat.M4A,
      audioBitratePreset = prefs[Keys.AUDIO_BITRATE_PRESET]?.let { runCatching { AudioBitratePreset.valueOf(it) }.getOrNull() } ?: AudioBitratePreset.ORIGINAL,
      audioSampleRate = prefs[Keys.AUDIO_SAMPLE_RATE]?.let { runCatching { AudioSampleRate.valueOf(it) }.getOrNull() } ?: AudioSampleRate.ORIGINAL,
      audioChannelMode = prefs[Keys.AUDIO_CHANNEL_MODE]?.let { runCatching { AudioChannelMode.valueOf(it) }.getOrNull() } ?: AudioChannelMode.ORIGINAL,
      autoSaveToDevice = prefs[Keys.AUTO_SAVE_TO_DEVICE] ?: true,
      wifiOnlyDownloads = prefs[Keys.WIFI_ONLY_DOWNLOADS] ?: false,
      concurrentDownloads = (prefs[Keys.CONCURRENT_DOWNLOADS] ?: 2).coerceIn(1, 4),
      notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
      shakeToReport = prefs[Keys.SHAKE_TO_REPORT] ?: true,
      floatingBubble = prefs[Keys.FLOATING_BUBBLE] ?: false,
      fastShareDownload = prefs[Keys.FAST_SHARE_DOWNLOAD] ?: true,
      fastSharePreset = prefs[Keys.FAST_SHARE_PRESET]
        ?.let { name -> QualityPreset.entries.firstOrNull { it.name == name } }
        ?: QualityPreset.BEST_AVAILABLE,
      fastShareCap = prefs[Keys.FAST_SHARE_CAP]
        ?.let { name -> FastShareCap.entries.firstOrNull { it.name == name } }
        ?: FastShareCap.P1080,
      cleanupTempFiles = prefs[Keys.CLEANUP_TEMP_FILES] ?: true,
      wifiOnlyUpdates = prefs[Keys.WIFI_ONLY_UPDATES] ?: true,
      autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
      autoDownloadSubtitles = prefs[Keys.AUTO_DOWNLOAD_SUBTITLES] ?: true,
      subtitleMode = prefs[Keys.SUBTITLE_MODE]?.let { runCatching { SubtitleMode.valueOf(it) }.getOrNull() } ?: SubtitleMode.SIDE_CAR,
      appLicenseAccepted = prefs[Keys.APP_LICENSE_ACCEPTED] ?: false,
      // Read through the validator, so a value that was typed by hand or left over from an older
      // build never reaches the engine as a broken proxy.
      proxyUrl = ProxyUrl.normalize(prefs[Keys.PROXY_URL]),
      speedLimitKbps = (prefs[Keys.SPEED_LIMIT_KBPS] ?: 0).coerceIn(0, MAX_SPEED_LIMIT_KBPS),
      delayBetweenDownloadsSeconds = (prefs[Keys.DELAY_BETWEEN_DOWNLOADS_SECONDS] ?: 0)
        .coerceIn(0, MAX_DELAY_SECONDS),
      browser = BrowserSettings(
        searchEngine = prefs[Keys.BROWSER_SEARCH_ENGINE]
          ?.let { runCatching { SearchEngineOption.valueOf(it) }.getOrNull() }
          ?: SearchEngineOption.GOOGLE,
        customSearchTemplate = prefs[Keys.BROWSER_CUSTOM_SEARCH_TEMPLATE],
        homePageMode = prefs[Keys.BROWSER_HOME_MODE]
          ?.let { runCatching { BrowserHomePageMode.valueOf(it) }.getOrNull() }
          ?: BrowserHomePageMode.INTERNAL_HOME,
        customHomeUrl = prefs[Keys.BROWSER_CUSTOM_HOME_URL],
        javaScriptEnabled = prefs[Keys.BROWSER_JS_ENABLED] ?: true,
        cookiesEnabled = prefs[Keys.BROWSER_COOKIES_ENABLED] ?: true,
        safeBrowsingEnabled = prefs[Keys.BROWSER_SAFE_BROWSING_ENABLED] ?: true,
        externalLinkPolicy = prefs[Keys.BROWSER_EXTERNAL_LINK_POLICY]
          ?.let { runCatching { ExternalLinkPolicy.valueOf(it) }.getOrNull() }
          ?: ExternalLinkPolicy.ASK,
      ),
    )
  }

  suspend fun currentSettings(): AppSettings = settingsFlow.first()

  suspend fun setThemeMode(mode: ThemeMode) {
    context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setDynamicColor(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
  }

  suspend fun setLanguage(language: LanguagePreference) {
    context.settingsDataStore.edit { it[Keys.LANGUAGE] = language.name }
  }

  suspend fun setSaveFolderLayout(layout: SaveFolderLayout) {
    context.settingsDataStore.edit { prefs -> prefs[Keys.SAVE_FOLDER_LAYOUT] = layout.name }
  }

  suspend fun setSaveLocation(mode: SaveLocationMode, customUri: String? = null, customName: String? = null) {
    context.settingsDataStore.edit { prefs ->
      prefs[Keys.SAVE_LOCATION_MODE] = mode.name
      if (mode == SaveLocationMode.CUSTOM_SAF && customUri != null) {
        prefs[Keys.CUSTOM_SAF_URI] = customUri
        if (customName != null) prefs[Keys.CUSTOM_SAF_NAME] = customName
      }
    }
  }

  suspend fun setDefaultQuality(preset: QualityPreset) {
    context.settingsDataStore.edit { it[Keys.DEFAULT_QUALITY] = preset.name }
  }

  suspend fun setPreferredContainer(container: ContainerPreference) {
    context.settingsDataStore.edit { it[Keys.PREFERRED_CONTAINER] = container.name }
  }

  suspend fun setAudioOutputFormat(format: AudioOutputFormat) {
    context.settingsDataStore.edit { it[Keys.AUDIO_OUTPUT_FORMAT] = format.name }
  }

  suspend fun setAudioBitratePreset(bitrate: AudioBitratePreset) {
    context.settingsDataStore.edit { it[Keys.AUDIO_BITRATE_PRESET] = bitrate.name }
  }

  suspend fun setAudioSampleRate(sampleRate: AudioSampleRate) {
    context.settingsDataStore.edit { it[Keys.AUDIO_SAMPLE_RATE] = sampleRate.name }
  }

  suspend fun setAudioChannelMode(channelMode: AudioChannelMode) {
    context.settingsDataStore.edit { it[Keys.AUDIO_CHANNEL_MODE] = channelMode.name }
  }

  suspend fun setFloatingBubble(enabled: Boolean) {
    context.settingsDataStore.edit { prefs -> prefs[Keys.FLOATING_BUBBLE] = enabled }
  }

  suspend fun setAutoSaveToDevice(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.AUTO_SAVE_TO_DEVICE] = enabled }
  }

  suspend fun setWifiOnlyDownloads(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.WIFI_ONLY_DOWNLOADS] = enabled }
  }

  suspend fun setConcurrentDownloads(count: Int) {
    context.settingsDataStore.edit { it[Keys.CONCURRENT_DOWNLOADS] = count.coerceIn(1, 4) }
  }

  suspend fun setNotificationsEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
  }

  suspend fun setProxyUrl(value: String?) {
    val normalized = ProxyUrl.normalize(value)
    context.settingsDataStore.edit { prefs ->
      if (normalized == null) prefs.remove(Keys.PROXY_URL) else prefs[Keys.PROXY_URL] = normalized
    }
  }

  suspend fun setSpeedLimitKbps(value: Int) {
    context.settingsDataStore.edit {
      it[Keys.SPEED_LIMIT_KBPS] = value.coerceIn(0, MAX_SPEED_LIMIT_KBPS)
    }
  }

  suspend fun setDelayBetweenDownloadsSeconds(value: Int) {
    context.settingsDataStore.edit {
      it[Keys.DELAY_BETWEEN_DOWNLOADS_SECONDS] = value.coerceIn(0, MAX_DELAY_SECONDS)
    }
  }

  suspend fun setShakeToReport(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.SHAKE_TO_REPORT] = enabled }
  }

  suspend fun setFastShareDownload(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.FAST_SHARE_DOWNLOAD] = enabled }
  }

  suspend fun setFastSharePreset(preset: QualityPreset) {
    context.settingsDataStore.edit { it[Keys.FAST_SHARE_PRESET] = preset.name }
  }

  suspend fun setFastShareCap(cap: FastShareCap) {
    context.settingsDataStore.edit { it[Keys.FAST_SHARE_CAP] = cap.name }
  }

  suspend fun setCleanupTempFiles(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.CLEANUP_TEMP_FILES] = enabled }
  }

  suspend fun setWifiOnlyUpdates(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.WIFI_ONLY_UPDATES] = enabled }
  }

  suspend fun setAutoCheckUpdates(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
  }

  suspend fun setAutoDownloadSubtitles(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.AUTO_DOWNLOAD_SUBTITLES] = enabled }
  }

  suspend fun setSubtitleMode(mode: SubtitleMode) {
    context.settingsDataStore.edit { it[Keys.SUBTITLE_MODE] = mode.name }
  }

  suspend fun setAppLicenseAccepted(accepted: Boolean) {
    context.settingsDataStore.edit { it[Keys.APP_LICENSE_ACCEPTED] = accepted }
  }

  suspend fun setBrowserSearchEngine(engine: SearchEngineOption) {
    context.settingsDataStore.edit { it[Keys.BROWSER_SEARCH_ENGINE] = engine.name }
  }

  suspend fun setBrowserCustomSearchTemplate(template: String?) {
    context.settingsDataStore.edit { prefs ->
      if (template.isNullOrBlank()) {
        prefs.remove(Keys.BROWSER_CUSTOM_SEARCH_TEMPLATE)
      } else {
        prefs[Keys.BROWSER_CUSTOM_SEARCH_TEMPLATE] = template.trim()
      }
    }
  }

  suspend fun setBrowserHomePage(mode: BrowserHomePageMode, customUrl: String? = null) {
    context.settingsDataStore.edit { prefs ->
      prefs[Keys.BROWSER_HOME_MODE] = mode.name
      if (mode == BrowserHomePageMode.CUSTOM_URL && !customUrl.isNullOrBlank()) {
        prefs[Keys.BROWSER_CUSTOM_HOME_URL] = customUrl.trim()
      } else if (mode == BrowserHomePageMode.INTERNAL_HOME) {
        prefs.remove(Keys.BROWSER_CUSTOM_HOME_URL)
      }
    }
  }

  suspend fun setBrowserJavaScriptEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.BROWSER_JS_ENABLED] = enabled }
  }

  suspend fun setBrowserCookiesEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.BROWSER_COOKIES_ENABLED] = enabled }
  }

  suspend fun setBrowserSafeBrowsingEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.BROWSER_SAFE_BROWSING_ENABLED] = enabled }
  }

  suspend fun setBrowserExternalLinkPolicy(policy: ExternalLinkPolicy) {
    context.settingsDataStore.edit { it[Keys.BROWSER_EXTERNAL_LINK_POLICY] = policy.name }
  }
}
