package com.loadz.ui.screens.library

import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.loadz.R
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.media.MediaStoreSaver
import com.loadz.ui.components.DeleteTaskConfirmationDialog
import com.loadz.ui.components.LoadersEmptyState
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.PillShape
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
  viewModel: LibraryViewModel,
  mediaStoreSaver: MediaStoreSaver,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  var deleteCandidate by remember { mutableStateOf<DownloadTaskRecord?>(null) }
  var pendingExportTask by remember { mutableStateOf<DownloadTaskRecord?>(null) }

  val saveCopySuccessMsg = stringResource(R.string.library_save_copy_success)
  val saveCopyFailedMsg = stringResource(R.string.library_save_copy_failed)
  val noPlayerMsg = stringResource(R.string.library_no_player)
  val fileMissingMsg = stringResource(R.string.library_file_missing)
  val shareFailedMsg = stringResource(R.string.library_share_failed)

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

  LibraryScreenContent(
    uiState = uiState,
    onSearchChanged = viewModel::setSearchQuery,
    onSortChanged = viewModel::setSort,
    onCleanMissing = viewModel::cleanMissingEntries,
    onOpen = { task ->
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
      val uri = viewModel.getPlayableUri(task)
      if (uri != null && mediaStoreSaver.exists(uri)) {
        val result = mediaStoreSaver.shareMedia(
          launcherContext = context,
          uriString = uri,
          containerExt = task.container,
          isAudioOnly = task.isAudioOnly,
          title = task.title,
        )
        if (result.isFailure) {
          onShowMessage(shareFailedMsg)
        }
      } else {
        viewModel.refreshAvailability()
        onShowMessage(fileMissingMsg)
      }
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
    onSaveToDevice = { task -> viewModel.saveToDevice(task.id) },
    savedLocationForTask = { task -> mediaStoreSaver.describeSavedLocation(task.finalUri) },
    onRequestDelete = { deleteCandidate = it },
    onDeleteMultiple = { ids ->
      ids.forEach { id -> viewModel.deleteTask(id, deleteSavedFile = false) }
    },
    modifier = modifier,
  )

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

@Composable
fun LibraryScreenContent(
  uiState: LibraryUiState,
  onSearchChanged: (String) -> Unit,
  onSortChanged: (LibrarySort) -> Unit,
  onCleanMissing: () -> Unit,
  onOpen: (DownloadTaskRecord) -> Unit,
  onShare: (DownloadTaskRecord) -> Unit,
  onRequestDelete: (DownloadTaskRecord) -> Unit,
  modifier: Modifier = Modifier,
  onSaveCopy: ((DownloadTaskRecord) -> Unit)? = null,
  savedLocationForTask: (DownloadTaskRecord) -> String? = { null },
  onSaveToDevice: ((DownloadTaskRecord) -> Unit)? = null,
  onDeleteMultiple: ((Set<String>) -> Unit)? = null,
) {
  var sortMenuExpanded by remember { mutableStateOf(false) }
  var selectedIds by remember { mutableStateOf(emptySet<String>()) }
  val selectionMode = selectedIds.isNotEmpty()

  PredictiveBackHandler(enabled = selectionMode) { progress ->
    try {
      progress.collect { }
      selectedIds = emptySet()
    } catch (_: CancellationException) {
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      if (selectionMode) {
        LoadersTopBar(
          title = pluralStringResource(
            R.plurals.library_selected_count,
            selectedIds.size,
            selectedIds.size,
          ),
          onNavigateBack = { selectedIds = emptySet() },
          actions = {
            IconButton(
              onClick = {
                val first = uiState.items.firstOrNull { it.id in selectedIds }
                if (first != null) onShare(first)
                selectedIds = emptySet()
              },
              modifier = Modifier.testTag("library_selection_share_button"),
            ) {
              Icon(Icons.Default.Share, contentDescription = stringResource(R.string.action_share))
            }
            IconButton(
              onClick = {
                val ids = selectedIds
                selectedIds = emptySet()
                if (onDeleteMultiple != null) {
                  onDeleteMultiple(ids)
                } else {
                  uiState.items.firstOrNull { it.id in ids }?.let(onRequestDelete)
                }
              },
              modifier = Modifier.testTag("library_selection_delete_button"),
            ) {
              Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
            }
          },
        )
      } else {
        LoadersTopBar(
          title = stringResource(R.string.library_title),
          actions = {
            Box {
              IconButton(
                onClick = { sortMenuExpanded = true },
                modifier = Modifier.testTag("library_sort_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.Sort,
                  contentDescription = stringResource(R.string.library_sort_newest),
                )
              }
              DropdownMenu(
                expanded = sortMenuExpanded,
                onDismissRequest = { sortMenuExpanded = false },
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
              ) {
                val sortItems = listOf(
                  LibrarySort.NEWEST to R.string.library_sort_newest,
                  LibrarySort.OLDEST to R.string.library_sort_oldest,
                  LibrarySort.NAME to R.string.library_sort_name,
                  LibrarySort.SIZE to R.string.library_sort_size,
                )
                sortItems.forEach { (sort, labelRes) ->
                  DropdownMenuItem(
                    text = { Text(stringResource(labelRes)) },
                    onClick = {
                      onSortChanged(sort)
                      sortMenuExpanded = false
                    },
                  )
                }
              }
            }
          },
        )
      }
    },
  ) { innerPadding ->
    if (uiState.items.isEmpty()) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        LibraryHeaderControls(
          uiState = uiState,
          onSearchChanged = onSearchChanged,
          onCleanMissing = onCleanMissing,
        )
        val isSearchEmpty = uiState.searchQuery.isNotBlank() && uiState.totalCompletedCount > 0
        Box(
          modifier = Modifier.fillMaxSize(),
          contentAlignment = Alignment.Center,
        ) {
          LoadersEmptyState(
            icon = if (isSearchEmpty) Icons.Default.SearchOff else Icons.Default.FolderCopy,
            title = stringResource(
              if (isSearchEmpty) R.string.library_search_empty_title else R.string.library_empty_title,
            ),
            body = stringResource(
              if (isSearchEmpty) R.string.library_search_empty_body else R.string.library_empty_body,
            ),
            actionLabel = if (isSearchEmpty) stringResource(R.string.library_clear_search) else null,
            onAction = if (isSearchEmpty) { { onSearchChanged("") } } else null,
            modifier = Modifier.padding(LoadersSpacing.md),
          )
        }
      }
    } else {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
          start = LoadersSpacing.md,
          top = innerPadding.calculateTopPadding() + LoadersSpacing.xs,
          end = LoadersSpacing.md,
          bottom = innerPadding.calculateBottomPadding() + LoadersSpacing.md,
        ),
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
      ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
          LibraryHeaderControls(
            uiState = uiState,
            onSearchChanged = onSearchChanged,
            onCleanMissing = onCleanMissing,
          )
        }
        items(uiState.items, key = { it.id }) { task ->
          val isSelected = task.id in selectedIds
          LibraryGridCard(
            task = task,
            selected = isSelected,
            isMissing = task.id in uiState.missingFileIds,
            onClick = {
              if (selectionMode) {
                selectedIds = if (isSelected) selectedIds - task.id else selectedIds + task.id
              } else {
                onOpen(task)
              }
            },
            onLongClick = {
              selectedIds = selectedIds + task.id
            },
            modifier = Modifier.animateItem(),
          )
        }
      }
    }
  }
}

@Composable
private fun LibraryHeaderControls(
  uiState: LibraryUiState,
  onSearchChanged: (String) -> Unit,
  onCleanMissing: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
  ) {
    Text(
      text = stringResource(R.string.library_subtitle),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = LoadersSpacing.xxs),
    )

    OutlinedTextField(
      value = uiState.searchQuery,
      onValueChange = onSearchChanged,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("library_search_input"),
      placeholder = { Text(stringResource(R.string.library_search_hint)) },
      leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
      trailingIcon = {
        if (uiState.searchQuery.isNotEmpty()) {
          IconButton(onClick = { onSearchChanged("") }) {
            Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.home_clear_button))
          }
        }
      },
      singleLine = true,
      shape = PillShape,
      colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        focusedBorderColor = MaterialTheme.colorScheme.secondary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
      ),
    )

    if (uiState.missingFileIds.isNotEmpty()) {
      Surface(
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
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
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(LoadersSpacing.xxs))
            Text(stringResource(R.string.library_clean_missing))
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGridCard(
  task: DownloadTaskRecord,
  selected: Boolean,
  isMissing: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val border = if (selected) {
    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
  } else {
    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
  }
  val sizeBytes = task.estimatedTotalBytes ?: task.downloadedBytes

  Card(
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    elevation = CardDefaults.cardElevation(
      defaultElevation = 0.dp,
      pressedElevation = 0.dp,
      focusedElevation = 0.dp,
      hoveredElevation = 0.dp,
      draggedElevation = 0.dp,
      disabledElevation = 0.dp,
    ),
    border = border,
    modifier = modifier
      .aspectRatio(0.78f)
      .combinedClickable(onClick = onClick, onLongClick = onLongClick)
      .testTag("library_grid_card_${task.id}"),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f)
          .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
      ) {
        if (!task.thumbnailUrl.isNullOrBlank()) {
          AsyncImage(
            model = task.thumbnailUrl,
            contentDescription = task.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(
            imageVector = if (task.isAudioOnly) Icons.Default.AudioFile else Icons.Default.VideoFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
          )
        }

        if (selected) {
          Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(LoadersSpacing.xs)
              .size(22.dp),
          )
        }

        val duration = task.durationSeconds?.takeIf { it > 0L }
        if (duration != null) {
          Text(
            text = Formatters.formatDurationSeconds(duration),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(LoadersSpacing.xxs)
              .background(
                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f),
                MaterialTheme.shapes.extraSmall,
              )
              .padding(horizontal = LoadersSpacing.xxs, vertical = 2.dp),
          )
        }
      }

      Column(
        modifier = Modifier.padding(LoadersSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = task.title,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = if (isMissing) {
            stringResource(R.string.library_file_missing_badge)
          } else {
            AndroidFormatters.formatBytes(context, sizeBytes)
          },
          style = MaterialTheme.typography.labelSmall,
          color = if (isMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun LibraryScreenPreview() {
  LoadersTheme {
    LibraryScreenContent(
      uiState = LibraryUiState(),
      onSearchChanged = {},
      onSortChanged = {},
      onCleanMissing = {},
      onOpen = {},
      onShare = {},
      onRequestDelete = {},
    )
  }
}
