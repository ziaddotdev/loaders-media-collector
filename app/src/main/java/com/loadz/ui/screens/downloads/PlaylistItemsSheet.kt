package com.loadz.ui.screens.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.ui.components.DownloadStatusBadge
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.theme.accentContent

internal data class PlaylistItemsCounts(
  val completed: Int,
  val total: Int,
  val failed: Int,
)

/** How many items of a playlist are done, and how many stopped for good. */
internal fun playlistItemsCounts(items: List<DownloadTaskRecord>): PlaylistItemsCounts {
  val failed = items.count {
    it.status == DownloadStatus.FAILED ||
      it.status == DownloadStatus.CANCELLED ||
      it.status == DownloadStatus.RESUME_UNSUPPORTED
  }
  return PlaylistItemsCounts(
    completed = items.count { it.status == DownloadStatus.COMPLETED },
    total = items.size,
    failed = failed,
  )
}

/**
 * The items of one playlist with the state of each one. It reads straight from the live download
 * list, so it stays accurate while the playlist is still downloading and after it finishes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistItemsSheet(
  title: String,
  items: List<DownloadTaskRecord>,
  onDismiss: () -> Unit,
  onOpenItem: (DownloadTaskRecord) -> Unit,
  onPause: (String) -> Unit,
  onResume: (String) -> Unit,
  onRetry: (String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val sorted = remember(items) { items.sortedBy { it.playlistIndex ?: Int.MAX_VALUE } }
  val counts = remember(sorted) { playlistItemsCounts(sorted) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = MaterialTheme.shapes.large,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = LoadersSpacing.md)
        .padding(bottom = LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Row(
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
          text = title.ifBlank { stringResource(R.string.playlist_untitled) },
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier
            .weight(1f)
            .testTag("playlist_items_sheet_title"),
        )
      }

      Text(
        text = stringResource(
          R.string.playlist_items_summary,
          counts.completed,
          counts.total,
          counts.failed,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("playlist_items_sheet_summary"),
      )

      if (sorted.isEmpty()) {
        Text(
          text = stringResource(R.string.playlist_items_empty),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier
            .padding(vertical = LoadersSpacing.md)
            .testTag("playlist_items_sheet_empty"),
        )
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 460.dp),
          verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xxs),
        ) {
          items(sorted, key = { it.id }) { task ->
            PlaylistItemRow(
              task = task,
              onOpenItem = onOpenItem,
              onPause = onPause,
              onResume = onResume,
              onRetry = onRetry,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PlaylistItemRow(
  task: DownloadTaskRecord,
  onOpenItem: (DownloadTaskRecord) -> Unit,
  onPause: (String) -> Unit,
  onResume: (String) -> Unit,
  onRetry: (String) -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("playlist_item_${task.id}"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = LoadersSpacing.xs, vertical = LoadersSpacing.xxs),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Text(
        text = (task.playlistIndex ?: 0).toString(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.width(24.dp),
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = task.title,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xxs),
        ) {
          DownloadStatusBadge(status = task.status, reduceMotion = true)
          if (task.status.isActiveWork) {
            Text(
              text = "${task.progressPercent.toInt().coerceIn(0, 100)}%",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      when {
        task.status == DownloadStatus.COMPLETED -> IconButton(
          onClick = { onOpenItem(task) },
          modifier = Modifier.testTag("playlist_item_play_${task.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = stringResource(R.string.action_play),
          )
        }

        task.status == DownloadStatus.PAUSED -> IconButton(
          onClick = { onResume(task.id) },
          modifier = Modifier.testTag("playlist_item_resume_${task.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = stringResource(R.string.action_resume),
          )
        }

        task.status.isActiveWork -> IconButton(
          onClick = { onPause(task.id) },
          modifier = Modifier.testTag("playlist_item_pause_${task.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.Pause,
            contentDescription = stringResource(R.string.action_pause),
          )
        }

        else -> IconButton(
          onClick = { onRetry(task.id) },
          modifier = Modifier.testTag("playlist_item_retry_${task.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = stringResource(R.string.action_retry),
          )
        }
      }
    }
  }
}
