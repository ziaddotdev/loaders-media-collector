package com.loadz.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.loadz.R
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.domain.model.userFacingErrorMessage
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DownloadTaskCard(
  task: DownloadTaskRecord,
  onPause: (String) -> Unit,
  onResume: (String) -> Unit,
  onRetry: (String) -> Unit,
  onCancel: (String) -> Unit,
  onOpen: (DownloadTaskRecord) -> Unit,
  onShare: (DownloadTaskRecord) -> Unit,
  onRequestDelete: (DownloadTaskRecord) -> Unit,
  modifier: Modifier = Modifier,
  isFileMissing: Boolean = false,
  savedLocationText: String? = null,
  onSaveCopy: ((DownloadTaskRecord) -> Unit)? = null,
  hasPendingLocalFile: Boolean = false,
  onSaveToDevice: ((DownloadTaskRecord) -> Unit)? = null,
  onOpenDetails: ((DownloadTaskRecord) -> Unit)? = null,
  onOpenExternally: ((DownloadTaskRecord) -> Unit)? = null,
  onOpenPlaylist: ((DownloadTaskRecord) -> Unit)? = null,
) {
  val context = LocalContext.current
  val reduceMotion = rememberReduceMotion()
  val platformLabel = friendlyPlatformDisplayName(task.extractorKey)
  var menuExpanded by remember { mutableStateOf(false) }

  val borderColor = when {
    task.status == DownloadStatus.FAILED || task.status == DownloadStatus.RESUME_UNSUPPORTED ->
      MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
    task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.MERGING ->
      MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
  }

  val cardModifier = modifier
    .fillMaxWidth()
    .animateContentSize(animationSpec = LoadersMotionSpecs.expressiveSpringFromTheme())
    .testTag("task_card_${task.id}")

  val cardElevation = CardDefaults.cardElevation(
    defaultElevation = 0.dp,
    pressedElevation = 0.dp,
    focusedElevation = 0.dp,
    hoveredElevation = 0.dp,
    draggedElevation = 0.dp,
    disabledElevation = 0.dp,
  )

  val cardContent: @Composable () -> Unit = {
    Column(
      modifier = Modifier.padding(LoadersSpacing.sm),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
      ) {
        if (!task.thumbnailUrl.isNullOrBlank()) {
          AsyncImage(
            model = task.thumbnailUrl,
            // The title is read out right beside it, so the picture stays silent.
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
              .size(56.dp)
              .clip(MaterialTheme.shapes.medium),
          )
        } else {
          Box(
            modifier = Modifier
              .size(56.dp)
              .clip(MaterialTheme.shapes.medium)
              .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = if (task.isAudioOnly) Icons.Default.AudioFile else Icons.Default.VideoFile,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(24.dp),
            )
          }
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xxs),
        ) {
          Text(
            text = task.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
          ) {
            when (task.status) {
              DownloadStatus.QUEUED -> LoadersStatusPill(
                text = stringResource(R.string.status_queued),
                icon = Icons.Outlined.Schedule,
              )
              DownloadStatus.COMPLETED -> LoadersStatusPill(
                text = stringResource(R.string.status_completed),
                icon = Icons.Default.CheckCircle,
                container = MaterialTheme.colorScheme.tertiaryContainer,
                content = MaterialTheme.colorScheme.onTertiaryContainer,
              )
              else -> DownloadStatusBadge(
                status = task.status,
                reduceMotion = reduceMotion,
              )
            }
            val metaText = listOfNotNull(
              platformLabel?.takeIf { it.isNotBlank() },
              task.qualityLabel.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (metaText.isNotBlank()) {
              Text(
                text = metaText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          val statsText = buildTaskStatsText(context, task)
          if (statsText.isNotBlank()) {
            Text(
              text = statsText,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        // Trailing: the playlist shortcut, one icon action, and the overflow menu.
        // Buttons live under the title now, so the title keeps the full width.
        Row(verticalAlignment = Alignment.CenterVertically) {
          if (onOpenPlaylist != null && !task.playlistId.isNullOrBlank()) {
            IconButton(
              onClick = { onOpenPlaylist(task) },
              modifier = Modifier.testTag("playlist_button_${task.id}"),
            ) {
              Icon(
                imageVector = Icons.Default.PlaylistPlay,
                contentDescription = stringResource(R.string.action_open_playlist),
              )
            }
          }
          when (task.status) {
            DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.EXTRACTING, DownloadStatus.RETRY_WAITING -> {
              val pauseLabel = stringResource(R.string.action_pause)
              LoadersTooltipIconButton(
                tooltipText = pauseLabel,
                onClick = { onPause(task.id) },
                modifier = Modifier.testTag("pause_button_${task.id}"),
              ) {
                Icon(Icons.Default.Pause, contentDescription = pauseLabel)
              }
            }
            DownloadStatus.MERGING, DownloadStatus.VERIFYING -> {
              val cancelLabel = stringResource(R.string.action_cancel)
              LoadersTooltipIconButton(
                tooltipText = cancelLabel,
                onClick = { onCancel(task.id) },
                modifier = Modifier.testTag("cancel_button_${task.id}"),
              ) {
                Icon(Icons.Default.Close, contentDescription = cancelLabel)
              }
            }
            else -> Unit
          }

          val showOverflow = task.status != DownloadStatus.MERGING &&
            task.status != DownloadStatus.VERIFYING &&
            task.status != DownloadStatus.READY
          if (showOverflow) {
            Box {
              val moreLabel = stringResource(R.string.action_more)
              IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.testTag("task_more_button_${task.id}"),
              ) {
                Icon(Icons.Default.MoreVert, contentDescription = moreLabel)
              }
              DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
              ) {
                val canCancel = task.status.isActiveWork || task.status == DownloadStatus.PAUSED
                if (canCancel) {
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_cancel)) },
                    leadingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                    onClick = {
                      menuExpanded = false
                      onCancel(task.id)
                    },
                    modifier = Modifier.testTag("cancel_button_${task.id}"),
                  )
                }
                if (task.status == DownloadStatus.COMPLETED) {
                  val isSaveToDevicePrimary = hasPendingLocalFile &&
                    task.finalUri.isNullOrBlank() &&
                    onSaveToDevice != null &&
                    !isFileMissing
                  if (isSaveToDevicePrimary) {
                    DropdownMenuItem(
                      text = { Text(stringResource(R.string.action_open)) },
                      leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                      onClick = {
                        menuExpanded = false
                        onOpen(task)
                      },
                      modifier = Modifier.testTag("open_button_${task.id}"),
                    )
                  }
                  if (onOpenExternally != null && !isFileMissing) {
                    DropdownMenuItem(
                      text = { Text(stringResource(R.string.action_open_external)) },
                      leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                      onClick = {
                        menuExpanded = false
                        onOpenExternally(task)
                      },
                      modifier = Modifier.testTag("open_external_button_${task.id}"),
                    )
                  }
                  if (onSaveCopy != null && !isFileMissing) {
                    DropdownMenuItem(
                      text = { Text(stringResource(R.string.action_save_copy)) },
                      leadingIcon = { Icon(Icons.Default.SaveAlt, contentDescription = null) },
                      onClick = {
                        menuExpanded = false
                        onSaveCopy(task)
                      },
                      modifier = Modifier.testTag("save_copy_button_${task.id}"),
                    )
                  }
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_share)) },
                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                    onClick = {
                      menuExpanded = false
                      onShare(task)
                    },
                    modifier = Modifier.testTag("share_button_${task.id}"),
                  )
                }
                if (onOpenDetails != null) {
                  DropdownMenuItem(
                    text = { Text(stringResource(R.string.task_details)) },
                    leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                    onClick = {
                      menuExpanded = false
                      onOpenDetails(task)
                    },
                    modifier = Modifier.testTag("details_button_${task.id}"),
                  )
                }
                if (!canCancel) {
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                      )
                    },
                    leadingIcon = {
                      Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                      )
                    },
                    onClick = {
                      menuExpanded = false
                      onRequestDelete(task)
                    },
                    modifier = Modifier.testTag("delete_button_${task.id}"),
                  )
                }
              }
            }
          }
        }
      }

      val showProgressArea = task.status == DownloadStatus.DOWNLOADING ||
        task.status == DownloadStatus.PAUSED ||
        task.status == DownloadStatus.EXTRACTING ||
        task.status == DownloadStatus.MERGING ||
        task.status == DownloadStatus.VERIFYING ||
        task.status == DownloadStatus.RETRY_WAITING

      AnimatedVisibility(
        visible = showProgressArea,
        enter = loadersExpandEnter(reduceMotion),
        exit = loadersShrinkExit(reduceMotion),
      ) {
        when (task.status) {
          DownloadStatus.EXTRACTING,
          DownloadStatus.MERGING,
          DownloadStatus.VERIFYING,
          DownloadStatus.RETRY_WAITING,
          -> {
            val phaseLabel = when (task.status) {
              DownloadStatus.EXTRACTING -> stringResource(R.string.status_extracting)
              DownloadStatus.MERGING -> stringResource(R.string.status_merging)
              DownloadStatus.VERIFYING -> stringResource(R.string.phase_saving)
              else -> stringResource(R.string.status_retry_waiting)
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
            ) {
              if (reduceMotion) {
                LoadingIndicator(
                  progress = { 0.5f },
                  color = MaterialTheme.accentContent,
                  modifier = Modifier.size(20.dp),
                )
              } else {
                LoadingIndicator(
                  color = MaterialTheme.accentContent,
                  modifier = Modifier.size(20.dp),
                )
              }
              Text(
                text = phaseLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          else -> {
            val isPaused = task.status == DownloadStatus.PAUSED
            val progressFraction = if (task.progressPercent > 0f || isPaused) {
              (task.progressPercent / 100f).coerceIn(0f, 1f)
            } else {
              null
            }
            val progressStateLabel = if (progressFraction != null) {
              "${task.progressPercent.toInt()}%"
            } else {
              stringResource(R.string.progress_indeterminate_label)
            }
            val spokenStatus = task.status.localizedLabel()
            LoadersExpressiveProgressBar(
              progress = progressFraction,
              isActive = task.status.isActiveWork,
              isPaused = isPaused,
              reduceMotion = reduceMotion,
              progressDescription = progressStateLabel,
              modifier = Modifier.semantics {
                contentDescription = "$spokenStatus $progressStateLabel"
              },
            )
          }
        }
      }

      // The primary action sits under the title, so it never squeezes the title row.
      val showFailureCard = !task.userFacingErrorMessage.isNullOrBlank() &&
        (task.status == DownloadStatus.FAILED || task.status == DownloadStatus.RESUME_UNSUPPORTED)
      when {
        task.status == DownloadStatus.PAUSED -> {
          FilledTonalButton(
            onClick = { onResume(task.id) },
            shape = PillShape,
            colors = ButtonDefaults.filledTonalButtonColors(
              containerColor = MaterialTheme.colorScheme.secondary,
              contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("resume_button_${task.id}"),
          ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(LoadersSpacing.xxs))
            Text(stringResource(R.string.action_resume))
          }
        }
        !showFailureCard && (
          task.status == DownloadStatus.FAILED ||
            task.status == DownloadStatus.CANCELLED ||
            task.status == DownloadStatus.RESUME_UNSUPPORTED
          ) -> {
          OutlinedButton(
            onClick = { onRetry(task.id) },
            shape = PillShape,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("retry_button_${task.id}"),
          ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(LoadersSpacing.xxs))
            Text(stringResource(R.string.action_retry))
          }
        }
        task.status == DownloadStatus.COMPLETED -> {
          if (hasPendingLocalFile && task.finalUri.isNullOrBlank() && onSaveToDevice != null && !isFileMissing) {
            FilledTonalButton(
              onClick = { onSaveToDevice(task) },
              shape = PillShape,
              colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
              ),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("save_to_device_button_${task.id}"),
            ) {
              Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(LoadersSpacing.xxs))
              Text(stringResource(R.string.action_save_to_device))
            }
          } else {
            // Both ways to watch, side by side and named: the in-app player and another app.
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              FilledTonalButton(
                onClick = { onOpen(task) },
                shape = PillShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                  containerColor = MaterialTheme.colorScheme.secondary,
                  contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("play_button_${task.id}"),
              ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(LoadersSpacing.xxs))
                Text(stringResource(R.string.action_play_in_app), maxLines = 1)
              }
              if (onOpenExternally != null && !isFileMissing) {
                OutlinedButton(
                  onClick = { onOpenExternally(task) },
                  shape = PillShape,
                  modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("play_external_button_${task.id}"),
                ) {
                  Icon(
                    Icons.Default.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(LoadersSpacing.xxs))
                  Text(stringResource(R.string.action_play_external), maxLines = 1)
                }
              }
            }
          }
        }
      }

      if (task.status == DownloadStatus.COMPLETED) {
        if (!isFileMissing && !savedLocationText.isNullOrBlank()) {
          Text(
            text = stringResource(R.string.library_saved_to_device, savedLocationText),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        } else if (!isFileMissing && hasPendingLocalFile) {
          Text(
            text = stringResource(R.string.task_pending_device_save),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.accentContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("pending_device_save_label_${task.id}"),
          )
        }
        if (isFileMissing) {
          Text(
            text = stringResource(R.string.library_file_missing_badge),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
      }

      val failureMessage = task.userFacingErrorMessage
      if (!failureMessage.isNullOrBlank() &&
        (task.status == DownloadStatus.FAILED ||
          task.status == DownloadStatus.PAUSED ||
          task.status == DownloadStatus.COMPLETED ||
          task.status == DownloadStatus.RESUME_UNSUPPORTED)
      ) {
        if (task.status == DownloadStatus.PAUSED || task.status == DownloadStatus.COMPLETED) {
          Text(
            text = failureMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          LoadersFailureCard(
            reason = failureMessage,
            onRetry = { onRetry(task.id) },
            onDetails = onOpenDetails?.let { callback -> { callback(task) } },
          )
        }
      }
    }
  }

  if (onOpenDetails != null) {
    Card(
      onClick = { onOpenDetails(task) },
      shape = MaterialTheme.shapes.large,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
      elevation = cardElevation,
      border = BorderStroke(1.dp, borderColor),
      modifier = cardModifier,
    ) {
      cardContent()
    }
  } else {
    Card(
      shape = MaterialTheme.shapes.large,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
      elevation = cardElevation,
      border = BorderStroke(1.dp, borderColor),
      modifier = cardModifier,
    ) {
      cardContent()
    }
  }
}

@Composable
private fun buildTaskStatsText(
  context: android.content.Context,
  task: DownloadTaskRecord,
): String {
  return when (task.status) {
    DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED -> buildList {
      if (task.progressPercent > 0f) {
        add("${task.progressPercent.toInt()}%")
      }
      val total = task.estimatedTotalBytes
      if (total != null && total > 0L && task.downloadedBytes > 0L) {
        add(
          stringResource(
            R.string.task_progress_bytes,
            AndroidFormatters.formatBytes(context, task.downloadedBytes),
            AndroidFormatters.formatBytes(context, total),
          ),
        )
      } else if (task.downloadedBytes > 0L) {
        add(
          stringResource(
            R.string.task_progress_downloaded_only,
            AndroidFormatters.formatBytes(context, task.downloadedBytes),
          ),
        )
      }
      if (task.status == DownloadStatus.DOWNLOADING) {
        task.speedBytesPerSecond?.takeIf { it > 0L }?.let {
          add(AndroidFormatters.formatSpeed(context, it))
        }
        task.etaSeconds?.takeIf { it > 0L }?.let {
          add(stringResource(R.string.task_eta_estimate, Formatters.formatDurationSeconds(it)))
        }
      }
    }.joinToString(" · ")
    DownloadStatus.COMPLETED -> listOfNotNull(
      task.estimatedTotalBytes?.takeIf { it > 0L }?.let { AndroidFormatters.formatBytes(context, it) },
      task.durationSeconds?.takeIf { it > 0L }?.let { Formatters.formatDurationSeconds(it) },
      Formatters.formatTimestamp(task.updatedAt),
    ).joinToString(" · ")
    else -> ""
  }
}

internal fun friendlyPlatformDisplayName(extractorKey: String): String? {
  val key = extractorKey.trim().lowercase()
  return when {
    key.isBlank() || key == "generic" || "yt-dlp" in key || "provider" in key -> null
    "youtube" in key -> "YouTube"
    "pinterest" in key -> "Pinterest"
    "tiktok" in key -> "TikTok"
    "instagram" in key -> "Instagram"
    "facebook" in key -> "Facebook"
    "twitter" in key || key == "x" -> "X"
    "vimeo" in key -> "Vimeo"
    "dailymotion" in key -> "Dailymotion"
    else -> extractorKey.replaceFirstChar { it.uppercaseChar() }
  }
}

@Composable
fun DeleteTaskConfirmationDialog(
  task: DownloadTaskRecord,
  onDismiss: () -> Unit,
  onDeleteEntryOnly: () -> Unit,
  onDeleteWithFile: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    tonalElevation = 0.dp,
    title = { Text(stringResource(R.string.delete_task_dialog_title)) },
    text = { Text(stringResource(R.string.delete_task_dialog_message)) },
    confirmButton = {
      if (!task.finalUri.isNullOrBlank()) {
        TextButton(
          onClick = onDeleteWithFile,
          modifier = Modifier.testTag("confirm_delete_with_file"),
        ) {
          Text(
            text = stringResource(R.string.delete_with_file),
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    },
    dismissButton = {
      Row {
        TextButton(onClick = onDismiss) {
          Text(stringResource(R.string.dialog_cancel))
        }
        TextButton(
          onClick = onDeleteEntryOnly,
          modifier = Modifier.testTag("confirm_delete_entry_only"),
        ) {
          Text(stringResource(R.string.delete_entry_only))
        }
      }
    },
  )
}

@Preview(showBackground = true)
@Composable
private fun DownloadTaskCardPreview() {
  LoadersTheme {
    DownloadTaskCard(
      task = DownloadTaskRecord(
        id = "preview-1",
        sourceUrl = "https://example.org/video",
        extractorKey = "youtube",
        title = "Field Recording Sample",
        thumbnailUrl = null,
        durationSeconds = 180,
        selectedFormatId = "137+140",
        videoFormatId = "137",
        audioFormatId = "140",
        container = "mp4",
        qualityLabel = "1080p · MP4",
        isAudioOnly = false,
        requiresMerge = true,
        outputFileName = "field_recording",
        temporaryFilePath = "",
        finalUri = null,
        status = DownloadStatus.DOWNLOADING,
        progressPercent = 48.5f,
        downloadedBytes = 24_000_000L,
        estimatedTotalBytes = 50_000_000L,
        speedBytesPerSecond = 2_400_000L,
        etaSeconds = 11L,
        supportsResume = true,
        createdAt = 1700000000000L,
        updatedAt = 1700000000000L,
        lastErrorCode = null,
        lastErrorMessage = null,
      ),
      onPause = {},
      onResume = {},
      onRetry = {},
      onCancel = {},
      onOpen = {},
      onShare = {},
      onRequestDelete = {},
      modifier = Modifier.padding(LoadersSpacing.md),
    )
  }
}

/** What a screen reader says for a status: the app's own words, never the enum name. */
@Composable
private fun DownloadStatus.localizedLabel(): String = stringResource(
  when (this) {
    DownloadStatus.QUEUED -> R.string.status_queued
    DownloadStatus.EXTRACTING -> R.string.status_extracting
    DownloadStatus.DOWNLOADING -> R.string.status_downloading
    DownloadStatus.PAUSED -> R.string.status_paused
    DownloadStatus.MERGING -> R.string.status_merging
    DownloadStatus.VERIFYING -> R.string.status_verifying
    DownloadStatus.COMPLETED -> R.string.status_completed
    DownloadStatus.FAILED -> R.string.status_failed
    DownloadStatus.CANCELLED -> R.string.status_cancelled
    DownloadStatus.RESUME_UNSUPPORTED -> R.string.status_resume_unsupported
    DownloadStatus.READY -> R.string.status_ready
    DownloadStatus.RETRY_WAITING -> R.string.status_retry_waiting
  },
)
