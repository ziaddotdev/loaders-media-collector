package com.loadz.ui.screens.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.loadz.R
import com.loadz.browser.domain.BrowserRepository
import com.loadz.browser.engine.BrowserWebViewFactory
import com.loadz.core.AppError
import com.loadz.core.StorageUsage
import com.loadz.core.StorageUsageReader
import com.loadz.core.ErrorCode
import com.loadz.core.AndroidFormatters
import com.loadz.core.localizedMessage
import com.loadz.core.userMessage
import com.loadz.data.repository.DownloadRepository
import com.loadz.data.settings.SettingsDataStore
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.AppSettings
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.FastShareCap
import com.loadz.domain.model.AudioBitratePreset
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.AudioSampleRate
import com.loadz.domain.model.BrowserHomePageMode
import com.loadz.domain.model.ComponentRecord
import com.loadz.domain.model.ComponentUpdateStatus
import com.loadz.domain.model.ContainerPreference
import com.loadz.domain.model.ExternalLinkPolicy
import com.loadz.domain.model.LanguagePreference
import com.loadz.domain.model.QualityPreset
import com.loadz.bubble.FloatingBubbleService
import com.loadz.domain.model.SaveFolderLayout
import com.loadz.domain.model.SaveLocationMode
import com.loadz.domain.model.SearchEngineOption
import com.loadz.domain.model.SubtitleMode
import com.loadz.domain.model.ThemeMode
import com.loadz.domain.updates.ComponentUpdateManager
import com.loadz.domain.updates.UpdateProgressState
import com.loadz.updates.ComponentUpdateWorker
import com.loadz.updates.OfficialComponentUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SimpleUpdateStatus {
  UP_TO_DATE,
  UPDATE_AVAILABLE,
  CHECKING,
  UPDATING,
  UNAVAILABLE,
}

data class SimpleUpdateUiState(
  val status: SimpleUpdateStatus = SimpleUpdateStatus.UP_TO_DATE,
  val latestVersion: String? = null,
  val updateSizeBytes: Long? = null,
  val canRollback: Boolean = false,
  val autoRollbackNotice: Boolean = false,
  val progress: UpdateProgressState = UpdateProgressState(),
)

data class SettingsUiState(
  val settings: AppSettings = AppSettings(),
  /** What Rocky Engine is made of, with the version each part is running. */
  val components: List<ComponentRecord> = emptyList(),
  val updates: SimpleUpdateUiState = SimpleUpdateUiState(),
  val actionMessage: String? = null,
  val isRestoringBundledEngine: Boolean = false,
  val supportedAudioFormats: Set<AudioOutputFormat> = setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A),
  /** What the app is using on the device; null until it has been measured once. */
  val storageUsage: StorageUsage? = null,
)

private const val STALE_ATTEMPT_MS = 10 * 60_000L

class SettingsViewModel(
  private val appContext: Context,
  private val settingsDataStore: SettingsDataStore,
  private val updateManager: ComponentUpdateManager,
  private val downloadRepository: DownloadRepository,
  private val downloadEngine: DownloadEngine,
  private val mediaMerger: MediaMerger? = null,
  private val browserRepository: BrowserRepository? = null,
  private val storageUsageReader: StorageUsageReader = StorageUsageReader(appContext),
) : ViewModel() {

  private val checkingState = MutableStateFlow(false)
  private val updatingState = MutableStateFlow(false)
  private val restoringEngineState = MutableStateFlow(false)
  private val storageUsageState = MutableStateFlow<StorageUsage?>(null)
  private val messageState = MutableStateFlow<String?>(null)
  private val supportedAudioFormatsState = MutableStateFlow(
    setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A),
  )

  val uiState: StateFlow<SettingsUiState> = combine(
    settingsDataStore.settingsFlow,
    updateManager.observeComponents(),
    updateManager.autoRollbackNotice,
    checkingState,
    updatingState,
    messageState,
    updateManager.updateProgress,
    supportedAudioFormatsState,
    restoringEngineState,
    storageUsageState,
  ) { values ->
    val settings = values[0] as AppSettings
    @Suppress("UNCHECKED_CAST")
    val components = values[1] as List<ComponentRecord>
    val autoRollback = values[2] as Boolean
    val checking = values[3] as Boolean
    val updating = values[4] as Boolean
    val msg = values[5] as String?
    val updateProgress = values[6] as UpdateProgressState
    @Suppress("UNCHECKED_CAST")
    val supportedAudioFormats = values[7] as Set<AudioOutputFormat>
    val isRestoringEngine = values[8] as Boolean
    val storageUsage = values[9] as StorageUsage?

    val ytDlp = components.firstOrNull { it.componentId == OfficialComponentUpdateManager.ID_YT_DLP }
    val hasVerifiedAvailable = ytDlp != null &&
      ytDlp.updateStatus == ComponentUpdateStatus.UPDATE_AVAILABLE &&
      !ytDlp.downloadAssetUrl.isNullOrBlank() &&
      OfficialComponentUpdateManager.isValidSha256Hex(ytDlp.checksum)

    // محاولة أحدث من 10 دقايق = شغالة فعلًا. أقدم = سايبة ومحتاجة إعادة محاولة.
    val attemptFresh = ytDlp?.updateAttemptStartedAt
      ?.let { System.currentTimeMillis() - it < STALE_ATTEMPT_MS } == true

    val status = when {
      ytDlp?.updateStatus == ComponentUpdateStatus.UPDATING && attemptFresh ->
        SimpleUpdateStatus.UPDATING
      checking || ytDlp?.updateStatus == ComponentUpdateStatus.CHECKING ->
        SimpleUpdateStatus.CHECKING
      hasVerifiedAvailable -> SimpleUpdateStatus.UPDATE_AVAILABLE
      ytDlp?.updateStatus == ComponentUpdateStatus.UNAVAILABLE ||
        ytDlp?.updateStatus == ComponentUpdateStatus.FAILED -> SimpleUpdateStatus.UNAVAILABLE
      else -> SimpleUpdateStatus.UP_TO_DATE
    }

    SettingsUiState(
      settings = settings,
      components = components,
      updates = SimpleUpdateUiState(
        status = status,
        latestVersion = if (hasVerifiedAvailable) ytDlp?.latestKnownVersion else null,
        updateSizeBytes = if (hasVerifiedAvailable) ytDlp?.updateSizeBytes else null,
        canRollback = ytDlp?.canRollback == true,
        autoRollbackNotice = autoRollback,
        progress = if (status == SimpleUpdateStatus.UPDATING) updateProgress else UpdateProgressState(),
      ),
      actionMessage = msg,
      isRestoringBundledEngine = isRestoringEngine,
      supportedAudioFormats = supportedAudioFormats,
      storageUsage = storageUsage,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = SettingsUiState(),
  )

  init {
    viewModelScope.launch {
      runCatching { updateManager.seedInitialComponentsIfNeeded() }
    }
    if (mediaMerger != null) {
      viewModelScope.launch {
        supportedAudioFormatsState.value = withContext(Dispatchers.IO) {
          runCatching { mediaMerger.supportedAudioOutputFormats() }
            .getOrDefault(setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A))
        }
      }
    }
  }

  /** Measures the app's storage once, when the settings screen that shows it opens. */
  fun refreshStorageUsage() {
    viewModelScope.launch {
      storageUsageState.value = runCatching { storageUsageReader.read() }.getOrNull()
    }
  }

  /** Clears the temporary files no task is using, then re-measures so the line tells the truth. */
  fun clearTemporaryFiles() {
    viewModelScope.launch {
      val keep = runCatching {
        downloadRepository.allTasks.first()
          .filter { it.status.isActiveWork || it.status == DownloadStatus.PAUSED }
          .map { it.id }
          .toSet()
      }.getOrDefault(emptySet())
      val freed = runCatching { storageUsageReader.clearTemporary(keep) }.getOrDefault(0L)
      storageUsageState.value = runCatching { storageUsageReader.read() }.getOrNull()
      messageState.value = appContext.getString(
        R.string.settings_storage_cleared,
        AndroidFormatters.formatBytes(appContext, freed),
      )
    }
  }

  fun setThemeMode(mode: ThemeMode) = viewModelScope.launch {
    settingsDataStore.setThemeMode(mode)
  }

  fun setDynamicColor(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setDynamicColor(enabled)
  }

  fun setLanguage(lang: LanguagePreference) = viewModelScope.launch {
    settingsDataStore.setLanguage(lang)
  }

  fun setSaveFolderLayout(layout: SaveFolderLayout) = viewModelScope.launch {
    settingsDataStore.setSaveFolderLayout(layout)
  }

  fun setSaveLocation(mode: SaveLocationMode, customUri: String? = null, customName: String? = null) =
    viewModelScope.launch {
      settingsDataStore.setSaveLocation(mode, customUri, customName)
    }

  /**
   * The floating ball follows the switch: on starts it once the overlay permission is there, off
   * removes it. Without the permission nothing starts, and downloads keep using the notification.
   */
  fun setFloatingBubble(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setFloatingBubble(enabled)
    if (enabled) FloatingBubbleService.start(appContext) else FloatingBubbleService.stop(appContext)
  }

  fun setAutoSaveToDevice(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setAutoSaveToDevice(enabled)
  }

  fun setDefaultQuality(preset: QualityPreset) = viewModelScope.launch {
    settingsDataStore.setDefaultQuality(preset)
  }

  fun setPreferredContainer(container: ContainerPreference) = viewModelScope.launch {
    settingsDataStore.setPreferredContainer(container)
  }

  fun setAudioOutputFormat(format: AudioOutputFormat) = viewModelScope.launch {
    settingsDataStore.setAudioOutputFormat(format)
  }

  fun setAudioBitratePreset(preset: AudioBitratePreset) = viewModelScope.launch {
    settingsDataStore.setAudioBitratePreset(preset)
  }

  fun setAudioSampleRate(rate: AudioSampleRate) = viewModelScope.launch {
    settingsDataStore.setAudioSampleRate(rate)
  }

  fun setWifiOnlyDownloads(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setWifiOnlyDownloads(enabled)
  }

  fun setConcurrentDownloads(count: Int) = viewModelScope.launch {
    settingsDataStore.setConcurrentDownloads(count)
  }

  fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setNotificationsEnabled(enabled)
  }

  fun setProxyUrl(value: String?) = viewModelScope.launch {
    settingsDataStore.setProxyUrl(value)
  }

  fun setSpeedLimitKbps(value: Int) = viewModelScope.launch {
    settingsDataStore.setSpeedLimitKbps(value)
  }

  fun setDelayBetweenDownloadsSeconds(value: Int) = viewModelScope.launch {
    settingsDataStore.setDelayBetweenDownloadsSeconds(value)
  }

  fun setShakeToReport(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setShakeToReport(enabled)
  }

  fun setFastShareDownload(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setFastShareDownload(enabled)
  }

  fun setFastSharePreset(preset: QualityPreset) = viewModelScope.launch {
    settingsDataStore.setFastSharePreset(preset)
  }

  fun setFastShareCap(cap: FastShareCap) = viewModelScope.launch {
    settingsDataStore.setFastShareCap(cap)
  }

  fun setCleanupTempFiles(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setCleanupTempFiles(enabled)
  }

  fun setAutoDownloadSubtitles(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setAutoDownloadSubtitles(enabled)
  }

  fun setSubtitleMode(mode: SubtitleMode) = viewModelScope.launch {
    settingsDataStore.setSubtitleMode(mode)
  }

  fun setWifiOnlyUpdates(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setWifiOnlyUpdates(enabled)
    val current = uiState.value.settings
    ComponentUpdateWorker.schedule(appContext, current.autoCheckUpdates, enabled)
  }

  fun setAutoCheckUpdates(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setAutoCheckUpdates(enabled)
    val current = uiState.value.settings
    ComponentUpdateWorker.schedule(appContext, enabled, current.wifiOnlyUpdates)
  }

  fun acceptAppLicense() = viewModelScope.launch {
    settingsDataStore.setAppLicenseAccepted(true)
    messageState.value = appContext.getString(R.string.license_accepted_toast)
  }

  fun setBrowserSearchEngine(option: SearchEngineOption) = viewModelScope.launch {
    settingsDataStore.setBrowserSearchEngine(option)
  }

  fun setBrowserHomePage(mode: BrowserHomePageMode, customUrl: String? = null) = viewModelScope.launch {
    settingsDataStore.setBrowserHomePage(mode, customUrl)
  }

  fun setBrowserJavaScriptEnabled(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setBrowserJavaScriptEnabled(enabled)
  }

  fun setBrowserCookiesEnabled(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setBrowserCookiesEnabled(enabled)
  }

  fun setBrowserSafeBrowsingEnabled(enabled: Boolean) = viewModelScope.launch {
    settingsDataStore.setBrowserSafeBrowsingEnabled(enabled)
  }

  fun setBrowserExternalLinkPolicy(policy: ExternalLinkPolicy) = viewModelScope.launch {
    settingsDataStore.setBrowserExternalLinkPolicy(policy)
  }

  fun clearBrowserHistory() = viewModelScope.launch {
    browserRepository?.clearHistory()
    messageState.value = appContext.getString(R.string.browser_history_cleared)
  }

  fun clearBrowserSiteData() = viewModelScope.launch {
    BrowserWebViewFactory.clearAllSiteData(appContext)
    messageState.value = appContext.getString(R.string.settings_browser_site_data_cleared)
  }

  fun onPrimaryUpdateAction() {
    val currentStatus = uiState.value.updates.status
    if (currentStatus == SimpleUpdateStatus.CHECKING || currentStatus == SimpleUpdateStatus.UPDATING) return
    if (currentStatus == SimpleUpdateStatus.UPDATE_AVAILABLE) {
      applyAvailableUpdate()
    } else {
      checkUpdatesNow()
    }
  }

  fun checkUpdatesNow() = viewModelScope.launch {
    checkingState.value = true
    runCatching { updateManager.checkUpdates() }
    checkingState.value = false
  }

  private fun applyAvailableUpdate() = viewModelScope.launch {
    val hasActive = downloadRepository.activeTaskCount() > 0
    if (hasActive) {
      messageState.value = appContext.getString(R.string.update_blocked_active_download)
      return@launch
    }

    val targetId = OfficialComponentUpdateManager.ID_YT_DLP
    // الشغل نفسه في updateScope. الـ await هنا بيتلغي مع الشاشة، الشغل لأ.
    val result = updateManager.startUpdateInBackground(targetId).await()

    if (result.isSuccess) {
      val updated = updateManager.getInstalledComponents()
        .firstOrNull { it.componentId == targetId }
      val ver = updated?.installedVersion ?: uiState.value.updates.latestVersion.orEmpty()
      messageState.value = appContext.getString(R.string.settings_update_success, ver)
    } else if (!uiState.value.updates.autoRollbackNotice) {
      messageState.value = formatUpdateError(result.exceptionOrNull())
    }
  }

  fun confirmRollbackLastUpdate() = viewModelScope.launch {
    val hasActive = downloadRepository.activeTaskCount() > 0
    if (hasActive) {
      messageState.value = appContext.getString(R.string.update_blocked_active_download)
      return@launch
    }

    val res = updateManager.rollback(OfficialComponentUpdateManager.ID_YT_DLP)
    if (res.isSuccess) {
      runCatching { downloadEngine.refreshYtDlpVersion() }
      messageState.value = appContext.getString(R.string.settings_rollback_success)
    } else {
      messageState.value = AppError.localizedMessage(appContext, res.exceptionOrNull())
    }
  }

  fun dismissAutoRollbackNotice() = viewModelScope.launch {
    updateManager.consumeAutoRollbackNotice()
  }

  /**
   * Rewrites the active yt-dlp from the copy bundled in the APK. The user reaches this when the
   * engine will not start or downloads stopped working after a damaged update.
   */
  fun restoreBundledEngine() = viewModelScope.launch {
    if (restoringEngineState.value) return@launch
    restoringEngineState.value = true
    try {
      val result = updateManager.restoreBundledEngine()
      val version = result.getOrNull()
      if (version != null) {
        runCatching { downloadEngine.refreshYtDlpVersion() }
        messageState.value = appContext.getString(R.string.settings_restore_engine_success, version)
      } else {
        val err = result.exceptionOrNull()
        messageState.value = if (err?.message?.contains("Active downloads", ignoreCase = true) == true) {
          appContext.getString(R.string.update_blocked_active_download)
        } else {
          appContext.getString(R.string.settings_restore_engine_failed)
        }
      }
    } finally {
      restoringEngineState.value = false
    }
  }

  fun consumeMessage() {
    messageState.value = null
  }

  private fun formatUpdateError(err: Throwable?): String {
    if (err is AppError) return err.userMessage(appContext)
    return appContext.getString(R.string.error_update_check_failed)
  }

  class Factory(
    private val appContext: Context,
    private val settingsDataStore: SettingsDataStore,
    private val updateManager: ComponentUpdateManager,
    private val downloadRepository: DownloadRepository,
    private val downloadEngine: DownloadEngine,
    private val mediaMerger: MediaMerger? = null,
    private val browserRepository: BrowserRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return SettingsViewModel(
        appContext = appContext,
        settingsDataStore = settingsDataStore,
        updateManager = updateManager,
        downloadRepository = downloadRepository,
        downloadEngine = downloadEngine,
        mediaMerger = mediaMerger,
        browserRepository = browserRepository,
      ) as T
    }
  }
}
