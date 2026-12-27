package com.loadz.browser.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.browser.engine.BrowserChromeClient
import com.loadz.browser.engine.BrowserDownloadListener
import com.loadz.browser.engine.BrowserWebViewClient
import com.loadz.browser.engine.BrowserWebViewFactory
import com.loadz.browser.engine.BrowserWebViewPool
import com.loadz.browser.engine.PendingDirectDownload
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.domain.format.ResolvedFormatSelection
import com.loadz.domain.model.QualityPreset
import com.loadz.media.MediaStoreSaver
import com.loadz.ui.components.FormatSelectionSheet
import com.loadz.ui.components.LoadersErrorState
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.theme.LocalIsDarkTheme
import com.loadz.ui.theme.PillShape
import kotlinx.coroutines.CancellationException

@Composable
fun BrowserScreen(
  viewModel: BrowserViewModel,
  mediaStoreSaver: MediaStoreSaver,
  onShowMessage: (String) -> Unit,
  onOpenBookmarks: () -> Unit,
  onOpenHistory: () -> Unit,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
  applyBottomBarPadding: Boolean = true,
) {
  val context = LocalContext.current
  val isDark = LocalIsDarkTheme.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val activeTab = uiState.activeTab

  val latestPolicy by rememberUpdatedState(uiState.settings.browser.externalLinkPolicy)

  var showTabSwitcher by remember { mutableStateOf(false) }
  var showDirectDownloads by remember { mutableStateOf(false) }
  var showPrivateInfoDialog by remember { mutableStateOf(false) }
  var pendingMediaDownload by remember { mutableStateOf<Pair<ResolvedFormatSelection, QualityPreset>?>(null) }
  var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var pendingSaveAsDownload by remember { mutableStateOf<PendingDirectDownload?>(null) }

  // The pool lives outside this screen so leaving the browser tab and coming back keeps every page
  // exactly where the user left it instead of reloading it.
  val webViewPool = BrowserWebViewPool
  var fullscreenView by remember { mutableStateOf<View?>(null) }
  var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
  val exitFullscreen: () -> Unit = {
    fullscreenView = null
    fullscreenCallback?.onCustomViewHidden()
    fullscreenCallback = null
  }
  val backProgress = remember { Animatable(0f) }

  val fileChooserLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenMultipleDocuments(),
  ) { uris ->
    val callback = pendingFileCallback
    pendingFileCallback = null
    callback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
  }

  val saveAsLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("*/*"),
  ) { uri ->
    val download = pendingSaveAsDownload
    pendingSaveAsDownload = null
    if (uri != null && download != null) {
      viewModel.confirmDirectDownload(download, explicitSafUri = uri)
      showDirectDownloads = true
    }
  }

  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) {
    pendingMediaDownload?.let { (selection, preset) ->
      viewModel.startMediaDownload(selection, preset)
      pendingMediaDownload = null
    }
  }

  LaunchedEffect(Unit) {
    viewModel.ensureWebViewFeaturesChecked()
  }

  LaunchedEffect(uiState.snackbarMessage) {
    uiState.snackbarMessage?.let {
      onShowMessage(it)
      viewModel.consumeMessage()
    }
  }

  LaunchedEffect(uiState.evictTabIds) {
    if (uiState.evictTabIds.isNotEmpty()) {
      uiState.evictTabIds.forEach { tabId ->
        BrowserWebViewFactory.destroyWebView(webViewPool.remove(tabId))
      }
      viewModel.consumeEvictions(uiState.evictTabIds)
    }
  }

  LaunchedEffect(viewModel) {
    viewModel.commands.collect { command ->
      when (command) {
        is BrowserCommand.LoadUrl -> {
          webViewPool[command.tabId]?.loadUrl(command.url)
        }
        is BrowserCommand.ReloadTab -> {
          val wv = webViewPool[command.tabId]
          if (wv != null) {
            if (wv.url.isNullOrBlank()) {
              uiState.tabs.firstOrNull { it.id == command.tabId }?.url?.let { wv.loadUrl(it) }
            } else {
              wv.reload()
            }
          }
        }
        is BrowserCommand.StopTab -> webViewPool[command.tabId]?.stopLoading()
        is BrowserCommand.GoBack -> webViewPool[command.tabId]?.let { if (it.canGoBack()) it.goBack() }
        is BrowserCommand.GoForward -> webViewPool[command.tabId]?.let { if (it.canGoForward()) it.goForward() }
      }
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      // The WebViews stay alive with the app: only the pending file picker has to be released.
      pendingFileCallback?.onReceiveValue(null)
      pendingFileCallback = null
    }
  }

  val activeCanGoBack = activeTab?.url != null && activeTab.canGoBack

  BackHandler(enabled = fullscreenView != null) { exitFullscreen() }

  PredictiveBackHandler(enabled = fullscreenView == null && activeCanGoBack) { progress ->
    try {
      progress.collect { event ->
        backProgress.snapTo(event.progress)
      }
      val activeWebView = activeTab?.id?.let { webViewPool[it] }
      if (activeWebView != null && activeWebView.canGoBack()) {
        activeWebView.goBack()
      } else {
        onNavigateBack()
      }
      backProgress.snapTo(0f)
    } catch (_: CancellationException) {
      backProgress.animateTo(0f)
    }
  }

  BackHandler(enabled = fullscreenView == null && !activeCanGoBack) {
    onNavigateBack()
  }

  val noExternalAppMsg = stringResource(R.string.browser_no_external_app)
  val noPlayerMsg = stringResource(R.string.library_no_player)

  val openInExternalBrowser: (String?) -> Unit = { url ->
    if (!url.isNullOrBlank() && BrowserUrlPolicy.isHttpOrHttps(url)) {
      try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
          addCategory(Intent.CATEGORY_BROWSABLE)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
      } catch (_: ActivityNotFoundException) {
        onShowMessage(noExternalAppMsg)
      } catch (_: Throwable) {
        onShowMessage(noExternalAppMsg)
      }
    }
  }

  Box(modifier = Modifier.fillMaxSize()) {
  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      BrowserAddressBar(
        activeTab = activeTab,
        isPrivateIsolated = uiState.isPrivateProfileIsolated,
        isBookmarked = uiState.isActivePageBookmarked,
        onNavigateBackToApp = onNavigateBack,
        onSubmitAddress = viewModel::submitAddressOrSearch,
        onPasteFromClipboard = {
          val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
          cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        },
        onReloadOrStop = viewModel::reloadOrStop,
        onToggleBookmark = viewModel::toggleBookmarkForActiveTab,
        onNewNormalTab = { viewModel.openNewEmptyTab(isIncognito = false) },
        onNewPrivateTab = { viewModel.openNewEmptyTab(isIncognito = true) },
        onOpenBookmarks = onOpenBookmarks,
        onOpenHistory = onOpenHistory,
        onOpenDirectDownloads = { showDirectDownloads = true },
        onOpenInExternalBrowser = { openInExternalBrowser(activeTab?.url) },
        onShowPrivateInfo = { showPrivateInfoDialog = true },
        applyStatusBarPadding = true,
      )
    },
    bottomBar = {
      BrowserBottomBar(
        hasUrl = BrowserUrlPolicy.isHttpOrHttps(activeTab?.url),
        canGoBack = activeCanGoBack,
        canGoForward = activeTab?.url != null && activeTab.canGoForward,
        tabCount = uiState.tabs.size,
        isAnalyzingMedia = uiState.isAnalyzingMedia,
        onBack = viewModel::goBack,
        onForward = viewModel::goForward,
        onHome = viewModel::openHomeInActiveTab,
        onTabs = { showTabSwitcher = true },
        onAnalyzeMedia = viewModel::analyzeCurrentPage,
        applyBottomBarPadding = applyBottomBarPadding,
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .graphicsLayer {
          translationX = backProgress.value * 48.dp.toPx()
          alpha = 1f - (backProgress.value * 0.08f)
        },
    ) {
      val tabUrl = activeTab?.url
      if (activeTab == null || (tabUrl.isNullOrBlank() && !activeTab.contentBlocked)) {
        BrowserHomeContent(
          isIncognito = activeTab?.isIncognito == true,
          isPrivateIsolated = uiState.isPrivateProfileIsolated,
          bookmarks = uiState.bookmarks,
          recentHistory = uiState.recentHistory,
          onSubmitQueryOrUrl = viewModel::submitAddressOrSearch,
          onOpenUrl = viewModel::openUrlInActiveTab,
          onNewNormalTab = { viewModel.openNewEmptyTab(isIncognito = false) },
          onNewPrivateTab = { viewModel.openNewEmptyTab(isIncognito = true) },
          onOpenAllBookmarks = onOpenBookmarks,
          onOpenAllHistory = onOpenHistory,
          onShowPrivateInfo = { showPrivateInfoDialog = true },
        )
      } else if (activeTab.contentBlocked) {
        // Refused before the WebView was created, so no request was made for this page. The
        // sentence is the downloader's own, looked up by the same reason code.
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(LoadersSpacing.xl)
            .testTag("browser_content_blocked_overlay"),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            modifier = Modifier.widthIn(max = 480.dp),
            verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            LoadersErrorState(message = stringResource(R.string.error_adult_content_blocked))
            OutlinedButton(
              onClick = viewModel::openHomeInActiveTab,
              shape = PillShape,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text(stringResource(R.string.browser_home))
            }
          }
        }
      } else {
        key(activeTab.id) {
          AndroidView(
            factory = { viewContext ->
              val existing = webViewPool[activeTab.id]
              if (existing != null) {
                (existing.parent as? ViewGroup)?.removeView(existing)
                existing
              } else {
                val tabId = activeTab.id
                BrowserWebViewFactory.createWebView(
                  context = viewContext,
                  settings = uiState.settings.browser,
                  isDarkTheme = isDark,
                  isIncognito = activeTab.isIncognito,
                ).apply {
                  webViewClient = BrowserWebViewClient(
                    externalLinkPolicyProvider = { latestPolicy },
                    onPageStartedCallback = { url -> viewModel.onPageStarted(tabId, url) },
                    onPageFinishedCallback = { url, title, canBack, canFwd ->
                      viewModel.onPageFinished(tabId, url, title, canBack, canFwd)
                    },
                    onHistoryUpdatedCallback = { url, title, canBack, canFwd ->
                      viewModel.onHistoryUpdated(tabId, url, title, canBack, canFwd)
                    },
                    onExternalSchemeRequested = { url, scheme ->
                      viewModel.onExternalSchemeRequested(url, scheme)
                    },
                    onBlockedSchemeCallback = { scheme ->
                      viewModel.onBlockedScheme(scheme)
                    },
                    onSslErrorCallback = { host ->
                      viewModel.onSslError(tabId, host)
                    },
                    onPageErrorCallback = { desc ->
                      viewModel.onPageError(tabId, desc)
                    },
                    onRenderProcessGoneCallback = {
                      BrowserWebViewFactory.destroyWebView(webViewPool.remove(tabId))
                      viewModel.onRenderProcessGone(tabId)
                    },
                    onPageCookiesCallback = { url, cookieHeader, userAgent ->
                      viewModel.onPageCookies(url, cookieHeader, userAgent, activeTab.isIncognito)
                    },
                    onContentBlockedCallback = { refusal ->
                      viewModel.onContentBlocked(tabId, refusal)
                    },
                  )
                  webChromeClient = BrowserChromeClient(
                    onProgressChangedCallback = { progress -> viewModel.onProgressChanged(tabId, progress) },
                    onTitleChangedCallback = { title -> viewModel.onTitleChanged(tabId, title) },
                    onOpenNewTabRequested = { targetUrl ->
                      viewModel.openUrlInNewTab(targetUrl, isIncognito = activeTab.isIncognito)
                    },
                    onFileChooserRequested = { callback, _ ->
                      pendingFileCallback?.onReceiveValue(null)
                      pendingFileCallback = callback
                      runCatching {
                        fileChooserLauncher.launch(arrayOf("*/*"))
                        true
                      }.getOrElse {
                        pendingFileCallback = null
                        callback.onReceiveValue(null)
                        false
                      }
                    },
                    onShowFullscreenCallback = { view, callback ->
                      fullscreenView = view
                      fullscreenCallback = callback
                    },
                    onHideFullscreenCallback = { exitFullscreen() },
                  )
                  setDownloadListener(
                    BrowserDownloadListener(
                      onDirectDownloadPrompt = viewModel::onDirectDownloadPrompt,
                      onUnsupportedDownloadUrl = { viewModel.onUnsupportedDirectDownload() },
                    ),
                  )
                  webViewPool[tabId] = this
                  loadUrl(tabUrl)
                }
              }
            },
            update = { webView ->
              BrowserWebViewFactory.applySettings(
                webView = webView,
                settings = uiState.settings.browser,
                isDarkTheme = isDark,
                isIncognito = activeTab.isIncognito,
              )
            },
            modifier = Modifier
              .fillMaxSize()
              .testTag("browser_webview"),
          )
        }

        // Strict SSL error overlay (never provides a bypass action)
        activeTab.sslErrorHost?.let { host ->
          BrowserOverlayCard(
            icon = Icons.Default.GppBad,
            isErrorTone = true,
            title = stringResource(R.string.browser_ssl_error_title),
            body = stringResource(R.string.browser_ssl_error_body, host),
            primaryLabel = stringResource(R.string.browser_home),
            onPrimaryClick = viewModel::openHomeInActiveTab,
            secondaryLabel = if (activeTab.canGoBack) stringResource(R.string.browser_page_back) else null,
            onSecondaryClick = if (activeTab.canGoBack) viewModel::goBack else null,
            modifier = Modifier
              .fillMaxSize()
              .testTag("browser_ssl_error_overlay"),
          )
        } ?: activeTab.takeIf { it.rendererCrashed }?.let { crashedTab ->
          BrowserOverlayCard(
            icon = Icons.Default.WarningAmber,
            isErrorTone = true,
            title = stringResource(R.string.browser_renderer_crashed_title),
            body = stringResource(R.string.browser_renderer_crashed_body),
            primaryLabel = stringResource(R.string.browser_reload),
            onPrimaryClick = {
              val targetUrl = crashedTab.url
              if (!targetUrl.isNullOrBlank()) {
                viewModel.openUrlInActiveTab(targetUrl)
              } else {
                viewModel.openHomeInActiveTab()
              }
            },
            secondaryLabel = stringResource(R.string.browser_home),
            onSecondaryClick = viewModel::openHomeInActiveTab,
            modifier = Modifier
              .fillMaxSize()
              .testTag("browser_renderer_crash_overlay"),
          )
        } ?: activeTab.errorDescription?.let { errDesc ->
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .padding(LoadersSpacing.xl)
              .testTag("browser_page_error_overlay"),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              modifier = Modifier.widthIn(max = 480.dp),
              verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              LoadersErrorState(
                message = "${stringResource(R.string.browser_page_error_title)}: $errDesc",
                onRetry = viewModel::reloadOrStop,
                retryTestTag = "browser_error_retry_button",
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                OutlinedButton(
                  onClick = viewModel::openHomeInActiveTab,
                  shape = PillShape,
                  modifier = Modifier.heightIn(min = 48.dp),
                ) {
                  Text(stringResource(R.string.browser_home))
                }
                TextButton(
                  onClick = { openInExternalBrowser(activeTab.url) },
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("browser_error_open_external_button"),
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier
                      .padding(end = 6.dp)
                      .size(18.dp),
                  )
                  Text(stringResource(R.string.browser_open_in_external))
                }
              }
            }
          }
        }
      }
    }
  }

  // A page video in full screen covers everything, address bar included, until the system back
  // gesture or button closes it.
  val fullscreen = fullscreenView
  if (fullscreen != null) {
    AndroidView(
      factory = { fullscreen },
      modifier = Modifier
        .fillMaxSize()
        .background(Color.Black)
        .testTag("browser_fullscreen_video"),
    )
  }
  }

  if (showTabSwitcher) {
    BrowserTabSwitcherSheet(
      tabs = uiState.tabs,
      activeTabId = activeTab?.id,
      isPrivateIsolated = uiState.isPrivateProfileIsolated,
      onSelectTab = viewModel::selectTab,
      onCloseTab = viewModel::closeTab,
      onCloseAllTabs = viewModel::closeAllTabs,
      onNewNormalTab = { viewModel.openNewEmptyTab(isIncognito = false) },
      onNewPrivateTab = { viewModel.openNewEmptyTab(isIncognito = true) },
      onDismiss = { showTabSwitcher = false },
    )
  }

  if (showDirectDownloads) {
    DirectDownloadsSheet(
      tasks = uiState.directDownloads,
      onPause = viewModel::pauseDirectDownload,
      onResume = viewModel::resumeDirectDownload,
      onCancel = viewModel::cancelDirectDownload,
      onOpen = { task ->
        val uri = task.savedUri
        if (uri.isNullOrBlank()) {
          onShowMessage(noPlayerMsg)
        } else {
          val ext = task.fileName.substringAfterLast('.', "")
          val res = mediaStoreSaver.openMedia(context, uri, ext, false, task.fileName)
          if (res.isFailure) {
            onShowMessage(noPlayerMsg)
          }
        }
      },
      onRemove = viewModel::removeDirectDownload,
      onDismiss = { showDirectDownloads = false },
    )
  }

  if (showPrivateInfoDialog) {
    AlertDialog(
      onDismissRequest = { showPrivateInfoDialog = false },
      tonalElevation = 0.dp,
      title = { Text(stringResource(R.string.browser_private_info_title)) },
      text = {
        Text(
          stringResource(
            if (uiState.isPrivateProfileIsolated) {
              R.string.browser_private_info_isolated
            } else {
              R.string.browser_private_info_limited
            },
          ),
        )
      },
      confirmButton = {
        TextButton(onClick = { showPrivateInfoDialog = false }) {
          Text(stringResource(R.string.format_close))
        }
      },
    )
  }

  uiState.pendingExternalLink?.let { prompt ->
    val externalLinkBlockedMsg = stringResource(R.string.browser_external_link_blocked, prompt.scheme)
    AlertDialog(
      onDismissRequest = viewModel::dismissExternalLinkPrompt,
      tonalElevation = 0.dp,
      title = { Text(stringResource(R.string.browser_external_link_title)) },
      text = { Text(stringResource(R.string.browser_external_link_body, prompt.scheme, prompt.url)) },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.dismissExternalLinkPrompt()
            if (!BrowserUrlPolicy.isBlockedDangerousScheme(prompt.url)) {
              try {
                val parsedUri = Uri.parse(prompt.url)
                val intent = Intent(Intent.ACTION_VIEW, parsedUri).apply {
                  addCategory(Intent.CATEGORY_BROWSABLE)
                  addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val resolved = context.packageManager.resolveActivity(intent, 0)
                val targetPackage = resolved?.activityInfo?.packageName
                if (resolved == null || targetPackage == context.packageName) {
                  onShowMessage(externalLinkBlockedMsg)
                } else {
                  context.startActivity(intent)
                }
              } catch (_: ActivityNotFoundException) {
                onShowMessage(noExternalAppMsg)
              } catch (_: Throwable) {
                onShowMessage(noExternalAppMsg)
              }
            } else {
              onShowMessage(externalLinkBlockedMsg)
            }
          },
        ) {
          Text(stringResource(R.string.browser_external_link_open))
        }
      },
      dismissButton = {
        TextButton(onClick = viewModel::dismissExternalLinkPrompt) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }

  uiState.pendingDirectDownload?.let { pending ->
    val sizeText = if (pending.contentLength > 0L) {
      AndroidFormatters.formatBytes(context, pending.contentLength)
    } else {
      stringResource(R.string.format_size_unknown)
    }
    AlertDialog(
      onDismissRequest = viewModel::dismissDirectDownloadPrompt,
      tonalElevation = 0.dp,
      title = { Text(stringResource(R.string.browser_direct_dl_title)) },
      text = {
        Text(
          stringResource(
            R.string.browser_direct_dl_body,
            pending.fileName,
            pending.mimeType,
            sizeText,
          ),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.confirmDirectDownload(pending)
            showDirectDownloads = true
          },
          modifier = Modifier.testTag("confirm_direct_download_button"),
        ) {
          Text(stringResource(R.string.browser_direct_dl_start))
        }
      },
      dismissButton = {
        Row {
          TextButton(
            onClick = {
              pendingSaveAsDownload = pending
              viewModel.dismissDirectDownloadPrompt()
              saveAsLauncher.launch(pending.fileName)
            },
          ) {
            Text(stringResource(R.string.browser_direct_dl_choose_folder))
          }
          TextButton(onClick = viewModel::dismissDirectDownloadPrompt) {
            Text(stringResource(R.string.dialog_cancel))
          }
        }
      },
    )
  }

  uiState.extractedMedia?.let { mediaInfo ->
    FormatSelectionSheet(
      mediaInfo = mediaInfo,
      defaultPreset = uiState.settings.defaultQualityPreset,
      preferredContainer = uiState.settings.preferredContainer,
      saveDestinationLabel = viewModel.saveDestinationLabel(uiState.settings),
      onDismiss = viewModel::dismissFormatSheet,
      onStartDownload = { selection, preset ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          uiState.settings.notificationsEnabled &&
          ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
          PackageManager.PERMISSION_GRANTED
        ) {
          pendingMediaDownload = selection to preset
          notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
          viewModel.startMediaDownload(selection, preset)
        }
      },
      defaultAudioFormat = uiState.settings.audioOutputFormat,
      defaultAudioBitrate = uiState.settings.audioBitratePreset,
      defaultAudioSampleRate = uiState.settings.audioSampleRate,
      defaultAudioChannelMode = uiState.settings.audioChannelMode,
      supportedAudioFormats = uiState.supportedAudioFormats,
      defaultAutoDownloadSubtitles = uiState.settings.autoDownloadSubtitles,
      defaultSubtitleMode = uiState.settings.subtitleMode,
    )
  }
}

@Composable
private fun BrowserOverlayCard(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  isErrorTone: Boolean,
  title: String,
  body: String,
  primaryLabel: String,
  onPrimaryClick: () -> Unit,
  secondaryLabel: String? = null,
  onSecondaryClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .background(MaterialTheme.colorScheme.background)
      .padding(LoadersSpacing.xl),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
      border = BorderStroke(
        width = 1.dp,
        color = if (isErrorTone) {
          MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
        } else {
          MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        },
      ),
      modifier = Modifier.widthIn(max = 480.dp),
    ) {
      Column(
        modifier = Modifier.padding(LoadersSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
        horizontalAlignment = Alignment.Start,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = if (isErrorTone) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(32.dp),
        )
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = body,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (secondaryLabel != null && onSecondaryClick != null) {
            OutlinedButton(
              onClick = onSecondaryClick,
              shape = PillShape,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
            ) {
              Text(secondaryLabel)
            }
          }
          FilledTonalButton(
            onClick = onPrimaryClick,
            shape = PillShape,
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp),
          ) {
            Text(primaryLabel)
          }
        }
      }
    }
  }
}
