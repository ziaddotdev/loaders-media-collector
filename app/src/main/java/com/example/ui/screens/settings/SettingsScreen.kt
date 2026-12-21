package com.example.ui.screens.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.browser.domain.BrowserUrlPolicy
import com.example.core.AppLicenseInfo
import com.example.core.Formatters
import com.example.domain.model.AudioBitratePreset
import com.example.domain.model.AudioOutputFormat
import com.example.domain.model.AudioSampleRate
import com.example.domain.model.BrowserHomePageMode
import com.example.domain.model.ContainerPreference
import com.example.domain.model.ExternalLinkPolicy
import com.example.domain.model.LanguagePreference
import com.example.domain.model.QualityPreset
import com.example.domain.model.SaveLocationMode
import com.example.domain.model.SearchEngineOption
import com.example.domain.model.ThemeMode
import com.example.domain.updates.UpdatePhase
import com.example.ui.components.AppLicenseDialog
import com.example.ui.components.LoadersAdaptiveSpecs
import com.example.ui.components.LoadersExpressiveProgressBar
import com.example.ui.components.LoadersSectionHeader
import com.example.ui.components.LoadersSelectableOptionRow
import com.example.ui.components.LoadersSwitchListRow
import com.example.ui.components.LoadersTooltipIconButton
import com.example.ui.components.LoadersTopBar
import com.example.ui.components.loadersExpandEnter
import com.example.ui.components.loadersShrinkExit
import com.example.ui.components.rememberReduceMotion
import com.example.ui.theme.LoadersTheme
import com.example.ui.theme.LocalIsDarkTheme

@Composable
fun SettingsScreen(
  viewModel: SettingsViewModel,
  onNavigateToLicenses: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
  onNavigateToDiagnostics: () -> Unit = {},
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current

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

  SettingsScreenContent(
    uiState = uiState,
    onSetTheme = viewModel::setThemeMode,
    onSetLanguage = viewModel::setLanguage,
    onSetSaveLocation = viewModel::setSaveLocation,
    onPickCustomFolder = { safPicker.launch(null) },
    onSetDefaultQuality = viewModel::setDefaultQuality,
    onSetPreferredContainer = viewModel::setPreferredContainer,
    onSetWifiOnlyDownloads = viewModel::setWifiOnlyDownloads,
    onSetConcurrentDownloads = viewModel::setConcurrentDownloads,
    onSetNotifications = viewModel::setNotificationsEnabled,
    onSetCleanupTemp = viewModel::setCleanupTempFiles,
    onSetWifiOnlyUpdates = viewModel::setWifiOnlyUpdates,
    onSetAutoCheckUpdates = viewModel::setAutoCheckUpdates,
    onPrimaryUpdateAction = viewModel::onPrimaryUpdateAction,
    onConfirmRollback = viewModel::confirmRollbackLastUpdate,
    onDismissAutoRollbackNotice = viewModel::dismissAutoRollbackNotice,
    onNavigateToLicenses = onNavigateToLicenses,
    onNavigateToDiagnostics = onNavigateToDiagnostics,
    onAcceptAppLicense = viewModel::acceptAppLicense,
    onShowMessage = onShowMessage,
    onSetAudioOutputFormat = viewModel::setAudioOutputFormat,
    onSetAudioBitratePreset = viewModel::setAudioBitratePreset,
    onSetAudioSampleRate = viewModel::setAudioSampleRate,
    onSetAutoSaveToDevice = viewModel::setAutoSaveToDevice,
    onSetBrowserSearchEngine = viewModel::setBrowserSearchEngine,
    onSetBrowserHomePage = viewModel::setBrowserHomePage,
    onSetBrowserJavaScript = viewModel::setBrowserJavaScriptEnabled,
    onSetBrowserCookies = viewModel::setBrowserCookiesEnabled,
    onSetBrowserSafeBrowsing = viewModel::setBrowserSafeBrowsingEnabled,
    onSetBrowserExternalLinks = viewModel::setBrowserExternalLinkPolicy,
    onClearBrowserHistory = viewModel::clearBrowserHistory,
    onClearBrowserSiteData = viewModel::clearBrowserSiteData,
    modifier = modifier,
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreenContent(
  uiState: SettingsUiState,
  onSetTheme: (ThemeMode) -> Unit,
  onSetLanguage: (LanguagePreference) -> Unit,
  onSetSaveLocation: (SaveLocationMode) -> Unit,
  onPickCustomFolder: () -> Unit,
  onSetDefaultQuality: (QualityPreset) -> Unit,
  onSetPreferredContainer: (ContainerPreference) -> Unit,
  onSetWifiOnlyDownloads: (Boolean) -> Unit,
  onSetConcurrentDownloads: (Int) -> Unit,
  onSetNotifications: (Boolean) -> Unit,
  onSetCleanupTemp: (Boolean) -> Unit,
  onSetWifiOnlyUpdates: (Boolean) -> Unit,
  onSetAutoCheckUpdates: (Boolean) -> Unit,
  onPrimaryUpdateAction: () -> Unit,
  onConfirmRollback: () -> Unit,
  onDismissAutoRollbackNotice: () -> Unit,
  onNavigateToLicenses: () -> Unit,
  modifier: Modifier = Modifier,
  onNavigateToDiagnostics: () -> Unit = {},
  onAcceptAppLicense: () -> Unit = {},
  onShowMessage: (String) -> Unit = {},
  onSetAudioOutputFormat: (AudioOutputFormat) -> Unit = {},
  onSetAutoSaveToDevice: (Boolean) -> Unit = {},
  onSetAudioBitratePreset: (AudioBitratePreset) -> Unit = {},
  onSetAudioSampleRate: (AudioSampleRate) -> Unit = {},
  onSetBrowserSearchEngine: (SearchEngineOption) -> Unit = {},
  onSetBrowserHomePage: (BrowserHomePageMode, String?) -> Unit = { _, _ -> },
  onSetBrowserJavaScript: (Boolean) -> Unit = {},
  onSetBrowserCookies: (Boolean) -> Unit = {},
  onSetBrowserSafeBrowsing: (Boolean) -> Unit = {},
  onSetBrowserExternalLinks: (ExternalLinkPolicy) -> Unit = {},
  onClearBrowserHistory: () -> Unit = {},
  onClearBrowserSiteData: () -> Unit = {},
) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val reduceMotion = rememberReduceMotion()
  val isDark = LocalIsDarkTheme.current

  var showThemeDialog by remember { mutableStateOf(false) }
  var showLanguageDialog by remember { mutableStateOf(false) }
  var showFolderDialog by remember { mutableStateOf(false) }
  var showQualityDialog by remember { mutableStateOf(false) }
  var showContainerDialog by remember { mutableStateOf(false) }
  var showAppLicenseDialog by remember { mutableStateOf(false) }
  var showPrivacyDialog by remember { mutableStateOf(false) }
  var showRollbackDialog by remember { mutableStateOf(false) }
  var showSearchEngineDialog by remember { mutableStateOf(false) }
  var showBrowserHomeDialog by remember { mutableStateOf(false) }
  var showExternalLinksDialog by remember { mutableStateOf(false) }
  var showClearHistoryDialog by remember { mutableStateOf(false) }
  var showClearSiteDataDialog by remember { mutableStateOf(false) }

  val settings = uiState.settings
  val updates = uiState.updates

  val chipColors = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.secondary,
    selectedLabelColor = MaterialTheme.colorScheme.onSecondary,
  )

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    LoadersTopBar(title = stringResource(R.string.settings_title))

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
      modifier = Modifier
        .widthIn(max = LoadersAdaptiveSpecs.ContentMaxWidth)
        .fillMaxSize()
        .testTag("settings_lazy_list"),
      contentPadding = PaddingValues(
        start = 16.dp,
        top = 12.dp,
        end = 16.dp,
        bottom = 24.dp + navBarBottom,
      ),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Appearance & Language
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_appearance))
        ExpressiveSettingsCard {
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_theme_label)) },
            supportingContent = {
              Text(
                when (settings.themeMode) {
                  ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                  ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                  ThemeMode.DARK -> stringResource(R.string.theme_dark)
                },
              )
            },
            leadingContent = { Icon(Icons.Default.DarkMode, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable { showThemeDialog = true }
              .testTag("settings_theme_row"),
          )
          CardRowDivider()
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_language_label)) },
            supportingContent = {
              Text(
                when (settings.language) {
                  LanguagePreference.SYSTEM -> stringResource(R.string.lang_system)
                  LanguagePreference.ARABIC -> stringResource(R.string.lang_arabic)
                  LanguagePreference.ENGLISH -> stringResource(R.string.lang_english)
                },
              )
            },
            leadingContent = { Icon(Icons.Default.Language, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable { showLanguageDialog = true }
              .testTag("settings_language_row"),
          )
        }
      }

      // Downloads & Save Folder
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_downloads))
        ExpressiveSettingsCard {
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_save_folder_label)) },
            supportingContent = {
              Text(
                when (settings.saveLocationMode) {
                  SaveLocationMode.DOWNLOADS -> stringResource(R.string.save_loc_downloads)
                  SaveLocationMode.MOVIES -> stringResource(R.string.save_loc_movies)
                  SaveLocationMode.CUSTOM_SAF -> settings.customSafDisplayName
                    ?: stringResource(R.string.save_loc_custom)
                },
              )
            },
            leadingContent = { Icon(Icons.Default.Folder, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable { showFolderDialog = true }
              .testTag("settings_folder_row"),
          )
          CardRowDivider()
          LoadersSwitchListRow(
            headline = stringResource(R.string.settings_auto_save_label),
            supportingText = stringResource(R.string.settings_auto_save_desc),
            leadingIcon = Icons.Default.SaveAlt,
            checked = settings.autoSaveToDevice,
            onCheckedChange = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSetAutoSaveToDevice(it)
            },
            modifier = Modifier.testTag("settings_auto_save_switch"),
          )
        }
      }

      // Quality, Container & Audio Output Format
      item {
        ExpressiveSettingsCard {
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_default_quality_label)) },
            supportingContent = {
              Text(
                when (settings.defaultQualityPreset) {
                  QualityPreset.BEST_AVAILABLE, QualityPreset.MANUAL ->
                    stringResource(R.string.format_preset_best)
                  QualityPreset.BEST_MP4 -> stringResource(R.string.format_preset_best_mp4)
                  QualityPreset.AUDIO_ONLY -> stringResource(R.string.format_preset_audio)
                },
              )
            },
            leadingContent = { Icon(Icons.Default.HighQuality, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable { showQualityDialog = true },
          )
          CardRowDivider()
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_preferred_container_label)) },
            supportingContent = {
              Text(
                when (settings.preferredContainer) {
                  ContainerPreference.AUTO -> stringResource(R.string.container_auto)
                  ContainerPreference.MP4 -> stringResource(R.string.container_mp4)
                  ContainerPreference.WEBM -> stringResource(R.string.container_webm)
                },
              )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable { showContainerDialog = true },
          )
          CardRowDivider()
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = stringResource(R.string.settings_audio_output_label),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              FilterChip(
                selected = settings.audioOutputFormat == AudioOutputFormat.MP3,
                onClick = { onSetAudioOutputFormat(AudioOutputFormat.MP3) },
                shape = RoundedCornerShape(50),
                colors = chipColors,
                label = { Text(stringResource(R.string.audio_format_mp3)) },
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("settings_audio_format_mp3"),
              )
              FilterChip(
                selected = settings.audioOutputFormat == AudioOutputFormat.M4A,
                onClick = { onSetAudioOutputFormat(AudioOutputFormat.M4A) },
                shape = RoundedCornerShape(50),
                colors = chipColors,
                label = { Text(stringResource(R.string.audio_format_m4a)) },
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("settings_audio_format_m4a"),
              )
              if (AudioOutputFormat.OPUS in uiState.supportedAudioFormats) {
                FilterChip(
                  selected = settings.audioOutputFormat == AudioOutputFormat.OPUS,
                  onClick = { onSetAudioOutputFormat(AudioOutputFormat.OPUS) },
                  shape = RoundedCornerShape(50),
                  colors = chipColors,
                  label = { Text(stringResource(R.string.audio_format_opus)) },
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("settings_audio_format_opus"),
                )
              }
            }

            Text(
              text = stringResource(R.string.settings_audio_bitrate_label),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              AudioBitratePreset.entries.forEach { preset ->
                val label = preset.kbps?.let { stringResource(R.string.audio_kbps_value, it) }
                  ?: stringResource(R.string.audio_quality_original)
                FilterChip(
                  selected = settings.audioBitratePreset == preset,
                  onClick = { onSetAudioBitratePreset(preset) },
                  shape = RoundedCornerShape(50),
                  colors = chipColors,
                  label = { Text(label) },
                  modifier = Modifier.heightIn(min = 48.dp),
                )
              }
            }

            Text(
              text = stringResource(R.string.settings_audio_sample_rate_label),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              AudioSampleRate.entries.forEach { rate ->
                val label = when (rate) {
                  AudioSampleRate.ORIGINAL -> stringResource(R.string.audio_quality_original)
                  AudioSampleRate.HZ_44100 -> stringResource(R.string.audio_khz_value, "44.1")
                  AudioSampleRate.HZ_48000 -> stringResource(R.string.audio_khz_value, "48")
                }
                FilterChip(
                  selected = settings.audioSampleRate == rate,
                  onClick = { onSetAudioSampleRate(rate) },
                  shape = RoundedCornerShape(50),
                  colors = chipColors,
                  label = { Text(label) },
                  modifier = Modifier.heightIn(min = 48.dp),
                )
              }
            }
          }
        }
      }

      // Network, Concurrency & Notifications
      item {
        ExpressiveSettingsCard {
          LoadersSwitchListRow(
            headline = stringResource(R.string.settings_wifi_only_downloads),
            supportingText = stringResource(R.string.settings_wifi_only_downloads_desc),
            leadingIcon = Icons.Default.Wifi,
            checked = settings.wifiOnlyDownloads,
            onCheckedChange = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSetWifiOnlyDownloads(it)
            },
          )
          CardRowDivider()
          val decreaseLabel = stringResource(R.string.settings_concurrent_decrease)
          val increaseLabel = stringResource(R.string.settings_concurrent_increase)
          val concurrentStateText = stringResource(
            R.string.settings_concurrent_state,
            settings.concurrentDownloads,
          )
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_concurrent_downloads)) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            trailingContent = {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics { stateDescription = concurrentStateText },
              ) {
                LoadersTooltipIconButton(
                  tooltipText = decreaseLabel,
                  onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSetConcurrentDownloads((settings.concurrentDownloads - 1).coerceAtLeast(1))
                  },
                  enabled = settings.concurrentDownloads > 1,
                ) {
                  Icon(Icons.Default.Remove, contentDescription = decreaseLabel)
                }
                Text(
                  text = settings.concurrentDownloads.toString(),
                  style = MaterialTheme.typography.titleMedium,
                  modifier = Modifier.padding(horizontal = 8.dp),
                )
                LoadersTooltipIconButton(
                  tooltipText = increaseLabel,
                  onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSetConcurrentDownloads((settings.concurrentDownloads + 1).coerceAtMost(4))
                  },
                  enabled = settings.concurrentDownloads < 4,
                ) {
                  Icon(Icons.Default.Add, contentDescription = increaseLabel)
                }
              }
            },
          )
          CardRowDivider()
          LoadersSwitchListRow(
            headline = stringResource(R.string.settings_notifications_enabled),
            supportingText = stringResource(R.string.settings_notifications_desc),
            leadingIcon = Icons.Default.Notifications,
            checked = settings.notificationsEnabled,
            onCheckedChange = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSetNotifications(it)
            },
          )
          CardRowDivider()
          LoadersSwitchListRow(
            headline = stringResource(R.string.settings_cleanup_temp),
            supportingText = stringResource(R.string.settings_cleanup_temp_desc),
            checked = settings.cleanupTempFiles,
            onCheckedChange = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSetCleanupTemp(it)
            },
          )
        }
      }

      // Simplified Updates Section
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_engines))
        ExpressiveSettingsCard {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            AnimatedVisibility(
              visible = updates.autoRollbackNotice,
              enter = loadersExpandEnter(reduceMotion),
              exit = loadersShrinkExit(reduceMotion),
            ) {
              Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("settings_auto_rollback_notice"),
              ) {
                Row(
                  modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text = stringResource(R.string.updates_auto_rollback_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                  )
                  val closeLabel = stringResource(R.string.format_close)
                  LoadersTooltipIconButton(
                    tooltipText = closeLabel,
                    onClick = onDismissAutoRollbackNotice,
                    modifier = Modifier.size(48.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Default.Close,
                      contentDescription = closeLabel,
                      tint = MaterialTheme.colorScheme.onSecondaryContainer,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }

            val statusIcon = when (updates.status) {
              SimpleUpdateStatus.UPDATE_AVAILABLE -> Icons.Default.SystemUpdate
              SimpleUpdateStatus.UNAVAILABLE -> Icons.Default.CloudOff
              SimpleUpdateStatus.CHECKING, SimpleUpdateStatus.UPDATING -> Icons.Default.Refresh
              SimpleUpdateStatus.UP_TO_DATE -> Icons.Default.CheckCircle
            }
            val statusTint = when (updates.status) {
              SimpleUpdateStatus.UPDATE_AVAILABLE -> if (isDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
              SimpleUpdateStatus.UNAVAILABLE -> MaterialTheme.colorScheme.onSurfaceVariant
              SimpleUpdateStatus.CHECKING, SimpleUpdateStatus.UPDATING -> MaterialTheme.colorScheme.onSurface
              SimpleUpdateStatus.UP_TO_DATE -> MaterialTheme.colorScheme.tertiary
            }
            val statusText = when (updates.status) {
              SimpleUpdateStatus.CHECKING -> stringResource(R.string.settings_update_checking)
              SimpleUpdateStatus.UPDATING -> stringResource(R.string.settings_update_updating)
              SimpleUpdateStatus.UPDATE_AVAILABLE -> {
                val ver = updates.latestVersion.orEmpty()
                val sizeText = updates.updateSizeBytes?.takeIf { it > 0L }
                  ?.let { Formatters.formatBytes(context, it) }
                if (sizeText != null) {
                  stringResource(R.string.settings_update_status_available_size, ver, sizeText)
                } else {
                  stringResource(R.string.settings_update_status_available, ver)
                }
              }
              SimpleUpdateStatus.UNAVAILABLE -> stringResource(R.string.settings_update_status_unavailable)
              SimpleUpdateStatus.UP_TO_DATE -> stringResource(R.string.settings_update_status_up_to_date)
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.testTag("settings_update_status_text"),
            ) {
              Icon(
                imageVector = statusIcon,
                contentDescription = null,
                tint = statusTint,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = statusText,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }

            AnimatedVisibility(
              visible = updates.status == SimpleUpdateStatus.UPDATING,
              enter = loadersExpandEnter(reduceMotion),
              exit = loadersShrinkExit(reduceMotion),
            ) {
              val progress = updates.progress
              Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("settings_update_progress_section"),
              ) {
                val pct = progress.percent
                val fraction = if (progress.phase == UpdatePhase.DOWNLOADING && pct != null) {
                  (pct / 100f).coerceIn(0f, 1f)
                } else {
                  null
                }
                val progressDesc = fraction?.let { "${(it * 100).toInt()}%" }
                  ?: stringResource(R.string.progress_indeterminate_label)
                LoadersExpressiveProgressBar(
                  progress = fraction,
                  isActive = true,
                  reduceMotion = reduceMotion,
                  progressDescription = progressDesc,
                )

                val dlBytesText = Formatters.formatBytes(context, progress.bytesDownloaded)
                val speedText = if (progress.speedBytesPerSecond > 0L) {
                  Formatters.formatSpeed(context, progress.speedBytesPerSecond)
                } else {
                  "…"
                }
                val phaseLabel = when (progress.phase) {
                  UpdatePhase.VERIFYING -> stringResource(R.string.update_phase_verifying)
                  UpdatePhase.INSTALLING -> stringResource(R.string.update_phase_installing)
                  UpdatePhase.DOWNLOADING, UpdatePhase.IDLE -> {
                    val total = progress.totalBytes
                    if (pct != null && total != null && total > 0L) {
                      stringResource(
                        R.string.update_phase_downloading,
                        pct,
                        dlBytesText,
                        Formatters.formatBytes(context, total),
                        speedText,
                      )
                    } else {
                      stringResource(R.string.update_phase_downloading_unknown, dlBytesText, speedText)
                    }
                  }
                }
                Text(
                  text = phaseLabel,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.testTag("settings_update_progress_label"),
                )
              }
            }

            val isBusy = updates.status == SimpleUpdateStatus.CHECKING ||
              updates.status == SimpleUpdateStatus.UPDATING
            val buttonLabel = when (updates.status) {
              SimpleUpdateStatus.CHECKING -> stringResource(R.string.settings_update_checking)
              SimpleUpdateStatus.UPDATING -> stringResource(R.string.settings_update_updating)
              SimpleUpdateStatus.UPDATE_AVAILABLE -> {
                val sizeText = updates.updateSizeBytes?.takeIf { it > 0L }
                  ?.let { Formatters.formatBytes(context, it) }
                if (sizeText != null) {
                  stringResource(R.string.settings_update_now_with_size, sizeText)
                } else {
                  stringResource(R.string.settings_update_now)
                }
              }
              else -> stringResource(R.string.settings_check_updates_now)
            }

            val useYellowButton = updates.status == SimpleUpdateStatus.UPDATE_AVAILABLE || isDark
            Button(
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onPrimaryUpdateAction()
              },
              enabled = !isBusy,
              shape = RoundedCornerShape(50),
              contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
              colors = ButtonDefaults.buttonColors(
                containerColor = if (useYellowButton) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                contentColor = if (useYellowButton) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onPrimary,
              ),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("settings_primary_update_button"),
            ) {
              if (isBusy) {
                CircularProgressIndicator(
                  modifier = Modifier.size(18.dp),
                  strokeWidth = 2.dp,
                  color = if (useYellowButton) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onPrimary,
                )
              } else {
                Icon(
                  imageVector = if (updates.status == SimpleUpdateStatus.UPDATE_AVAILABLE) {
                    Icons.Default.SystemUpdate
                  } else {
                    Icons.Default.Refresh
                  },
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              }
              Spacer(Modifier.width(8.dp))
              Text(text = buttonLabel, fontWeight = FontWeight.SemiBold)
            }

            if (updates.canRollback) {
              OutlinedButton(
                onClick = { showRollbackDialog = true },
                enabled = !isBusy,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 48.dp)
                  .testTag("settings_rollback_button"),
              ) {
                Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.settings_rollback_action))
              }
            }
          }

          CardRowDivider()

          LoadersSwitchListRow(
            headline = stringResource(R.string.settings_auto_check_updates),
            checked = settings.autoCheckUpdates,
            onCheckedChange = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSetAutoCheckUpdates(it)
            },
            modifier = Modifier.testTag("settings_auto_check_updates"),
          )
          CardRowDivider()

          LoadersSwitchListRow(
            headline = stringResource(R.string.settings_wifi_only_updates),
            checked = settings.wifiOnlyUpdates,
            enabled = settings.autoCheckUpdates,
            onCheckedChange = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSetWifiOnlyUpdates(it)
            },
            modifier = Modifier.testTag("settings_wifi_only_updates"),
          )
        }
      }

      // Browser Settings Section
      item {
        LoadersSectionHeader(
          title = stringResource(R.string.settings_section_browser),
          modifier = Modifier.testTag("settings_section_browser"),
        )
        ExpressiveSettingsCard {
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_browser_search_engine)) },
            supportingContent = { Text(settings.browser.searchEngine.displayName) },
            leadingContent = { Icon(Icons.Default.Search, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable { showSearchEngineDialog = true }
              .testTag("settings_browser_search_engine_row"),
          )
          CardRowDivider()
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_browser_home_page)) },
            supportingContent = {
              Text(
                if (settings.browser.homePageMode == BrowserHomePageMode.CUSTOM_URL &&
                  !settings.browser.customHomeUrl.isNullOrBlank()
                ) {
                  settings.browser.customHomeUrl
                } else {
                  stringResource(R.string.settings_browser_home_internal)
                },
              )
            },
            leadingContent = { Icon(Icons.Default.Home, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable { showBrowserHomeDialog = true }
              .testTag("settings_browser_home_page_row"),
          )
          CardRowDivider()
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_browser_external_links)) },
            supportingContent = {
              Text(
                when (settings.browser.externalLinkPolicy) {
                  ExternalLinkPolicy.ASK -> stringResource(R.string.settings_browser_external_ask)
                  ExternalLinkPolicy.BLOCK -> stringResource(R.string.settings_browser_external_block)
                },
              )
            },
            leadingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable { showExternalLinksDialog = true }
              .testTag("settings_browser_external_links_row"),
          )
          CardRowDivider()
          LoadersSwitchListRow(
            headline = stringResource(R.string.settings_browser_js),
            supportingText = stringResource(R.string.settings_browser_js_desc),
            leadingIcon = Icons.Default.Code,
            checked = settings.browser.javaScriptEnabled,
            onCheckedChange = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSetBrowserJavaScript(it)
            },
            modifier = Modifier.testTag("settings_browser_js_switch"),
          )
          CardRowDivider()
          LoadersSwitchListRow(
            headline = stringResource(R.string.settings_browser_cookies),
            supportingText = stringResource(R.string.settings_browser_cookies_desc),
            leadingIcon = Icons.Default.Cookie,
            checked = settings.browser.cookiesEnabled,
            onCheckedChange = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSetBrowserCookies(it)
            },
            modifier = Modifier.testTag("settings_browser_cookies_switch"),
          )
          CardRowDivider()
          LoadersSwitchListRow(
            headline = stringResource(R.string.settings_browser_safe_browsing),
            supportingText = stringResource(R.string.settings_browser_safe_browsing_desc),
            leadingIcon = Icons.Default.Shield,
            checked = settings.browser.safeBrowsingEnabled,
            onCheckedChange = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSetBrowserSafeBrowsing(it)
            },
            modifier = Modifier.testTag("settings_browser_safe_browsing_switch"),
          )
          CardRowDivider()
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_browser_clear_history)) },
            leadingContent = { Icon(Icons.Default.History, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable { showClearHistoryDialog = true }
              .testTag("settings_browser_clear_history_row"),
          )
          CardRowDivider()
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_browser_clear_site_data)) },
            supportingContent = { Text(stringResource(R.string.settings_browser_clear_site_data_desc)) },
            leadingContent = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable { showClearSiteDataDialog = true }
              .testTag("settings_browser_clear_site_data_row"),
          )
        }
      }

      // About, License & Repository
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_about))
        val repoOpenFailedMsg = stringResource(R.string.settings_app_repo_open_failed)
        ExpressiveSettingsCard {
          ListItem(
            headlineContent = { Text(stringResource(R.string.diagnostics_entry_title)) },
            supportingContent = { Text(stringResource(R.string.diagnostics_entry_desc)) },
            leadingContent = { Icon(Icons.Default.BugReport, contentDescription = null) },
            trailingContent = {
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable(onClick = onNavigateToDiagnostics)
              .testTag("settings_diagnostics_row"),
          )
          CardRowDivider()
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_app_license_title)) },
            supportingContent = {
              Text(
                stringResource(
                  if (settings.appLicenseAccepted) {
                    R.string.settings_app_license_accepted_desc
                  } else {
                    R.string.settings_app_license_pending_desc
                  },
                ),
              )
            },
            leadingContent = { Icon(Icons.Default.VerifiedUser, contentDescription = null) },
            trailingContent = {
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable { showAppLicenseDialog = true }
              .testTag("settings_app_license_row"),
          )
          CardRowDivider()
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_app_repo_title)) },
            supportingContent = { Text(AppLicenseInfo.REPO_URL) },
            leadingContent = { Icon(Icons.Default.Code, contentDescription = null) },
            trailingContent = {
              Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable {
                if (!AppLicenseInfo.openSafeExternalUrl(context, AppLicenseInfo.REPO_URL)) {
                  onShowMessage(repoOpenFailedMsg)
                }
              }
              .testTag("settings_app_repo_row"),
          )
          CardRowDivider()
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_licenses_title)) },
            supportingContent = { Text(stringResource(R.string.settings_licenses_desc)) },
            leadingContent = { Icon(Icons.Default.Description, contentDescription = null) },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable(onClick = onNavigateToLicenses)
              .testTag("settings_licenses_row"),
          )
          CardRowDivider()
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_privacy_title)) },
            leadingContent = { Icon(Icons.Default.PrivacyTip, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
              .clickable { showPrivacyDialog = true }
              .testTag("settings_privacy_row"),
          )
        }
      }

      // Crafted with love footer
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
          contentAlignment = Alignment.Center,
        ) {
          Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Default.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = stringResource(R.string.settings_crafted_by),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }

  if (showRollbackDialog) {
    AlertDialog(
      onDismissRequest = { showRollbackDialog = false },
      title = { Text(stringResource(R.string.settings_rollback_dialog_title)) },
      text = { Text(stringResource(R.string.settings_rollback_dialog_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            showRollbackDialog = false
            onConfirmRollback()
          },
          modifier = Modifier.testTag("confirm_rollback_button"),
        ) {
          Text(stringResource(R.string.dialog_confirm))
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showRollbackDialog = false },
          modifier = Modifier.testTag("cancel_rollback_button"),
        ) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }

  if (showThemeDialog) {
    ChoiceDialog(
      title = stringResource(R.string.settings_theme_label),
      options = listOf(
        ThemeMode.SYSTEM to stringResource(R.string.theme_system),
        ThemeMode.LIGHT to stringResource(R.string.theme_light),
        ThemeMode.DARK to stringResource(R.string.theme_dark),
      ),
      selected = settings.themeMode,
      onSelect = {
        onSetTheme(it)
        showThemeDialog = false
      },
      onDismiss = { showThemeDialog = false },
    )
  }

  if (showLanguageDialog) {
    ChoiceDialog(
      title = stringResource(R.string.settings_language_label),
      options = listOf(
        LanguagePreference.SYSTEM to stringResource(R.string.lang_system),
        LanguagePreference.ARABIC to stringResource(R.string.lang_arabic),
        LanguagePreference.ENGLISH to stringResource(R.string.lang_english),
      ),
      selected = settings.language,
      onSelect = {
        onSetLanguage(it)
        showLanguageDialog = false
      },
      onDismiss = { showLanguageDialog = false },
    )
  }

  if (showFolderDialog) {
    AlertDialog(
      onDismissRequest = { showFolderDialog = false },
      title = { Text(stringResource(R.string.settings_save_folder_label)) },
      text = {
        Column {
          listOf(
            SaveLocationMode.DOWNLOADS to stringResource(R.string.save_loc_downloads),
            SaveLocationMode.MOVIES to stringResource(R.string.save_loc_movies),
          ).forEach { (mode, label) ->
            LoadersSelectableOptionRow(
              label = label,
              selected = settings.saveLocationMode == mode,
              onClick = {
                onSetSaveLocation(mode)
                showFolderDialog = false
              },
            )
          }
          TextButton(
            onClick = {
              showFolderDialog = false
              onPickCustomFolder()
            },
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text(stringResource(R.string.settings_choose_custom_folder))
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = { showFolderDialog = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.format_close))
        }
      },
    )
  }

  if (showQualityDialog) {
    ChoiceDialog(
      title = stringResource(R.string.settings_default_quality_label),
      options = listOf(
        QualityPreset.BEST_AVAILABLE to stringResource(R.string.format_preset_best),
        QualityPreset.BEST_MP4 to stringResource(R.string.format_preset_best_mp4),
        QualityPreset.AUDIO_ONLY to stringResource(R.string.format_preset_audio),
      ),
      selected = settings.defaultQualityPreset,
      onSelect = {
        onSetDefaultQuality(it)
        showQualityDialog = false
      },
      onDismiss = { showQualityDialog = false },
    )
  }

  if (showContainerDialog) {
    ChoiceDialog(
      title = stringResource(R.string.settings_preferred_container_label),
      options = listOf(
        ContainerPreference.AUTO to stringResource(R.string.container_auto),
        ContainerPreference.MP4 to stringResource(R.string.container_mp4),
        ContainerPreference.WEBM to stringResource(R.string.container_webm),
      ),
      selected = settings.preferredContainer,
      onSelect = {
        onSetPreferredContainer(it)
        showContainerDialog = false
      },
      onDismiss = { showContainerDialog = false },
    )
  }

  if (showAppLicenseDialog) {
    AppLicenseDialog(
      isMandatoryApproval = false,
      isAccepted = settings.appLicenseAccepted,
      initialLanguage = settings.language,
      onAccept = {
        onAcceptAppLicense()
        showAppLicenseDialog = false
      },
      onDeclineOrClose = { showAppLicenseDialog = false },
    )
  }

  if (showPrivacyDialog) {
    AlertDialog(
      onDismissRequest = { showPrivacyDialog = false },
      title = { Text(stringResource(R.string.settings_privacy_title)) },
      text = { Text(stringResource(R.string.settings_privacy_body)) },
      confirmButton = {
        TextButton(onClick = { showPrivacyDialog = false }) {
          Text(stringResource(R.string.format_close))
        }
      },
    )
  }

  if (showSearchEngineDialog) {
    ChoiceDialog(
      title = stringResource(R.string.settings_browser_search_engine),
      options = SearchEngineOption.entries.map { it to it.displayName },
      selected = settings.browser.searchEngine,
      onSelect = {
        onSetBrowserSearchEngine(it)
        showSearchEngineDialog = false
      },
      onDismiss = { showSearchEngineDialog = false },
    )
  }

  if (showExternalLinksDialog) {
    ChoiceDialog(
      title = stringResource(R.string.settings_browser_external_links),
      options = listOf(
        ExternalLinkPolicy.ASK to stringResource(R.string.settings_browser_external_ask),
        ExternalLinkPolicy.BLOCK to stringResource(R.string.settings_browser_external_block),
      ),
      selected = settings.browser.externalLinkPolicy,
      onSelect = {
        onSetBrowserExternalLinks(it)
        showExternalLinksDialog = false
      },
      onDismiss = { showExternalLinksDialog = false },
    )
  }

  if (showBrowserHomeDialog) {
    var mode by remember { mutableStateOf(settings.browser.homePageMode) }
    var urlText by remember { mutableStateOf(settings.browser.customHomeUrl.orEmpty()) }
    var urlError by remember { mutableStateOf(false) }
    val invalidUrlMsg = stringResource(R.string.browser_bookmark_invalid_url)

    AlertDialog(
      onDismissRequest = { showBrowserHomeDialog = false },
      title = { Text(stringResource(R.string.settings_browser_home_page)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          LoadersSelectableOptionRow(
            label = stringResource(R.string.settings_browser_home_internal),
            selected = mode == BrowserHomePageMode.INTERNAL_HOME,
            onClick = {
              mode = BrowserHomePageMode.INTERNAL_HOME
              urlError = false
            },
          )
          LoadersSelectableOptionRow(
            label = stringResource(R.string.settings_browser_home_custom),
            selected = mode == BrowserHomePageMode.CUSTOM_URL,
            onClick = { mode = BrowserHomePageMode.CUSTOM_URL },
          )
          if (mode == BrowserHomePageMode.CUSTOM_URL) {
            OutlinedTextField(
              value = urlText,
              onValueChange = {
                urlText = it
                urlError = false
              },
              placeholder = { Text(stringResource(R.string.settings_browser_home_custom_hint)) },
              isError = urlError,
              supportingText = if (urlError) {
                { Text(invalidUrlMsg) }
              } else {
                null
              },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .semantics {
                  if (urlError) {
                    error(invalidUrlMsg)
                  }
                },
            )
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (mode == BrowserHomePageMode.CUSTOM_URL) {
              val trimmed = urlText.trim()
              if (!BrowserUrlPolicy.isHttpOrHttps(trimmed)) {
                urlError = true
                return@TextButton
              }
              onSetBrowserHomePage(BrowserHomePageMode.CUSTOM_URL, trimmed)
            } else {
              onSetBrowserHomePage(BrowserHomePageMode.INTERNAL_HOME, settings.browser.customHomeUrl)
            }
            showBrowserHomeDialog = false
          },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.browser_bookmark_save))
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showBrowserHomeDialog = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }

  if (showClearHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showClearHistoryDialog = false },
      title = { Text(stringResource(R.string.browser_history_clear_all)) },
      text = { Text(stringResource(R.string.browser_history_clear_confirm)) },
      confirmButton = {
        TextButton(
          onClick = {
            showClearHistoryDialog = false
            onClearBrowserHistory()
          },
        ) {
          Text(stringResource(R.string.dialog_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearHistoryDialog = false }) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }

  if (showClearSiteDataDialog) {
    AlertDialog(
      onDismissRequest = { showClearSiteDataDialog = false },
      title = { Text(stringResource(R.string.settings_browser_clear_site_data)) },
      text = { Text(stringResource(R.string.settings_browser_clear_site_data_confirm)) },
      confirmButton = {
        TextButton(
          onClick = {
            showClearSiteDataDialog = false
            onClearBrowserSiteData()
          },
        ) {
          Text(stringResource(R.string.dialog_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearSiteDataDialog = false }) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }
}

@Composable
private fun ExpressiveSettingsCard(
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      content()
    }
  }
}

@Composable
private fun CardRowDivider() {
  HorizontalDivider(
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    modifier = Modifier.padding(horizontal = 16.dp),
  )
}

@Composable
private fun <T> ChoiceDialog(
  title: String,
  options: List<Pair<T, String>>,
  selected: T,
  onSelect: (T) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column {
        options.forEach { (value, label) ->
          LoadersSelectableOptionRow(
            label = label,
            selected = selected == value,
            onClick = { onSelect(value) },
          )
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Text(stringResource(R.string.format_close))
      }
    },
  )
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
  LoadersTheme {
    SettingsScreenContent(
      uiState = SettingsUiState(
        updates = SimpleUpdateUiState(
          status = SimpleUpdateStatus.UPDATE_AVAILABLE,
          latestVersion = "2026.12.01",
          updateSizeBytes = 3_150_000L,
          canRollback = true,
        ),
      ),
      onSetTheme = {},
      onSetLanguage = {},
      onSetSaveLocation = {},
      onPickCustomFolder = {},
      onSetDefaultQuality = {},
      onSetPreferredContainer = {},
      onSetWifiOnlyDownloads = {},
      onSetConcurrentDownloads = {},
      onSetNotifications = {},
      onSetCleanupTemp = {},
      onSetWifiOnlyUpdates = {},
      onSetAutoCheckUpdates = {},
      onPrimaryUpdateAction = {},
      onConfirmRollback = {},
      onDismissAutoRollbackNotice = {},
      onNavigateToLicenses = {},
    )
  }
}
