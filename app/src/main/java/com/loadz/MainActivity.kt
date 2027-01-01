package com.loadz

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.loadz.browser.ui.BrowserBookmarksScreen
import com.loadz.browser.ui.BrowserHistoryScreen
import com.loadz.browser.ui.BrowserScreen
import com.loadz.browser.ui.BrowserViewModel
import com.loadz.core.AppLinkParser
import com.loadz.core.findActivity
import com.loadz.core.IncomingNavigationTarget
import com.loadz.support.ReportScreenshot
import com.loadz.support.ShakeToReportController
import com.loadz.core.LocalizedAppWrapper
import com.loadz.domain.model.AppSettings
import com.loadz.domain.model.ThemeMode
import com.loadz.domain.model.UserEvent
import com.loadz.download.DownloadForegroundService
import com.loadz.ui.components.AppLicenseDialog
import com.loadz.ui.components.ExpressiveIndeterminateSpecs
import com.loadz.ui.components.ExpressiveMorphingActivityIndicator
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersMotionSpecs
import com.loadz.ui.components.LoadersWindowSizeClass
import com.loadz.ui.components.rememberReduceMotion
import com.loadz.ui.components.DownloadStatusHaptics
import com.loadz.ui.navigation.LoadersRoute
import com.loadz.ui.screens.diagnostics.DiagnosticsScreen
import com.loadz.ui.screens.diagnostics.DiagnosticsViewModel
import com.loadz.ui.screens.downloads.DownloadFilter
import com.loadz.ui.screens.downloads.DownloadsScreen
import com.loadz.ui.screens.downloads.DownloadsViewModel
import com.loadz.ui.screens.home.HomeScreen
import com.loadz.ui.screens.home.HomeViewModel
import com.loadz.ui.screens.licenses.LicensesScreen
import com.loadz.ui.screens.player.PlayerScreen
import com.loadz.ui.screens.player.PlayerViewModel
import com.loadz.ui.screens.updates.AppUpdateScreen
import com.loadz.ui.screens.updates.AppUpdateViewModel
import com.loadz.ui.screens.components.ComponentsScreen
import com.loadz.ui.screens.components.ComponentsViewModel
import com.loadz.ui.screens.settings.AboutSettingsScreen
import com.loadz.ui.screens.settings.AdvancedSettingsScreen
import com.loadz.ui.screens.settings.AppearanceSettingsScreen
import com.loadz.ui.screens.settings.BrowserSettingsScreen
import com.loadz.ui.screens.settings.DownloadsSettingsScreen
import com.loadz.ui.screens.settings.SettingsRootScreen
import com.loadz.ui.screens.settings.SettingsViewModel
import com.loadz.ui.screens.support.SupportScreen
import com.loadz.ui.screens.support.SupportViewModel
import com.loadz.ui.screens.settings.UpdatesSettingsScreen
import com.loadz.ui.theme.LoadersTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.loadz.ui.components.RockyEngineWordmark
import kotlinx.coroutines.delay

@VisibleForTesting
/**
 * The branded launch screen. Android 12+ draws the wordmark only as a thin strip at the bottom of
 * the system splash, so the app shows its own for a moment on a cold start: the same background,
 * the mark large in the middle. It runs alongside the first settings read rather than after it, it
 * never holds the app open past [MIN_VISIBLE_MS], and it is skipped when the system asks for
 * reduced motion. One constant turns it off.
 */
internal object LaunchSplash {
  const val ENABLED: Boolean = true
  /**
   * How long the branded splash is allowed to sit there. It is a frame of branding, not a wait: the
   * screen behind it is gated by the settings read, and holding it any longer is time the user
   * spends looking at a logo instead of the app.
   */
  const val MIN_VISIBLE_MS: Long = 120L
}

class MainActivity : ComponentActivity() {

  private val pendingIncomingTarget = MutableStateFlow<IncomingNavigationTarget?>(null)
  private val pendingOpenDownloads = MutableStateFlow(false)
  /** A finished download tapped from its notification opens straight in the player. */
  private val pendingPlayerTaskId = MutableStateFlow<String?>(null)
  private var isAppReady by mutableStateOf(false)
  private var lastConsumedIntentSignature: String? = null
  private var lastConsumedTimestampMs: Long = 0L

  override fun onCreate(savedInstanceState: Bundle?) {
    val splashScreen = installSplashScreen()
    super.onCreate(savedInstanceState)
    splashScreen.setKeepOnScreenCondition {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isAppReady
    }
    enableEdgeToEdge()
    lastConsumedIntentSignature = savedInstanceState?.getString(KEY_CONSUMED_INTENT_SIG)
    consumeIncomingIntent(intent, fromNewIntent = false)

    val app = application as LoadersApplication
    val container = app.container

    setContent {
      var launchSplashDone by rememberSaveable { mutableStateOf(false) }
      LaunchedEffect(Unit) {
        if (!launchSplashDone) {
          delay(LaunchSplash.MIN_VISIBLE_MS)
          launchSplashDone = true
        }
      }
      LaunchedEffect(Unit) {
        runCatching { container.settingsDataStore.settingsFlow.first() }
        isAppReady = true
      }
      val settings by container.settingsDataStore.settingsFlow
        .collectAsStateWithLifecycle(initialValue = AppSettings())
      val tasks by container.downloadQueueManager.tasksFlow
        .collectAsStateWithLifecycle(initialValue = emptyList())
      val activeCount = tasks.count { it.status.isActiveWork }

      val incomingTarget by pendingIncomingTarget.collectAsStateWithLifecycle()
      val openDownloads by pendingOpenDownloads.collectAsStateWithLifecycle()
      val openPlayerTaskId by pendingPlayerTaskId.collectAsStateWithLifecycle()

      val useDark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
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

      val reduceMotion = rememberReduceMotion()
      val rootScope = rememberCoroutineScope()

      LocalizedAppWrapper(language = settings.language) {
        LoadersTheme(
          themeMode = settings.themeMode,
          dynamicColor = settings.dynamicColor,
          animateThemeSwitch = !reduceMotion,
        ) {
          Box(modifier = Modifier.fillMaxSize()) {
            // Start, finish and failure all land as the same short buzz, once per change.
            DownloadStatusHaptics(tasks = tasks)

            LoadersAppShell(
              container = container,
              activeDownloadCount = activeCount,
              incomingTarget = incomingTarget,
              onIncomingTargetConsumed = { pendingIncomingTarget.value = null },
              openDownloadsRequested = openDownloads,
              onOpenDownloadsConsumed = { pendingOpenDownloads.value = false },
              openPlayerTaskId = openPlayerTaskId,
              onOpenPlayerConsumed = { pendingPlayerTaskId.value = null },
              reduceMotion = reduceMotion,
              shakeToReport = settings.shakeToReport,
            )

            if (isAppReady && !settings.appLicenseAccepted) {
              AppLicenseDialog(
                isMandatoryApproval = true,
                isAccepted = false,
                initialLanguage = settings.language,
                onAccept = {
                  rootScope.launch {
                    container.settingsDataStore.setAppLicenseAccepted(true)
                  }
                },
                onDeclineOrClose = { finish() },
              )
            }

            AnimatedVisibility(
              visible = LaunchSplash.ENABLED && !launchSplashDone && !reduceMotion,
              enter = EnterTransition.None,
              exit = fadeOut(tween(durationMillis = 220)),
            ) {
              LaunchSplashOverlay(isDark = useDark)
            }
          }
        }
      }
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    lastConsumedIntentSignature?.let { outState.putString(KEY_CONSUMED_INTENT_SIG, it) }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    consumeIncomingIntent(intent, fromNewIntent = true)
  }

  private fun consumeIncomingIntent(intent: Intent?, fromNewIntent: Boolean) {
    if (intent == null) return
    if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return

    val signature = buildIntentSignature(intent)
    val now = android.os.SystemClock.elapsedRealtime()
    if (!fromNewIntent && signature != null && signature == lastConsumedIntentSignature) {
      return
    }
    if (fromNewIntent && signature != null && signature == lastConsumedIntentSignature && (now - lastConsumedTimestampMs) < 1000L) {
      return
    }

    val openBrowserUrl = intent.getStringExtra(EXTRA_OPEN_BROWSER_URL)?.trim()
    if (!openBrowserUrl.isNullOrBlank() &&
      com.loadz.browser.domain.BrowserUrlPolicy.isHttpOrHttps(openBrowserUrl) &&
      com.loadz.core.SafeNetworkGuard.isSafePublicHttpUrl(openBrowserUrl)
    ) {
      pendingIncomingTarget.value = IncomingNavigationTarget.OpenBrowserUrl(openBrowserUrl)
      lastConsumedIntentSignature = signature
      lastConsumedTimestampMs = now
      return
    }

    val parsedTarget = AppLinkParser.parseIncomingIntent(intent)
    if (parsedTarget != null) {
      pendingIncomingTarget.value = parsedTarget
      lastConsumedIntentSignature = signature
      lastConsumedTimestampMs = now
    }

    intent.getStringExtra(EXTRA_OPEN_PLAYER_TASK)?.trim()?.takeIf { it.isNotEmpty() }?.let { taskId ->
      pendingPlayerTaskId.value = taskId
      lastConsumedIntentSignature = signature
      lastConsumedTimestampMs = now
    }

    val isInternalLaunchAction = intent.action == null || intent.action == Intent.ACTION_MAIN
    if (isInternalLaunchAction &&
      intent.getBooleanExtra(DownloadForegroundService.EXTRA_OPEN_DOWNLOADS, false)
    ) {
      pendingOpenDownloads.value = true
      lastConsumedIntentSignature = signature
      lastConsumedTimestampMs = now
    }
  }

  private fun buildIntentSignature(intent: Intent): String? {
    val action = intent.action ?: return null
    val data = intent.dataString.orEmpty()
    val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
    val stream = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java)?.toString().orEmpty()
    val clipCount = intent.clipData?.itemCount ?: 0
    val firstClip = if (clipCount > 0) {
      val item = intent.clipData?.getItemAt(0)
      "${item?.uri?.toString().orEmpty()}|${item?.text?.toString().orEmpty()}"
    } else ""
    val openDl = intent.getBooleanExtra(DownloadForegroundService.EXTRA_OPEN_DOWNLOADS, false)
    val openBrowserUrl = intent.getStringExtra(EXTRA_OPEN_BROWSER_URL).orEmpty()
    if (action == Intent.ACTION_MAIN && !openDl && data.isEmpty() && openBrowserUrl.isEmpty()) return null
    return "$action|$data|$text|$stream|$clipCount|$firstClip|$openDl|$openBrowserUrl"
  }

  companion object {
    private const val KEY_CONSUMED_INTENT_SIG = "loaders_consumed_intent_sig"
    const val EXTRA_OPEN_BROWSER_URL = "loaders_open_browser_url"
    const val EXTRA_OPEN_PLAYER_TASK = "loaders_open_player_task"
  }
}

private data class TopLevelTab(
  val route: LoadersRoute,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

@Composable
fun LoadersAppShell(
  container: AppContainer,
  activeDownloadCount: Int,
  incomingTarget: IncomingNavigationTarget? = null,
  onIncomingTargetConsumed: () -> Unit = {},
  sharedText: String? = null,
  onSharedTextConsumed: () -> Unit = {},
  openDownloadsRequested: Boolean,
  openPlayerTaskId: String? = null,
  onOpenPlayerConsumed: () -> Unit = {},
  onOpenDownloadsConsumed: () -> Unit,
  reduceMotion: Boolean = rememberReduceMotion(),
  shakeToReport: Boolean = true,
) {
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentDest = backStackEntry?.destination
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  // Shake to report. The accelerometer is registered only while the feature is on, the app is in
  // the foreground, and the report screen is not already open, so nothing listens for a shake
  // anywhere else. The screenshot is copied before navigating: the screen that was showing is the
  // one worth reporting, not the report screen itself.
  val shakeContext = LocalContext.current
  val shakeActivity = remember(shakeContext) { shakeContext.findActivity() }
  val onReportScreen = currentDest?.hasRoute(LoadersRoute.Support::class) == true
  var pendingScreenshotPath by remember { mutableStateOf<String?>(null) }
  var screenshotFailed by remember { mutableStateOf(false) }
  val shakeLifecycleOwner = LocalLifecycleOwner.current

  // One way into the report screen, whether a shake or the top-bar button opens it: the screen
  // that was showing is captured first, so the report carries what the phone was looking at.
  fun openReportScreen() {
    val activity = shakeActivity ?: return
    scope.launch {
      val file = ReportScreenshot.capture(activity)
      pendingScreenshotPath = file?.absolutePath
      screenshotFailed = file == null
      navController.navigate(LoadersRoute.Support) { launchSingleTop = true }
    }
  }

  DisposableEffect(shakeToReport, onReportScreen, shakeActivity, shakeLifecycleOwner) {
    val activity = shakeActivity
    if (!shakeToReport || onReportScreen || activity == null) {
      return@DisposableEffect onDispose { }
    }
    val controller = ShakeToReportController(shakeContext.applicationContext) {
      openReportScreen()
    }
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> controller.start()
        Lifecycle.Event.ON_PAUSE -> controller.stop()
        else -> Unit
      }
    }
    shakeLifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      shakeLifecycleOwner.lifecycle.removeObserver(observer)
      controller.stop()
    }
  }

  val homeViewModel: HomeViewModel = viewModel(
    factory = HomeViewModel.Factory(
      appContext = navController.context.applicationContext,
      downloadEngine = container.downloadEngine,
      queueManager = container.downloadQueueManager,
      settingsDataStore = container.settingsDataStore,
      updateManager = container.componentUpdateManager,
      downloadRepository = container.downloadRepository,
      mediaMerger = container.mediaMerger,
      mediaStoreSaver = container.mediaStoreSaver,
    ),
  )

  val downloadsViewModel: DownloadsViewModel = viewModel(
    factory = DownloadsViewModel.Factory(
      appContext = navController.context.applicationContext,
      queueManager = container.downloadQueueManager,
      mediaStoreSaver = container.mediaStoreSaver,
    ),
  )

  val appUpdateViewModel: AppUpdateViewModel = viewModel(
    factory = AppUpdateViewModel.Factory(
      checker = container.appUpdateChecker,
      installer = container.appUpdateInstaller,
      store = container.appUpdateStore,
      diagnosticsLog = container.diagnosticsLog,
      installedVersionName = BuildConfig.VERSION_NAME,
    ),
  )
  val appUpdateVersion by appUpdateViewModel.bannerVersion.collectAsStateWithLifecycle()
  LaunchedEffect(Unit) { appUpdateViewModel.check() }

  val browserViewModel: BrowserViewModel = viewModel(
    factory = BrowserViewModel.Factory(
      appContext = navController.context.applicationContext,
      tabManager = container.browserTabManager,
      browserRepository = container.browserRepository,
      settingsDataStore = container.settingsDataStore,
      analyzeCurrentPageUseCase = container.analyzeCurrentPageUseCase,
      recordVisitUseCase = container.recordVisitUseCase,
      addBookmarkUseCase = container.addBookmarkUseCase,
      mediaHandoff = container.browserMediaHandoff,
      directDownloadManager = container.directFileDownloadManager,
      cookieStore = container.browserCookieStore,
    ),
  )

  LaunchedEffect(sharedText) {
    if (!sharedText.isNullOrBlank()) {
      navController.navigate(LoadersRoute.Home) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
      }
      homeViewModel.handleSharedText(sharedText)
      onSharedTextConsumed()
    }
  }

  LaunchedEffect(incomingTarget) {
    when (val target = incomingTarget) {
      is IncomingNavigationTarget.AnalyzeMediaUrl -> {
        navController.navigate(LoadersRoute.Home) {
          popUpTo(navController.graph.findStartDestination().id) { saveState = true }
          launchSingleTop = true
        }
        homeViewModel.handleSharedText(target.url)
        onIncomingTargetConsumed()
      }
      is IncomingNavigationTarget.OpenBrowserUrl -> {
        browserViewModel.openUrlInActiveTab(target.url)
        navController.navigate(LoadersRoute.Browser) {
          popUpTo(navController.graph.findStartDestination().id) { saveState = true }
          launchSingleTop = true
          restoreState = true
        }
        onIncomingTargetConsumed()
      }
      is IncomingNavigationTarget.SearchInBrowser -> {
        browserViewModel.submitAddressOrSearch(target.query)
        navController.navigate(LoadersRoute.Browser) {
          popUpTo(navController.graph.findStartDestination().id) { saveState = true }
          launchSingleTop = true
          restoreState = true
        }
        onIncomingTargetConsumed()
      }
      is IncomingNavigationTarget.OpenBrowserHome -> {
        browserViewModel.openHomeInActiveTab()
        navController.navigate(LoadersRoute.Browser) {
          popUpTo(navController.graph.findStartDestination().id) { saveState = true }
          launchSingleTop = true
          restoreState = true
        }
        onIncomingTargetConsumed()
      }
      is IncomingNavigationTarget.SharedLocalVideos -> {
        navController.navigate(LoadersRoute.Home) {
          popUpTo(navController.graph.findStartDestination().id) { saveState = true }
          launchSingleTop = true
        }
        homeViewModel.handleSharedLocalVideos(target.uris, target.mimeType)
        onIncomingTargetConsumed()
      }
      is IncomingNavigationTarget.InvalidShareInput -> {
        navController.navigate(LoadersRoute.Home) {
          popUpTo(navController.graph.findStartDestination().id) { saveState = true }
          launchSingleTop = true
        }
        homeViewModel.handleInvalidShare(target.isBlockedUnsafe)
        onIncomingTargetConsumed()
      }
      is IncomingNavigationTarget.UnsupportedSharedFile -> {
        navController.navigate(LoadersRoute.Home) {
          popUpTo(navController.graph.findStartDestination().id) { saveState = true }
          launchSingleTop = true
        }
        homeViewModel.handleUnsupportedSharedFile()
        onIncomingTargetConsumed()
      }
      null -> Unit
    }
  }

  LaunchedEffect(openPlayerTaskId) {
    val taskId = openPlayerTaskId ?: return@LaunchedEffect
    navController.navigate(LoadersRoute.Player(taskId)) { launchSingleTop = true }
    onOpenPlayerConsumed()
  }

  LaunchedEffect(openDownloadsRequested) {
    if (openDownloadsRequested) {
      navController.navigate(LoadersRoute.Downloads) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
      }
      onOpenDownloadsConsumed()
    }
  }

  val topTabs = listOf(
    TopLevelTab(LoadersRoute.Home, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    TopLevelTab(LoadersRoute.Downloads, R.string.nav_downloads, Icons.Filled.Downloading, Icons.Outlined.Downloading, "nav_downloads"),
    TopLevelTab(LoadersRoute.Browser, R.string.nav_browser, Icons.Filled.Public, Icons.Outlined.Public, "nav_browser"),
    TopLevelTab(LoadersRoute.Settings, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings"),
  )

  val isBrowserTab = currentDest?.hasRoute(LoadersRoute.Browser::class) == true
  val isTopLevel = currentDest == null || topTabs.any { tab ->
    currentDest.hasRoute(tab.route::class)
  }

  val haptics = LocalHapticFeedback.current

  fun navigateTab(route: LoadersRoute) {
    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  val navBarItemColors = NavigationBarItemDefaults.colors(
    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
    selectedTextColor = MaterialTheme.colorScheme.onSurface,
    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
  )

  val navRailItemColors = NavigationRailItemDefaults.colors(
    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
    selectedTextColor = MaterialTheme.colorScheme.onSurface,
    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
  )

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val windowSizeClass = LoadersAdaptiveSpecs.classifyWidthDp(maxWidth.value)
    val useRail = windowSizeClass != LoadersWindowSizeClass.COMPACT
    val showBottomNavBar = !useRail && isTopLevel && !isBrowserTab

    Scaffold(
      snackbarHost = { SnackbarHost(snackbarHostState) },
      containerColor = MaterialTheme.colorScheme.background,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      bottomBar = {
        if (showBottomNavBar) {
          NavigationBar(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 0.dp,
          ) {
            topTabs.forEach { tab ->
              val selected = currentDest?.hasRoute(tab.route::class) == true
              NavigationBarItem(
                selected = selected,
                onClick = { navigateTab(tab.route) },
                colors = navBarItemColors,
                icon = {
                  TabIcon(
                    tab = tab,
                    selected = selected,
                    badgeCount = if (tab.route == LoadersRoute.Downloads) activeDownloadCount else 0,
                    reduceMotion = reduceMotion,
                  )
                },
                label = {
                  Text(
                    text = stringResource(tab.labelRes),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                  )
                },
                modifier = Modifier.testTag(tab.testTag),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (useRail && isTopLevel) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
          ) {
            topTabs.forEach { tab ->
              val selected = currentDest?.hasRoute(tab.route::class) == true
              NavigationRailItem(
                selected = selected,
                onClick = { navigateTab(tab.route) },
                colors = navRailItemColors,
                icon = {
                  TabIcon(
                    tab = tab,
                    selected = selected,
                    badgeCount = if (tab.route == LoadersRoute.Downloads) activeDownloadCount else 0,
                    reduceMotion = reduceMotion,
                  )
                },
                label = {
                  Text(
                    text = stringResource(tab.labelRes),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                  )
                },
                modifier = Modifier.testTag(tab.testTag),
              )
            }
          }
        }

        NavHost(
          navController = navController,
          startDestination = LoadersRoute.Home,
          enterTransition = {
            if (reduceMotion) {
              EnterTransition.None
            } else {
              // Start and End follow the layout direction, so the same motion reads right in Arabic.
              fadeIn(tween(LoadersMotionSpecs.DURATION_FAST)) +
                slideIntoContainer(
                  towards = AnimatedContentTransitionScope.SlideDirection.Start,
                  animationSpec = tween(LoadersMotionSpecs.DURATION_STANDARD),
                  initialOffset = { it / 18 },
                )
            }
          },
          exitTransition = {
            if (reduceMotion) {
              ExitTransition.None
            } else {
              fadeOut(tween(LoadersMotionSpecs.DURATION_FAST))
            }
          },
          popEnterTransition = {
            if (reduceMotion) {
              EnterTransition.None
            } else {
              fadeIn(tween(LoadersMotionSpecs.DURATION_FAST))
            }
          },
          popExitTransition = {
            if (reduceMotion) {
              ExitTransition.None
            } else {
              fadeOut(tween(LoadersMotionSpecs.DURATION_FAST)) +
                slideOutOfContainer(
                  towards = AnimatedContentTransitionScope.SlideDirection.End,
                  animationSpec = tween(LoadersMotionSpecs.DURATION_STANDARD),
                  targetOffset = { it / 18 },
                )
            }
          },
          modifier = Modifier.weight(1f),
        ) {
          composable<LoadersRoute.Home> {
            HomeScreen(
              viewModel = homeViewModel,
              onNavigateToDownloads = {
                downloadsViewModel.setFilter(DownloadFilter.ALL)
                navigateTab(LoadersRoute.Downloads)
              },
              onNavigateToLibrary = {
                downloadsViewModel.setFilter(DownloadFilter.COMPLETED)
                navigateTab(LoadersRoute.Downloads)
              },
              onNavigateToBrowser = { navigateTab(LoadersRoute.Browser) },
              onReport = { openReportScreen() },
              onSearchInBrowser = { query ->
                val trimmed = query.trim()
                if (trimmed.isNotEmpty()) {
                  browserViewModel.submitAddressOrSearch(trimmed)
                  navigateTab(LoadersRoute.Browser)
                }
              },
              onOpenUrlInBrowser = { url ->
                browserViewModel.openUrlInActiveTab(url)
                navigateTab(LoadersRoute.Browser)
              },
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
              appUpdateVersion = appUpdateVersion,
              onOpenAppUpdate = { navController.navigate(LoadersRoute.AppUpdate) },
            )
          }

          composable<LoadersRoute.AppUpdate> {
            AppUpdateScreen(
              viewModel = appUpdateViewModel,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable<LoadersRoute.Downloads> {
            DownloadsScreen(
              viewModel = downloadsViewModel,
              mediaStoreSaver = container.mediaStoreSaver,
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
              onPlayInApp = { task -> navController.navigate(LoadersRoute.Player(task.id)) },
            )
          }

          composable<LoadersRoute.Player> { entry ->
            val playerRoute = entry.toRoute<LoadersRoute.Player>()
            val playerViewModel: PlayerViewModel = viewModel(
              factory = PlayerViewModel.Factory(
                appContext = navController.context.applicationContext,
                downloadRepository = container.downloadRepository,
                queueManager = container.downloadQueueManager,
                mediaStoreSaver = container.mediaStoreSaver,
              ),
            )
            val noPlayerMessage = stringResource(R.string.library_no_player)
            PlayerScreen(
              viewModel = playerViewModel,
              taskId = playerRoute.taskId,
              onBack = { navController.popBackStack() },
              onOpenExternally = { media ->
                val result = container.mediaStoreSaver.openMedia(
                  launcherContext = navController.context,
                  uriString = media.uri,
                  containerExt = media.container,
                  isAudioOnly = media.isAudioOnly,
                  title = media.title,
                )
                if (result.isFailure) {
                  scope.launch { snackbarHostState.showSnackbar(noPlayerMessage) }
                }
                result.isSuccess
              },
            )
          }

          composable<LoadersRoute.Settings> {
            val vm: SettingsViewModel = viewModel(
              factory = SettingsViewModel.Factory(
                appContext = navController.context.applicationContext,
                settingsDataStore = container.settingsDataStore,
                updateManager = container.componentUpdateManager,
                downloadRepository = container.downloadRepository,
                downloadEngine = container.downloadEngine,
                mediaMerger = container.mediaMerger,
                browserRepository = container.browserRepository,
              ),
            )
            val verboseLogging by container.diagnosticsSettings.verboseLogging.collectAsStateWithLifecycle()
            SettingsRootScreen(
              viewModel = vm,
              onNavigate = { route -> navController.navigate(route) },
            )
          }

          composable<LoadersRoute.SettingsAppearance> {
            val vm: SettingsViewModel = viewModel(
              factory = SettingsViewModel.Factory(
                appContext = navController.context.applicationContext,
                settingsDataStore = container.settingsDataStore,
                updateManager = container.componentUpdateManager,
                downloadRepository = container.downloadRepository,
                downloadEngine = container.downloadEngine,
                mediaMerger = container.mediaMerger,
                browserRepository = container.browserRepository,
              ),
            )
            AppearanceSettingsScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            )
          }

          composable<LoadersRoute.SettingsDownloads> {
            val vm: SettingsViewModel = viewModel(
              factory = SettingsViewModel.Factory(
                appContext = navController.context.applicationContext,
                settingsDataStore = container.settingsDataStore,
                updateManager = container.componentUpdateManager,
                downloadRepository = container.downloadRepository,
                downloadEngine = container.downloadEngine,
                mediaMerger = container.mediaMerger,
                browserRepository = container.browserRepository,
              ),
            )
            DownloadsSettingsScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            )
          }

          composable<LoadersRoute.SettingsUpdates> {
            val vm: SettingsViewModel = viewModel(
              factory = SettingsViewModel.Factory(
                appContext = navController.context.applicationContext,
                settingsDataStore = container.settingsDataStore,
                updateManager = container.componentUpdateManager,
                downloadRepository = container.downloadRepository,
                downloadEngine = container.downloadEngine,
                mediaMerger = container.mediaMerger,
                browserRepository = container.browserRepository,
              ),
            )
            UpdatesSettingsScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
              onNavigateToComponents = { navController.navigate(LoadersRoute.SettingsComponents) },
            )
          }

          composable<LoadersRoute.SettingsComponents> {
            val vm: ComponentsViewModel = viewModel(
              factory = ComponentsViewModel.Factory(
                appContext = navController.context.applicationContext,
                updateManager = container.componentUpdateManager,
                downloadRepository = container.downloadRepository,
                downloadEngine = container.downloadEngine,
              ),
            )
            ComponentsScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            )
          }

          composable<LoadersRoute.SettingsAdvanced> {
            val vm: SettingsViewModel = viewModel(
              factory = SettingsViewModel.Factory(
                appContext = navController.context.applicationContext,
                settingsDataStore = container.settingsDataStore,
                updateManager = container.componentUpdateManager,
                downloadRepository = container.downloadRepository,
                downloadEngine = container.downloadEngine,
                mediaMerger = container.mediaMerger,
                browserRepository = container.browserRepository,
              ),
            )
            val verboseLogging by container.diagnosticsSettings.verboseLogging.collectAsStateWithLifecycle()
            AdvancedSettingsScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onNavigateToDiagnostics = { navController.navigate(LoadersRoute.Diagnostics) },
              verboseLogging = verboseLogging,
              onSetVerboseLogging = { enabled ->
                container.diagnosticsSettings.setVerboseLogging(enabled)
                container.diagnosticsLog.userEvent("Settings", UserEvent.TOGGLED_VERBOSE_LOGGING)
              },
            )
          }

          composable<LoadersRoute.SettingsBrowser> {
            val vm: SettingsViewModel = viewModel(
              factory = SettingsViewModel.Factory(
                appContext = navController.context.applicationContext,
                settingsDataStore = container.settingsDataStore,
                updateManager = container.componentUpdateManager,
                downloadRepository = container.downloadRepository,
                downloadEngine = container.downloadEngine,
                mediaMerger = container.mediaMerger,
                browserRepository = container.browserRepository,
              ),
            )
            BrowserSettingsScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            )
          }

          composable<LoadersRoute.SettingsAbout> {
            val vm: SettingsViewModel = viewModel(
              factory = SettingsViewModel.Factory(
                appContext = navController.context.applicationContext,
                settingsDataStore = container.settingsDataStore,
                updateManager = container.componentUpdateManager,
                downloadRepository = container.downloadRepository,
                downloadEngine = container.downloadEngine,
                mediaMerger = container.mediaMerger,
                browserRepository = container.browserRepository,
              ),
            )
            AboutSettingsScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onNavigateToLicenses = { navController.navigate(LoadersRoute.Licenses) },
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
              onNavigateToAppUpdate = { navController.navigate(LoadersRoute.AppUpdate) },
            )
          }

          composable<LoadersRoute.Diagnostics> {
            val vm: DiagnosticsViewModel = viewModel(
              factory = DiagnosticsViewModel.Factory(
                appContext = navController.context.applicationContext,
                diagnosticsLog = container.diagnosticsLog,
                updateManager = container.componentUpdateManager,
                downloadEngine = container.downloadEngine,
                failureStore = container.updateFailureStore,
                sandboxPaths = container.sandboxPaths,
              ),
            )
            DiagnosticsScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            )
          }

          composable<LoadersRoute.Licenses> {
            val settingsState by container.settingsDataStore.settingsFlow.collectAsStateWithLifecycle(
              initialValue = com.loadz.domain.model.AppSettings(),
            )
            LicensesScreen(
              onNavigateBack = { navController.popBackStack() },
              isLicenseAccepted = settingsState.appLicenseAccepted,
              languagePreference = settingsState.language,
              onAcceptLicense = {
                scope.launch {
                  container.settingsDataStore.setAppLicenseAccepted(true)
                }
              },
            )
          }

          composable<LoadersRoute.Browser> {
            BrowserScreen(
              viewModel = browserViewModel,
              mediaStoreSaver = container.mediaStoreSaver,
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
              onOpenBookmarks = { navController.navigate(LoadersRoute.BrowserBookmarks) },
              onOpenHistory = { navController.navigate(LoadersRoute.BrowserHistory) },
              onNavigateBack = { navigateTab(LoadersRoute.Home) },
              applyBottomBarPadding = !showBottomNavBar,
            )
          }

          composable<LoadersRoute.BrowserHistory> {
            val browserUiState by browserViewModel.uiState.collectAsStateWithLifecycle()
            BrowserHistoryScreen(
              historyItems = browserUiState.allHistory,
              onOpenUrl = { url ->
                browserViewModel.openUrlInActiveTab(url)
                navController.popBackStack()
              },
              onDeleteItem = browserViewModel::deleteHistoryItem,
              onClearAll = browserViewModel::clearHistory,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable<LoadersRoute.BrowserBookmarks> {
            val browserUiState by browserViewModel.uiState.collectAsStateWithLifecycle()
            BrowserBookmarksScreen(
              bookmarks = browserUiState.bookmarks,
              onOpenUrl = { url ->
                browserViewModel.openUrlInActiveTab(url)
                navController.popBackStack()
              },
              onUpdateBookmark = browserViewModel::updateBookmark,
              onDeleteBookmark = browserViewModel::removeBookmarkById,
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable<LoadersRoute.Support> {
            val screenshotForThisReport = pendingScreenshotPath
            val vm: SupportViewModel = viewModel(
              factory = SupportViewModel.Factory(
                downloadRepository = container.downloadRepository,
                formClient = container.supportFormClient,
                screenshotPath = screenshotForThisReport,
                screenshotCaptureFailed = screenshotFailed,
              ),
            )
            // The screenshot belongs to the report it was captured for, so the next shake starts
            // clean instead of attaching this one again.
            LaunchedEffect(Unit) {
              pendingScreenshotPath = null
              screenshotFailed = false
            }
            SupportScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TabIcon(
  tab: TopLevelTab,
  selected: Boolean,
  badgeCount: Int,
  reduceMotion: Boolean,
) {
  val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
  val label = stringResource(tab.labelRes)
  // Keep every tab's icon slot locked to the same 32dp box so all icons, pills, and labels stay aligned.
  // The count grows with the user's font size, so the badge has to grow with it.
  val badgeFontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier.size((32f * badgeFontScale).dp),
  ) {
    if (tab.route == LoadersRoute.Downloads && badgeCount > 0) {
      val countText = if (badgeCount > 99) "99+" else badgeCount.toString()
      val countFontSize = when {
        badgeCount > 99 -> 9.sp
        badgeCount >= 10 -> 11.sp
        else -> 14.sp
      }
      val activeColor = MaterialTheme.colorScheme.secondary
      val countColor = MaterialTheme.colorScheme.onSecondary
      ExpressiveMorphingActivityIndicator(
        color = activeColor,
        reduceMotion = reduceMotion,
        indicatorSize = ExpressiveIndeterminateSpecs.ACTIVITY_INDICATOR_SIZE,
        modifier = Modifier
          .requiredSize(ExpressiveIndeterminateSpecs.ACTIVITY_INDICATOR_SIZE)
          .semantics { contentDescription = "$label ($countText)" }
          .testTag("downloads_activity_ring"),
      ) {
        Text(
          text = countText,
          color = countColor,
          maxLines = 1,
          softWrap = false,
          style = TextStyle(
            fontSize = countFontSize,
            lineHeight = countFontSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
          ),
          modifier = Modifier.testTag("downloads_activity_count"),
        )
      }
    } else {
      Icon(icon, contentDescription = label)
    }
  }
}

@Composable
private fun LaunchSplashOverlay(
  isDark: Boolean,
  modifier: Modifier = Modifier,
) {
  val bgColor = if (isDark) {
    colorResource(R.color.splash_background_dark)
  } else {
    colorResource(R.color.splash_background_light)
  }
  val screenWidth = LocalConfiguration.current.screenWidthDp.dp
  // Instagram's launch screen is the layout here: the mark large in the middle, and the maker's
  // line small in the footer.
  val markWidth = (screenWidth * 0.34f).coerceIn(96.dp, 190.dp)
  Box(
    modifier = modifier
      .fillMaxSize()
      .background(bgColor)
      .testTag("launch_splash_overlay"),
    contentAlignment = Alignment.Center,
  ) {
    Image(
      painter = painterResource(R.drawable.ic_loaders_symbol),
      contentDescription = stringResource(R.string.app_name),
      colorFilter = ColorFilter.tint(if (isDark) Color(0xFFF5F5F5) else Color(0xFF171717)),
      modifier = Modifier
        .size(markWidth)
        .testTag("launch_splash_mark"),
    )
    Column(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(bottom = 40.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = "powered by",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.testTag("launch_splash_powered_by"),
      )
      Spacer(Modifier.height(8.dp))
      RockyEngineWordmark(
        width = (screenWidth * 0.26f).coerceIn(88.dp, 150.dp),
        modifier = Modifier.testTag("launch_splash_engine"),
      )
    }
  }
}

