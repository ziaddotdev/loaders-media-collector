package com.loadz

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.core.AndroidFormatters
import com.loadz.core.AppError
import com.loadz.core.AppLinkParser
import com.loadz.core.Formatters
import com.loadz.core.IncomingNavigationTarget
import com.loadz.core.LocalizedAppWrapper
import com.loadz.core.localizedMessage
import com.loadz.core.userMessage
import com.loadz.data.settings.SettingsDataStore
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.format.ResolvedFormatSelection
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.AppSettings
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SaveLocationMode
import com.loadz.domain.model.ThemeMode
import com.loadz.download.DownloadQueueManager
import com.loadz.media.MediaStoreSaver
import com.loadz.ui.components.AnalyzerPhase
import com.loadz.ui.components.AppLicenseDialog
import com.loadz.ui.components.FormatSelectionSheetContent
import com.loadz.ui.components.LoadersErrorState
import com.loadz.ui.components.LoadersExpressiveProgressBar
import com.loadz.ui.components.LoadersPrimaryButton
import com.loadz.ui.components.LoadersWordmark
import com.loadz.ui.components.rememberReduceMotion
import com.loadz.ui.screens.home.SharedLocalFileItem
import com.loadz.ui.screens.home.SharedLocalMediaUiState
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ExternalSharePopupContentState {
  data class Analyzing(val url: String) : ExternalSharePopupContentState
  data class FormatsReady(val url: String, val mediaInfo: MediaInfoResult) : ExternalSharePopupContentState
  data class LocalVideos(val localMedia: SharedLocalMediaUiState) : ExternalSharePopupContentState
  data class Error(
    val message: String,
    val retryUrl: String? = null,
    val openBrowserUrl: String? = null,
  ) : ExternalSharePopupContentState
}

data class ExternalSharePopupUiState(
  val content: ExternalSharePopupContentState? = null,
  val settings: AppSettings = AppSettings(),
  val supportedAudioFormats: Set<AudioOutputFormat> = setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A),
  val finishWithToastMessage: String? = null,
)

class ExternalShareViewModel(
  private val appContext: Context,
  private val downloadEngine: DownloadEngine,
  private val queueManager: DownloadQueueManager,
  private val settingsDataStore: SettingsDataStore,
  private val mediaMerger: MediaMerger,
  private val mediaStoreSaver: MediaStoreSaver,
) : ViewModel() {

  private val contentState = MutableStateFlow<ExternalSharePopupContentState?>(null)
  private val supportedAudioFormatsState = MutableStateFlow(
    setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A),
  )
  private val finishWithToastState = MutableStateFlow<String?>(null)
  private var activeJob: Job? = null

  init {
    viewModelScope.launch {
      supportedAudioFormatsState.value = withContext(Dispatchers.IO) {
        runCatching { mediaMerger.supportedAudioOutputFormats() }
          .getOrDefault(setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A))
      }
    }
  }

  val uiState: StateFlow<ExternalSharePopupUiState> = combine(
    contentState,
    settingsDataStore.settingsFlow.onStart { emit(AppSettings()) },
    supportedAudioFormatsState,
    finishWithToastState,
  ) { content, settings, audioFormats, finishToast ->
    ExternalSharePopupUiState(
      content = content,
      settings = settings,
      supportedAudioFormats = audioFormats,
      finishWithToastMessage = finishToast,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = ExternalSharePopupUiState(),
  )

  fun handleTarget(target: IncomingNavigationTarget) {
    finishWithToastState.value = null
    isEnqueuing = false
    when (target) {
      is IncomingNavigationTarget.AnalyzeMediaUrl -> analyzeUrl(target.url)
      is IncomingNavigationTarget.SharedLocalVideos -> loadSharedLocalVideos(target.uris, target.mimeType)
      is IncomingNavigationTarget.InvalidShareInput -> {
        activeJob?.cancel()
        activeJob = null
        contentState.value = ExternalSharePopupContentState.Error(
          message = appContext.getString(
            if (target.isBlockedUnsafe) R.string.share_unsafe_link_blocked else R.string.share_invalid_link_error,
          ),
        )
      }
      is IncomingNavigationTarget.UnsupportedSharedFile -> {
        activeJob?.cancel()
        activeJob = null
        contentState.value = ExternalSharePopupContentState.Error(
          message = appContext.getString(R.string.share_unsupported_file),
        )
      }
      else -> Unit
    }
  }

  fun analyzeUrl(url: String) {
    val cleanUrl = url.trim()
    finishWithToastState.value = null
    isEnqueuing = false
    activeJob?.cancel()
    contentState.value = ExternalSharePopupContentState.Analyzing(cleanUrl)
    activeJob = viewModelScope.launch {
      try {
        val result = downloadEngine.extractMedia(cleanUrl)
        contentState.value = ExternalSharePopupContentState.FormatsReady(
          url = cleanUrl,
          mediaInfo = result,
        )
      } catch (c: CancellationException) {
        throw c
      } catch (t: Throwable) {
        val appErr = AppError.fromEngineThrowable(t)
        val recoverable = BrowserUrlPolicy.normalizeWebLinkOrNull(cleanUrl)
          ?.takeIf { Formatters.isValidHttpUrl(it) }
        contentState.value = ExternalSharePopupContentState.Error(
          message = appErr.userMessage(appContext),
          retryUrl = cleanUrl,
          openBrowserUrl = recoverable,
        )
      }
    }
  }

  private var isEnqueuing = false

  fun startDownload(selection: ResolvedFormatSelection, preset: QualityPreset) {
    val ready = contentState.value as? ExternalSharePopupContentState.FormatsReady ?: return
    if (isEnqueuing) return
    isEnqueuing = true
    viewModelScope.launch {
      try {
        val result = queueManager.enqueueDownload(ready.mediaInfo, selection, preset)
        if (result.isFailure) {
          val err = result.exceptionOrNull()
          val msg = AppError.localizedMessage(appContext, err)
          contentState.value = ExternalSharePopupContentState.Error(
            message = msg ?: appContext.getString(R.string.error_extract_failed),
            retryUrl = ready.url,
            openBrowserUrl = ready.url.takeIf { Formatters.isValidHttpUrl(it) },
          )
        } else {
          finishWithToastState.value = appContext.getString(R.string.browser_media_enqueued, ready.mediaInfo.title)
        }
      } finally {
        isEnqueuing = false
      }
    }
  }

  private fun loadSharedLocalVideos(uris: List<Uri>, mimeType: String?) {
    finishWithToastState.value = null
    isEnqueuing = false
    if (uris.isEmpty()) {
      activeJob?.cancel()
      activeJob = null
      contentState.value = ExternalSharePopupContentState.Error(
        message = appContext.getString(R.string.share_unsupported_file),
      )
      return
    }
    activeJob?.cancel()
    contentState.value = ExternalSharePopupContentState.Analyzing(
      url = appContext.getString(R.string.share_local_video_title),
    )
    activeJob = viewModelScope.launch {
      try {
        val inspected = withContext(Dispatchers.IO) {
          uris.mapNotNull { uri ->
            mediaStoreSaver.inspectLocalUriMetadata(uri, mimeType)?.let { meta ->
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
          contentState.value = ExternalSharePopupContentState.Error(
            message = appContext.getString(R.string.share_unsupported_file),
          )
        } else {
          contentState.value = ExternalSharePopupContentState.LocalVideos(
            SharedLocalMediaUiState(files = inspected),
          )
        }
      } catch (c: CancellationException) {
        throw c
      } catch (_: Throwable) {
        contentState.value = ExternalSharePopupContentState.Error(
          message = appContext.getString(R.string.share_unsupported_file),
        )
      }
    }
  }

  fun saveSharedLocalVideos() {
    val current = (contentState.value as? ExternalSharePopupContentState.LocalVideos)?.localMedia ?: return
    if (current.isSaving || current.files.isEmpty()) return

    contentState.value = ExternalSharePopupContentState.LocalVideos(
      current.copy(isSaving = true, errorMessage = null),
    )
    viewModelScope.launch {
      val settings = runCatching { settingsDataStore.settingsFlow.first() }.getOrDefault(AppSettings())
      var savedCount = 0
      var firstError: String? = null
      withContext(Dispatchers.IO) {
        for (item in current.files) {
          val res = mediaStoreSaver.saveStreamToDestination(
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
        finishWithToastState.value = appContext.resources.getQuantityString(
          R.plurals.share_local_video_saved_msg,
          savedCount,
          savedCount,
        )
      } else {
        contentState.value = ExternalSharePopupContentState.LocalVideos(
          current.copy(
            isSaving = false,
            errorMessage = firstError ?: appContext.getString(R.string.share_local_video_failed),
          ),
        )
      }
    }
  }

  fun hasActiveContent(): Boolean = contentState.value != null

  fun consumeFinishToast() {
    finishWithToastState.value = null
  }

  fun cancelActiveWork() {
    activeJob?.cancel()
    activeJob = null
    finishWithToastState.value = null
    isEnqueuing = false
  }

  class Factory(
    private val appContext: Context,
    private val downloadEngine: DownloadEngine,
    private val queueManager: DownloadQueueManager,
    private val settingsDataStore: SettingsDataStore,
    private val mediaMerger: MediaMerger,
    private val mediaStoreSaver: MediaStoreSaver,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return ExternalShareViewModel(
        appContext = appContext,
        downloadEngine = downloadEngine,
        queueManager = queueManager,
        settingsDataStore = settingsDataStore,
        mediaMerger = mediaMerger,
        mediaStoreSaver = mediaStoreSaver,
      ) as T
    }
  }
}

internal fun shouldRelaunchPopupOnNewIntent(
  isFinishing: Boolean,
  isDestroyed: Boolean,
): Boolean = isFinishing || isDestroyed

internal fun buildRelaunchPopupFlags(existingFlags: Int): Int {
  return (existingFlags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY.inv()) or
    Intent.FLAG_ACTIVITY_NEW_TASK or
    Intent.FLAG_ACTIVITY_MULTIPLE_TASK
}

class ExternalShareActivity : ComponentActivity() {

  private lateinit var shareViewModel: ExternalShareViewModel
  private var intentGeneration by mutableIntStateOf(0)
  private lateinit var notificationPermissionLauncher: ActivityResultLauncher<String>
  private var finishAfterNotificationPrompt = false
  private var popupContentShown = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val app = application as LoadersApplication
    val container = app.container
    shareViewModel = ViewModelProvider(
      this,
      ExternalShareViewModel.Factory(
        appContext = applicationContext,
        downloadEngine = container.downloadEngine,
        queueManager = container.downloadQueueManager,
        settingsDataStore = container.settingsDataStore,
        mediaMerger = container.mediaMerger,
        mediaStoreSaver = container.mediaStoreSaver,
      ),
    )[ExternalShareViewModel::class.java]

    notificationPermissionLauncher = registerForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
    ) {
      if (finishAfterNotificationPrompt) {
        finishAfterNotificationPrompt = false
        showStartedToast()
        finishPopup()
      }
    }

    val receivedAtElapsed = SystemClock.elapsedRealtime()
    val freshTarget = if (savedInstanceState == null) AppLinkParser.parseIncomingIntent(intent) else null
    if (freshTarget is IncomingNavigationTarget.AnalyzeMediaUrl) {
      // Fast share: queue the link before anything is extracted, so the popup never has to open.
      lifecycleScope.launch { startFastShareOrPopup(freshTarget.url, receivedAtElapsed) }
      return
    }

    if (savedInstanceState == null || !shareViewModel.hasActiveContent()) {
      if (!routeIncomingIntent(intent)) return
    }

    showPopupContent()
  }

  /**
   * Queues a shared link immediately when the "fast share" setting is on, and falls back to the
   * format popup otherwise. The queue call happens while this activity is on screen, which is what
   * lets it start the foreground service on Android 12+.
   */
  private suspend fun startFastShareOrPopup(url: String, intentReceivedAtElapsedMs: Long) {
    val container = (application as LoadersApplication).container
    val settings = runCatching { container.settingsDataStore.currentSettings() }
      .getOrElse { AppSettings() }
    if (!settings.fastShareDownload) {
      routeIncomingIntent(intent)
      showPopupContent()
      return
    }

    val result = withContext(Dispatchers.IO) {
      container.downloadQueueManager.enqueueUrlImmediately(
        url = url,
        preset = settings.fastSharePreset,
        maxHeight = settings.fastShareCap.maxHeight,
        intentReceivedAtElapsedMs = intentReceivedAtElapsedMs,
      )
    }

    if (result.isFailure) {
      // The queue refused the link: keep the old popup so the user sees the real reason and the
      // retry / open-in-browser actions.
      routeIncomingIntent(intent)
      showPopupContent()
      return
    }

    if (needsNotificationPermission(settings)) {
      finishAfterNotificationPrompt = true
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      showStartedToast()
      finishPopup()
    }
  }

  private fun needsNotificationPermission(settings: AppSettings): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    if (!settings.notificationsEnabled) return false
    return ContextCompat.checkSelfPermission(
      this,
      Manifest.permission.POST_NOTIFICATIONS,
    ) != PackageManager.PERMISSION_GRANTED
  }

  private fun showStartedToast() {
    Toast.makeText(
      applicationContext,
      getString(R.string.settings_fast_share_started),
      Toast.LENGTH_SHORT,
    ).show()
  }

  private fun showPopupContent() {
    if (popupContentShown) return
    popupContentShown = true
    val container = (application as LoadersApplication).container
    setContent {
      var isSettingsLoaded by remember { mutableStateOf(false) }
      LaunchedEffect(Unit) {
        runCatching { container.settingsDataStore.settingsFlow.first() }
        isSettingsLoaded = true
      }
      val settings by container.settingsDataStore.settingsFlow
        .collectAsStateWithLifecycle(initialValue = AppSettings())
      val shareScope = rememberCoroutineScope()
      val useDark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
      }

      SideEffect {
        val statusBar = if (useDark) {
          SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
          SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        val navBar = if (useDark) {
          SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
          SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = statusBar, navigationBarStyle = navBar)
      }

      val uiState by shareViewModel.uiState.collectAsStateWithLifecycle()

      LaunchedEffect(uiState.finishWithToastMessage) {
        uiState.finishWithToastMessage?.let { msg ->
          shareViewModel.consumeFinishToast()
          Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
          finishPopup()
        }
      }

      var pendingDownload by remember { mutableStateOf<Pair<ResolvedFormatSelection, QualityPreset>?>(null) }
      LaunchedEffect(intentGeneration) {
        pendingDownload = null
      }

      val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
      ) {
        pendingDownload?.let { (selection, preset) ->
          shareViewModel.startDownload(selection, preset)
          pendingDownload = null
        }
      }

      val dismissPopup = {
        shareViewModel.cancelActiveWork()
        finishPopup()
      }

      val isSavingLocal = (uiState.content as? ExternalSharePopupContentState.LocalVideos)
        ?.localMedia?.isSaving == true

      BackHandler(enabled = !isSavingLocal) {
        dismissPopup()
      }

      LocalizedAppWrapper(language = settings.language) {
        LoadersTheme(
          themeMode = settings.themeMode,
          dynamicColor = settings.dynamicColor,
          animateThemeSwitch = false,
        ) {
          if (isSettingsLoaded && !settings.appLicenseAccepted) {
            AppLicenseDialog(
              isMandatoryApproval = true,
              isAccepted = false,
              initialLanguage = settings.language,
              onAccept = {
                shareScope.launch {
                  container.settingsDataStore.setAppLicenseAccepted(true)
                }
              },
              onDeclineOrClose = dismissPopup,
            )
          } else if (isSettingsLoaded) {
            ExternalSharePopupContent(
              uiState = uiState,
              onDismiss = dismissPopup,
              onRetry = shareViewModel::analyzeUrl,
              onOpenInBrowser = { url ->
                val browserIntent = Intent(this, MainActivity::class.java).apply {
                  putExtra(MainActivity.EXTRA_OPEN_BROWSER_URL, url)
                  addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                      Intent.FLAG_ACTIVITY_CLEAR_TOP or
                      Intent.FLAG_ACTIVITY_SINGLE_TOP,
                  )
                }
                startActivity(browserIntent)
                finishPopup()
              },
              onStartDownload = { selection, preset ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                  uiState.settings.notificationsEnabled &&
                  ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                  PackageManager.PERMISSION_GRANTED
                ) {
                  pendingDownload = selection to preset
                  notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                  shareViewModel.startDownload(selection, preset)
                }
              },
              onSaveLocalVideos = shareViewModel::saveSharedLocalVideos,
            )
          }
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    if (shouldRelaunchPopupOnNewIntent(isFinishing = isFinishing, isDestroyed = isDestroyed)) {
      val relaunch = Intent(intent).apply {
        component = ComponentName(this@ExternalShareActivity, ExternalShareActivity::class.java)
        flags = buildRelaunchPopupFlags(flags)
      }
      runCatching { startActivity(relaunch) }
      return
    }
    setIntent(intent)
    val target = AppLinkParser.parseIncomingIntent(intent)
    if (target is IncomingNavigationTarget.AnalyzeMediaUrl) {
      lifecycleScope.launch { startFastShareOrPopup(target.url, SystemClock.elapsedRealtime()) }
      return
    }
    routeIncomingIntent(intent)
  }

  private fun routeIncomingIntent(intent: Intent?): Boolean {
    val target = AppLinkParser.parseIncomingIntent(intent)
    if (target == null) {
      finishPopup()
      return false
    }
    intentGeneration++
    shareViewModel.handleTarget(target)
    return true
  }

  private fun finishPopup() {
    if (isTaskRoot) {
      finishAndRemoveTask()
    } else {
      finish()
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExternalSharePopupContent(
  uiState: ExternalSharePopupUiState,
  onDismiss: () -> Unit,
  onRetry: (String) -> Unit,
  onOpenInBrowser: (String) -> Unit,
  onStartDownload: (ResolvedFormatSelection, QualityPreset) -> Unit,
  onSaveLocalVideos: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val reduceMotion = rememberReduceMotion()
  val content = uiState.content ?: return
  val isSavingLocal = (content as? ExternalSharePopupContentState.LocalVideos)?.localMedia?.isSaving == true

  val saveDestinationLabel = when (uiState.settings.saveLocationMode) {
    SaveLocationMode.DOWNLOADS -> stringResource(R.string.save_loc_downloads)
    SaveLocationMode.MOVIES -> stringResource(R.string.save_loc_movies)
    SaveLocationMode.CUSTOM_SAF -> uiState.settings.customSafDisplayName
      ?: stringResource(R.string.save_loc_custom)
  }

  val copiedFeedback = stringResource(R.string.link_copied_msg)

  val popupPaneLabel = stringResource(R.string.external_popup_sheet_label)
  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
      .systemBarsPadding()
      .imePadding()
      .padding(horizontal = 16.dp, vertical = 20.dp)
      .clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        enabled = !isSavingLocal,
        onClick = onDismiss,
      ),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = MaterialTheme.shapes.extraLarge,
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
      modifier = Modifier
        .widthIn(max = 520.dp)
        .heightIn(max = 680.dp)
        .fillMaxWidth()
        .semantics { paneTitle = popupPaneLabel }
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = {},
        )
        .testTag("external_share_popup_card"),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          LoadersWordmark(modifier = Modifier.weight(1f))
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = PillShape,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
          ) {
            Text(
              text = stringResource(R.string.external_popup_title),
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
          IconButton(
            onClick = onDismiss,
            enabled = !isSavingLocal,
            modifier = Modifier.testTag("external_popup_close_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Close,
              contentDescription = stringResource(R.string.format_close),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        when (content) {
          is ExternalSharePopupContentState.Analyzing -> {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                  )
                }
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = stringResource(R.string.home_analyzing),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = stringResource(R.string.external_popup_analyzing_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = content.url,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(12.dp),
                )
              }

              LoadersExpressiveProgressBar(
                progress = null,
                isActive = true,
                reduceMotion = reduceMotion,
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
              ) {
                OutlinedButton(
                  onClick = onDismiss,
                  shape = PillShape,
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("external_popup_cancel_button"),
                ) {
                  Text(stringResource(R.string.dialog_cancel))
                }
              }
            }
          }

          is ExternalSharePopupContentState.FormatsReady -> {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            ) {
              FormatSelectionSheetContent(
                mediaInfo = content.mediaInfo,
                defaultPreset = uiState.settings.defaultQualityPreset,
                preferredContainer = uiState.settings.preferredContainer,
                saveDestinationLabel = saveDestinationLabel,
                onDismiss = onDismiss,
                onStartDownload = onStartDownload,
                defaultAudioFormat = uiState.settings.audioOutputFormat,
                defaultAudioBitrate = uiState.settings.audioBitratePreset,
                defaultAudioSampleRate = uiState.settings.audioSampleRate,
                defaultAudioChannelMode = uiState.settings.audioChannelMode,
                supportedAudioFormats = uiState.supportedAudioFormats,
              )
            }
          }

          is ExternalSharePopupContentState.LocalVideos -> {
            val localState = content.localMedia
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Default.VideoFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                  )
                }
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = stringResource(R.string.share_local_video_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = stringResource(R.string.share_local_video_badge),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  if (localState.files.size == 1) {
                    val single = localState.files.first()
                    Text(
                      text = single.displayName,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                    val sizeLabel = single.sizeBytes?.let { AndroidFormatters.formatBytes(context, it) }
                      ?: stringResource(R.string.format_size_unknown)
                    Text(
                      text = "$sizeLabel · ${single.mimeType}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  } else {
                    val totalLabel = localState.totalSizeBytes?.let { AndroidFormatters.formatBytes(context, it) }
                      ?: stringResource(R.string.format_size_unknown)
                    Text(
                      text = pluralStringResource(
                        R.plurals.share_local_video_multiple_count,
                        localState.files.size,
                        localState.files.size,
                        totalLabel,
                      ),
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.SemiBold,
                    )
                  }
                  Text(
                    text = stringResource(R.string.format_save_to_label, saveDestinationLabel),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }

              localState.errorMessage?.let { err ->
                LoadersErrorState(message = err)
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                OutlinedButton(
                  onClick = onDismiss,
                  enabled = !localState.isSaving,
                  shape = PillShape,
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("external_popup_cancel_button"),
                ) {
                  Text(stringResource(R.string.dialog_cancel))
                }
                LoadersPrimaryButton(
                  text = if (localState.isSaving) {
                    stringResource(R.string.share_local_video_saving)
                  } else {
                    stringResource(R.string.share_local_video_save_action)
                  },
                  onClick = onSaveLocalVideos,
                  enabled = !localState.isSaving,
                  phase = if (localState.isSaving) AnalyzerPhase.Analyzing else AnalyzerPhase.Idle,
                  loadingText = stringResource(R.string.share_local_video_saving),
                  leadingIcon = Icons.Default.Download,
                  modifier = Modifier
                    .weight(1f)
                    .testTag("external_popup_save_local_button"),
                )
              }
            }
          }

          is ExternalSharePopupContentState.Error -> {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              LoadersErrorState(
                message = content.message,
                onRetry = content.retryUrl?.let { url -> { onRetry(url) } },
              )

              FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                content.openBrowserUrl?.let { browserUrl ->
                  OutlinedButton(
                    onClick = { onOpenInBrowser(browserUrl) },
                    shape = PillShape,
                    modifier = Modifier
                      .heightIn(min = 48.dp)
                      .testTag("external_popup_open_browser_button"),
                  ) {
                    Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.error_open_in_browser))
                  }
                  OutlinedButton(
                    onClick = {
                      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                      cm?.setPrimaryClip(ClipData.newPlainText("link", browserUrl))
                      Toast.makeText(context, copiedFeedback, Toast.LENGTH_SHORT).show()
                    },
                    shape = PillShape,
                    modifier = Modifier
                      .heightIn(min = 48.dp)
                      .testTag("external_popup_copy_button"),
                  ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.error_copy_link))
                  }
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(
                  onClick = onDismiss,
                  shape = PillShape,
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("external_popup_cancel_button"),
                ) {
                  Text(stringResource(R.string.format_close))
                }
              }
            }
          }
        }
      }
    }
  }
}
