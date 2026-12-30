package com.loadz.ui.screens.home

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.BuildConfig
import com.loadz.R
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.domain.format.ResolvedFormatSelection
import com.loadz.domain.model.PlaylistEntry
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SaveLocationMode
import com.loadz.domain.model.SubtitleDownloadOptions
import com.loadz.domain.model.SubtitleMode
import com.loadz.ui.components.AnalyzerPhase
import com.loadz.ui.components.DownloadTaskCard
import com.loadz.ui.components.FormatSelectionSheet
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersCard
import com.loadz.ui.components.LoadersEmptyState
import com.loadz.ui.components.LoadersErrorState
import com.loadz.ui.components.LoadersHeroCard
import com.loadz.ui.components.LoadersMotionSpecs
import com.loadz.ui.components.LoadersPrimaryButton
import com.loadz.ui.components.LoadersSectionHeader
import com.loadz.ui.components.LoadersSkeletonTaskCard
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTooltipIconButton
import com.loadz.ui.components.LoadersBrandLockup
import com.loadz.ui.components.PlaylistPreviewSheet
import com.loadz.ui.components.rememberReduceMotion
import com.loadz.ui.screens.settings.SimpleUpdateStatus
import com.loadz.ui.screens.settings.SimpleUpdateUiState
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.LocalIsDarkTheme
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent

private const val HOME_MAX_ACTIVE_TASKS = 3

@Composable
fun HomeScreen(
  viewModel: HomeViewModel,
  onNavigateToDownloads: () -> Unit,
  onNavigateToLibrary: () -> Unit,
  onNavigateToBrowser: () -> Unit = {},
  onReport: () -> Unit = {},
  onSearchInBrowser: (String) -> Unit = {},
  onOpenUrlInBrowser: (String) -> Unit = {},
  onShowMessage: (String) -> Unit = {},
  appUpdateVersion: String? = null,
  onOpenAppUpdate: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  var pendingDownload by remember {
    mutableStateOf<Triple<ResolvedFormatSelection, QualityPreset, SubtitleDownloadOptions?>?>(null)
  }
  var pendingPlaylistDownload by remember {
    mutableStateOf<Pair<List<PlaylistEntry>, Triple<QualityPreset, Boolean, SubtitleMode>>?>(null)
  }

  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) {
    pendingDownload?.let { (selection, preset, subOptions) ->
      viewModel.startDownload(selection, preset, subOptions)
      pendingDownload = null
    }
    pendingPlaylistDownload?.let { (entries, cfg) ->
      viewModel.startPlaylistDownload(entries, cfg.first, cfg.second, cfg.third)
      pendingPlaylistDownload = null
    }
  }

  LifecycleResumeEffect(Unit) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
    viewModel.onClipboardTextChecked(clipText)
    onPauseOrDispose {}
  }

  LaunchedEffect(uiState.localSavedEventMessage) {
    uiState.localSavedEventMessage?.let { msg ->
      onShowMessage(msg)
      viewModel.consumeLocalSavedNotice()
    }
  }

  val saveDestinationLabel = when (uiState.settings.saveLocationMode) {
    SaveLocationMode.DOWNLOADS -> stringResource(R.string.save_loc_downloads)
    SaveLocationMode.MOVIES -> stringResource(R.string.save_loc_movies)
    SaveLocationMode.CUSTOM_SAF -> uiState.settings.customSafDisplayName
      ?: stringResource(R.string.save_loc_custom)
  }

  HomeScreenContent(
    uiState = uiState,
    onUrlChanged = viewModel::onUrlChanged,
    onPasteFromClipboard = {
      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
      val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
      if (!clipText.isNullOrBlank()) {
        viewModel.onClipboardTextChecked(clipText)
        viewModel.applyClipboardUrl()
      }
    },
    onApplyDetectedClipboard = viewModel::applyClipboardUrl,
    onClearUrl = viewModel::clearUrl,
    onAnalyze = viewModel::analyzeUrl,
    onNavigateToDownloads = onNavigateToDownloads,
    onNavigateToLibrary = onNavigateToLibrary,
    onNavigateToBrowser = onNavigateToBrowser,
    onReport = onReport,
    onSearchInBrowser = onSearchInBrowser,
    onOpenUrlInBrowser = onOpenUrlInBrowser,
    onSaveSharedLocalVideos = viewModel::saveSharedLocalVideos,
    onDismissSharedLocalMedia = viewModel::dismissSharedLocalMedia,
    onShowMessage = onShowMessage,
    appUpdateVersion = appUpdateVersion,
    onOpenAppUpdate = onOpenAppUpdate,
    saveDestinationLabel = saveDestinationLabel,
    onPauseTask = viewModel::pauseTask,
    onResumeTask = viewModel::resumeTask,
    onCancelTask = viewModel::cancelTask,
    onRetryTask = viewModel::retryTask,
    onStartUpdate = viewModel::startUpdate,
    modifier = modifier,
  )

  uiState.extractedMedia?.let { mediaInfo ->
    val playlistUrl = uiState.playlistPromptUrl
    FormatSelectionSheet(
      mediaInfo = mediaInfo,
      defaultPreset = uiState.settings.defaultQualityPreset,
      preferredContainer = uiState.settings.preferredContainer,
      saveDestinationLabel = saveDestinationLabel,
      onDismiss = viewModel::dismissFormatSheet,
      onStartDownload = { selection, preset ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          uiState.settings.notificationsEnabled &&
          ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
          PackageManager.PERMISSION_GRANTED
        ) {
          pendingDownload = Triple(selection, preset, null)
          notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
          viewModel.startDownload(selection, preset)
        }
      },
      onStartDownloadWithSubtitles = { selection, preset, subOptions ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          uiState.settings.notificationsEnabled &&
          ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
          PackageManager.PERMISSION_GRANTED
        ) {
          pendingDownload = Triple(selection, preset, subOptions)
          notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
          viewModel.startDownload(selection, preset, subOptions)
        }
      },
      defaultAudioFormat = uiState.settings.audioOutputFormat,
      defaultAudioBitrate = uiState.settings.audioBitratePreset,
      defaultAudioSampleRate = uiState.settings.audioSampleRate,
      defaultAudioChannelMode = uiState.settings.audioChannelMode,
      supportedAudioFormats = uiState.supportedAudioFormats,
      defaultAutoDownloadSubtitles = uiState.settings.autoDownloadSubtitles,
      defaultSubtitleMode = uiState.settings.subtitleMode,
      showLoadPlaylistAction = !playlistUrl.isNullOrBlank(),
      onLoadFullPlaylist = playlistUrl?.let { url ->
        { viewModel.analyzePlaylist(url) }
      },
    )
  }

  uiState.extractedPlaylist?.let { playlist ->
    PlaylistPreviewSheet(
      playlist = playlist,
      defaultPreset = uiState.settings.defaultQualityPreset,
      defaultAutoDownloadSubtitles = uiState.settings.autoDownloadSubtitles,
      defaultSubtitleMode = uiState.settings.subtitleMode,
      onDismiss = viewModel::dismissPlaylistSheet,
      onStartPlaylistDownload = { selectedEntries, preset, downloadSubtitles, subtitleMode ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          uiState.settings.notificationsEnabled &&
          ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
          PackageManager.PERMISSION_GRANTED
        ) {
          pendingPlaylistDownload = selectedEntries to Triple(preset, downloadSubtitles, subtitleMode)
          notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
          viewModel.startPlaylistDownload(selectedEntries, preset, downloadSubtitles, subtitleMode)
        }
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreenContent(
  uiState: HomeUiState,
  onUrlChanged: (String) -> Unit,
  onPasteFromClipboard: () -> Unit,
  onApplyDetectedClipboard: () -> Unit,
  onClearUrl: () -> Unit,
  onAnalyze: () -> Unit,
  onNavigateToDownloads: () -> Unit,
  onNavigateToLibrary: () -> Unit,
  onPauseTask: (String) -> Unit,
  onResumeTask: (String) -> Unit,
  onCancelTask: (String) -> Unit,
  onRetryTask: (String) -> Unit,
  onStartUpdate: () -> Unit = {},
  onNavigateToBrowser: () -> Unit = {},
  onReport: () -> Unit = {},
  onSearchInBrowser: (String) -> Unit = {},
  onOpenUrlInBrowser: (String) -> Unit = {},
  onSaveSharedLocalVideos: () -> Unit = {},
  onDismissSharedLocalMedia: () -> Unit = {},
  onShowMessage: (String) -> Unit = {},
  saveDestinationLabel: String = "",
  appUpdateVersion: String? = null,
  onOpenAppUpdate: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val reduceMotion = rememberReduceMotion()
  val isDark = LocalIsDarkTheme.current
  val isLinkInput = remember(uiState.urlInput) {
    BrowserUrlPolicy.isLikelyWebLink(uiState.urlInput)
  }
  val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
  val topBarColors = TopAppBarDefaults.topAppBarColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
  )

  Scaffold(
    modifier = modifier
      .fillMaxSize()
      .nestedScroll(scrollBehavior.nestedScrollConnection),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      Column(modifier = Modifier.fillMaxWidth()) {
        // The top bar is the brand lockup, mark and name together, in the middle, with the version
        // on one side and the report button on the other in the corner the browser shortcut used to
        // sit in. The browser has its own tab in the navigation bar, and a shake opens the same
        // report screen as the button.
        CenterAlignedTopAppBar(
          title = { LoadersBrandLockup() },
          navigationIcon = {
            Text(
              text = stringResource(R.string.home_version_label, BuildConfig.VERSION_NAME),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              modifier = Modifier
                .padding(start = 12.dp)
                .testTag("home_version_label"),
            )
          },
          actions = {
            val reportLabel = stringResource(R.string.home_report_icon)
            LoadersTooltipIconButton(
              tooltipText = reportLabel,
              onClick = onReport,
              modifier = Modifier.testTag("home_report_icon_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.BugReport,
                contentDescription = reportLabel,
              )
            }
          },
          colors = topBarColors,
          scrollBehavior = scrollBehavior,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier
          .widthIn(max = LoadersAdaptiveSpecs.ContentMaxWidth)
          .fillMaxSize(),
        contentPadding = PaddingValues(
          start = LoadersSpacing.md,
          end = LoadersSpacing.md,
          top = innerPadding.calculateTopPadding() + LoadersSpacing.sm,
          bottom = innerPadding.calculateBottomPadding() + LoadersSpacing.md,
        ),
        verticalArrangement = Arrangement.spacedBy(LoadersSpacing.md),
      ) {
        // A newer LOADERS release, found by the app-update check.
        if (!appUpdateVersion.isNullOrBlank()) {
          item(key = "home_app_update_banner") {
            AppUpdateHomeBanner(versionName = appUpdateVersion, onOpen = onOpenAppUpdate)
          }
        }

        // Inline update banner shown only when an update is available or active
        item(key = "home_update_banner") {
          HomeUpdateBanner(
            updates = uiState.updates,
            reduceMotion = reduceMotion,
            onStartUpdate = onStartUpdate,
          )
        }

        // Extracted URL / search analysis hero card
        item(key = "home_hero_card") {
          LoadersHeroCard(
            urlInput = uiState.urlInput,
            clipboardUrl = uiState.clipboardUrl,
            errorMessage = uiState.errorMessage,
            isAnalyzing = uiState.isAnalyzing,
            analysisPhase = uiState.analysisPhase,
            isLinkInput = isLinkInput,
            useAccentHighlight = !isDark,
            reduceMotion = reduceMotion,
            onUrlChanged = onUrlChanged,
            onClearUrl = onClearUrl,
            onAnalyze = onAnalyze,
            onSearchInBrowser = onSearchInBrowser,
            onPasteFromClipboard = onPasteFromClipboard,
            onApplyDetectedClipboard = onApplyDetectedClipboard,
            onOpenUrlInBrowser = onOpenUrlInBrowser,
            onShowMessage = onShowMessage,
          )
        }

        // Saved library shortcut card when completed items exist
        if (uiState.completedCount > 0) {
          item(key = "library_shortcut") {
            LoadersCard(
              onClick = onNavigateToLibrary,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("library_shortcut_card"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
              ) {
                Box(
                  modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Default.FolderCopy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                  )
                }
                Text(
                  text = stringResource(R.string.home_recent_history_shortcut, uiState.completedCount),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.weight(1f),
                )
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        // Active downloads (capped at 3), a placeholder while the list loads, or a calm empty state
        if (uiState.isLoading && uiState.activeTasks.isEmpty()) {
          item(key = "active_header_skeleton") {
            LoadersSectionHeader(title = stringResource(R.string.home_active_downloads_title))
          }
          items(2) { index ->
            LoadersSkeletonTaskCard(modifier = Modifier.testTag("home_skeleton_$index"))
          }
        } else if (uiState.activeTasks.isNotEmpty()) {
          item(key = "active_header") {
            LoadersSectionHeader(
              title = stringResource(R.string.home_active_downloads_title),
              action = {
                TextButton(
                  onClick = onNavigateToDownloads,
                  modifier = Modifier.heightIn(min = 48.dp),
                ) {
                  Text(stringResource(R.string.home_view_all))
                }
              },
            )
          }

          items(uiState.activeTasks.take(HOME_MAX_ACTIVE_TASKS), key = { it.id }) { task ->
            DownloadTaskCard(
              task = task,
              onPause = onPauseTask,
              onResume = onResumeTask,
              onRetry = onRetryTask,
              onCancel = onCancelTask,
              onOpen = {},
              onShare = {},
              onRequestDelete = {},
              modifier = Modifier.animateItem(),
            )
          }
        } else {
          item(key = "home_empty") {
            LoadersEmptyState(
              icon = Icons.Default.AutoAwesome,
              title = stringResource(R.string.home_empty_title),
              body = stringResource(R.string.home_empty_body),
            )
          }
        }
      }
    }
  }

  uiState.sharedLocalMedia?.let { localMedia ->
    SharedLocalVideoSheet(
      state = localMedia,
      saveDestinationLabel = saveDestinationLabel.ifBlank { stringResource(R.string.save_loc_downloads) },
      onSave = onSaveSharedLocalVideos,
      onDismiss = onDismissSharedLocalMedia,
    )
  }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeUpdateBanner(
  updates: SimpleUpdateUiState,
  reduceMotion: Boolean,
  onStartUpdate: () -> Unit,
) {
  AnimatedContent(
    targetState = updates.status,
    transitionSpec = {
      if (reduceMotion) {
        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
      } else {
        (fadeIn(tween(LoadersMotionSpecs.DURATION_FAST)) + scaleIn(initialScale = 0.96f)) togetherWith
          fadeOut(tween(120))
      }
    },
    label = "updateBanner",
  ) { status ->
    if (status == SimpleUpdateStatus.UPDATE_AVAILABLE || status == SimpleUpdateStatus.UPDATING) {
      val isUpdating = status == SimpleUpdateStatus.UPDATING
      val pct = updates.progress.percent
      LoadersCard(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.sm),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
        ) {
          if (isUpdating) {
            if (reduceMotion) {
              LoadingIndicator(
                progress = { 0.5f },
                modifier = Modifier.size(24.dp),
                color = MaterialTheme.accentContent,
              )
            } else {
              LoadingIndicator(
                modifier = Modifier.size(24.dp),
                color = MaterialTheme.accentContent,
              )
            }
          } else {
            Icon(
              imageVector = Icons.Outlined.SystemUpdate,
              contentDescription = null,
              tint = MaterialTheme.accentContent,
              modifier = Modifier.size(22.dp),
            )
          }
          Text(
            text = if (isUpdating) {
              stringResource(R.string.settings_update_updating)
            } else {
              stringResource(R.string.update_status_available)
            },
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          if (isUpdating && pct != null) {
            Text(
              text = stringResource(R.string.home_update_progress_short, pct),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else if (!isUpdating) {
            TextButton(
              onClick = onStartUpdate,
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("top_bar_update_button"),
            ) {
              Text(
                text = stringResource(R.string.settings_update_now),
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedLocalVideoSheet(
  state: SharedLocalMediaUiState,
  saveDestinationLabel: String,
  onSave: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    tonalElevation = 0.dp,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.testTag("shared_local_video_sheet"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = LoadersSpacing.md)
        .padding(bottom = LoadersSpacing.lg),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
      ) {
        Box(
          modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Default.VideoFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(24.dp),
          )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = stringResource(R.string.share_local_video_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            shape = PillShape,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
          ) {
            Text(
              text = stringResource(R.string.share_local_video_badge),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onTertiaryContainer,
              modifier = Modifier.padding(horizontal = LoadersSpacing.xs, vertical = 3.dp),
            )
          }
        }
      }

      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(LoadersSpacing.sm),
          verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xxs),
        ) {
          if (state.files.size == 1) {
            val single = state.files.first()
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
            val totalLabel = state.totalSizeBytes?.let { AndroidFormatters.formatBytes(context, it) }
              ?: stringResource(R.string.format_size_unknown)
            Text(
              text = pluralStringResource(
                R.plurals.share_local_video_multiple_count,
                state.files.size,
                state.files.size,
                totalLabel,
              ),
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
            state.files.take(3).forEach { file ->
              Text(
                text = "• ${file.displayName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          Text(
            text = stringResource(R.string.format_save_to_label, saveDestinationLabel),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }

      state.errorMessage?.let { err ->
        LoadersErrorState(message = err)
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedButton(
          onClick = onDismiss,
          enabled = !state.isSaving,
          shape = PillShape,
          modifier = Modifier
            .heightIn(min = 50.dp)
            .testTag("cancel_shared_local_video_button"),
        ) {
          Text(stringResource(R.string.dialog_cancel))
        }
        LoadersPrimaryButton(
          text = if (state.isSaving) {
            stringResource(R.string.share_local_video_saving)
          } else {
            stringResource(R.string.share_local_video_save_action)
          },
          onClick = onSave,
          enabled = !state.isSaving,
          phase = if (state.isSaving) AnalyzerPhase.Analyzing else AnalyzerPhase.Idle,
          loadingText = stringResource(R.string.share_local_video_saving),
          leadingIcon = Icons.Default.Download,
          modifier = Modifier
            .weight(1f)
            .testTag("save_shared_local_video_button"),
        )
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
  LoadersTheme {
    HomeScreenContent(
      uiState = HomeUiState(),
      onUrlChanged = {},
      onPasteFromClipboard = {},
      onApplyDetectedClipboard = {},
      onClearUrl = {},
      onAnalyze = {},
      onNavigateToDownloads = {},
      onNavigateToLibrary = {},
      onPauseTask = {},
      onResumeTask = {},
      onCancelTask = {},
      onRetryTask = {},
      onStartUpdate = {},
    )
  }
}

@Composable
private fun AppUpdateHomeBanner(versionName: String, onOpen: () -> Unit) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.secondaryContainer,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("home_app_update_banner"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = LoadersSpacing.sm, vertical = LoadersSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Icon(
        imageVector = Icons.Default.Download,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = stringResource(R.string.app_update_available_title, versionName),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.weight(1f),
      )
      TextButton(onClick = onOpen, modifier = Modifier.testTag("home_app_update_open")) {
        Text(stringResource(R.string.home_app_update_banner_action))
      }
    }
  }
}
