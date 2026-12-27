package com.loadz.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.loadz.R
import com.loadz.core.Formatters
import com.loadz.domain.model.PlaylistEntry
import com.loadz.domain.model.PlaylistInfoResult
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SubtitleMode
import com.loadz.ui.theme.LocalIsDarkTheme
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPreviewSheet(
  playlist: PlaylistInfoResult,
  defaultPreset: QualityPreset,
  defaultAutoDownloadSubtitles: Boolean,
  defaultSubtitleMode: SubtitleMode,
  onDismiss: () -> Unit,
  onStartPlaylistDownload: (
    selectedEntries: List<PlaylistEntry>,
    preset: QualityPreset,
    downloadSubtitles: Boolean,
    subtitleMode: SubtitleMode,
  ) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = MaterialTheme.shapes.large,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
  ) {
    PlaylistPreviewSheetContent(
      playlist = playlist,
      defaultPreset = defaultPreset,
      defaultAutoDownloadSubtitles = defaultAutoDownloadSubtitles,
      defaultSubtitleMode = defaultSubtitleMode,
      onDismiss = onDismiss,
      onStartPlaylistDownload = onStartPlaylistDownload,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaylistPreviewSheetContent(
  playlist: PlaylistInfoResult,
  defaultPreset: QualityPreset,
  defaultAutoDownloadSubtitles: Boolean,
  defaultSubtitleMode: SubtitleMode,
  onDismiss: () -> Unit,
  onStartPlaylistDownload: (
    selectedEntries: List<PlaylistEntry>,
    preset: QualityPreset,
    downloadSubtitles: Boolean,
    subtitleMode: SubtitleMode,
  ) -> Unit,
) {
  val haptic = LocalHapticFeedback.current
  val reduceMotion = rememberReduceMotion()
  val isDark = LocalIsDarkTheme.current

  var selectedIds by remember(playlist.playlistId, playlist.sourceUrl) {
    mutableStateOf(playlist.entries.map { it.id }.toSet())
  }
  var selectedPreset by remember(playlist.playlistId, defaultPreset) {
    mutableStateOf(
      if (defaultPreset == QualityPreset.MANUAL) QualityPreset.BEST_AVAILABLE else defaultPreset,
    )
  }
  var downloadSubtitles by remember(playlist.playlistId, defaultAutoDownloadSubtitles) {
    mutableStateOf(defaultAutoDownloadSubtitles)
  }
  var subtitleMode by remember(playlist.playlistId, defaultSubtitleMode) {
    mutableStateOf(defaultSubtitleMode)
  }

  val totalCount = playlist.entries.size
  val selectedCount = selectedIds.size
  val allSelected = totalCount > 0 && selectedCount == totalCount
  val isAudioMode = selectedPreset == QualityPreset.AUDIO_ONLY

  val chipColors = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.secondary,
    selectedLabelColor = MaterialTheme.colorScheme.onSecondary,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondary,
  )

  val segmentedColors = SegmentedButtonDefaults.colors(
    activeContainerColor = MaterialTheme.colorScheme.secondary,
    activeContentColor = MaterialTheme.colorScheme.onSecondary,
    inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    inactiveContentColor = MaterialTheme.colorScheme.onSurface,
  )

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp)
      .padding(bottom = 24.dp),
  ) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.size(40.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Default.PlaylistPlay,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(24.dp),
          )
        }
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.playlist_preview_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = playlist.title.ifBlank { stringResource(R.string.playlist_untitled) },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val uploader = playlist.uploader
        if (!uploader.isNullOrBlank()) {
          Text(
            text = uploader,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // Select all / count bar
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = pluralStringResource(
          R.plurals.playlist_selected_count,
          selectedCount,
          selectedCount,
          totalCount,
        ),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("playlist_selected_count"),
      )
      TextButton(
        onClick = {
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          selectedIds = if (allSelected) {
            emptySet()
          } else {
            playlist.entries.map { it.id }.toSet()
          }
        },
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("playlist_toggle_all_button"),
      ) {
        Text(
          text = if (allSelected) {
            stringResource(R.string.playlist_deselect_all)
          } else {
            stringResource(R.string.playlist_select_all)
          },
        )
      }
    }

    // Quality + Subtitle controls
    Surface(
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          val presets = listOf(
            QualityPreset.BEST_AVAILABLE to R.string.format_preset_best,
            QualityPreset.BEST_MP4 to R.string.format_preset_best_mp4,
            QualityPreset.AUDIO_ONLY to R.string.format_preset_audio,
          )
          presets.forEach { (preset, labelRes) ->
            FilterChip(
              selected = selectedPreset == preset,
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                selectedPreset = preset
              },
              shape = PillShape,
              colors = chipColors,
              label = { Text(stringResource(labelRes), maxLines = 1) },
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("playlist_preset_${preset.name.lowercase()}"),
            )
          }
        }

        AnimatedVisibility(
          visible = !isAudioMode,
          enter = loadersExpandEnter(reduceMotion),
          exit = loadersShrinkExit(reduceMotion),
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(
                  value = downloadSubtitles,
                  role = Role.Switch,
                  onValueChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    downloadSubtitles = it
                  },
                )
                .testTag("playlist_subtitles_switch"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Default.Subtitles,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.subtitle_toggle_label),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = stringResource(R.string.subtitle_auto_priority_hint),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = downloadSubtitles,
                onCheckedChange = null,
                modifier = Modifier.clearAndSetSemantics {},
              )
            }

            if (downloadSubtitles) {
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                  selected = subtitleMode == SubtitleMode.SIDE_CAR,
                  onClick = { subtitleMode = SubtitleMode.SIDE_CAR },
                  shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                  colors = segmentedColors,
                  label = {
                    Text(
                      text = stringResource(R.string.subtitle_mode_sidecar),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("playlist_subtitle_mode_sidecar"),
                )
                SegmentedButton(
                  selected = subtitleMode == SubtitleMode.EMBED,
                  onClick = { subtitleMode = SubtitleMode.EMBED },
                  shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                  colors = segmentedColors,
                  label = {
                    Text(
                      text = stringResource(R.string.subtitle_mode_embed),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("playlist_subtitle_mode_embed"),
                )
              }
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // Entries list
    LazyColumn(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f, fill = false)
        .heightIn(max = 360.dp)
        .testTag("playlist_entries_list"),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      contentPadding = PaddingValues(bottom = 8.dp),
    ) {
      items(playlist.entries, key = { "${it.id}_${it.index}" }) { entry ->
        val checked = entry.id in selectedIds
        PlaylistEntryRow(
          entry = entry,
          checked = checked,
          onToggle = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            selectedIds = if (checked) selectedIds - entry.id else selectedIds + entry.id
          },
        )
      }
    }

    // Bottom sticky actions
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = LoadersSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
      ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextButton(
            onClick = onDismiss,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("playlist_cancel_button"),
          ) {
            Text(stringResource(R.string.format_close))
          }
          Spacer(modifier = Modifier.weight(1f))
          val interactionSource = remember { MutableInteractionSource() }
          val canStart = selectedCount > 0
          Button(
            enabled = canStart,
            interactionSource = interactionSource,
            onClick = {
              val chosen = playlist.entries.filter { it.id in selectedIds }
              if (chosen.isNotEmpty()) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onStartPlaylistDownload(
                  chosen,
                  selectedPreset,
                  !isAudioMode && downloadSubtitles,
                  subtitleMode,
                )
              }
            },
            shape = PillShape,
            contentPadding = PaddingValues(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.sm),
            colors = ButtonDefaults.buttonColors(
              containerColor = if (isDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
              contentColor = if (isDark) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondary,
            ),
            modifier = Modifier
              .heightIn(min = 48.dp)
              .expressivePressFeedback(interactionSource, enabled = canStart, reduceMotion = reduceMotion)
              .testTag("playlist_download_selected_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Download,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(LoadersSpacing.xs))
            Text(
              text = stringResource(R.string.playlist_download_selected_cta, selectedCount),
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PlaylistEntryRow(
  entry: PlaylistEntry,
  checked: Boolean,
  onToggle: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.small,
    color = if (checked) {
      MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
    } else {
      MaterialTheme.colorScheme.surfaceContainerLowest
    },
    border = BorderStroke(
      width = 1.dp,
      color = if (checked) {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
      } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
      },
    ),
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 60.dp)
      .toggleable(
        value = checked,
        role = Role.Checkbox,
        onValueChange = { onToggle() },
      )
      .testTag("playlist_entry_${entry.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier = Modifier.size(48.dp),
        contentAlignment = Alignment.Center,
      ) {
        Checkbox(
          checked = checked,
          onCheckedChange = null,
          modifier = Modifier.clearAndSetSemantics {},
        )
      }

      if (!entry.thumbnailUrl.isNullOrBlank()) {
        AsyncImage(
          model = entry.thumbnailUrl,
          contentDescription = entry.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .size(width = 72.dp, height = 44.dp)
            .clip(MaterialTheme.shapes.small),
        )
      }

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = entry.title.ifBlank { stringResource(R.string.playlist_video_index, entry.index) },
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        val durationText = entry.durationSeconds?.let { Formatters.formatDurationSeconds(it) }
          ?.takeIf { it.isNotBlank() }
        val meta = listOfNotNull(
          entry.index.takeIf { it > 0 }?.let { "#$it" },
          durationText,
          entry.uploader?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        if (meta.isNotBlank()) {
          Text(
            text = meta,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
