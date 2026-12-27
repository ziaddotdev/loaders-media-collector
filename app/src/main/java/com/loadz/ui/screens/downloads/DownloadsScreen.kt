package com.loadz.ui.screens.downloads

import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.core.userMessage
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.domain.model.PlaylistProgressSummary
import com.loadz.domain.model.technicalErrorMessage
import com.loadz.domain.model.userFacingErrorMessage
import com.loadz.media.MediaStoreSaver
import com.loadz.ui.components.DeleteTaskConfirmationDialog
import com.loadz.ui.components.DownloadStatusBadge
import com.loadz.ui.components.DownloadTaskCard
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersEmptyState
import com.loadz.ui.components.LoadersFailureCard
import com.loadz.ui.components.LoadersMotionSpecs
import com.loadz.ui.components.LoadersSearchField
import com.loadz.ui.components.LoadersSkeletonTaskCard
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTooltipIconButton
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.components.LoadersWindowSizeClass
import com.loadz.ui.components.bidiIsolateLtr
import com.loadz.ui.components.friendlyPlatformDisplayName
import com.loadz.ui.components.loadersExpandEnter
import com.loadz.ui.components.loadersShrinkExit
import com.loadz.ui.components.rememberReduceMotion
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DownloadsScreen(
  viewModel: DownloadsViewModel,
  mediaStoreSaver: MediaStoreSaver,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
  onPlayInApp: (DownloadTaskRecord) -> Unit = {},
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val reduceMotion = rememberReduceMotion()
  var deleteCandidate by remember { mutableStateOf<DownloadTaskRecord?>(null) }
  var pendingExportTask by remember { mutableStateOf<DownloadTaskRecord?>(null) }
  var playlistSheetId by remember { mutableStateOf<String?>(null) }

  val saveCopySuccessMsg = stringResource(R.string.library_save_copy_success)
  val saveCopyFailedMsg = stringResource(R.string.library_save_copy_failed)
  val noPlayerMsg = stringResource(R.string.library_no_player)
  val fileMissingMsg = stringResource(R.string.library_file_missing)
  val shareFailedMsg = stringResource(R.string.library_share_failed)
  val saveToDeviceSuccessMsg = stringResource(R.string.task_save_to_device_success)
  val saveToDeviceFailedMsg = stringResource(R.string.error_storage_save_failed)

  val saveCopyLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("*/*"),
  ) { targetUri ->
    val task = pendingExportTask
    pendingExportTask = null
    val sourceUri = task?.let { viewModel.getPlayableUri(it) }
    if (targetUri != null && !sourceUri.isNullOrBlank()) {
      coroutineScope.launch {
        val result = mediaStoreSaver.copySavedMediaToUri(sourceUri, targetUri)
        onShowMessage(if (result.isSuccess) saveCopySuccessMsg else saveCopyFailedMsg)
      }
    }
  }

  LifecycleResumeEffect(Unit) {
    viewModel.refreshAvailability()
    onPauseOrDispose {}
  }

  LaunchedEffect(uiState.actionMessage) {
    uiState.actionMessage?.let {
      onShowMessage(it)
      viewModel.consumeMessage()
    }
  }

  DownloadsScreenContent(
    uiState = uiState,
    onSelectFilter = viewModel::setFilter,
    onSearchChanged = viewModel::setSearchQuery,
    onSortChanged = viewModel::setSort,
    onCleanMissing = viewModel::cleanMissingEntries,
    onPause = viewModel::pause,
    onResume = viewModel::resume,
    onRetry = viewModel::retry,
    onCancel = viewModel::cancel,
    onPausePlaylist = viewModel::pausePlaylist,
    onResumePlaylist = viewModel::resumePlaylist,
    onOpen = { task ->
      val uri = viewModel.getPlayableUri(task)
      if (uri != null && mediaStoreSaver.exists(uri)) {
        onPlayInApp(task)
      } else {
        viewModel.refreshAvailability()
        onShowMessage(fileMissingMsg)
      }
    },
    onOpenExternally = { task ->
      val uri = viewModel.getPlayableUri(task)
      if (uri != null && mediaStoreSaver.exists(uri)) {
        val result = mediaStoreSaver.openMedia(
          launcherContext = context,
          uriString = uri,
          containerExt = task.container,
          isAudioOnly = task.isAudioOnly,
          title = task.title,
        )
        if (result.isFailure) {
          onShowMessage(noPlayerMsg)
        }
      } else {
        viewModel.refreshAvailability()
        onShowMessage(fileMissingMsg)
      }
    },
    onShare = { task ->
      viewModel.prepareShareableMedia(
        task = task,
        onReady = { uri, containerExt ->
          val result = mediaStoreSaver.shareMedia(
            launcherContext = context,
            uriString = uri,
            containerExt = containerExt,
            isAudioOnly = task.isAudioOnly,
            title = task.title,
          )
          if (result.isFailure) {
            onShowMessage(shareFailedMsg)
          }
        },
        onMissing = {
          onShowMessage(fileMissingMsg)
        },
      )
    },
    onSaveCopy = { task ->
      val uri = viewModel.getPlayableUri(task)
      if (uri != null && mediaStoreSaver.exists(uri)) {
        pendingExportTask = task
        val ext = task.container.ifBlank { if (task.isAudioOnly) "m4a" else "mp4" }
        saveCopyLauncher.launch("${Formatters.sanitizeFileName(task.title)}.$ext")
      } else {
        viewModel.refreshAvailability()
        onShowMessage(fileMissingMsg)
      }
    },
    onSaveToDevice = { task ->
      viewModel.saveToDevice(task.id) { res ->
        if (res.isSuccess) {
          onShowMessage(saveToDeviceSuccessMsg)
        } else {
          val err = res.exceptionOrNull()
          val msg = if (err is com.loadz.core.AppError) {
            err.userMessage(context)
          } else {
            saveToDeviceFailedMsg
          }
          onShowMessage(msg)
        }
      }
    },
    savedLocationForTask = { task -> mediaStoreSaver.describeSavedLocation(task.finalUri) },
    onRequestDelete = { deleteCandidate = it },
    onOpenPlaylist = { playlistId -> playlistSheetId = playlistId },
    modifier = modifier,
  )

  playlistSheetId?.let { openPlaylistId ->
    val playlistItems = uiState.tasks.filter { it.playlistId == openPlaylistId }
    val playlistTitle = uiState.playlistSummaries
      .firstOrNull { it.playlistId == openPlaylistId }
      ?.title
      ?.takeIf { it.isNotBlank() }
      ?: playlistItems.firstOrNull()?.playlistTitle.orEmpty()
    PlaylistItemsSheet(
      title = playlistTitle,
      items = playlistItems,
      onDismiss = { playlistSheetId = null },
      onOpenItem = { task ->
        playlistSheetId = null
        onPlayInApp(task)
      },
      onPause = viewModel::pause,
      onResume = viewModel::resume,
      onRetry = viewModel::retry,
    )
  }

  if (uiState.isPreparingShare) {
    AlertDialog(
      onDismissRequest = {},
      tonalElevation = 0.dp,
      confirmButton = {},
      title = {
        Text(
          text = stringResource(R.string.share_preparing_mp4_title),
          style = MaterialTheme.typography.titleMedium,
        )
      },
      text = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.md),
          modifier = Modifier.testTag("downloads_preparing_share_dialog"),
        ) {
          if (reduceMotion) {
            LoadingIndicator(
              progress = { 0.5f },
              color = MaterialTheme.accentContent,
              modifier = Modifier.size(32.dp),
            )
          } else {
            LoadingIndicator(
              color = MaterialTheme.accentContent,
              modifier = Modifier.size(32.dp),
            )
          }
          Text(
            text = stringResource(R.string.share_preparing_mp4_body),
            style = MaterialTheme.typography.bodyMedium,
          )
        }
      },
    )
  }

  deleteCandidate?.let { task ->
    DeleteTaskConfirmationDialog(
      task = task,
      onDismiss = { deleteCandidate = null },
      onDeleteEntryOnly = {
        viewModel.deleteTask(task.id, deleteSavedFile = false)
        deleteCandidate = null
      },
      onDeleteWithFile = {
        viewModel.deleteTask(task.id, deleteSavedFile = true)
        deleteCandidate = null
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreenContent(
  uiState: DownloadsUiState,
  onSelectFilter: (DownloadFilter) -> Unit,
  onPause: (String) -> Unit,
  onResume: (String) -> Unit,
  onRetry: (String) -> Unit,
  onCancel: (String) -> Unit,
  onOpen: (DownloadTaskRecord) -> Unit,
  onShare: (DownloadTaskRecord) -> Unit,
  onRequestDelete: (DownloadTaskRecord) -> Unit,
  modifier: Modifier = Modifier,
  onSearchChanged: (String) -> Unit = {},
  onSortChanged: (DownloadSort) -> Unit = {},
  onCleanMissing: () -> Unit = {},
  onSaveCopy: ((DownloadTaskRecord) -> Unit)? = null,
  savedLocationForTask: (DownloadTaskRecord) -> String? = { null },
  onSaveToDevice: ((DownloadTaskRecord) -> Unit)? = null,
  onPausePlaylist: (String) -> Unit = {},
  onResumePlaylist: (String) -> Unit = {},
  onOpenExternally: ((DownloadTaskRecord) -> Unit)? = null,
  onOpenPlaylist: (String) -> Unit = {},
) {
  val reduceMotion = rememberReduceMotion()
  var sortMenuExpanded by remember { mutableStateOf(false) }
  var searchExpanded by rememberSaveable { mutableStateOf(uiState.searchQuery.isNotEmpty()) }
  var selectedTaskId by rememberSaveable { mutableStateOf<String?>(null) }
  val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val backProgress = remember { Animatable(0f) }

  val selectedTask = uiState.tasks.firstOrNull { it.id == selectedTaskId }

  PredictiveBackHandler(enabled = selectedTask != null) { progress ->
    try {
      progress.collect { event ->
        backProgress.snapTo(event.progress)
      }
      selectedTaskId = null
      backProgress.snapTo(0f)
    } catch (_: CancellationException) {
      backProgress.animateTo(0f)
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.downloads_library_title),
        actions = {
          val searchLabel = stringResource(R.string.downloads_search_hint)
          LoadersTooltipIconButton(
            tooltipText = searchLabel,
            onClick = {
              if (searchExpanded && uiState.searchQuery.isNotEmpty()) {
                onSearchChanged("")
              }
              searchExpanded = !searchExpanded
            },
            modifier = Modifier.testTag("downloads_search_toggle_button"),
          ) {
            Icon(
              imageVector = if (searchExpanded) Icons.Default.Close else Icons.Default.Search,
              contentDescription = searchLabel,
            )
          }
          Box {
            val sortTooltip = stringResource(R.string.library_sort_newest)
            LoadersTooltipIconButton(
              tooltipText = sortTooltip,
              onClick = { sortMenuExpanded = true },
              modifier = Modifier.testTag("downloads_sort_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.Sort,
                contentDescription = sortTooltip,
              )
            }
            DropdownMenu(
              expanded = sortMenuExpanded,
              onDismissRequest = { sortMenuExpanded = false },
              tonalElevation = 0.dp,
              shadowElevation = 0.dp,
            ) {
              val sortItems = listOf(
                DownloadSort.NEWEST to R.string.library_sort_newest,
                DownloadSort.OLDEST to R.string.library_sort_oldest,
                DownloadSort.NAME to R.string.library_sort_name,
                DownloadSort.SIZE to R.string.library_sort_size,
              )
              sortItems.forEach { (sort, labelRes) ->
                DropdownMenuItem(
                  text = {
                    Text(
                      text = stringResource(labelRes),
                      fontWeight = if (uiState.sort == sort) FontWeight.Bold else FontWeight.Normal,
                    )
                  },
                  onClick = {
                    onSortChanged(sort)
                    sortMenuExpanded = false
                  },
                  modifier = Modifier.testTag("downloads_sort_${sort.name.lowercase()}"),
                )
              }
            }
          }
        },
      )
    },
  ) { innerPadding ->
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      val windowSizeClass = LoadersAdaptiveSpecs.classifyWidthDp(maxWidth.value)
      val isExpanded = windowSizeClass == LoadersWindowSizeClass.EXPANDED

      if (isExpanded) {
        Row(
          modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = LoadersSpacing.md),
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.md),
        ) {
          Column(
            modifier = Modifier
              .weight(1.15f)
              .fillMaxHeight(),
          ) {
            DownloadsControlsHeader(
              uiState = uiState,
              searchVisible = searchExpanded || uiState.searchQuery.isNotEmpty(),
              reduceMotion = reduceMotion,
              onSearchChanged = onSearchChanged,
              onSelectFilter = onSelectFilter,
              onCleanMissing = onCleanMissing,
            )
            DownloadsListPane(
              uiState = uiState,
              onSearchChanged = onSearchChanged,
              onPause = onPause,
              onResume = onResume,
              onRetry = onRetry,
              onCancel = onCancel,
              onOpen = onOpen,
              onShare = onShare,
              onRequestDelete = onRequestDelete,
              onSaveCopy = onSaveCopy,
              savedLocationForTask = savedLocationForTask,
              onSaveToDevice = onSaveToDevice,
              onPausePlaylist = onPausePlaylist,
              onResumePlaylist = onResumePlaylist,
              selectedTaskId = selectedTaskId,
              onOpenDetails = { selectedTaskId = it.id },
              onOpenExternally = onOpenExternally,
              onOpenPlaylist = onOpenPlaylist,
            )
          }

          Box(
            modifier = Modifier
              .weight(0.85f)
              .fillMaxHeight()
              .padding(top = LoadersSpacing.xs, bottom = LoadersSpacing.md)
              .graphicsLayer {
                translationX = backProgress.value * 40.dp.toPx()
              },
          ) {
            AnimatedContent(
              targetState = selectedTask,
              transitionSpec = {
                if (reduceMotion) {
                  fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                  (slideInHorizontally(tween(LoadersMotionSpecs.DURATION_FAST)) { it / 12 } +
                    fadeIn(tween(LoadersMotionSpecs.DURATION_FAST))) togetherWith
                    fadeOut(tween(LoadersMotionSpecs.DURATION_FAST))
                }
              },
              label = "taskDetails",
            ) { targetTask ->
              if (targetTask != null) {
                Surface(
                  shape = MaterialTheme.shapes.large,
                  color = MaterialTheme.colorScheme.surfaceContainerLow,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                  tonalElevation = 0.dp,
                  shadowElevation = 0.dp,
                  modifier = Modifier
                    .fillMaxSize()
                    .testTag("downloads_detail_pane"),
                ) {
                  TaskDetailContent(
                    task = targetTask,
                    isFileMissing = targetTask.id in uiState.missingFileIds,
                    savedLocationText = savedLocationForTask(targetTask),
                    hasPendingLocalFile = targetTask.id in uiState.stagedLocalTaskIds,
                    onPause = onPause,
                    onResume = onResume,
                    onRetry = onRetry,
                    onCancel = onCancel,
                    onOpen = onOpen,
                    onShare = onShare,
                    onRequestDelete = onRequestDelete,
                    onSaveCopy = onSaveCopy,
                    onSaveToDevice = onSaveToDevice,
                    modifier = Modifier.fillMaxSize(),
                  )
                }
              } else {
                Box(
                  modifier = Modifier.fillMaxSize(),
                  contentAlignment = Alignment.Center,
                ) {
                  LoadersEmptyState(
                    icon = Icons.Default.Downloading,
                    title = stringResource(R.string.downloads_detail_empty_title),
                    body = stringResource(R.string.downloads_detail_empty_body),
                  )
                }
              }
            }
          }
        }
      } else {
        Column(
          modifier = Modifier
            .widthIn(max = LoadersAdaptiveSpecs.ContentMaxWidth)
            .fillMaxSize(),
        ) {
          DownloadsControlsHeader(
            uiState = uiState,
            searchVisible = searchExpanded || uiState.searchQuery.isNotEmpty(),
            reduceMotion = reduceMotion,
            onSearchChanged = onSearchChanged,
            onSelectFilter = onSelectFilter,
            onCleanMissing = onCleanMissing,
          )
          DownloadsListPane(
            uiState = uiState,
            onSearchChanged = onSearchChanged,
            onPause = onPause,
            onResume = onResume,
            onRetry = onRetry,
            onCancel = onCancel,
            onOpen = onOpen,
            onShare = onShare,
            onRequestDelete = onRequestDelete,
            onSaveCopy = onSaveCopy,
            savedLocationForTask = savedLocationForTask,
            onSaveToDevice = onSaveToDevice,
            onPausePlaylist = onPausePlaylist,
            onResumePlaylist = onResumePlaylist,
            onOpenDetails = { selectedTaskId = it.id },
            onOpenExternally = onOpenExternally,
            onOpenPlaylist = onOpenPlaylist,
          )
        }

        if (selectedTask != null) {
          ModalBottomSheet(
            onDismissRequest = { selectedTaskId = null },
            sheetState = detailSheetState,
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp,
          ) {
            TaskDetailContent(
              task = selectedTask,
              isFileMissing = selectedTask.id in uiState.missingFileIds,
              savedLocationText = savedLocationForTask(selectedTask),
              hasPendingLocalFile = selectedTask.id in uiState.stagedLocalTaskIds,
              onPause = onPause,
              onResume = onResume,
              onRetry = onRetry,
              onCancel = onCancel,
              onOpen = onOpen,
              onShare = onShare,
              onRequestDelete = {
                selectedTaskId = null
                onRequestDelete(it)
              },
              onSaveCopy = onSaveCopy,
              onSaveToDevice = onSaveToDevice,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("downloads_detail_sheet"),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun DownloadsControlsHeader(
  uiState: DownloadsUiState,
  searchVisible: Boolean,
  reduceMotion: Boolean,
  onSearchChanged: (String) -> Unit,
  onSelectFilter: (DownloadFilter) -> Unit,
  onCleanMissing: () -> Unit,
) {
  AnimatedVisibility(
    visible = searchVisible,
    enter = loadersExpandEnter(reduceMotion),
    exit = loadersShrinkExit(reduceMotion),
  ) {
    LoadersSearchField(
      value = uiState.searchQuery,
      onValueChange = onSearchChanged,
      placeholderText = stringResource(R.string.downloads_search_hint),
      clearButtonTestTag = "downloads_clear_search_icon",
      modifier = Modifier
        .padding(start = LoadersSpacing.md, top = LoadersSpacing.xs, end = LoadersSpacing.md, bottom = LoadersSpacing.xxs)
        .testTag("downloads_search_input"),
    )
  }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState())
      .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xs),
    horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
  ) {
    val chipColors = FilterChipDefaults.filterChipColors(
      selectedContainerColor = MaterialTheme.colorScheme.secondary,
      selectedLabelColor = MaterialTheme.colorScheme.onSecondary,
    )
    DownloadFilter.entries.forEach { filter ->
      val labelText = when (filter) {
        DownloadFilter.ALL -> stringResource(R.string.downloads_filter_all)
        DownloadFilter.ACTIVE -> stringResource(R.string.downloads_filter_active)
        DownloadFilter.COMPLETED -> pluralStringResource(
          R.plurals.downloads_filter_completed,
          uiState.totalCompletedCount,
          uiState.totalCompletedCount,
        )
        DownloadFilter.FAILED -> stringResource(R.string.downloads_filter_failed)
      }
      FilterChip(
        selected = uiState.filter == filter,
        onClick = { onSelectFilter(filter) },
        shape = PillShape,
        colors = chipColors,
        label = {
          Text(
            text = labelText,
            fontWeight = if (uiState.filter == filter) FontWeight.SemiBold else FontWeight.Medium,
          )
        },
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("filter_${filter.name.lowercase()}"),
      )
    }
  }

  if (uiState.missingFileIds.isNotEmpty() &&
    (uiState.filter == DownloadFilter.ALL || uiState.filter == DownloadFilter.COMPLETED)
  ) {
    Surface(
      color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f),
      shape = MaterialTheme.shapes.medium,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xxs)
        .testTag("downloads_missing_files_banner"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = LoadersSpacing.sm, vertical = LoadersSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
      ) {
        Icon(
          imageVector = Icons.Default.WarningAmber,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = pluralStringResource(
            R.plurals.library_missing_banner,
            uiState.missingFileIds.size,
            uiState.missingFileIds.size,
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.weight(1f),
        )
        TextButton(
          onClick = onCleanMissing,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("downloads_clean_missing_button"),
        ) {
          Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(LoadersSpacing.xxs))
          Text(stringResource(R.string.library_clean_missing))
        }
      }
    }
  }
}

@Composable
private fun DownloadsListPane(
  uiState: DownloadsUiState,
  onSearchChanged: (String) -> Unit,
  onPause: (String) -> Unit,
  onResume: (String) -> Unit,
  onRetry: (String) -> Unit,
  onCancel: (String) -> Unit,
  onOpen: (DownloadTaskRecord) -> Unit,
  onShare: (DownloadTaskRecord) -> Unit,
  onRequestDelete: (DownloadTaskRecord) -> Unit,
  onSaveCopy: ((DownloadTaskRecord) -> Unit)?,
  savedLocationForTask: (DownloadTaskRecord) -> String?,
  onSaveToDevice: ((DownloadTaskRecord) -> Unit)?,
  onPausePlaylist: (String) -> Unit,
  onResumePlaylist: (String) -> Unit,
  selectedTaskId: String? = null,
  onOpenDetails: ((DownloadTaskRecord) -> Unit)? = null,
  onOpenExternally: ((DownloadTaskRecord) -> Unit)? = null,
  onOpenPlaylist: (String) -> Unit = {},
) {
  val visiblePlaylists = remember(uiState.playlistSummaries, uiState.filter, uiState.searchQuery) {
    if (uiState.searchQuery.isNotBlank()) {
      emptyList()
    } else {
      when (uiState.filter) {
        DownloadFilter.ALL -> uiState.playlistSummaries
        DownloadFilter.ACTIVE -> uiState.playlistSummaries.filter { it.canPauseAll || it.canResumeAll }
        DownloadFilter.COMPLETED -> uiState.playlistSummaries.filter { it.completed > 0 }
        DownloadFilter.FAILED -> uiState.playlistSummaries.filter { it.pausedOrStopped > 0 }
      }
    }
  }

  if (uiState.isLoading && uiState.tasks.isEmpty() && visiblePlaylists.isEmpty()) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xs),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
    ) {
      repeat(3) {
        LoadersSkeletonTaskCard(modifier = Modifier.testTag("downloads_skeleton_$it"))
      }
    }
  } else if (uiState.tasks.isEmpty() && visiblePlaylists.isEmpty()) {
    val isSearchEmpty = uiState.searchQuery.isNotBlank() && uiState.filterMatchCountBeforeSearch > 0
    val emptyIcon = when {
      isSearchEmpty -> Icons.Default.SearchOff
      uiState.filter == DownloadFilter.COMPLETED -> Icons.Default.FolderCopy
      else -> Icons.Default.Downloading
    }
    val emptyTitle = when {
      isSearchEmpty -> stringResource(R.string.downloads_search_empty_title)
      uiState.filter == DownloadFilter.COMPLETED -> stringResource(R.string.library_empty_title)
      else -> stringResource(R.string.downloads_empty_title)
    }
    val emptyBody = when {
      isSearchEmpty -> stringResource(R.string.downloads_search_empty_body)
      uiState.filter == DownloadFilter.COMPLETED -> stringResource(R.string.library_empty_body)
      else -> stringResource(R.string.downloads_empty_body)
    }
    Box(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState()),
      contentAlignment = Alignment.Center,
    ) {
      LoadersEmptyState(
        icon = emptyIcon,
        title = emptyTitle,
        body = emptyBody,
        actionLabel = if (isSearchEmpty) stringResource(R.string.library_clear_search) else null,
        onAction = if (isSearchEmpty) { { onSearchChanged("") } } else null,
        modifier = Modifier.padding(LoadersSpacing.md),
      )
    }
  } else {
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(
        start = LoadersSpacing.md,
        top = LoadersSpacing.xs,
        end = LoadersSpacing.md,
        bottom = LoadersSpacing.md,
      ),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
    ) {
      if (visiblePlaylists.isNotEmpty()) {
        items(visiblePlaylists, key = { "playlist_${it.playlistId}" }) { summary ->
          PlaylistProgressCard(
            summary = summary,
            onPauseAll = { onPausePlaylist(summary.playlistId) },
            onResumeAll = { onResumePlaylist(summary.playlistId) },
            onOpenItems = { onOpenPlaylist(summary.playlistId) },
            modifier = Modifier.animateItem(),
          )
        }
      }
      items(uiState.tasks, key = { it.id }) { task ->
        val savedLocation = remember(task.finalUri) { savedLocationForTask(task) }
        val isSelected = selectedTaskId != null && selectedTaskId == task.id
        DownloadTaskCard(
          task = task,
          onPause = onPause,
          onResume = onResume,
          onRetry = onRetry,
          onCancel = onCancel,
          onOpen = onOpen,
          onShare = onShare,
          onRequestDelete = onRequestDelete,
          isFileMissing = task.id in uiState.missingFileIds,
          savedLocationText = savedLocation,
          onSaveCopy = onSaveCopy,
          hasPendingLocalFile = task.id in uiState.stagedLocalTaskIds,
          onSaveToDevice = onSaveToDevice,
          onOpenDetails = onOpenDetails,
          onOpenExternally = onOpenExternally,
          onOpenPlaylist = { task -> task.playlistId?.let(onOpenPlaylist) },
          modifier = Modifier
            .animateItem()
            .then(
              if (isSelected) {
                Modifier.background(
                  MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.22f),
                  MaterialTheme.shapes.large,
                )
              } else {
                Modifier
              },
            ),
        )
      }
    }
  }
}

@Composable
fun TaskDetailContent(
  task: DownloadTaskRecord,
  isFileMissing: Boolean,
  savedLocationText: String?,
  hasPendingLocalFile: Boolean,
  onPause: (String) -> Unit,
  onResume: (String) -> Unit,
  onRetry: (String) -> Unit,
  onCancel: (String) -> Unit,
  onOpen: (DownloadTaskRecord) -> Unit,
  onShare: (DownloadTaskRecord) -> Unit,
  onRequestDelete: (DownloadTaskRecord) -> Unit,
  onSaveCopy: ((DownloadTaskRecord) -> Unit)?,
  onSaveToDevice: ((DownloadTaskRecord) -> Unit)?,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val reduceMotion = rememberReduceMotion()
  val platformName = friendlyPlatformDisplayName(task.extractorKey) ?: task.extractorKey

  Column(
    modifier = modifier
      .verticalScroll(rememberScrollState())
      .padding(LoadersSpacing.lg),
    verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
  ) {
    DownloadStatusBadge(status = task.status, reduceMotion = reduceMotion)
    Text(
      text = task.title,
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

    DetailMetaRow(
      label = stringResource(R.string.downloads_detail_source),
      value = "$platformName · ${bidiIsolateLtr(task.sourceUrl)}",
    )
    DetailMetaRow(
      label = stringResource(R.string.downloads_detail_format),
      value = listOfNotNull(
        task.qualityLabel.takeIf { it.isNotBlank() },
        task.container.uppercase().takeIf { it.isNotBlank() },
        task.estimatedTotalBytes?.takeIf { it > 0L }?.let { AndroidFormatters.formatBytes(context, it) },
        task.durationSeconds?.takeIf { it > 0L }?.let { Formatters.formatDurationSeconds(it) },
      ).joinToString(" · "),
    )
    DetailMetaRow(
      label = stringResource(R.string.downloads_detail_created),
      value = Formatters.formatTimestamp(task.createdAt),
    )
    if (!savedLocationText.isNullOrBlank()) {
      DetailMetaRow(
        label = stringResource(R.string.downloads_detail_save_location),
        value = bidiIsolateLtr(savedLocationText),
      )
    }

    // The engine's own words live here, never on the card.
    val technicalDetail = task.technicalErrorMessage
    if (!technicalDetail.isNullOrBlank()) {
      DetailMetaRow(
        label = stringResource(R.string.downloads_detail_technical),
        value = bidiIsolateLtr(technicalDetail),
      )
    }

    val failureMessage = task.userFacingErrorMessage
    if (!failureMessage.isNullOrBlank() &&
      (task.status == DownloadStatus.FAILED || task.status == DownloadStatus.RESUME_UNSUPPORTED)
    ) {
      LoadersFailureCard(
        reason = failureMessage,
        onRetry = { onRetry(task.id) },
      )
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(top = LoadersSpacing.sm),
      horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      when {
        task.status == DownloadStatus.COMPLETED -> {
          if (!isFileMissing) {
            FilledTonalButton(
              onClick = { onOpen(task) },
              shape = PillShape,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(LoadersSpacing.xxs))
              Text(stringResource(R.string.action_play))
            }
            OutlinedButton(
              onClick = { onShare(task) },
              shape = PillShape,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(LoadersSpacing.xxs))
              Text(stringResource(R.string.action_share))
            }
            if (hasPendingLocalFile && task.finalUri.isNullOrBlank() && onSaveToDevice != null) {
              OutlinedButton(
                onClick = { onSaveToDevice(task) },
                shape = PillShape,
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(LoadersSpacing.xxs))
                Text(stringResource(R.string.action_save_to_device))
              }
            } else if (onSaveCopy != null) {
              LoadersTooltipIconButton(
                tooltipText = stringResource(R.string.action_save_copy),
                onClick = { onSaveCopy(task) },
              ) {
                Icon(Icons.Default.SaveAlt, contentDescription = stringResource(R.string.action_save_copy))
              }
            }
          }
          Spacer(Modifier.weight(1f))
          LoadersTooltipIconButton(
            tooltipText = stringResource(R.string.action_delete),
            onClick = { onRequestDelete(task) },
          ) {
            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
          }
        }
        task.status.isActiveWork -> {
          if (task.status != DownloadStatus.MERGING && task.status != DownloadStatus.VERIFYING) {
            OutlinedButton(
              onClick = { onPause(task.id) },
              shape = PillShape,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(LoadersSpacing.xxs))
              Text(stringResource(R.string.action_pause))
            }
          }
          OutlinedButton(
            onClick = { onCancel(task.id) },
            shape = PillShape,
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(LoadersSpacing.xxs))
            Text(stringResource(R.string.action_cancel))
          }
        }
        task.status == DownloadStatus.PAUSED -> {
          FilledTonalButton(
            onClick = { onResume(task.id) },
            shape = PillShape,
            colors = ButtonDefaults.filledTonalButtonColors(
              containerColor = MaterialTheme.colorScheme.secondary,
              contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(LoadersSpacing.xxs))
            Text(stringResource(R.string.action_resume))
          }
          OutlinedButton(
            onClick = { onCancel(task.id) },
            shape = PillShape,
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text(stringResource(R.string.action_cancel))
          }
        }
        else -> {
          OutlinedButton(
            onClick = { onRetry(task.id) },
            shape = PillShape,
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(LoadersSpacing.xxs))
            Text(stringResource(R.string.action_retry))
          }
          Spacer(Modifier.weight(1f))
          LoadersTooltipIconButton(
            tooltipText = stringResource(R.string.action_delete),
            onClick = { onRequestDelete(task) },
          ) {
            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
          }
        }
      }
    }
  }
}

@Composable
private fun DetailMetaRow(
  label: String,
  value: String,
) {
  if (value.isBlank()) return
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 3,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun PlaylistProgressCard(
  summary: PlaylistProgressSummary,
  onPauseAll: () -> Unit,
  onResumeAll: () -> Unit,
  onOpenItems: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val pctInt = summary.progressPercent.toInt().coerceIn(0, 100)
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = modifier
      .fillMaxWidth()
      .testTag("playlist_summary_${summary.playlistId}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
      ) {
        Icon(
          imageVector = Icons.Default.PlaylistPlay,
          contentDescription = null,
          tint = MaterialTheme.accentContent,
          modifier = Modifier.size(22.dp),
        )
        Text(
          text = summary.title.ifBlank { stringResource(R.string.playlist_preview_title) },
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = "$pctInt%",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.accentContent,
        )
      }

      LinearProgressIndicator(
        progress = { (summary.progressPercent / 100f).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.accentContent,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
      )

      Text(
        text = stringResource(
          R.string.playlist_progress_counts,
          summary.completed,
          summary.remaining,
          summary.pausedOrStopped,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("playlist_counts_${summary.playlistId}"),
      )

      FilledTonalButton(
        onClick = onOpenItems,
        shape = PillShape,
        colors = ButtonDefaults.filledTonalButtonColors(
          containerColor = MaterialTheme.colorScheme.secondaryContainer,
          contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("playlist_items_button_${summary.playlistId}"),
      ) {
        Icon(Icons.Default.PlaylistPlay, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(LoadersSpacing.xxs))
        Text(stringResource(R.string.playlist_items_button))
      }

      if (summary.canPauseAll || summary.canResumeAll) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (summary.canPauseAll) {
            OutlinedButton(
              onClick = onPauseAll,
              shape = PillShape,
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("playlist_pause_all_${summary.playlistId}"),
            ) {
              Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(LoadersSpacing.xxs))
              Text(stringResource(R.string.playlist_pause_all))
            }
          }
          if (summary.canResumeAll) {
            FilledTonalButton(
              onClick = onResumeAll,
              shape = PillShape,
              colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
              ),
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("playlist_resume_all_${summary.playlistId}"),
            ) {
              Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(LoadersSpacing.xxs))
              Text(stringResource(R.string.playlist_resume_all))
            }
          }
        }
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun DownloadsScreenPreview() {
  LoadersTheme {
    DownloadsScreenContent(
      uiState = DownloadsUiState(),
      onSelectFilter = {},
      onPause = {},
      onResume = {},
      onRetry = {},
      onCancel = {},
      onOpen = {},
      onShare = {},
      onRequestDelete = {},
    )
  }
}
