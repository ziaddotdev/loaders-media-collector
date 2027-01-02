package com.loadz.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import com.loadz.bubble.FloatingBubbleService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.core.AndroidFormatters
import com.loadz.core.StorageUsage
import com.loadz.domain.model.AudioBitratePreset
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.AudioSampleRate
import com.loadz.domain.model.ContainerPreference
import com.loadz.domain.model.FastShareCap
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SaveFolderLayout
import com.loadz.domain.model.SaveLocationMode
import com.loadz.domain.model.SubtitleMode
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTooltipIconButton
import com.loadz.ui.components.LoadersTopBar

/** Callbacks the download settings screen needs, so the screen can be rendered from a ui state alone. */
class DownloadsSettingsActions(
  val setSaveLocation: (SaveLocationMode) -> Unit = {},
  val setSaveFolderLayout: (SaveFolderLayout) -> Unit = {},
  val setFloatingBubble: (Boolean) -> Unit = {},
  val setAutoSaveToDevice: (Boolean) -> Unit = {},
  val setFastShareDownload: (Boolean) -> Unit = {},
  val setFastSharePreset: (QualityPreset) -> Unit = {},
  val setFastShareCap: (FastShareCap) -> Unit = {},
  val setDefaultQuality: (QualityPreset) -> Unit = {},
  val setPreferredContainer: (ContainerPreference) -> Unit = {},
  val setAudioOutputFormat: (AudioOutputFormat) -> Unit = {},
  val setAudioBitratePreset: (AudioBitratePreset) -> Unit = {},
  val setAudioSampleRate: (AudioSampleRate) -> Unit = {},
  val setAutoDownloadSubtitles: (Boolean) -> Unit = {},
  val setSubtitleMode: (SubtitleMode) -> Unit = {},
  val setWifiOnlyDownloads: (Boolean) -> Unit = {},
  val setConcurrentDownloads: (Int) -> Unit = {},
  val setNotificationsEnabled: (Boolean) -> Unit = {},
  val setCleanupTempFiles: (Boolean) -> Unit = {},
)

@Composable
fun DownloadsSettingsScreen(
  viewModel: SettingsViewModel,
  onNavigateBack: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  // The sizes are measured when the screen opens, not kept warm: a walk over the app's folders is
  // cheap once, and a stale number would be worse than none.
  LaunchedEffect(Unit) { viewModel.refreshStorageUsage() }

  LaunchedEffect(uiState.actionMessage) {
    uiState.actionMessage?.let {
      onShowMessage(it)
      viewModel.consumeMessage()
    }
  }

  val safPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree(),
  ) { uri ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
      }
      val display = uri.lastPathSegment?.substringAfterLast(':') ?: uri.toString()
      viewModel.setSaveLocation(SaveLocationMode.CUSTOM_SAF, uri.toString(), display)
    }
  }

  DownloadsSettingsContent(
    uiState = uiState,
    actions = remember(viewModel) {
      DownloadsSettingsActions(
        setSaveLocation = { viewModel.setSaveLocation(it) },
        setSaveFolderLayout = { viewModel.setSaveFolderLayout(it) },
        setFloatingBubble = { viewModel.setFloatingBubble(it) },
        setAutoSaveToDevice = { viewModel.setAutoSaveToDevice(it) },
        setFastShareDownload = { viewModel.setFastShareDownload(it) },
        setFastSharePreset = { viewModel.setFastSharePreset(it) },
        setFastShareCap = { viewModel.setFastShareCap(it) },
        setDefaultQuality = { viewModel.setDefaultQuality(it) },
        setPreferredContainer = { viewModel.setPreferredContainer(it) },
        setAudioOutputFormat = { viewModel.setAudioOutputFormat(it) },
        setAudioBitratePreset = { viewModel.setAudioBitratePreset(it) },
        setAudioSampleRate = { viewModel.setAudioSampleRate(it) },
        setAutoDownloadSubtitles = { viewModel.setAutoDownloadSubtitles(it) },
        setSubtitleMode = { viewModel.setSubtitleMode(it) },
        setWifiOnlyDownloads = { viewModel.setWifiOnlyDownloads(it) },
        setConcurrentDownloads = { viewModel.setConcurrentDownloads(it) },
        setNotificationsEnabled = { viewModel.setNotificationsEnabled(it) },
        setCleanupTempFiles = { viewModel.setCleanupTempFiles(it) },
      )
    },
    onNavigateBack = onNavigateBack,
    onChooseCustomFolder = { safPicker.launch(null) },
    onClearTempFiles = { viewModel.clearTemporaryFiles() },
    modifier = modifier,
  )
}

@Composable
fun DownloadsSettingsContent(
  uiState: SettingsUiState,
  actions: DownloadsSettingsActions,
  onNavigateBack: () -> Unit,
  onChooseCustomFolder: () -> Unit = {},
  onClearTempFiles: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val settings = uiState.settings
  val haptics = LocalHapticFeedback.current
  val context = LocalContext.current
  var showFolderSheet by remember { mutableStateOf(false) }
  var showBubbleGuidance by remember { mutableStateOf(false) }
  val overlayPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult(),
  ) {
    if (FloatingBubbleService.canDrawOverOtherApps(context)) {
      actions.setFloatingBubble(true)
    } else {
      actions.setFloatingBubble(false)
      showBubbleGuidance = true
    }
  }
  var showBitrateSheet by remember { mutableStateOf(false) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.settings_group_downloads),
        onNavigateBack = onNavigateBack,
      )
    },
  ) { padding ->
    LazyColumn(
      modifier = Modifier
        .widthIn(max = LoadersAdaptiveSpecs.ContentMaxWidth)
        .fillMaxSize()
        .testTag("settings_lazy_list"),
      contentPadding = padding,
    ) {
      item {
        val folderLabel = when (settings.saveLocationMode) {
          SaveLocationMode.DOWNLOADS -> stringResource(R.string.save_loc_downloads)
          SaveLocationMode.MOVIES -> stringResource(R.string.save_loc_movies)
          SaveLocationMode.CUSTOM_SAF -> settings.customSafDisplayName ?: stringResource(R.string.save_loc_custom)
        }
        SettingsPickerRow(
          titleRes = R.string.settings_save_folder_label,
          currentLabel = folderLabel,
          leadingIcon = Icons.Outlined.Folder,
          onClick = { showFolderSheet = true },
          modifier = Modifier.testTag("settings_folder_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSegmentedRow(
          titleRes = R.string.settings_save_layout_label,
          leadingIcon = Icons.Outlined.Folder,
          options = listOf(
            SaveFolderLayout.BY_TYPE to stringResource(R.string.settings_save_layout_by_type),
            SaveFolderLayout.FLAT to stringResource(R.string.settings_save_layout_flat),
          ),
          selected = settings.saveFolderLayout,
          onSelect = actions.setSaveFolderLayout,
          optionTagPrefix = "settings_save_layout",
          modifier = Modifier.testTag("settings_save_layout_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSwitchRow(
          titleRes = R.string.settings_auto_save_label,
          supportingRes = R.string.settings_auto_save_desc,
          leadingIcon = Icons.Outlined.SaveAlt,
          checked = settings.autoSaveToDevice,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setAutoSaveToDevice(it)
          },
          modifier = Modifier.testTag("settings_auto_save_switch"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSwitchRow(
          titleRes = R.string.settings_bubble_label,
          supportingRes = R.string.settings_bubble_desc,
          leadingIcon = Icons.Outlined.BubbleChart,
          checked = settings.floatingBubble,
          onChange = { wanted ->
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (!wanted) {
              actions.setFloatingBubble(false)
            } else if (FloatingBubbleService.canDrawOverOtherApps(context)) {
              actions.setFloatingBubble(true)
            } else {
              // The switch cannot be honest until the system grants drawing over other apps, so it
              // asks for the permission and decides on the way back.
              overlayPermissionLauncher.launch(
                Intent(
                  Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                  Uri.parse("package:" + context.packageName),
                ),
              )
            }
          },
          modifier = Modifier.testTag("settings_bubble_switch"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSwitchRow(
          titleRes = R.string.settings_fast_share_label,
          supportingRes = R.string.settings_fast_share_desc,
          leadingIcon = Icons.Outlined.Bolt,
          checked = settings.fastShareDownload,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setFastShareDownload(it)
          },
          modifier = Modifier.testTag("settings_fast_share_switch"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSegmentedRow(
          titleRes = R.string.settings_fast_share_quality_label,
          leadingIcon = Icons.Outlined.HighQuality,
          options = listOf(
            QualityPreset.BEST_AVAILABLE to stringResource(R.string.format_preset_best),
            QualityPreset.BEST_MP4 to stringResource(R.string.format_preset_best_mp4),
            QualityPreset.AUDIO_ONLY to stringResource(R.string.format_preset_audio),
          ),
          selected = settings.fastSharePreset,
          onSelect = actions.setFastSharePreset,
          optionTagPrefix = "settings_fast_share_quality",
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSegmentedRow(
          titleRes = R.string.settings_fast_share_cap_label,
          leadingIcon = Icons.Outlined.AspectRatio,
          options = listOf(
            FastShareCap.P1080 to "1080p",
            FastShareCap.P1440 to "1440p",
            FastShareCap.P2160 to "2160p",
            FastShareCap.NONE to stringResource(R.string.settings_fast_share_cap_none),
          ),
          selected = settings.fastShareCap,
          onSelect = actions.setFastShareCap,
          optionTagPrefix = "settings_fast_share_cap",
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSegmentedRow(
          titleRes = R.string.settings_default_quality_label,
          leadingIcon = Icons.Outlined.HighQuality,
          options = listOf(
            QualityPreset.BEST_AVAILABLE to stringResource(R.string.format_preset_best),
            QualityPreset.BEST_MP4 to stringResource(R.string.format_preset_best_mp4),
            QualityPreset.AUDIO_ONLY to stringResource(R.string.format_preset_audio),
          ),
          selected = if (settings.defaultQualityPreset == QualityPreset.MANUAL) {
            QualityPreset.BEST_AVAILABLE
          } else {
            settings.defaultQualityPreset
          },
          onSelect = actions.setDefaultQuality,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSegmentedRow(
          titleRes = R.string.settings_preferred_container_label,
          options = listOf(
            ContainerPreference.AUTO to stringResource(R.string.container_auto),
            ContainerPreference.MP4 to stringResource(R.string.container_mp4),
            ContainerPreference.WEBM to stringResource(R.string.container_webm),
          ),
          selected = settings.preferredContainer,
          onSelect = actions.setPreferredContainer,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        val audioFormatOptions = buildList {
          add(AudioOutputFormat.MP3 to stringResource(R.string.audio_format_mp3))
          add(AudioOutputFormat.M4A to stringResource(R.string.audio_format_m4a))
          if (AudioOutputFormat.OPUS in uiState.supportedAudioFormats) {
            add(AudioOutputFormat.OPUS to stringResource(R.string.audio_format_opus))
          }
        }
        SettingsSegmentedRow(
          titleRes = R.string.settings_audio_output_label,
          leadingIcon = Icons.Outlined.MusicNote,
          options = audioFormatOptions,
          selected = settings.audioOutputFormat,
          onSelect = actions.setAudioOutputFormat,
          modifier = Modifier.testTag("settings_audio_format_row"),
          optionTagPrefix = "settings_audio_format",
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        val bitrateLabel = settings.audioBitratePreset.kbps?.let { stringResource(R.string.audio_kbps_value, it) }
          ?: stringResource(R.string.audio_quality_original)
        SettingsPickerRow(
          titleRes = R.string.settings_audio_bitrate_label,
          currentLabel = bitrateLabel,
          onClick = { showBitrateSheet = true },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSegmentedRow(
          titleRes = R.string.settings_audio_sample_rate_label,
          options = listOf(
            AudioSampleRate.ORIGINAL to stringResource(R.string.audio_quality_original),
            AudioSampleRate.HZ_44100 to stringResource(R.string.audio_khz_value, "44.1"),
            AudioSampleRate.HZ_48000 to stringResource(R.string.audio_khz_value, "48"),
          ),
          selected = settings.audioSampleRate,
          onSelect = actions.setAudioSampleRate,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSwitchRow(
          titleRes = R.string.settings_auto_subtitles_label,
          supportingRes = R.string.settings_auto_subtitles_desc,
          leadingIcon = Icons.Outlined.Subtitles,
          checked = settings.autoDownloadSubtitles,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setAutoDownloadSubtitles(it)
          },
          modifier = Modifier.testTag("settings_auto_subtitles_switch"),
        )
        if (settings.autoDownloadSubtitles) {
          SettingsSegmentedRow(
            titleRes = R.string.settings_subtitle_mode_label,
            options = listOf(
              SubtitleMode.SIDE_CAR to stringResource(R.string.subtitle_mode_sidecar),
              SubtitleMode.EMBED to stringResource(R.string.subtitle_mode_embed),
            ),
            selected = settings.subtitleMode,
            onSelect = actions.setSubtitleMode,
          )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSwitchRow(
          titleRes = R.string.settings_wifi_only_downloads,
          supportingRes = R.string.settings_wifi_only_downloads_desc,
          leadingIcon = Icons.Outlined.Wifi,
          checked = settings.wifiOnlyDownloads,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setWifiOnlyDownloads(it)
          },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        val decreaseLabel = stringResource(R.string.settings_concurrent_decrease)
        val increaseLabel = stringResource(R.string.settings_concurrent_increase)
        val concurrentStateText = pluralStringResource(
          R.plurals.settings_concurrent_state,
          settings.concurrentDownloads,
          settings.concurrentDownloads,
        )
        ListItem(
          headlineContent = { Text(stringResource(R.string.settings_concurrent_downloads)) },
          colors = transparentSettingsListItemColors(),
          trailingContent = {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.semantics { stateDescription = concurrentStateText },
            ) {
              LoadersTooltipIconButton(
                tooltipText = decreaseLabel,
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  actions.setConcurrentDownloads((settings.concurrentDownloads - 1).coerceAtLeast(1))
                },
                enabled = settings.concurrentDownloads > 1,
              ) {
                Icon(Icons.Outlined.Remove, contentDescription = decreaseLabel)
              }
              Text(
                text = settings.concurrentDownloads.toString(),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = LoadersSpacing.xs),
              )
              LoadersTooltipIconButton(
                tooltipText = increaseLabel,
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  actions.setConcurrentDownloads((settings.concurrentDownloads + 1).coerceAtMost(4))
                },
                enabled = settings.concurrentDownloads < 4,
              ) {
                Icon(Icons.Outlined.Add, contentDescription = increaseLabel)
              }
            }
          },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSwitchRow(
          titleRes = R.string.settings_notifications_enabled,
          supportingRes = R.string.settings_notifications_desc,
          leadingIcon = Icons.Outlined.Notifications,
          checked = settings.notificationsEnabled,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setNotificationsEnabled(it)
          },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSwitchRow(
          titleRes = R.string.settings_cleanup_temp,
          supportingRes = R.string.settings_cleanup_temp_desc,
          checked = settings.cleanupTempFiles,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setCleanupTempFiles(it)
          },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        StorageUsageRow(
          usage = uiState.storageUsage,
          onClear = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClearTempFiles()
          },
          modifier = Modifier.testTag("settings_storage_row"),
        )
      }
    }
  }

  if (showFolderSheet) {
    SettingsChoiceSheet(
      title = stringResource(R.string.settings_save_folder_label),
      options = listOf(
        SaveLocationMode.DOWNLOADS to stringResource(R.string.save_loc_downloads),
        SaveLocationMode.MOVIES to stringResource(R.string.save_loc_movies),
      ),
      selected = settings.saveLocationMode,
      onSelect = { actions.setSaveLocation(it) },
      onDismiss = { showFolderSheet = false },
      footerActionLabel = stringResource(R.string.settings_choose_custom_folder),
      onFooterAction = onChooseCustomFolder,
    )
  }

  if (showBubbleGuidance) {
    AlertDialog(
      onDismissRequest = { showBubbleGuidance = false },
      title = { Text(stringResource(R.string.settings_bubble_blocked_title)) },
      text = { Text(stringResource(R.string.settings_bubble_blocked_body)) },
      confirmButton = {
        TextButton(onClick = { showBubbleGuidance = false }) {
          Text(stringResource(R.string.settings_bubble_blocked_ok))
        }
      },
      modifier = Modifier.testTag("settings_bubble_blocked_dialog"),
    )
  }

  if (showBitrateSheet) {
    SettingsChoiceSheet(
      title = stringResource(R.string.settings_audio_bitrate_label),
      options = AudioBitratePreset.entries.map { preset ->
        preset to (preset.kbps?.let { stringResource(R.string.audio_kbps_value, it) }
          ?: stringResource(R.string.audio_quality_original))
      },
      selected = settings.audioBitratePreset,
      onSelect = actions.setAudioBitratePreset,
      onDismiss = { showBitrateSheet = false },
    )
  }
}


/** What the app is using, with the one button that can give part of it back. */
@Composable
private fun StorageUsageRow(
  usage: StorageUsage?,
  onClear: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  ListItem(
    modifier = modifier,
    leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null) },
    headlineContent = { Text(stringResource(R.string.settings_storage_title)) },
    supportingContent = {
      Text(
        if (usage == null) {
          stringResource(R.string.settings_storage_measuring)
        } else {
          stringResource(
            R.string.settings_storage_summary,
            AndroidFormatters.formatBytes(context, usage.appDataBytes),
            AndroidFormatters.formatBytes(context, usage.cacheBytes),
            AndroidFormatters.formatBytes(context, usage.engineBytes),
          )
        },
      )
    },
    trailingContent = {
      TextButton(
        onClick = onClear,
        enabled = (usage?.temporaryBytes ?: 0L) > 0L,
      ) {
        Text(stringResource(R.string.settings_storage_clear))
      }
    },
  )
}
