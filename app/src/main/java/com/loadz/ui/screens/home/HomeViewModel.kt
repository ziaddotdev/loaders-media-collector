package com.loadz.ui.screens.home

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.loadz.R
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.core.AppError
import com.loadz.core.ErrorCode
import com.loadz.core.Formatters
import com.loadz.core.SafeNetworkGuard
import com.loadz.core.localizedMessage
import com.loadz.core.userMessage
import com.loadz.data.repository.DownloadRepository
import com.loadz.data.settings.SettingsDataStore
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.format.PlaylistAndSubtitleRules
import com.loadz.domain.format.ResolvedFormatSelection
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.AppSettings
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.ComponentRecord
import com.loadz.domain.model.ComponentUpdateStatus
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.PlaylistEntry
import com.loadz.domain.model.PlaylistInfoResult
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SubtitleDownloadOptions
import com.loadz.domain.model.SubtitleMode
import com.loadz.domain.updates.ComponentUpdateManager
import com.loadz.domain.updates.UpdateProgressState
import com.loadz.download.DownloadQueueManager
import com.loadz.media.MediaStoreSaver
import com.loadz.ui.components.AnalyzerPhase
import com.loadz.ui.screens.settings.SimpleUpdateStatus
import com.loadz.ui.screens.settings.SimpleUpdateUiState
import com.loadz.updates.OfficialComponentUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SharedLocalFileItem(
  val uri: Uri,
  val displayName: String,
  val mimeType: String,
  val sizeBytes: Long?,
  val extension: String,
)

data class SharedLocalMediaUiState(
  val files: List<SharedLocalFileItem>,
  val isSaving: Boolean = false,
  val errorMessage: String? = null,
) {
  val totalSizeBytes: Long?
    get() {
      val known = files.mapNotNull { it.sizeBytes }
      return if (known.size == files.size && known.isNotEmpty()) known.sum() else null
    }
}

data class HomeUiState(
  val urlInput: String = "",
  val clipboardUrl: String? = null,
  val isAnalyzing: Boolean = false,
  val analysisPhase: AnalyzerPhase = AnalyzerPhase.Idle,
  val extractedMedia: MediaInfoResult? = null,
  val extractedPlaylist: PlaylistInfoResult? = null,
  val playlistPromptUrl: String? = null,
  val errorMessage: String? = null,
  val activeTasks: List<DownloadTaskRecord> = emptyList(),
  val completedCount: Int = 0,
  val settings: AppSettings = AppSettings(),
  val enqueuedEventMessage: String? = null,
  val localSavedEventMessage: String? = null,
  val sharedLocalMedia: SharedLocalMediaUiState? = null,
  val updates: SimpleUpdateUiState = SimpleUpdateUiState(),
  val supportedAudioFormats: Set<AudioOutputFormat> = setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A),
  /** True until the first read of the database lands, so the list can show placeholders. */
  val isLoading: Boolean = true,
)

class HomeViewModel(
  private val appContext: Context,
  private val downloadEngine: DownloadEngine,
  private val queueManager: DownloadQueueManager,
  private val settingsDataStore: SettingsDataStore,
  private val updateManager: ComponentUpdateManager,
  private val downloadRepository: DownloadRepository,
  private val mediaMerger: MediaMerger? = null,
  private val mediaStoreSaver: MediaStoreSaver? = null,
) : ViewModel() {

  private val urlInputState = MutableStateFlow("")
  private val clipboardUrlState = MutableStateFlow<String?>(null)
  private val analysisPhaseState = MutableStateFlow(AnalyzerPhase.Idle)
  private val extractedMediaState = MutableStateFlow<MediaInfoResult?>(null)
  private val extractedPlaylistState = MutableStateFlow<PlaylistInfoResult?>(null)
  private val playlistPromptUrlState = MutableStateFlow<String?>(null)
  private val errorState = MutableStateFlow<String?>(null)
  private val enqueuedNoticeState = MutableStateFlow<String?>(null)
  private val localSavedNoticeState = MutableStateFlow<String?>(null)
  private val sharedLocalMediaState = MutableStateFlow<SharedLocalMediaUiState?>(null)
  private val updatingState = MutableStateFlow(false)
  private val supportedAudioFormatsState = MutableStateFlow(
    setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A),
  )

  init {
    if (mediaMerger != null) {
      viewModelScope.launch {
        supportedAudioFormatsState.value = withContext(Dispatchers.IO) {
          runCatching { mediaMerger.supportedAudioOutputFormats() }
            .getOrDefault(setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A))
        }
      }
    }
  }

  private data class DraftInputState(
    val url: String,
    val clipboardUrl: String?,
    val phase: AnalyzerPhase,
    val extractedMedia: MediaInfoResult?,
    val extractedPlaylist: PlaylistInfoResult?,
    val playlistPromptUrl: String?,
    val error: String?,
    val sharedLocalMedia: SharedLocalMediaUiState?,
    val localSavedNotice: String?,
  )

  private val shareAndLocalFlow = combine(
    sharedLocalMediaState,
    localSavedNoticeState,
    extractedPlaylistState,
    playlistPromptUrlState,
  ) { sharedLocal, savedNotice, playlist, promptUrl ->
    arrayOf(sharedLocal, savedNotice, playlist, promptUrl)
  }

  private val draftFlow = combine(
    urlInputState,
    clipboardUrlState,
    analysisPhaseState,
    extractedMediaState,
    errorState,
    shareAndLocalFlow,
  ) { values ->
    val url = values[0] as String
    val clip = values[1] as String?
    val phase = values[2] as AnalyzerPhase
    val media = values[3] as MediaInfoResult?
    val err = values[4] as String?
    @Suppress("UNCHECKED_CAST")
    val extra = values[5] as Array<Any?>
    val sharedLocal = extra[0] as SharedLocalMediaUiState?
    val savedNotice = extra[1] as String?
    val playlist = extra[2] as PlaylistInfoResult?
    val promptUrl = extra[3] as String?
    DraftInputState(url, clip, phase, media, playlist, promptUrl, err, sharedLocal, savedNotice)
  }

  val uiState: StateFlow<HomeUiState> = combine(
    draftFlow,
    queueManager.tasksFlow,
    settingsDataStore.settingsFlow,
    enqueuedNoticeState,
    updateManager.observeComponents(),
    updateManager.updateProgress,
    updatingState,
    supportedAudioFormatsState,
  ) { values ->
    val draft = values[0] as DraftInputState
    @Suppress("UNCHECKED_CAST")
    val tasks = values[1] as List<DownloadTaskRecord>
    val settings = values[2] as AppSettings
    val notice = values[3] as String?
    @Suppress("UNCHECKED_CAST")
    val components = values[4] as List<ComponentRecord>
    val updateProgress = values[5] as UpdateProgressState
    val updating = values[6] as Boolean
    @Suppress("UNCHECKED_CAST")
    val supportedAudioFormats = values[7] as Set<AudioOutputFormat>

    val ytDlp = components.firstOrNull { it.componentId == OfficialComponentUpdateManager.ID_YT_DLP }
    val hasVerifiedAvailable = ytDlp != null &&
      ytDlp.updateStatus == ComponentUpdateStatus.UPDATE_AVAILABLE &&
      !ytDlp.downloadAssetUrl.isNullOrBlank() &&
      OfficialComponentUpdateManager.isValidSha256Hex(ytDlp.checksum)

    val attemptFresh = ytDlp?.updateAttemptStartedAt
      ?.let { System.currentTimeMillis() - it < 10 * 60_000L } == true

    val updateStatus = when {
      ytDlp?.updateStatus == ComponentUpdateStatus.UPDATING && attemptFresh ->
        SimpleUpdateStatus.UPDATING
      hasVerifiedAvailable -> SimpleUpdateStatus.UPDATE_AVAILABLE
      else -> SimpleUpdateStatus.UP_TO_DATE
    }

    val active = tasks.filter { it.status.isActiveWork || it.status == DownloadStatus.PAUSED }
    val completedCount = tasks.count { it.status == DownloadStatus.COMPLETED }
    val isBusy = draft.phase == AnalyzerPhase.Analyzing || draft.phase == AnalyzerPhase.ResolvingFormats

    HomeUiState(
      urlInput = draft.url,
      clipboardUrl = draft.clipboardUrl,
      isAnalyzing = isBusy,
      analysisPhase = draft.phase,
      extractedMedia = draft.extractedMedia,
      extractedPlaylist = draft.extractedPlaylist,
      playlistPromptUrl = draft.playlistPromptUrl,
      errorMessage = draft.error,
      activeTasks = active,
      completedCount = completedCount,
      settings = settings,
      enqueuedEventMessage = notice,
      localSavedEventMessage = draft.localSavedNotice,
      sharedLocalMedia = draft.sharedLocalMedia,
      updates = SimpleUpdateUiState(
        status = updateStatus,
        latestVersion = if (hasVerifiedAvailable) ytDlp?.latestKnownVersion else null,
        updateSizeBytes = if (hasVerifiedAvailable) ytDlp?.updateSizeBytes else null,
        progress = if (updateStatus == SimpleUpdateStatus.UPDATING) updateProgress else UpdateProgressState(),
      ),
      supportedAudioFormats = supportedAudioFormats,
      isLoading = false,
    )
  }.flowOn(Dispatchers.Default).stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = HomeUiState(),
  )

  fun onUrlChanged(newUrl: String) {
    urlInputState.value = newUrl
    if (errorState.value != null) errorState.value = null
    if (analysisPhaseState.value == AnalyzerPhase.Failed ||
      analysisPhaseState.value == AnalyzerPhase.Pasting ||
      analysisPhaseState.value == AnalyzerPhase.Ready
    ) {
      analysisPhaseState.value = AnalyzerPhase.Idle
    }
  }

  fun onClipboardTextChecked(rawText: String?) {
    val found = Formatters.extractFirstHttpUrl(rawText)
    if (found != null && found != urlInputState.value.trim()) {
      clipboardUrlState.value = found
    } else {
      clipboardUrlState.value = null
    }
  }

  fun applyClipboardUrl() {
    val found = clipboardUrlState.value ?: return
    urlInputState.value = found
    clipboardUrlState.value = null
    errorState.value = null
    analysisPhaseState.value = AnalyzerPhase.Pasting
  }

  fun handleSharedText(sharedText: String?) {
    val raw = sharedText?.trim().orEmpty()
    if (raw.isEmpty()) {
      handleInvalidShare(isBlockedUnsafe = false)
      return
    }
    if (BrowserUrlPolicy.isBlockedDangerousScheme(raw)) {
      handleInvalidShare(isBlockedUnsafe = true)
      return
    }
    val candidate = Formatters.extractFirstAnyHttpLikeUrl(raw)
      ?: BrowserUrlPolicy.normalizeWebLinkOrNull(raw)
    if (candidate == null) {
      handleInvalidShare(isBlockedUnsafe = false)
      return
    }
    if (BrowserUrlPolicy.isBlockedDangerousScheme(candidate) || !SafeNetworkGuard.isSafePublicHttpUrl(candidate)) {
      handleInvalidShare(isBlockedUnsafe = true)
      return
    }

    analyzeJob?.cancel()
    analyzeJob = null
    sharedLocalMediaState.value = null
    extractedMediaState.value = null
    extractedPlaylistState.value = null
    playlistPromptUrlState.value = null
    errorState.value = null
    urlInputState.value = candidate
    clipboardUrlState.value = null
    analysisPhaseState.value = AnalyzerPhase.Pasting
    analyzeUrl()
  }

  fun handleInvalidShare(isBlockedUnsafe: Boolean) {
    analyzeJob?.cancel()
    analyzeJob = null
    sharedLocalMediaState.value = null
    extractedMediaState.value = null
    analysisPhaseState.value = AnalyzerPhase.Failed
    errorState.value = appContext.getString(
      if (isBlockedUnsafe) R.string.share_unsafe_link_blocked else R.string.share_invalid_link_error,
    )
  }

  fun handleUnsupportedSharedFile() {
    analyzeJob?.cancel()
    analyzeJob = null
    sharedLocalMediaState.value = null
    extractedMediaState.value = null
    analysisPhaseState.value = AnalyzerPhase.Failed
    errorState.value = appContext.getString(R.string.share_unsupported_file)
  }

  fun handleSharedLocalVideos(uris: List<Uri>, mimeType: String?) {
    if (uris.isEmpty()) {
      handleUnsupportedSharedFile()
      return
    }
    analyzeJob?.cancel()
    analyzeJob = null
    extractedMediaState.value = null
    errorState.value = null

    val saver = mediaStoreSaver
    if (saver == null) {
      handleUnsupportedSharedFile()
      return
    }

    viewModelScope.launch {
      val inspected = withContext(Dispatchers.IO) {
        uris.mapNotNull { uri ->
          saver.inspectLocalUriMetadata(uri, mimeType)?.let { meta ->
            SharedLocalFileItem(
              uri = meta.uri,
              displayName = meta.displayName,
              mimeType = meta.mimeType,
              sizeBytes = meta.sizeBytes,
              extension = meta.extension,
            )
          }
        }
      }
      if (inspected.isEmpty()) {
        handleUnsupportedSharedFile()
      } else {
        sharedLocalMediaState.value = SharedLocalMediaUiState(files = inspected)
      }
    }
  }

  fun dismissSharedLocalMedia() {
    if (sharedLocalMediaState.value?.isSaving == true) return
    sharedLocalMediaState.value = null
  }

  fun saveSharedLocalVideos() {
    val current = sharedLocalMediaState.value ?: return
    val saver = mediaStoreSaver ?: return
    if (current.isSaving || current.files.isEmpty()) return

    sharedLocalMediaState.value = current.copy(isSaving = true, errorMessage = null)
    viewModelScope.launch {
      val settings = runCatching { settingsDataStore.settingsFlow.first() }.getOrDefault(AppSettings())
      var savedCount = 0
      var firstError: String? = null
      withContext(Dispatchers.IO) {
        for (item in current.files) {
          val res = saver.saveStreamToDestination(
            sourceUri = item.uri,
            desiredBaseName = item.displayName,
            containerExt = item.extension,
            mimeType = item.mimeType,
            settings = settings,
          )
          if (res.isSuccess) {
            savedCount++
          } else if (firstError == null) {
            firstError = AppError.localizedMessage(appContext, res.exceptionOrNull())
          }
        }
      }
      if (savedCount > 0) {
        sharedLocalMediaState.value = null
        localSavedNoticeState.value = appContext.resources.getQuantityString(
          R.plurals.share_local_video_saved_msg,
          savedCount,
          savedCount,
        )
      } else {
        sharedLocalMediaState.value = current.copy(
          isSaving = false,
          errorMessage = firstError ?: appContext.getString(R.string.share_local_video_failed),
        )
      }
    }
  }

  fun consumeLocalSavedNotice() {
    localSavedNoticeState.value = null
  }

  private var analyzeJob: kotlinx.coroutines.Job? = null

  fun clearUrl() {
    analyzeJob?.cancel()
    analyzeJob = null
    analysisPhaseState.value = AnalyzerPhase.Idle
    urlInputState.value = ""
    errorState.value = null
  }

  fun analyzeUrl() {
    val rawCandidate = urlInputState.value.trim()
    val candidate = com.loadz.browser.domain.BrowserUrlPolicy.normalizeWebLinkOrNull(rawCandidate) ?: rawCandidate
    if (!Formatters.isValidHttpUrl(candidate) || !com.loadz.core.SafeNetworkGuard.isSafePublicHttpUrl(candidate)) {
      errorState.value = AppError(ErrorCode.INVALID_URL).userMessage(appContext)
      analysisPhaseState.value = AnalyzerPhase.Failed
      return
    }
    if (analysisPhaseState.value == AnalyzerPhase.Analyzing ||
      analysisPhaseState.value == AnalyzerPhase.ResolvingFormats
    ) {
      return
    }

    analyzeJob = viewModelScope.launch {
      analysisPhaseState.value = AnalyzerPhase.Analyzing
      errorState.value = null
      playlistPromptUrlState.value = null
      try {
        if (PlaylistAndSubtitleRules.isDedicatedPlaylistUrl(candidate)) {
          val playlist = downloadEngine.extractPlaylist(candidate)
          if (playlist.entries.isEmpty()) {
            errorState.value = appContext.getString(R.string.playlist_empty_error)
            analysisPhaseState.value = AnalyzerPhase.Failed
          } else {
            extractedMediaState.value = null
            extractedPlaylistState.value = playlist
            analysisPhaseState.value = AnalyzerPhase.Ready
          }
        } else {
          val result = downloadEngine.extractMedia(candidate)
          analysisPhaseState.value = AnalyzerPhase.ResolvingFormats
          val postPlaylist = result.postPlaylist
          if (postPlaylist != null) {
            // One post, several videos: show them so the user picks, instead of taking the first.
            extractedMediaState.value = null
            extractedPlaylistState.value = postPlaylist
            playlistPromptUrlState.value = null
          } else {
            extractedPlaylistState.value = null
            extractedMediaState.value = result
            playlistPromptUrlState.value = candidate.takeIf { PlaylistAndSubtitleRules.hasPlaylistParam(it) }
          }
          analysisPhaseState.value = AnalyzerPhase.Ready
        }
      } catch (c: kotlinx.coroutines.CancellationException) {
        analysisPhaseState.value = AnalyzerPhase.Idle
        throw c
      } catch (t: Throwable) {
        val appErr = AppError.fromEngineThrowable(t)
        errorState.value = appErr.userMessage(appContext)
        analysisPhaseState.value = AnalyzerPhase.Failed
      } finally {
        analyzeJob = null
      }
    }
  }

  fun analyzePlaylist(url: String) {
    val candidate = BrowserUrlPolicy.normalizeWebLinkOrNull(url.trim()) ?: url.trim()
    if (!Formatters.isValidHttpUrl(candidate) || !SafeNetworkGuard.isSafePublicHttpUrl(candidate)) {
      errorState.value = AppError(ErrorCode.INVALID_URL).userMessage(appContext)
      analysisPhaseState.value = AnalyzerPhase.Failed
      return
    }
    analyzeJob?.cancel()
    extractedMediaState.value = null
    playlistPromptUrlState.value = null
    analyzeJob = viewModelScope.launch {
      analysisPhaseState.value = AnalyzerPhase.Analyzing
      errorState.value = null
      try {
        val playlist = downloadEngine.extractPlaylist(candidate)
        if (playlist.entries.isEmpty()) {
          errorState.value = appContext.getString(R.string.playlist_empty_error)
          analysisPhaseState.value = AnalyzerPhase.Failed
        } else {
          extractedPlaylistState.value = playlist
          analysisPhaseState.value = AnalyzerPhase.Ready
        }
      } catch (c: kotlinx.coroutines.CancellationException) {
        analysisPhaseState.value = AnalyzerPhase.Idle
        throw c
      } catch (t: Throwable) {
        val appErr = AppError.fromEngineThrowable(t)
        errorState.value = appErr.userMessage(appContext)
        analysisPhaseState.value = AnalyzerPhase.Failed
      } finally {
        analyzeJob = null
      }
    }
  }

  fun dismissFormatSheet() {
    extractedMediaState.value = null
    playlistPromptUrlState.value = null
    if (analysisPhaseState.value == AnalyzerPhase.Ready) {
      analysisPhaseState.value = AnalyzerPhase.Idle
    }
  }

  fun dismissPlaylistSheet() {
    extractedPlaylistState.value = null
    if (analysisPhaseState.value == AnalyzerPhase.Ready) {
      analysisPhaseState.value = AnalyzerPhase.Idle
    }
  }

  fun startDownload(
    selection: ResolvedFormatSelection,
    preset: QualityPreset,
    subtitleOptions: SubtitleDownloadOptions? = null,
  ) {
    val media = extractedMediaState.value ?: return
    extractedMediaState.value = null
    playlistPromptUrlState.value = null
    viewModelScope.launch {
      val result = queueManager.enqueueDownload(media, selection, preset, subtitleOptions)
      if (result.isFailure) {
        val err = result.exceptionOrNull()
        val msg = AppError.localizedMessage(appContext, err)
        errorState.value = msg
        analysisPhaseState.value = AnalyzerPhase.Failed
      } else {
        urlInputState.value = ""
        enqueuedNoticeState.value = media.title
        analysisPhaseState.value = AnalyzerPhase.Idle
      }
    }
  }

  fun startPlaylistDownload(
    selectedEntries: List<PlaylistEntry>,
    preset: QualityPreset,
    downloadSubtitles: Boolean,
    subtitleMode: SubtitleMode,
  ) {
    val playlist = extractedPlaylistState.value ?: return
    extractedPlaylistState.value = null
    if (selectedEntries.isEmpty()) {
      analysisPhaseState.value = AnalyzerPhase.Idle
      return
    }
    viewModelScope.launch {
      val result = queueManager.enqueuePlaylist(
        playlist = playlist,
        selectedEntries = selectedEntries,
        preset = preset,
        downloadSubtitles = downloadSubtitles,
        subtitleMode = subtitleMode,
      )
      if (result.isFailure) {
        val err = result.exceptionOrNull()
        val msg = AppError.localizedMessage(appContext, err)
        errorState.value = msg
        analysisPhaseState.value = AnalyzerPhase.Failed
      } else {
        urlInputState.value = ""
        val msg = appContext.resources.getQuantityString(
          R.plurals.playlist_enqueued_toast,
          selectedEntries.size,
          selectedEntries.size,
        )
        enqueuedNoticeState.value = msg
        analysisPhaseState.value = AnalyzerPhase.Idle
      }
    }
  }

  fun startUpdate() = viewModelScope.launch {
    updateManager.startUpdateInBackground(OfficialComponentUpdateManager.ID_YT_DLP).await()
  }

  fun consumeEnqueuedNotice() {
    enqueuedNoticeState.value = null
  }

  fun pauseTask(taskId: String) = queueManager.pause(taskId)
  fun resumeTask(taskId: String) = queueManager.resume(taskId)
  fun cancelTask(taskId: String) = queueManager.cancel(taskId)
  fun retryTask(taskId: String) = queueManager.retry(taskId)

  class Factory(
    private val appContext: Context,
    private val downloadEngine: DownloadEngine,
    private val queueManager: DownloadQueueManager,
    private val settingsDataStore: SettingsDataStore,
    private val updateManager: ComponentUpdateManager,
    private val downloadRepository: DownloadRepository,
    private val mediaMerger: MediaMerger? = null,
    private val mediaStoreSaver: MediaStoreSaver? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return HomeViewModel(
        appContext = appContext,
        downloadEngine = downloadEngine,
        queueManager = queueManager,
        settingsDataStore = settingsDataStore,
        updateManager = updateManager,
        downloadRepository = downloadRepository,
        mediaMerger = mediaMerger,
        mediaStoreSaver = mediaStoreSaver,
      ) as T
    }
  }
}
