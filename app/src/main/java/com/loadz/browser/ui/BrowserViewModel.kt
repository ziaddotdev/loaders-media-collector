package com.loadz.browser.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.loadz.R
import com.loadz.browser.domain.BrowserBookmarkItem
import com.loadz.browser.domain.BrowserHistoryItem
import com.loadz.browser.domain.BrowserRepository
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.browser.domain.usecase.AddBookmarkUseCase
import com.loadz.browser.domain.usecase.AnalyzeCurrentPageUseCase
import com.loadz.browser.domain.usecase.RecordVisitUseCase
import com.loadz.browser.downloads.BrowserMediaHandoff
import com.loadz.browser.downloads.DirectDownloadTask
import com.loadz.browser.downloads.DirectFileDownloadManager
import com.loadz.browser.engine.BrowserWebViewFactory
import com.loadz.browser.engine.PendingDirectDownload
import com.loadz.browser.tabs.BrowserTabManager
import com.loadz.browser.tabs.BrowserTabState
import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.userMessage
import com.loadz.data.settings.SettingsDataStore
import com.loadz.domain.format.ResolvedFormatSelection
import com.loadz.domain.model.AppSettings
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.BrowserHomePageMode
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SaveLocationMode
import com.loadz.engine.cookies.BrowserCookieStore
import com.loadz.engine.policy.ContentPolicy
import com.loadz.engine.policy.ContentRefusal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface BrowserCommand {
  data class LoadUrl(val tabId: String, val url: String) : BrowserCommand
  data class ReloadTab(val tabId: String) : BrowserCommand
  data class StopTab(val tabId: String) : BrowserCommand
  data class GoBack(val tabId: String) : BrowserCommand
  data class GoForward(val tabId: String) : BrowserCommand
}

data class ExternalLinkPrompt(
  val url: String,
  val scheme: String,
)

data class BrowserUiState(
  val tabs: List<BrowserTabState> = emptyList(),
  val activeTab: BrowserTabState? = null,
  val evictTabIds: List<String> = emptyList(),
  val bookmarks: List<BrowserBookmarkItem> = emptyList(),
  val recentHistory: List<BrowserHistoryItem> = emptyList(),
  val allHistory: List<BrowserHistoryItem> = emptyList(),
  val isActivePageBookmarked: Boolean = false,
  val settings: AppSettings = AppSettings(),
  val isAnalyzingMedia: Boolean = false,
  val extractedMedia: MediaInfoResult? = null,
  val supportedAudioFormats: Set<AudioOutputFormat> = setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A),
  val directDownloads: List<DirectDownloadTask> = emptyList(),
  val pendingExternalLink: ExternalLinkPrompt? = null,
  val pendingDirectDownload: PendingDirectDownload? = null,
  val isPrivateProfileIsolated: Boolean = false,
  val snackbarMessage: String? = null,
)

class BrowserViewModel(
  private val appContext: Context,
  private val tabManager: BrowserTabManager,
  private val browserRepository: BrowserRepository,
  private val settingsDataStore: SettingsDataStore,
  private val analyzeCurrentPageUseCase: AnalyzeCurrentPageUseCase,
  private val recordVisitUseCase: RecordVisitUseCase,
  private val addBookmarkUseCase: AddBookmarkUseCase,
  private val mediaHandoff: BrowserMediaHandoff,
  private val directDownloadManager: DirectFileDownloadManager,
  private val cookieStore: BrowserCookieStore,
  private val diagnosticsLog: DiagnosticsLog,
) : ViewModel() {

  private val _commands = MutableSharedFlow<BrowserCommand>(extraBufferCapacity = 16)
  val commands: SharedFlow<BrowserCommand> = _commands.asSharedFlow()

  private val analyzingMediaState = MutableStateFlow(false)
  private val extractedMediaState = MutableStateFlow<MediaInfoResult?>(null)
  private val supportedAudioFormatsState = MutableStateFlow(
    setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A),
  )
  private val pendingExternalLinkState = MutableStateFlow<ExternalLinkPrompt?>(null)
  private val pendingDirectDownloadState = MutableStateFlow<PendingDirectDownload?>(null)
  private val snackbarMessageState = MutableStateFlow<String?>(null)
  private val isPrivateIsolatedState = MutableStateFlow(false)
  private var webViewFeaturesChecked = false

  private var analyzeJob: Job? = null

  private data class TransientState(
    val analyzing: Boolean,
    val extractedMedia: MediaInfoResult?,
    val audioFormats: Set<AudioOutputFormat>,
    val externalPrompt: ExternalLinkPrompt?,
    val directPrompt: PendingDirectDownload?,
    val message: String?,
    val isPrivateIsolated: Boolean,
  )

  private val transientFlow = combine(
    analyzingMediaState,
    extractedMediaState,
    supportedAudioFormatsState,
    pendingExternalLinkState,
    pendingDirectDownloadState,
    snackbarMessageState,
    isPrivateIsolatedState,
  ) { vals ->
    @Suppress("UNCHECKED_CAST")
    TransientState(
      analyzing = vals[0] as Boolean,
      extractedMedia = vals[1] as MediaInfoResult?,
      audioFormats = vals[2] as Set<AudioOutputFormat>,
      externalPrompt = vals[3] as ExternalLinkPrompt?,
      directPrompt = vals[4] as PendingDirectDownload?,
      message = vals[5] as String?,
      isPrivateIsolated = vals[6] as Boolean,
    )
  }

  val uiState: StateFlow<BrowserUiState> = combine(
    tabManager.snapshot,
    tabManager.evictTabEvents,
    browserRepository.observeBookmarks(),
    browserRepository.observeRecentHistory(limit = 10),
    browserRepository.observeHistory(),
    settingsDataStore.settingsFlow,
    directDownloadManager.tasks,
    transientFlow,
  ) { vals ->
    val tabSnap = vals[0] as com.loadz.browser.tabs.BrowserTabsSnapshot
    @Suppress("UNCHECKED_CAST")
    val evictions = vals[1] as List<String>
    @Suppress("UNCHECKED_CAST")
    val bookmarks = vals[2] as List<BrowserBookmarkItem>
    @Suppress("UNCHECKED_CAST")
    val recentHistory = vals[3] as List<BrowserHistoryItem>
    @Suppress("UNCHECKED_CAST")
    val allHistory = vals[4] as List<BrowserHistoryItem>
    val settings = vals[5] as AppSettings
    @Suppress("UNCHECKED_CAST")
    val directDownloads = vals[6] as List<DirectDownloadTask>
    val transient = vals[7] as TransientState

    val active = tabSnap.activeTab
    val activeUrl = active?.url?.trim()
    val isBookmarked = !activeUrl.isNullOrBlank() && bookmarks.any { it.url == activeUrl }

    BrowserUiState(
      tabs = tabSnap.tabs,
      activeTab = active,
      evictTabIds = evictions,
      bookmarks = bookmarks,
      recentHistory = recentHistory,
      allHistory = allHistory,
      isActivePageBookmarked = isBookmarked,
      settings = settings,
      isAnalyzingMedia = transient.analyzing,
      extractedMedia = transient.extractedMedia,
      supportedAudioFormats = transient.audioFormats,
      directDownloads = directDownloads,
      pendingExternalLink = transient.externalPrompt,
      pendingDirectDownload = transient.directPrompt,
      isPrivateProfileIsolated = transient.isPrivateIsolated,
      snackbarMessage = transient.message,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = BrowserUiState(
      tabs = tabManager.snapshot.value.tabs,
      activeTab = tabManager.snapshot.value.activeTab,
      isPrivateProfileIsolated = false,
    ),
  )

  init {
    viewModelScope.launch {
      supportedAudioFormatsState.value = mediaHandoff.supportedAudioOutputFormats()
    }
  }

  fun ensureWebViewFeaturesChecked() {
    if (webViewFeaturesChecked) return
    webViewFeaturesChecked = true
    isPrivateIsolatedState.value = BrowserWebViewFactory.isMultiProfileSupported()
  }

  fun submitAddressOrSearch(rawInput: String) {
    val active = tabManager.snapshot.value.activeTab ?: tabManager.openNewTab()
    val settings = uiState.value.settings.browser
    val resolved = BrowserUrlPolicy.resolveAddressInput(rawInput, settings)
    if (resolved == null) {
      snackbarMessageState.value = appContext.getString(R.string.error_invalid_url)
      return
    }
    navigateTabToUrl(active.id, resolved)
  }

  fun openUrlInActiveTab(url: String) {
    if (!BrowserUrlPolicy.isHttpOrHttps(url)) {
      snackbarMessageState.value = appContext.getString(R.string.error_invalid_url)
      return
    }
    val active = tabManager.snapshot.value.activeTab ?: tabManager.openNewTab()
    navigateTabToUrl(active.id, url.trim())
  }

  fun openUrlInNewTab(url: String, isIncognito: Boolean = false) {
    if (!BrowserUrlPolicy.isHttpOrHttps(url)) return
    // Refused before the tab exists, so there is no WebView to load anything.
    ContentPolicy.default().refusal(url.trim())?.let { refusal ->
      val target = tabManager.snapshot.value.activeTab
        ?: tabManager.openNewTab(isIncognito = isIncognito, activate = true)
      onContentBlocked(target.id, refusal)
      return
    }
    val created = tabManager.openNewTab(initialUrl = url.trim(), isIncognito = isIncognito, activate = true)
    _commands.tryEmit(BrowserCommand.LoadUrl(created.id, url.trim()))
  }

  fun openNewEmptyTab(isIncognito: Boolean = false) {
    val settings = uiState.value.settings.browser
    val initialUrl = if (settings.homePageMode == BrowserHomePageMode.CUSTOM_URL &&
      BrowserUrlPolicy.isHttpOrHttps(settings.customHomeUrl)
    ) {
      settings.customHomeUrl!!.trim()
    } else {
      null
    }
    val created = tabManager.openNewTab(initialUrl = initialUrl, isIncognito = isIncognito, activate = true)
    if (initialUrl != null) {
      ContentPolicy.default().refusal(initialUrl)?.let { refusal ->
        onContentBlocked(created.id, refusal)
        return
      }
      _commands.tryEmit(BrowserCommand.LoadUrl(created.id, initialUrl))
    }
  }

  fun openHomeInActiveTab() {
    val active = tabManager.snapshot.value.activeTab ?: return
    val settings = uiState.value.settings.browser
    val customHome = settings.customHomeUrl?.trim()
    if (settings.homePageMode == BrowserHomePageMode.CUSTOM_URL && BrowserUrlPolicy.isHttpOrHttps(customHome)) {
      navigateTabToUrl(active.id, customHome!!)
    } else {
      tabManager.updateTab(active.id) {
        it.copy(
          url = null,
          title = null,
          isLoading = false,
          progress = 0,
          canGoBack = false,
          canGoForward = false,
          errorDescription = null,
          sslErrorHost = null,
          rendererCrashed = false,
        )
      }
    }
  }

  fun selectTab(tabId: String) {
    tabManager.selectTab(tabId)
  }

  fun closeTab(tabId: String) {
    val closedLastPrivate = tabManager.closeTab(tabId)
    if (closedLastPrivate) {
      BrowserWebViewFactory.cleanupPrivateProfileIfSupported()
    }
  }

  fun closeAllTabs() {
    val hadPrivate = tabManager.closeAllTabs(createFreshNormalTab = true)
    if (hadPrivate) {
      BrowserWebViewFactory.cleanupPrivateProfileIfSupported()
    }
  }

  fun consumeEvictions(tabIds: List<String>) {
    tabManager.consumeEvictions(tabIds)
  }

  fun goBack() {
    val active = tabManager.snapshot.value.activeTab ?: return
    _commands.tryEmit(BrowserCommand.GoBack(active.id))
  }

  fun goForward() {
    val active = tabManager.snapshot.value.activeTab ?: return
    _commands.tryEmit(BrowserCommand.GoForward(active.id))
  }

  fun reloadOrStop() {
    val active = tabManager.snapshot.value.activeTab ?: return
    if (active.isLoading) {
      _commands.tryEmit(BrowserCommand.StopTab(active.id))
    } else if (!active.url.isNullOrBlank()) {
      tabManager.updateTab(active.id) {
        it.copy(errorDescription = null, sslErrorHost = null, rendererCrashed = false)
      }
      _commands.tryEmit(BrowserCommand.ReloadTab(active.id))
    }
  }

  private fun navigateTabToUrl(tabId: String, url: String) {
    // The same policy the engine uses, asked before the tab is pointed anywhere. Nothing is
    // fetched, because the WebView never sees the url.
    ContentPolicy.default().refusal(url)?.let { refusal ->
      onContentBlocked(tabId, refusal)
      return
    }
    tabManager.updateTab(tabId) {
      it.copy(
        url = url,
        isLoading = true,
        progress = 10,
        errorDescription = null,
        sslErrorHost = null,
        rendererCrashed = false,
        contentBlocked = false,
        blockedHost = null,
      )
    }
    _commands.tryEmit(BrowserCommand.LoadUrl(tabId, url))
  }

  /**
   * A page the content policy refused. The browser shows the same sentence the downloader shows,
   * looked up by the same reason code, and the url is dropped so no retry can pick it up.
   */
  fun onContentBlocked(tabId: String?, refusal: ContentRefusal) {
    diagnosticsLog.log("Browser", "Refused a page before load ${refusal.logLine()} path=browser")
    if (tabId == null) return
    tabManager.updateTab(tabId) {
      it.copy(
        url = null,
        isLoading = false,
        progress = 0,
        errorDescription = null,
        sslErrorHost = null,
        rendererCrashed = false,
        contentBlocked = true,
        blockedHost = refusal.host,
      )
    }
    _commands.tryEmit(BrowserCommand.StopTab(tabId))
  }

  fun onPageStarted(tabId: String, url: String) {
    tabManager.updateTab(tabId) {
      it.copy(
        url = url,
        isLoading = true,
        progress = 15,
        errorDescription = null,
        sslErrorHost = null,
        rendererCrashed = false,
        contentBlocked = false,
        blockedHost = null,
      )
    }
  }

  fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
    val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() && it != url }
    tabManager.updateTab(tabId) { tab ->
      tab.copy(
        url = url,
        title = cleanTitle ?: tab.title,
        isLoading = false,
        progress = 100,
        canGoBack = canGoBack,
        canGoForward = canGoForward,
      )
    }
    val isIncognito = tabManager.snapshot.value.tabs.firstOrNull { it.id == tabId }?.isIncognito ?: false
    viewModelScope.launch {
      recordVisitUseCase(url = url, title = cleanTitle, isIncognito = isIncognito)
    }
  }

  /**
   * Keeps the cookies of the page the in-app browser is on, so a site the user signed in to can be
   * downloaded. Incognito tabs are skipped: their cookies are meant to disappear with the tab.
   */
  fun onPageCookies(url: String, cookieHeader: String?, userAgent: String?, isIncognito: Boolean = false) {
    if (isIncognito || cookieHeader.isNullOrBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      runCatching { cookieStore.saveFromBrowser(url, cookieHeader, userAgent) }
    }
  }

  fun onHistoryUpdated(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
    val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() && it != url }
    tabManager.updateTab(tabId) { tab ->
      tab.copy(
        url = url,
        title = cleanTitle ?: tab.title,
        canGoBack = canGoBack,
        canGoForward = canGoForward,
      )
    }
  }

  fun onProgressChanged(tabId: String, progress: Int) {
    tabManager.updateTab(tabId) {
      it.copy(
        progress = progress,
        isLoading = progress < 100,
      )
    }
  }

  fun onTitleChanged(tabId: String, title: String?) {
    val clean = title?.trim()?.takeIf { it.isNotEmpty() } ?: return
    tabManager.updateTab(tabId) { it.copy(title = clean) }
  }

  fun onSslError(tabId: String, host: String) {
    tabManager.updateTab(tabId) {
      it.copy(
        isLoading = false,
        progress = 0,
        sslErrorHost = host,
      )
    }
  }

  fun onPageError(tabId: String, description: String) {
    tabManager.updateTab(tabId) {
      it.copy(
        isLoading = false,
        progress = 0,
        errorDescription = description,
      )
    }
  }

  fun onRenderProcessGone(tabId: String) {
    tabManager.updateTab(tabId) {
      it.copy(
        isLoading = false,
        progress = 0,
        rendererCrashed = true,
      )
    }
  }

  fun onExternalSchemeRequested(url: String, scheme: String) {
    pendingExternalLinkState.value = ExternalLinkPrompt(url = url, scheme = scheme)
  }

  fun dismissExternalLinkPrompt() {
    pendingExternalLinkState.value = null
  }

  fun onBlockedScheme(scheme: String) {
    snackbarMessageState.value = appContext.getString(R.string.browser_external_link_blocked, scheme)
  }

  fun onDirectDownloadPrompt(pending: PendingDirectDownload) {
    pendingDirectDownloadState.value = pending
  }

  fun dismissDirectDownloadPrompt() {
    pendingDirectDownloadState.value = null
  }

  fun onUnsupportedDirectDownload() {
    snackbarMessageState.value = appContext.getString(R.string.browser_direct_dl_unsupported)
  }

  fun confirmDirectDownload(pending: PendingDirectDownload, explicitSafUri: Uri? = null) {
    pendingDirectDownloadState.value = null
    directDownloadManager.startDownload(pending, explicitSafUri)
  }

  fun pauseDirectDownload(taskId: String) = directDownloadManager.pause(taskId)
  fun resumeDirectDownload(taskId: String) = directDownloadManager.resume(taskId)
  fun cancelDirectDownload(taskId: String) = directDownloadManager.cancel(taskId)
  fun removeDirectDownload(taskId: String) = directDownloadManager.removeEntry(taskId)

  fun toggleBookmarkForActiveTab() {
    val active = uiState.value.activeTab ?: return
    val url = active.url?.trim()
    if (!BrowserUrlPolicy.isHttpOrHttps(url)) return
    viewModelScope.launch {
      if (uiState.value.isActivePageBookmarked) {
        browserRepository.removeBookmarkByUrl(url!!)
        snackbarMessageState.value = appContext.getString(R.string.browser_bookmark_removed)
      } else {
        val added = addBookmarkUseCase(url, active.title)
        if (added) {
          snackbarMessageState.value = appContext.getString(R.string.browser_bookmark_added)
        }
      }
    }
  }

  fun updateBookmark(id: String, title: String, url: String, onInvalidUrl: () -> Unit) {
    if (!BrowserUrlPolicy.isHttpOrHttps(url)) {
      onInvalidUrl()
      return
    }
    viewModelScope.launch {
      browserRepository.updateBookmark(id, title, url)
    }
  }

  fun removeBookmarkById(id: String) {
    viewModelScope.launch { browserRepository.removeBookmarkById(id) }
  }

  fun deleteHistoryItem(id: String) {
    viewModelScope.launch { browserRepository.deleteHistoryItem(id) }
  }

  fun clearHistory() {
    viewModelScope.launch {
      browserRepository.clearHistory()
      snackbarMessageState.value = appContext.getString(R.string.browser_history_cleared)
    }
  }

  fun analyzeCurrentPage() {
    val active = uiState.value.activeTab
    val url = active?.url?.trim()
    if (!BrowserUrlPolicy.isHttpOrHttps(url)) {
      snackbarMessageState.value = appContext.getString(R.string.browser_analyze_need_url)
      return
    }
    if (analyzingMediaState.value) return

    analyzeJob?.cancel()
    analyzeJob = viewModelScope.launch {
      analyzingMediaState.value = true
      try {
        val result = analyzeCurrentPageUseCase(url)
        if (result.isSuccess) {
          extractedMediaState.value = result.getOrThrow()
        } else {
          val err = result.exceptionOrNull()
          val msg = if (err is AppError) {
            err.userMessage(appContext)
          } else {
            appContext.getString(R.string.error_extract_failed)
          }
          snackbarMessageState.value = msg
        }
      } finally {
        analyzingMediaState.value = false
        analyzeJob = null
      }
    }
  }

  fun dismissFormatSheet() {
    extractedMediaState.value = null
  }

  fun startMediaDownload(selection: ResolvedFormatSelection, preset: QualityPreset) {
    val media = extractedMediaState.value ?: return
    extractedMediaState.value = null
    viewModelScope.launch {
      val res = mediaHandoff.enqueueMediaDownload(media, selection, preset)
      if (res.isSuccess) {
        snackbarMessageState.value = appContext.getString(R.string.browser_media_enqueued, media.title)
      } else {
        val err = res.exceptionOrNull()
        snackbarMessageState.value = if (err is AppError) {
          err.userMessage(appContext)
        } else {
          appContext.getString(R.string.error_extract_failed)
        }
      }
    }
  }

  fun saveDestinationLabel(settings: AppSettings): String {
    return when (settings.saveLocationMode) {
      SaveLocationMode.DOWNLOADS -> appContext.getString(R.string.save_loc_downloads)
      SaveLocationMode.MOVIES -> appContext.getString(R.string.save_loc_movies)
      SaveLocationMode.CUSTOM_SAF -> settings.customSafDisplayName
        ?: appContext.getString(R.string.save_loc_custom)
    }
  }

  fun consumeMessage() {
    snackbarMessageState.value = null
  }

  fun showMessage(msg: String) {
    snackbarMessageState.value = msg
  }

  class Factory(
    private val appContext: Context,
    private val tabManager: BrowserTabManager,
    private val browserRepository: BrowserRepository,
    private val settingsDataStore: SettingsDataStore,
    private val analyzeCurrentPageUseCase: AnalyzeCurrentPageUseCase,
    private val recordVisitUseCase: RecordVisitUseCase,
    private val addBookmarkUseCase: AddBookmarkUseCase,
    private val mediaHandoff: BrowserMediaHandoff,
    private val directDownloadManager: DirectFileDownloadManager,
    private val cookieStore: BrowserCookieStore,
    private val diagnosticsLog: DiagnosticsLog,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return BrowserViewModel(
        appContext = appContext,
        tabManager = tabManager,
        browserRepository = browserRepository,
        settingsDataStore = settingsDataStore,
        analyzeCurrentPageUseCase = analyzeCurrentPageUseCase,
        recordVisitUseCase = recordVisitUseCase,
        addBookmarkUseCase = addBookmarkUseCase,
        mediaHandoff = mediaHandoff,
        directDownloadManager = directDownloadManager,
        cookieStore = cookieStore,
        diagnosticsLog = diagnosticsLog,
      ) as T
    }
  }
}
