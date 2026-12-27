package com.loadz.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.loadz.R
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.domain.format.FormatSelectionRules
import com.loadz.domain.format.ResolvedFormatSelection
import com.loadz.domain.model.AudioBitratePreset
import com.loadz.domain.model.AudioChannelMode
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.AudioSampleRate
import com.loadz.domain.model.ContainerPreference
import com.loadz.domain.model.FormatKind
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SubtitleDownloadOptions
import com.loadz.domain.model.SubtitleMode
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.LocalIsDarkTheme
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatSelectionSheet(
  mediaInfo: MediaInfoResult,
  defaultPreset: QualityPreset,
  preferredContainer: ContainerPreference,
  saveDestinationLabel: String,
  onDismiss: () -> Unit,
  onStartDownload: (ResolvedFormatSelection, QualityPreset) -> Unit,
  defaultAudioFormat: AudioOutputFormat = AudioOutputFormat.M4A,
  defaultAudioBitrate: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
  defaultAudioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
  defaultAudioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
  supportedAudioFormats: Set<AudioOutputFormat> = setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A),
  defaultAutoDownloadSubtitles: Boolean = true,
  defaultSubtitleMode: SubtitleMode = SubtitleMode.SIDE_CAR,
  onStartDownloadWithSubtitles: ((ResolvedFormatSelection, QualityPreset, SubtitleDownloadOptions) -> Unit)? = null,
  showLoadPlaylistAction: Boolean = false,
  onLoadFullPlaylist: (() -> Unit)? = null,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = MaterialTheme.shapes.large,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
  ) {
    FormatSelectionSheetContent(
      mediaInfo = mediaInfo,
      defaultPreset = defaultPreset,
      preferredContainer = preferredContainer,
      saveDestinationLabel = saveDestinationLabel,
      onDismiss = onDismiss,
      onStartDownload = onStartDownload,
      defaultAudioFormat = defaultAudioFormat,
      defaultAudioBitrate = defaultAudioBitrate,
      defaultAudioSampleRate = defaultAudioSampleRate,
      defaultAudioChannelMode = defaultAudioChannelMode,
      supportedAudioFormats = supportedAudioFormats,
      defaultAutoDownloadSubtitles = defaultAutoDownloadSubtitles,
      defaultSubtitleMode = defaultSubtitleMode,
      onStartDownloadWithSubtitles = onStartDownloadWithSubtitles,
      showLoadPlaylistAction = showLoadPlaylistAction,
      onLoadFullPlaylist = onLoadFullPlaylist,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormatSelectionSheetContent(
  mediaInfo: MediaInfoResult,
  defaultPreset: QualityPreset,
  preferredContainer: ContainerPreference,
  saveDestinationLabel: String,
  onDismiss: () -> Unit,
  onStartDownload: (ResolvedFormatSelection, QualityPreset) -> Unit,
  defaultAudioFormat: AudioOutputFormat = AudioOutputFormat.M4A,
  defaultAudioBitrate: AudioBitratePreset = AudioBitratePreset.ORIGINAL,
  defaultAudioSampleRate: AudioSampleRate = AudioSampleRate.ORIGINAL,
  defaultAudioChannelMode: AudioChannelMode = AudioChannelMode.ORIGINAL,
  supportedAudioFormats: Set<AudioOutputFormat> = setOf(AudioOutputFormat.MP3, AudioOutputFormat.M4A),
  defaultAutoDownloadSubtitles: Boolean = true,
  defaultSubtitleMode: SubtitleMode = SubtitleMode.SIDE_CAR,
  onStartDownloadWithSubtitles: ((ResolvedFormatSelection, QualityPreset, SubtitleDownloadOptions) -> Unit)? = null,
  showLoadPlaylistAction: Boolean = false,
  onLoadFullPlaylist: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val reduceMotion = rememberReduceMotion()
  val isDark = LocalIsDarkTheme.current
  val hasAudioSources = remember(mediaInfo) { FormatSelectionRules.hasAnyAudioSource(mediaInfo) }
  val hasVideoStreams = remember(mediaInfo) { FormatSelectionRules.hasVideoFormats(mediaInfo) }

  val coercedInitialAudioFormat = remember(defaultAudioFormat, supportedAudioFormats) {
    if (defaultAudioFormat in supportedAudioFormats) defaultAudioFormat else AudioOutputFormat.M4A
  }

  var selectedPreset by remember(mediaInfo.sourceUrl, defaultPreset) {
    mutableStateOf(
      when {
        defaultPreset == QualityPreset.MANUAL -> QualityPreset.BEST_AVAILABLE
        defaultPreset == QualityPreset.AUDIO_ONLY && !hasAudioSources && hasVideoStreams -> QualityPreset.BEST_AVAILABLE
        !hasVideoStreams && hasAudioSources -> QualityPreset.AUDIO_ONLY
        else -> defaultPreset
      },
    )
  }
  var selectedManualFormat by remember(mediaInfo.sourceUrl) {
    mutableStateOf<MediaFormatItem?>(null)
  }
  var selectedAudioFormat by remember(mediaInfo.sourceUrl, coercedInitialAudioFormat) {
    mutableStateOf(coercedInitialAudioFormat)
  }
  var selectedAudioBitrate by remember(mediaInfo.sourceUrl, defaultAudioBitrate) {
    mutableStateOf(defaultAudioBitrate)
  }
  var selectedAudioSampleRate by remember(mediaInfo.sourceUrl, defaultAudioSampleRate, coercedInitialAudioFormat) {
    mutableStateOf(
      if (coercedInitialAudioFormat == AudioOutputFormat.OPUS && defaultAudioSampleRate == AudioSampleRate.HZ_44100) {
        AudioSampleRate.ORIGINAL
      } else {
        defaultAudioSampleRate
      },
    )
  }
  var includeAudioWithVideo by remember(mediaInfo.sourceUrl) {
    mutableStateOf(true)
  }
  val hasSupportedSubtitles = mediaInfo.subtitleInfo.hasSupportedSubtitle
  var downloadSubtitles by remember(mediaInfo.sourceUrl, defaultAutoDownloadSubtitles, hasSupportedSubtitles) {
    mutableStateOf(defaultAutoDownloadSubtitles && hasSupportedSubtitles)
  }
  var subtitleMode by remember(mediaInfo.sourceUrl, defaultSubtitleMode) {
    mutableStateOf(defaultSubtitleMode)
  }

  val isAudioMode = selectedPreset == QualityPreset.AUDIO_ONLY ||
    (selectedPreset == QualityPreset.MANUAL && selectedManualFormat?.kind == FormatKind.AUDIO_ONLY)

  val resolvedSelection = remember(
    mediaInfo,
    selectedPreset,
    selectedManualFormat,
    preferredContainer,
    selectedAudioFormat,
    selectedAudioBitrate,
    selectedAudioSampleRate,
    defaultAudioChannelMode,
    includeAudioWithVideo,
  ) {
    val manual = selectedManualFormat
    if (selectedPreset == QualityPreset.MANUAL && manual != null) {
      FormatSelectionRules.resolveManualOrNull(
        mediaInfo = mediaInfo,
        chosen = manual,
        preferredContainer = preferredContainer,
        audioOutputFormat = selectedAudioFormat,
        includeAudioWithVideo = includeAudioWithVideo,
        audioBitratePreset = selectedAudioBitrate,
        audioSampleRate = selectedAudioSampleRate,
        audioChannelMode = defaultAudioChannelMode,
      )
    } else {
      FormatSelectionRules.resolvePreset(
        mediaInfo = mediaInfo,
        preset = selectedPreset,
        preferredContainer = preferredContainer,
        audioOutputFormat = selectedAudioFormat,
        includeAudioWithVideo = includeAudioWithVideo,
        audioBitratePreset = selectedAudioBitrate,
        audioSampleRate = selectedAudioSampleRate,
        audioChannelMode = defaultAudioChannelMode,
      )
    }
  }

  val displayedFormats = remember(mediaInfo.formats, isAudioMode) {
    if (isAudioMode) {
      val audioOnly = mediaInfo.formats
        .filter { it.kind == FormatKind.AUDIO_ONLY }
        .sortedByDescending { it.abrKbps ?: it.tbrKbps ?: 0.0 }
      val muxed = mediaInfo.formats
        .filter { it.kind == FormatKind.VIDEO_WITH_AUDIO }
        .sortedByDescending { it.abrKbps ?: it.tbrKbps ?: 0.0 }
      audioOnly + muxed
    } else {
      mediaInfo.formats
    }
  }

  val recommendedId = remember(displayedFormats, isAudioMode) {
    if (isAudioMode) {
      displayedFormats.maxByOrNull { it.abrKbps ?: it.tbrKbps ?: 0.0 }?.formatId
    } else {
      displayedFormats.firstOrNull { it.kind == FormatKind.VIDEO_WITH_AUDIO }?.formatId
        ?: displayedFormats.maxByOrNull { it.height ?: 0 }?.formatId
    }
  }

  val showNoAudioWarning = mediaInfo.formats.isNotEmpty() &&
    !isAudioMode &&
    includeAudioWithVideo &&
    (!hasAudioSources || resolvedSelection == null)

  val sourceAudioItemForUpscale = remember(resolvedSelection, mediaInfo.formats) {
    resolvedSelection?.audioFormatId?.let { id ->
      mediaInfo.formats.firstOrNull { it.formatId == id }
    }
  }
  val sourceKbpsForUpscale = (sourceAudioItemForUpscale?.abrKbps ?: sourceAudioItemForUpscale?.tbrKbps)?.toInt()

  val chipColors = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.secondary,
    selectedLabelColor = MaterialTheme.colorScheme.onSecondary,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondary,
  )

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp)
      .padding(bottom = 24.dp),
  ) {
    LazyColumn(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f, fill = false)
        .testTag("format_sheet_list"),
      contentPadding = PaddingValues(bottom = 8.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      item {
        Text(
          text = stringResource(R.string.format_sheet_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(10.dp))

        // Extracted metadata header
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          shape = MaterialTheme.shapes.medium,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (!mediaInfo.thumbnailUrl.isNullOrBlank()) {
              AsyncImage(
                model = mediaInfo.thumbnailUrl,
                contentDescription = mediaInfo.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                  .size(width = 88.dp, height = 56.dp)
                  .clip(MaterialTheme.shapes.small),
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = mediaInfo.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(modifier = Modifier.height(4.dp))
              val uploader = mediaInfo.uploader ?: stringResource(R.string.format_channel_unknown)
              val duration = mediaInfo.durationSeconds?.let { Formatters.formatDurationSeconds(it) }
                ?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.format_duration_unknown)
              val platform = friendlyPlatformDisplayName(mediaInfo.extractorKey)
              Text(
                text = listOfNotNull(uploader, duration, platform).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
        if (showLoadPlaylistAction && onLoadFullPlaylist != null) {
          Spacer(modifier = Modifier.height(6.dp))
          AssistChip(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onLoadFullPlaylist()
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Default.PlaylistPlay,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            },
            label = { Text(stringResource(R.string.playlist_load_full_action)) },
            shape = PillShape,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("load_full_playlist_chip"),
          )
        }
      }

      if (mediaInfo.formats.isEmpty()) {
        item {
          LoadersErrorState(message = stringResource(R.string.format_no_formats))
        }
      } else {
        // Two-mode M3 SegmentedButton toggle: Video vs Audio only
        item {
          val segmentedColors = SegmentedButtonDefaults.colors(
            activeContainerColor = MaterialTheme.colorScheme.secondary,
            activeContentColor = MaterialTheme.colorScheme.onSecondary,
            inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            inactiveContentColor = MaterialTheme.colorScheme.onSurface,
          )
          SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth(),
          ) {
            SegmentedButton(
              selected = !isAudioMode,
              onClick = {
                if (isAudioMode) {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  selectedPreset = if (defaultPreset == QualityPreset.BEST_MP4) {
                    QualityPreset.BEST_MP4
                  } else {
                    QualityPreset.BEST_AVAILABLE
                  }
                  selectedManualFormat = null
                }
              },
              enabled = hasVideoStreams,
              shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
              colors = segmentedColors,
              icon = {
                SegmentedButtonDefaults.Icon(active = !isAudioMode) {
                  Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                }
              },
              label = { Text(stringResource(R.string.format_mode_video), maxLines = 1) },
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("format_mode_video"),
            )
            SegmentedButton(
              selected = isAudioMode,
              onClick = {
                if (!isAudioMode) {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                selectedPreset = QualityPreset.AUDIO_ONLY
                selectedManualFormat = null
              },
              enabled = hasAudioSources,
              shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
              colors = segmentedColors,
              icon = {
                SegmentedButtonDefaults.Icon(active = isAudioMode) {
                  Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                }
              },
              label = { Text(stringResource(R.string.format_mode_audio), maxLines = 1) },
              modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("format_mode_audio"),
            )
          }
        }

        // Audio quality panel vs Include Audio switch with smooth AnimatedContent
        item {
          AnimatedContent(
            targetState = isAudioMode,
            transitionSpec = {
              if (reduceMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
              } else {
                (fadeIn(tween(LoadersMotionSpecs.DURATION_FAST)) + expandVertically()) togetherWith
                  (fadeOut(tween(LoadersMotionSpecs.DURATION_FAST)) + shrinkVertically())
              }
            },
            label = "audioModeOptions",
          ) { audioMode ->
            if (audioMode) {
              Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("audio_options_panel"),
              ) {
                Column(
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  // File format: MP3 / M4A / (Opus if libopus is supported)
                  Text(
                    text = stringResource(R.string.format_audio_output_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    FilterChip(
                      selected = selectedAudioFormat == AudioOutputFormat.MP3,
                      onClick = { selectedAudioFormat = AudioOutputFormat.MP3 },
                      shape = PillShape,
                      colors = chipColors,
                      label = { Text(stringResource(R.string.audio_format_mp3)) },
                      modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("audio_format_chip_mp3"),
                    )
                    FilterChip(
                      selected = selectedAudioFormat == AudioOutputFormat.M4A,
                      onClick = { selectedAudioFormat = AudioOutputFormat.M4A },
                      shape = PillShape,
                      colors = chipColors,
                      label = { Text(stringResource(R.string.audio_format_m4a)) },
                      modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("audio_format_chip_m4a"),
                    )
                    if (AudioOutputFormat.OPUS in supportedAudioFormats) {
                      FilterChip(
                        selected = selectedAudioFormat == AudioOutputFormat.OPUS,
                        onClick = {
                          selectedAudioFormat = AudioOutputFormat.OPUS
                          if (selectedAudioSampleRate == AudioSampleRate.HZ_44100) {
                            selectedAudioSampleRate = AudioSampleRate.ORIGINAL
                          }
                        },
                        shape = PillShape,
                        colors = chipColors,
                        label = { Text(stringResource(R.string.audio_format_opus)) },
                        modifier = Modifier
                          .heightIn(min = 48.dp)
                          .testTag("audio_format_chip_opus"),
                      )
                    }
                  }

                  // Bitrate presets
                  Text(
                    text = stringResource(R.string.format_audio_bitrate_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    AudioBitratePreset.entries.forEach { preset ->
                      val label = preset.kbps?.let { stringResource(R.string.audio_kbps_value, it) }
                        ?: stringResource(R.string.audio_quality_original)
                      val tagSuffix = preset.kbps?.toString() ?: "original"
                      FilterChip(
                        selected = selectedAudioBitrate == preset,
                        onClick = { selectedAudioBitrate = preset },
                        shape = PillShape,
                        colors = chipColors,
                        label = { Text(label) },
                        modifier = Modifier
                          .heightIn(min = 48.dp)
                          .testTag("audio_bitrate_chip_$tagSuffix"),
                      )
                    }
                  }

                  // Sample rate presets
                  Text(
                    text = stringResource(R.string.format_audio_sample_rate_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    val sampleRates = AudioSampleRate.entries.filter {
                      selectedAudioFormat != AudioOutputFormat.OPUS || it != AudioSampleRate.HZ_44100
                    }
                    sampleRates.forEach { rate ->
                      val label = when (rate) {
                        AudioSampleRate.ORIGINAL -> stringResource(R.string.audio_quality_original)
                        AudioSampleRate.HZ_44100 -> stringResource(R.string.audio_khz_value, "44.1")
                        AudioSampleRate.HZ_48000 -> stringResource(R.string.audio_khz_value, "48")
                      }
                      val tagSuffix = rate.hz?.toString() ?: "original"
                      FilterChip(
                        selected = selectedAudioSampleRate == rate,
                        onClick = { selectedAudioSampleRate = rate },
                        shape = PillShape,
                        colors = chipColors,
                        label = { Text(label) },
                        modifier = Modifier
                          .heightIn(min = 48.dp)
                          .testTag("audio_sample_rate_chip_$tagSuffix"),
                      )
                    }
                  }
                }
              }
            } else {
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                  shape = MaterialTheme.shapes.medium,
                  color = MaterialTheme.colorScheme.surfaceContainerLowest,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                  modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .toggleable(
                      value = includeAudioWithVideo,
                      role = Role.Switch,
                      onValueChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        includeAudioWithVideo = it
                      },
                    )
                    .testTag("include_audio_switch"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    Text(
                      text = stringResource(R.string.format_include_audio_label),
                      style = MaterialTheme.typography.bodyMedium,
                      modifier = Modifier.weight(1f),
                    )
                    Switch(
                      checked = includeAudioWithVideo,
                      onCheckedChange = null,
                      modifier = Modifier.clearAndSetSemantics {},
                    )
                  }
                }

                // Subtitle availability & options card
                val subInfo = mediaInfo.subtitleInfo
                val subtitleStatusText = when {
                  subInfo.hasArabic && subInfo.isArabicAutoOnly ->
                    stringResource(R.string.subtitle_status_ar_auto)
                  subInfo.hasArabic ->
                    stringResource(R.string.subtitle_status_ar)
                  subInfo.hasEnglish && subInfo.isEnglishAutoOnly ->
                    stringResource(R.string.subtitle_status_en_auto)
                  subInfo.hasEnglish ->
                    stringResource(R.string.subtitle_status_en)
                  else ->
                    stringResource(R.string.subtitle_status_none)
                }
                val subSegmentedColors = SegmentedButtonDefaults.colors(
                  activeContainerColor = MaterialTheme.colorScheme.secondary,
                  activeContentColor = MaterialTheme.colorScheme.onSecondary,
                  inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                  inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                  shape = MaterialTheme.shapes.medium,
                  color = MaterialTheme.colorScheme.surfaceContainerLowest,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("format_subtitles_card"),
                ) {
                  Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                          value = downloadSubtitles && hasSupportedSubtitles,
                          enabled = hasSupportedSubtitles,
                          role = Role.Switch,
                          onValueChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            downloadSubtitles = it
                          },
                        )
                        .testTag("format_subtitles_switch"),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Default.Subtitles,
                        contentDescription = null,
                        tint = if (hasSupportedSubtitles) {
                          MaterialTheme.colorScheme.secondary
                        } else {
                          MaterialTheme.colorScheme.outline
                        },
                        modifier = Modifier.size(20.dp),
                      )
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = stringResource(R.string.subtitle_section_title),
                          style = MaterialTheme.typography.bodyMedium,
                          fontWeight = FontWeight.Medium,
                          color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                          text = subtitleStatusText,
                          style = MaterialTheme.typography.bodySmall,
                          color = if (hasSupportedSubtitles) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                          } else {
                            MaterialTheme.colorScheme.outline
                          },
                          modifier = Modifier.testTag("format_subtitle_status"),
                        )
                      }
                      Switch(
                        checked = downloadSubtitles && hasSupportedSubtitles,
                        enabled = hasSupportedSubtitles,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {},
                      )
                    }

                    if (hasSupportedSubtitles && downloadSubtitles) {
                      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                          selected = subtitleMode == SubtitleMode.SIDE_CAR,
                          onClick = { subtitleMode = SubtitleMode.SIDE_CAR },
                          shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                          colors = subSegmentedColors,
                          label = {
                            Text(
                              text = stringResource(R.string.subtitle_mode_sidecar),
                              maxLines = 1,
                              overflow = TextOverflow.Ellipsis,
                            )
                          },
                          modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("format_subtitle_mode_sidecar"),
                        )
                        SegmentedButton(
                          selected = subtitleMode == SubtitleMode.EMBED,
                          onClick = { subtitleMode = SubtitleMode.EMBED },
                          shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                          colors = subSegmentedColors,
                          label = {
                            Text(
                              text = stringResource(R.string.subtitle_mode_embed),
                              maxLines = 1,
                              overflow = TextOverflow.Ellipsis,
                            )
                          },
                          modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("format_subtitle_mode_embed"),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }

        // Lossy upscale truthful warning in Audio mode
        item {
          val targetUpscaleKbps = selectedAudioBitrate.kbps
          val showUpscaleWarning = isAudioMode &&
            resolvedSelection?.isLossyUpscale == true &&
            sourceKbpsForUpscale != null &&
            targetUpscaleKbps != null
          AnimatedVisibility(
            visible = showUpscaleWarning,
            enter = loadersExpandEnter(reduceMotion),
            exit = loadersShrinkExit(reduceMotion),
          ) {
            if (sourceKbpsForUpscale != null && targetUpscaleKbps != null) {
              Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("audio_upscale_warning_banner"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text = stringResource(
                      R.string.format_audio_upscale_warning,
                      sourceKbpsForUpscale,
                      targetUpscaleKbps,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                  )
                }
              }
            }
          }
        }

        item {
          AnimatedVisibility(
            visible = showNoAudioWarning,
            enter = loadersExpandEnter(reduceMotion),
            exit = loadersShrinkExit(reduceMotion),
          ) {
            Surface(
              color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.86f),
              shape = MaterialTheme.shapes.medium,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("format_no_audio_warning_banner"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.WarningAmber,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = stringResource(R.string.format_no_audio_warning),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }

        // Video presets appear only in Video mode so Audio mode stays dedicated & uncluttered
        if (!isAudioMode) {
          item {
            val presets = listOf(
              QualityPreset.BEST_AVAILABLE to R.string.format_preset_best,
              QualityPreset.BEST_MP4 to R.string.format_preset_best_mp4,
              QualityPreset.AUDIO_ONLY to R.string.format_preset_audio,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              presets.forEach { (preset, labelRes) ->
                val isSelected = selectedPreset == preset
                val label = when {
                  preset == QualityPreset.BEST_AVAILABLE && !includeAudioWithVideo ->
                    stringResource(R.string.format_video_only_silent_mode)
                  preset == QualityPreset.AUDIO_ONLY ->
                    "${stringResource(labelRes)} (${selectedAudioFormat.name})"
                  else -> stringResource(labelRes)
                }
                LoadersSelectableOptionRow(
                  label = label,
                  selected = isSelected,
                  showCardChrome = true,
                  onClick = {
                    selectedPreset = preset
                    selectedManualFormat = null
                  },
                  modifier = Modifier.testTag("preset_${preset.name.lowercase(Locale.US)}"),
                )
              }
            }
          }
        }

        item {
          HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
          Text(
            text = stringResource(R.string.format_manual_header),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        items(displayedFormats, key = { "${it.formatId}_${it.ext}_${it.kind}" }) { item ->
          val isSelected = (selectedPreset == QualityPreset.MANUAL && selectedManualFormat == item) ||
            (isAudioMode && selectedPreset == QualityPreset.AUDIO_ONLY && resolvedSelection?.audioFormatId == item.formatId)
          val itemAudioResolution = if (isAudioMode) {
            FormatSelectionRules.resolveAudioFormat(
              chosen = item,
              audioOutputFormat = selectedAudioFormat,
              includeBitrate = true,
              audioBitratePreset = selectedAudioBitrate,
              audioSampleRate = selectedAudioSampleRate,
              audioChannelMode = defaultAudioChannelMode,
              durationSeconds = mediaInfo.durationSeconds,
            )
          } else {
            null
          }
          val rowSizeText = if (itemAudioResolution != null) {
            val bytes = itemAudioResolution.estimatedTotalBytes
            when {
              bytes == null -> stringResource(R.string.format_size_unknown)
              itemAudioResolution.isEstimatedSize ->
                stringResource(R.string.format_audio_estimated_size, AndroidFormatters.formatBytes(context, bytes))
              else -> AndroidFormatters.formatBytes(context, bytes)
            }
          } else {
            item.estimatedBytes?.let { AndroidFormatters.formatBytes(context, it) }
              ?: stringResource(R.string.format_size_unknown)
          }

          FormatOptionRow(
            item = item,
            selected = isSelected,
            isRecommended = item.formatId == recommendedId,
            includeAudioWithVideo = includeAudioWithVideo,
            isAudioMode = isAudioMode,
            audioBadgeLabel = if (itemAudioResolution != null) {
              if (!itemAudioResolution.requiresMerge) {
                stringResource(R.string.format_audio_badge_original)
              } else {
                stringResource(R.string.format_audio_badge_converted)
              }
            } else {
              null
            },
            sizeText = rowSizeText,
            onClick = {
              selectedPreset = QualityPreset.MANUAL
              selectedManualFormat = item
            },
          )
        }
      }
    }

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
        Text(
          text = stringResource(R.string.format_save_to_label, saveDestinationLabel),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            val summaryTitle = resolvedSelection?.qualityLabel.orEmpty()
            val summarySize = resolvedSelection?.estimatedTotalBytes?.let { bytes ->
              if (resolvedSelection.isEstimatedSize) {
                stringResource(R.string.format_audio_estimated_size, AndroidFormatters.formatBytes(context, bytes))
              } else {
                AndroidFormatters.formatBytes(context, bytes)
              }
            }.orEmpty()
            if (summaryTitle.isNotBlank()) {
              Text(
                text = summaryTitle,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (summarySize.isNotBlank()) {
              Text(
                text = summarySize,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          TextButton(
            onClick = onDismiss,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("format_cancel_button"),
          ) {
            Text(stringResource(R.string.format_close))
          }
          if (mediaInfo.formats.isNotEmpty()) {
            val interactionSource = remember { MutableInteractionSource() }
            Button(
              enabled = resolvedSelection != null,
              interactionSource = interactionSource,
              onClick = {
                resolvedSelection?.let {
                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                  val subOptions = SubtitleDownloadOptions(
                    enabled = !isAudioMode && downloadSubtitles && hasSupportedSubtitles,
                    mode = subtitleMode,
                    languageTag = mediaInfo.subtitleInfo.preferredLanguageTag,
                  )
                  if (onStartDownloadWithSubtitles != null) {
                    onStartDownloadWithSubtitles(it, selectedPreset, subOptions)
                  } else {
                    onStartDownload(it, selectedPreset)
                  }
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
                .expressivePressFeedback(interactionSource, enabled = resolvedSelection != null, reduceMotion = reduceMotion)
                .testTag("start_download_button"),
            ) {
              Icon(
                imageVector = Icons.Default.Download,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(LoadersSpacing.xs))
              Text(
                text = stringResource(R.string.format_download_action),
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
}

@Composable
private fun FormatOptionRow(
  item: MediaFormatItem,
  selected: Boolean,
  isRecommended: Boolean,
  includeAudioWithVideo: Boolean,
  isAudioMode: Boolean,
  audioBadgeLabel: String?,
  sizeText: String,
  onClick: () -> Unit,
) {
  val kindLabel = when (item.kind) {
    FormatKind.VIDEO_WITH_AUDIO -> stringResource(R.string.format_type_muxed)
    FormatKind.VIDEO_ONLY -> if (includeAudioWithVideo) {
      stringResource(R.string.format_type_video_only)
    } else {
      stringResource(R.string.format_type_video_silent)
    }
    FormatKind.AUDIO_ONLY -> stringResource(R.string.format_type_audio_only)
  }
  val icon = when (item.kind) {
    FormatKind.VIDEO_WITH_AUDIO -> Icons.Default.HighQuality
    FormatKind.VIDEO_ONLY -> Icons.Default.VideoFile
    FormatKind.AUDIO_ONLY -> Icons.Default.AudioFile
  }

  val primaryTitle = if (item.kind == FormatKind.AUDIO_ONLY) {
    val kbps = (item.abrKbps ?: item.tbrKbps)?.takeIf { it > 0 }?.toInt()
    if (kbps != null) {
      stringResource(R.string.audio_kbps_value, kbps)
    } else {
      item.resolutionLabel
    }
  } else {
    item.resolutionLabel
  }

  val subtitleText = if (item.kind == FormatKind.AUDIO_ONLY || isAudioMode) {
    val bitratePart = (item.abrKbps ?: item.tbrKbps)?.takeIf { it > 0 }?.let {
      stringResource(R.string.audio_kbps_value, it.toInt())
    }
    val sampleRatePart = item.asrHz?.takeIf { it > 0 }?.let { hz ->
      val khzText = if (hz % 1000 == 0) {
        (hz / 1000).toString()
      } else {
        String.format(Locale.US, "%.1f", hz / 1000.0)
      }
      stringResource(R.string.audio_khz_value, khzText)
    }
    val codecPart = item.acodec?.takeIf { it.isNotBlank() && !it.equals("none", true) }
    listOfNotNull(
      sizeText,
      item.ext.uppercase(Locale.US),
      codecPart,
      bitratePart.takeIf { item.kind != FormatKind.AUDIO_ONLY },
      sampleRatePart,
      kindLabel,
    ).joinToString(" · ")
  } else {
    val codecs = listOfNotNull(item.vcodec, item.acodec).joinToString(" / ")
    listOfNotNull(
      sizeText,
      item.ext.uppercase(Locale.US),
      codecs.takeIf { it.isNotBlank() },
      kindLabel,
    ).joinToString(" · ")
  }

  Surface(
    shape = MaterialTheme.shapes.small,
    color = if (selected) {
      MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    } else {
      MaterialTheme.colorScheme.surfaceContainerLowest
    },
    border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .selectable(
        selected = selected,
        role = Role.RadioButton,
        onClick = onClick,
      )
      .testTag("format_row_${item.formatId}"),
  ) {
    ListItem(
      leadingContent = {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      },
      headlineContent = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
        ) {
          Text(
            text = primaryTitle,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          val itemFps = item.fps
          if (itemFps != null && itemFps > 0 && item.kind != FormatKind.AUDIO_ONLY) {
            Text(
              text = stringResource(R.string.format_fps_suffix, itemFps),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (isRecommended) {
            AssistChip(
              onClick = onClick,
              label = { Text(stringResource(R.string.format_recommended_badge), style = MaterialTheme.typography.labelSmall) },
            )
          }
          if (audioBadgeLabel != null) {
            Surface(
              shape = PillShape,
              color = MaterialTheme.colorScheme.surfaceContainerHighest,
              tonalElevation = 0.dp,
              shadowElevation = 0.dp,
            ) {
              Text(
                text = audioBadgeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = LoadersSpacing.xs, vertical = 2.dp),
              )
            }
          }
          if (item.kind == FormatKind.VIDEO_ONLY && includeAudioWithVideo) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.MergeType,
              contentDescription = null,
              modifier = Modifier.size(14.dp),
              tint = MaterialTheme.colorScheme.tertiary,
            )
          }
        }
      },
      supportingContent = {
        Text(
          text = subtitleText,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      },
      trailingContent = {
        RadioButton(
          selected = selected,
          onClick = null,
          modifier = Modifier.clearAndSetSemantics {},
        )
      },
    )
  }
}

@Preview(showBackground = true)
@Composable
private fun FormatSelectionSheetPreview() {
  LoadersTheme {
    FormatSelectionSheetContent(
      mediaInfo = MediaInfoResult(
        sourceUrl = "https://example.org/video/1",
        extractorKey = "youtube",
        title = "Sample Documentary Clip",
        uploader = "Archive Channel",
        thumbnailUrl = null,
        durationSeconds = 245,
        formats = listOf(
          MediaFormatItem("137", "mp4", "1080p", 1080, 1920, 60, "avc1", null, 4500.0, 120_000_000L, FormatKind.VIDEO_ONLY, "1080p60"),
          MediaFormatItem("22", "mp4", "720p", 720, 1280, 30, "avc1", "mp4a", 1500.0, 48_000_000L, FormatKind.VIDEO_WITH_AUDIO, "720p"),
          MediaFormatItem("140", "m4a", "Audio", null, null, null, null, "mp4a.40.2", 128.0, 4_200_000L, FormatKind.AUDIO_ONLY, "medium", abrKbps = 128.0, asrHz = 44100, audioChannels = 2),
        ),
      ),
      defaultPreset = QualityPreset.BEST_AVAILABLE,
      preferredContainer = ContainerPreference.AUTO,
      saveDestinationLabel = "Downloads/LOADERS",
      onDismiss = {},
      onStartDownload = { _, _ -> },
    )
  }
}
