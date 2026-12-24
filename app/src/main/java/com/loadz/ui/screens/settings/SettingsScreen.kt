package com.loadz.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.loadz.R
import com.loadz.domain.model.AudioBitratePreset
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.AudioSampleRate
import com.loadz.domain.model.BrowserHomePageMode
import com.loadz.domain.model.ContainerPreference
import com.loadz.domain.model.ExternalLinkPolicy
import com.loadz.domain.model.LanguagePreference
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SaveLocationMode
import com.loadz.domain.model.SearchEngineOption
import com.loadz.domain.model.ThemeMode
import com.loadz.ui.components.AppLicenseDialog
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersSectionHeader
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.navigation.LoadersRoute

/**
 * Slim compatibility wrapper so existing unit tests calling `SettingsScreenContent` compile cleanly.
 * Production navigation routes directly to `SettingsRootScreen` and the 5 sub-screens.
 */
@Composable
fun SettingsScreen(
  viewModel: SettingsViewModel,
  onNavigateToLicenses: () -> Unit,
  onNavigateToSupport: () -> Unit = {},
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  SettingsRootScreen(
    viewModel = viewModel,
    onNavigate = { route ->
      when (route) {
        LoadersRoute.Licenses -> onNavigateToLicenses()
        LoadersRoute.Support -> onNavigateToSupport()
        else -> Unit
      }
    },
    modifier = modifier,
  )
}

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
  onNavigateToDiagnostics: () -> Unit = {},
  verboseLogging: Boolean = false,
  onSetVerboseLogging: (Boolean) -> Unit = {},
) {
  var showLicenseDialog by remember { mutableStateOf(false) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = { LoadersTopBar(title = stringResource(R.string.nav_settings)) },
  ) { padding ->
    LazyColumn(
      modifier = Modifier
        .widthIn(max = LoadersAdaptiveSpecs.ContentMaxWidth)
        .fillMaxSize()
        .testTag("settings_lazy_list"),
      contentPadding = padding,
    ) {
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_general))
        SettingsNavRow(Icons.Outlined.Palette, stringResource(R.string.settings_section_appearance), onClick = {})
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(Icons.Outlined.Download, stringResource(R.string.settings_section_downloads), onClick = {})
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(Icons.Outlined.SystemUpdate, stringResource(R.string.settings_section_engines), onClick = {})
      }
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_browser))
        SettingsNavRow(Icons.Outlined.Public, stringResource(R.string.settings_section_browser), onClick = {})
      }
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_advanced))
        SettingsNavRow(
          icon = Icons.Default.BugReport,
          label = stringResource(R.string.diagnostics_entry_title),
          supportingText = stringResource(R.string.diagnostics_entry_desc),
          onClick = onNavigateToDiagnostics,
          modifier = Modifier.testTag("settings_diagnostics_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSwitchRow(
          titleRes = R.string.settings_advanced_verbose_logging,
          supportingRes = R.string.settings_advanced_verbose_logging_desc,
          leadingIcon = Icons.Outlined.Code,
          checked = verboseLogging,
          onChange = onSetVerboseLogging,
          modifier = Modifier.testTag("settings_advanced_verbose_logging"),
        )
      }
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_about))
        SettingsNavRow(
          icon = Icons.Outlined.VerifiedUser,
          label = stringResource(R.string.settings_app_license_title),
          supportingText = stringResource(
            if (uiState.settings.appLicenseAccepted) {
              R.string.settings_app_license_accepted_desc
            } else {
              R.string.settings_app_license_pending_desc
            },
          ),
          onClick = { showLicenseDialog = true },
          modifier = Modifier.testTag("settings_app_license_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(Icons.Outlined.Info, stringResource(R.string.settings_section_about), onClick = onNavigateToLicenses)
      }
    }
  }

  if (showLicenseDialog) {
    AppLicenseDialog(
      isMandatoryApproval = false,
      isAccepted = uiState.settings.appLicenseAccepted,
      initialLanguage = uiState.settings.language,
      onAccept = {
        onAcceptAppLicense()
        showLicenseDialog = false
      },
      onDeclineOrClose = { showLicenseDialog = false },
    )
  }
}
