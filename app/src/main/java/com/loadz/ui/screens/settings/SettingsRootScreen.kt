package com.loadz.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.loadz.R
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.navigation.LoadersRoute

/**
 * The settings screen is a list of six groups and nothing else.
 *
 * Each row is one group with its title and the one line that says what the group is for, and it
 * opens a page that holds that group's settings and only those. The screen stays short enough to
 * read in one look, and a setting is never more than two taps from here.
 */
@Composable
fun SettingsRootScreen(
  viewModel: SettingsViewModel,
  onNavigate: (LoadersRoute) -> Unit,
  modifier: Modifier = Modifier,
) {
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
        SettingsNavRow(
          icon = Icons.Outlined.Download,
          label = stringResource(R.string.settings_group_downloads),
          supportingText = stringResource(R.string.settings_group_downloads_desc),
          onClick = { onNavigate(LoadersRoute.SettingsDownloads) },
          modifier = Modifier.testTag("settings_nav_downloads"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(
          icon = Icons.Outlined.DarkMode,
          label = stringResource(R.string.settings_group_appearance),
          supportingText = stringResource(R.string.settings_group_appearance_desc),
          onClick = { onNavigate(LoadersRoute.SettingsAppearance) },
          modifier = Modifier.testTag("settings_nav_appearance"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(
          icon = Icons.Outlined.Memory,
          label = stringResource(R.string.settings_group_engine),
          supportingText = stringResource(R.string.settings_group_engine_desc),
          onClick = { onNavigate(LoadersRoute.SettingsUpdates) },
          modifier = Modifier.testTag("settings_nav_updates"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(
          icon = Icons.Outlined.Public,
          label = stringResource(R.string.settings_group_browser),
          supportingText = stringResource(R.string.settings_group_browser_desc),
          onClick = { onNavigate(LoadersRoute.SettingsBrowser) },
          modifier = Modifier.testTag("settings_nav_browser"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(
          icon = Icons.Outlined.Tune,
          label = stringResource(R.string.settings_group_advanced),
          supportingText = stringResource(R.string.settings_group_advanced_desc),
          onClick = { onNavigate(LoadersRoute.SettingsAdvanced) },
          modifier = Modifier.testTag("settings_nav_advanced"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(
          icon = Icons.Outlined.Info,
          label = stringResource(R.string.settings_group_about),
          supportingText = stringResource(R.string.settings_group_about_desc),
          onClick = { onNavigate(LoadersRoute.SettingsAbout) },
          modifier = Modifier.testTag("settings_nav_about"),
        )
      }
    }
  }
}
