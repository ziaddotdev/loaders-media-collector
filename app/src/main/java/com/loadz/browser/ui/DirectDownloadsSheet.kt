package com.loadz.browser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.browser.downloads.DirectDownloadStatus
import com.loadz.browser.downloads.DirectDownloadTask
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.ui.components.LoadersEmptyState
import com.loadz.ui.components.LoadersExpressiveProgressBar
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTooltipIconButton
import com.loadz.ui.components.bidiIsolateLtr
import com.loadz.ui.components.rememberReduceMotion

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectDownloadsSheet(
  tasks: List<DirectDownloadTask>,
  onPause: (String) -> Unit,
  onResume: (String) -> Unit,
  onCancel: (String) -> Unit,
  onOpen: (DirectDownloadTask) -> Unit,
  onRemove: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val reduceMotion = rememberReduceMotion()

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
        .padding(horizontal = LoadersSpacing.lg)
        .padding(bottom = LoadersSpacing.xl),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
    ) {
      Text(
        text = stringResource(R.string.browser_direct_downloads),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )

      if (tasks.isEmpty()) {
        LoadersEmptyState(
          icon = Icons.Default.Download,
          title = stringResource(R.string.browser_direct_downloads),
          body = stringResource(R.string.browser_direct_dl_empty),
        )
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp),
        ) {
          items(tasks, key = { it.id }) { task ->
            val statusLabel = when (task.status) {
              DirectDownloadStatus.QUEUED -> stringResource(R.string.status_queued)
              DirectDownloadStatus.DOWNLOADING -> stringResource(R.string.browser_direct_dl_status_downloading)
              DirectDownloadStatus.PAUSED -> stringResource(R.string.browser_direct_dl_status_paused)
              DirectDownloadStatus.SAVING -> stringResource(R.string.browser_direct_dl_status_saving)
              DirectDownloadStatus.COMPLETED -> stringResource(R.string.browser_direct_dl_status_completed)
              DirectDownloadStatus.FAILED -> stringResource(R.string.browser_direct_dl_status_failed)
              DirectDownloadStatus.CANCELLED -> stringResource(R.string.browser_direct_dl_status_cancelled)
            }
            val sizeLabel = if (task.totalBytes > 0L) {
              "${AndroidFormatters.formatBytes(context, task.downloadedBytes)} / ${AndroidFormatters.formatBytes(context, task.totalBytes)}"
            } else {
              AndroidFormatters.formatBytes(context, task.downloadedBytes)
            }
            val percentText = task.progressFraction?.let { " · ${(it * 100).toInt()}%" }.orEmpty()
            val pauseLabel = stringResource(R.string.action_pause)
            val cancelLabel = stringResource(R.string.action_cancel)
            val resumeLabel = stringResource(R.string.action_resume)
            val openLabel = stringResource(R.string.action_open)
            val deleteLabel = stringResource(R.string.action_delete)

            Column(modifier = Modifier.fillMaxWidth()) {
              ListItem(
                colors = ListItemDefaults.colors(
                  containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                headlineContent = {
                  Text(
                    text = bidiIsolateLtr(task.fileName),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                supportingContent = {
                  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                      // The byte counts read left to right even in an Arabic line, so they are isolated.
                      text = "$statusLabel · \u2066$sizeLabel$percentText\u2069",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (task.status == DirectDownloadStatus.DOWNLOADING || task.status == DirectDownloadStatus.SAVING) {
                      val fraction = task.progressFraction
                      val progressLabel = fraction?.let { "${(it * 100).toInt()}%" }
                        ?: stringResource(R.string.progress_indeterminate_label)
                      LoadersExpressiveProgressBar(
                        progress = fraction,
                        isActive = true,
                        reduceMotion = reduceMotion,
                        progressDescription = progressLabel,
                      )
                    }
                    if (task.status == DirectDownloadStatus.FAILED && !task.errorMessage.isNullOrBlank()) {
                      Text(
                        text = task.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                },
                trailingContent = {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    when (task.status) {
                      DirectDownloadStatus.DOWNLOADING, DirectDownloadStatus.QUEUED -> {
                        if (task.supportsRangeResume) {
                          LoadersTooltipIconButton(tooltipText = pauseLabel, onClick = { onPause(task.id) }) {
                            Icon(Icons.Default.Pause, contentDescription = pauseLabel)
                          }
                        }
                        LoadersTooltipIconButton(tooltipText = cancelLabel, onClick = { onCancel(task.id) }) {
                          Icon(Icons.Default.Close, contentDescription = cancelLabel)
                        }
                      }
                      DirectDownloadStatus.PAUSED, DirectDownloadStatus.FAILED -> {
                        LoadersTooltipIconButton(tooltipText = resumeLabel, onClick = { onResume(task.id) }) {
                          Icon(
                            imageVector = if (task.status == DirectDownloadStatus.FAILED) {
                              Icons.Default.Refresh
                            } else {
                              Icons.Default.PlayArrow
                            },
                            contentDescription = resumeLabel,
                          )
                        }
                        LoadersTooltipIconButton(tooltipText = cancelLabel, onClick = { onCancel(task.id) }) {
                          Icon(Icons.Default.Close, contentDescription = cancelLabel)
                        }
                      }
                      DirectDownloadStatus.COMPLETED -> {
                        Icon(
                          imageVector = Icons.Default.CheckCircle,
                          contentDescription = statusLabel,
                          tint = MaterialTheme.colorScheme.tertiary,
                          modifier = Modifier.size(20.dp),
                        )
                        LoadersTooltipIconButton(tooltipText = openLabel, onClick = { onOpen(task) }) {
                          Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = openLabel)
                        }
                        LoadersTooltipIconButton(tooltipText = deleteLabel, onClick = { onRemove(task.id) }) {
                          Icon(
                            Icons.Default.Close,
                            contentDescription = deleteLabel,
                            modifier = Modifier.size(18.dp),
                          )
                        }
                      }
                      else -> {
                        LoadersTooltipIconButton(tooltipText = deleteLabel, onClick = { onRemove(task.id) }) {
                          Icon(
                            Icons.Default.Close,
                            contentDescription = deleteLabel,
                            modifier = Modifier.size(18.dp),
                          )
                        }
                      }
                    }
                  }
                },
              )
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            }
          }
        }
      }
    }
  }
}
