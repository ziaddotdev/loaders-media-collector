package com.example

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.browser.ui.BrowserBookmarksScreen
import com.example.browser.ui.BrowserHistoryScreen
import com.example.browser.ui.BrowserScreen
import com.example.browser.ui.BrowserViewModel
import com.example.core.AppLinkParser
import com.example.core.IncomingNavigationTarget
import com.example.core.LocalizedAppWrapper
import com.example.domain.model.AppSettings
import com.example.domain.model.DownloadStatus
import com.example.domain.model.ThemeMode
import com.example.download.DownloadForegroundService
import com.example.ui.components.AppLicenseDialog
import com.example.ui.components.LoadersAdaptiveSpecs
import com.example.ui.components.LoadersMotionSpecs
import com.example.ui.components.LoadersWindowSizeClass
import com.example.ui.components.rememberReduceMotion
import com.example.ui.navigation.LoadersRoute
import com.example.ui.screens.diagnostics.DiagnosticsEnvironment
import com.example.ui.screens.diagnostics.DiagnosticsScreen
import com.example.ui.screens.diagnostics.DiagnosticsViewModel
import com.example.ui.screens.downloads.DownloadFilter
import com.example.ui.screens.downloads.DownloadsScreen
import com.example.ui.screens.downloads.DownloadsViewModel
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.home.HomeViewModel
import com.example.ui.screens.licenses.LicensesScreen
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.settings.SettingsViewModel
import com.example.ui.theme.LoadersTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@VisibleForTesting
internal fun shouldShowLegacyBrandingOverlay(sdkInt: Int, isAppReady: Boolean): Boolean {
  return sdkInt < Build.VERSION_CODES.S && !isAppReady
}

class MainActivity : ComponentActivity() {

  private val pendingIncomingTarget = MutableStateFlow<IncomingNavigationTarget?>(null)
  private val pendingOpenDownloads = MutableStateFlow(false)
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
      LaunchedEffect(Unit) {
        runCatching { container.settingsDataStore.settingsFlow.first() }
        isAppReady = true
      }
      val settings by container.settingsDataStore.settingsFlow
        .collectAsStateWithLifecycle(initialValue = AppSettings())
      val tasks by container.downloadQueueManager.tasksFlow
        .collectAsStateWithLifecycle(initialValue = emptyList())
      val activeCount = tasks.count { it.status.isActiveWork || it.status == DownloadStatus.PAUSED }

      val incomingTarget by pendingIncomingTarget.collectAsStateWithLifecycle()
      val openDownloads by pendingOpenDownloads.collectAsStateWithLifecycle()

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
          dynamicColor = false,
          animateThemeSwitch = !reduceMotion,
        ) {
          Box(modifier = Modifier.fillMaxSize()) {
            LoadersAppShell(
              container = container,
              activeDownloadCount = activeCount,
              incomingTarget = incomingTarget,
              onIncomingTargetConsumed = { pendingIncomingTarget.value = null },
              openDownloadsRequested = openDownloads,
              onOpenDownloadsConsumed = { pendingOpenDownloads.value = false },
              reduceMotion = reduceMotion,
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
              visible = shouldShowLegacyBrandingOverlay(Build.VERSION.SDK_INT, isAppReady),
              enter = EnterTransition.None,
              exit = fadeOut(tween(durationMillis = if (reduceMotion) 0 else 180)),
            ) {
              LegacySplashBrandingOverlay(isDark = useDark)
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
      com.example.browser.domain.BrowserUrlPolicy.isHttpOrHttps(openBrowserUrl) &&
      com.example.core.SafeNetworkGuard.isSafePublicHttpUrl(openBrowserUrl)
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
  onOpenDownloadsConsumed: () -> Unit,
  reduceMotion: Boolean = rememberReduceMotion(),
) {
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentDest = backStackEntry?.destination
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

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
                  )
                },
                label = {
                  Text(
                    text = stringResource(tab.labelRes),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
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
                  )
                },
                label = {
                  Text(
                    text = stringResource(tab.labelRes),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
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
              fadeIn(tween(LoadersMotionSpecs.DURATION_FAST)) +
                slideInHorizontally(tween(LoadersMotionSpecs.DURATION_STANDARD)) { it / 18 }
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
                slideOutHorizontally(tween(LoadersMotionSpecs.DURATION_STANDARD)) { it / 18 }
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
            )
          }

          composable<LoadersRoute.Downloads> {
            DownloadsScreen(
              viewModel = downloadsViewModel,
              mediaStoreSaver = container.mediaStoreSaver,
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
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
            SettingsScreen(
              viewModel = vm,
              onNavigateToLicenses = { navController.navigate(LoadersRoute.Licenses) },
              onNavigateToDiagnostics = { navController.navigate(LoadersRoute.Diagnostics) },
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            )
          }

          composable<LoadersRoute.Licenses> {
            LicensesScreen(
              onNavigateBack = { navController.popBackStack() },
            )
          }

          composable<LoadersRoute.Diagnostics> {
            val vm: DiagnosticsViewModel = viewModel(
              factory = DiagnosticsViewModel.Factory(
                diagnosticsLog = container.diagnosticsLog,
                updateManager = container.componentUpdateManager,
                environment = DiagnosticsEnvironment.current(),
              ),
            )
            DiagnosticsScreen(
              viewModel = vm,
              onNavigateBack = { navController.popBackStack() },
              onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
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
) {
  val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
  if (badgeCount > 0) {
    BadgedBox(
      badge = {
        Badge(
          containerColor = MaterialTheme.colorScheme.secondary,
          contentColor = MaterialTheme.colorScheme.onSecondary,
        ) {
          Text(badgeCount.toString())
        }
      },
    ) {
      Icon(icon, contentDescription = stringResource(tab.labelRes))
    }
  } else {
    Icon(icon, contentDescription = stringResource(tab.labelRes))
  }
}

@Composable
internal fun LegacySplashBrandingOverlay(
  isDark: Boolean,
  modifier: Modifier = Modifier,
) {
  val bgColor = if (isDark) {
    colorResource(R.color.splash_background_dark)
  } else {
    colorResource(R.color.splash_background_light)
  }
  val brandingTint = if (isDark) Color(0xFF9E9A90) else Color(0xFF5C5850)
  Box(
    modifier = modifier
      .fillMaxSize()
      .background(bgColor)
      .testTag("legacy_splash_branding_overlay"),
  ) {
    Image(
      painter = painterResource(R.drawable.ic_splash_loaders),
      contentDescription = stringResource(R.string.app_name),
      modifier = Modifier
        .align(Alignment.Center)
        .size(108.dp),
    )
    Text(
      text = "by Ziad Yahya",
      color = brandingTint,
      fontSize = 14.sp,
      fontWeight = FontWeight.Medium,
      letterSpacing = 0.4.sp,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(bottom = 36.dp)
        .testTag("legacy_splash_branding_text"),
    )
  }
}
