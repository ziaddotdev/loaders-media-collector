package com.loadz

import android.content.Context
import android.os.Environment
import com.loadz.appupdate.AppUpdateChecker
import com.loadz.appupdate.AppUpdateInstaller
import com.loadz.appupdate.AppUpdateStore
import com.loadz.browser.data.BrowserRepositoryImpl
import com.loadz.browser.domain.BrowserRepository
import com.loadz.browser.domain.usecase.AddBookmarkUseCase
import com.loadz.browser.domain.usecase.AnalyzeCurrentPageUseCase
import com.loadz.browser.domain.usecase.RecordVisitUseCase
import com.loadz.browser.downloads.BrowserMediaHandoff
import com.loadz.browser.downloads.DirectFileDownloadManager
import com.loadz.browser.tabs.BrowserTabManager
import com.loadz.core.DiagnosticsLog
import com.loadz.core.DiagnosticsSettings
import com.loadz.core.NetworkMonitor
import com.loadz.core.Redactor
import com.loadz.data.db.LoadersDatabase
import com.loadz.data.repository.ComponentRepository
import com.loadz.data.repository.DownloadRepository
import com.loadz.data.settings.LiveEngineNetworkPolicy
import com.loadz.data.settings.SettingsDataStore
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.SandboxPaths
import com.loadz.domain.updates.ComponentUpdateManager
import com.loadz.domain.updates.UpdateFailureStore
import com.loadz.download.DownloadQueueManager
import com.loadz.engine.AndroidYtDlpProcess
import com.loadz.engine.BundledYtDlpRestorer
import com.loadz.engine.EnginePaths
import com.loadz.engine.YtDlpDownloadEngine
import com.loadz.engine.cookies.BrowserCookieStore
import com.loadz.engine.pinterest.PinterestAudioValidator
import com.loadz.engine.pinterest.PinterestDownloadProvider
import com.loadz.engine.pinterest.PinterestExtractor
import com.loadz.engine.pinterest.PinterestMediaResolver
import com.loadz.engine.process.YtDlpProcess
import com.loadz.engine.routing.GenericYtDlpProvider
import com.loadz.engine.routing.RoutedDownloadEngine
import com.loadz.engine.youtube.YouTubeDownloadProvider
import com.loadz.engine.youtube.YouTubeFragmentPolicy
import com.loadz.media.FfmpegMediaMerger
import com.loadz.media.MediaStoreSaver
import com.loadz.support.SupportFormClient
import com.loadz.updates.OfficialComponentUpdateManager
import java.io.File

class AppContainer(context: Context) {
  private val appContext = context.applicationContext

  val sandboxPaths = SandboxPaths(
    appDataDir = appContext.applicationInfo.dataDir.orEmpty(),
    appDataLegacyDir = "/data/data/${appContext.packageName}",
    filesDir = appContext.filesDir.absolutePath,
    cacheDir = appContext.cacheDir.absolutePath,
    noBackupDir = appContext.noBackupFilesDir.absolutePath,
    externalAppDir = appContext.getExternalFilesDir(null)?.absolutePath.orEmpty(),
    mediaOutputDir = File(
      Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
      "LOADERS",
    ).absolutePath,
  ).also { Redactor.configureSandbox(it) }

  /** The directories the engine works in, built once from the platform's own. */
  val enginePaths = EnginePaths(
    // Always set on a device. It is null under a JVM test runner, and File(null) throws, so the
    // files directory stands in rather than taking the whole container down.
    nativeLibraryDir = File(appContext.applicationInfo?.nativeLibraryDir ?: appContext.filesDir.absolutePath),
    noBackupFilesDir = appContext.noBackupFilesDir,
    cacheDir = appContext.cacheDir,
    filesDir = appContext.filesDir,
  )

  /** The one object that holds a Context on the engine's behalf. */
  val ytDlpProcess: YtDlpProcess = AndroidYtDlpProcess(appContext)

  val diagnosticsSettings = DiagnosticsSettings()
  val diagnosticsLog = DiagnosticsLog(settings = diagnosticsSettings)
  val browserCookieStore = BrowserCookieStore(appContext, diagnosticsLog)
  val supportFormClient = SupportFormClient()
  val updateFailureStore = UpdateFailureStore(File(appContext.filesDir, "diagnostics"))
  val networkMonitor = NetworkMonitor(appContext)
  val database = LoadersDatabase.getInstance(appContext)
  val settingsDataStore = SettingsDataStore(appContext)

  val downloadRepository = DownloadRepository(database.downloadTaskDao())
  val componentRepository = ComponentRepository(database.componentDao())

  val mediaMerger: MediaMerger = FfmpegMediaMerger(ytDlpProcess, enginePaths, diagnosticsLog, updateFailureStore)
  val mediaStoreSaver = MediaStoreSaver(appContext)

  val appUpdateChecker = AppUpdateChecker(diagnosticsLog)
  val appUpdateInstaller = AppUpdateInstaller(appContext, diagnosticsLog)
  val appUpdateStore = AppUpdateStore(appContext)

  private val ytDlpRestorer = BundledYtDlpRestorer(appContext, diagnosticsLog)
  /** Proxy and speed settings, kept in step with the settings screen. */
  private val engineNetworkPolicy = LiveEngineNetworkPolicy(settingsDataStore)

  private val ytDlpEngine = YtDlpDownloadEngine(
    process = ytDlpProcess,
    cookieStore = browserCookieStore,
    paths = enginePaths,
    diagnosticsLog = diagnosticsLog,
    mediaMerger = mediaMerger,
    bundledRestorer = ytDlpRestorer,
    // One switch for the whole app: the extractor runs as our own process only when a build sets
    // this, and a device proves it before the old path is removed.
    useProcessPath = EngineFeatureFlags.USE_PROCESS_EXTRACTOR,
    // Lets a download wait out a dropped connection instead of failing after five seconds.
    networkMonitor = networkMonitor,
    // Proxy and speed ceiling from Advanced settings; both off until the user sets them.
    networkPolicy = engineNetworkPolicy,
  )
  private val youTubeFragmentPolicy = YouTubeFragmentPolicy(appContext, networkMonitor)
  private val youTubeProvider = YouTubeDownloadProvider(
    ytDlpEngine = ytDlpEngine,
    fragmentPolicy = youTubeFragmentPolicy,
    diagnosticsLog = diagnosticsLog,
  )
  private val pinterestMediaResolver = PinterestMediaResolver(diagnosticsLog = diagnosticsLog)
  private val pinterestExtractor = PinterestExtractor(
    diagnosticsLog = diagnosticsLog,
    primaryExtract = { url -> ytDlpEngine.extractMediaFresh(url) },
  )
  private val pinterestAudioValidator = PinterestAudioValidator(mediaMerger = mediaMerger)
  private val pinterestProvider = PinterestDownloadProvider(
    resolver = pinterestMediaResolver,
    extractor = pinterestExtractor,
    audioValidator = pinterestAudioValidator,
    mediaMerger = mediaMerger,
    diagnosticsLog = diagnosticsLog,
    ytDlpFallbackDownload = { req, onProg -> ytDlpEngine.startDownload(req, onProg) },
    ytDlpPause = { taskId -> ytDlpEngine.pause(taskId) },
    ytDlpCancel = { taskId -> ytDlpEngine.cancel(taskId) },
  )
  private val genericProvider = GenericYtDlpProvider(ytDlpEngine)

  val downloadEngine: DownloadEngine = RoutedDownloadEngine(
    ytDlpEngine = ytDlpEngine,
    youTubeProvider = youTubeProvider,
    pinterestProvider = pinterestProvider,
    genericProvider = genericProvider,
    diagnosticsLog = diagnosticsLog,
  )

  val componentUpdateManager: ComponentUpdateManager = OfficialComponentUpdateManager(
    context = appContext,
    componentRepository = componentRepository,
    downloadRepository = downloadRepository,
    downloadEngine = downloadEngine,
    networkMonitor = networkMonitor,
    diagnosticsLog = diagnosticsLog,
    bundledRestorer = ytDlpRestorer,
    updateFailureStore = updateFailureStore,
  )

  val downloadQueueManager = DownloadQueueManager(
    context = appContext,
    downloadRepository = downloadRepository,
    settingsDataStore = settingsDataStore,
    downloadEngine = downloadEngine,
    mediaMerger = mediaMerger,
    mediaStoreSaver = mediaStoreSaver,
    networkMonitor = networkMonitor,
    diagnosticsLog = diagnosticsLog,
    updateFailureStore = updateFailureStore,
  )

  val browserRepository: BrowserRepository = BrowserRepositoryImpl(
    historyDao = database.browserHistoryDao(),
    bookmarkDao = database.browserBookmarkDao(),
  )

  val browserTabManager = BrowserTabManager()

  val analyzeCurrentPageUseCase = AnalyzeCurrentPageUseCase(
    downloadEngine = downloadEngine,
    diagnosticsLog = diagnosticsLog,
  )

  val recordVisitUseCase = RecordVisitUseCase(browserRepository)
  val addBookmarkUseCase = AddBookmarkUseCase(browserRepository)

  val browserMediaHandoff = BrowserMediaHandoff(
    queueManager = downloadQueueManager,
    mediaMerger = mediaMerger,
  )

  val directFileDownloadManager = DirectFileDownloadManager(
    context = appContext,
    settingsDataStore = settingsDataStore,
    mediaStoreSaver = mediaStoreSaver,
    diagnosticsLog = diagnosticsLog,
  )
}
