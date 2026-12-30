package com.loadz.ui.screens.settings

import android.os.Build
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.domain.model.LanguagePreference
import com.loadz.domain.model.ThemeMode
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersTopBar

@Composable
fun AppearanceSettingsScreen(
  viewModel: SettingsViewModel,
  onNavigateBack: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val settings = uiState.settings

  LaunchedEffect(uiState.actionMessage) {
    uiState.actionMessage?.let {
      onShowMessage(it)
      viewModel.consumeMessage()
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.settings_section_appearance),
        onNavigateBack = onNavigateBack,
      )
    },
  ) { padding ->
    LazyColumn(
      modifier = Modifier
        .widthIn(max = LoadersAdaptiveSpecs.ContentMaxWidth)
        .fillMaxSize(),
      contentPadding = padding,
    ) {
      item {
        SettingsSegmentedRow(
          titleRes = R.string.settings_theme_label,
          leadingIcon = Icons.Outlined.DarkMode,
          options = listOf(
            ThemeMode.SYSTEM to stringResource(R.string.theme_system),
            ThemeMode.LIGHT to stringResource(R.string.theme_light),
            ThemeMode.DARK to stringResource(R.string.theme_dark),
          ),
          selected = settings.themeMode,
          onSelect = viewModel::setThemeMode,
          modifier = Modifier.testTag("settings_theme_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        val isDynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        SettingsSwitchRow(
          titleRes = R.string.settings_dynamic_color_label,
          supportingRes = if (isDynamicColorSupported) {
            R.string.settings_dynamic_color_desc
          } else {
            R.string.settings_dynamic_color_unsupported
          },
          leadingIcon = Icons.Outlined.Palette,
          checked = isDynamicColorSupported && settings.dynamicColor,
          enabled = isDynamicColorSupported,
          onChange = viewModel::setDynamicColor,
          modifier = Modifier.testTag("settings_dynamic_color_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSegmentedRow(
          titleRes = R.string.settings_language_label,
          leadingIcon = Icons.Outlined.Language,
          options = listOf(
            LanguagePreference.SYSTEM to stringResource(R.string.lang_system),
            LanguagePreference.ARABIC to stringResource(R.string.lang_arabic),
            LanguagePreference.ENGLISH to stringResource(R.string.lang_english),
            LanguagePreference.RUSSIAN to stringResource(R.string.lang_russian),
          ),
          selected = settings.language,
          onSelect = viewModel::setLanguage,
          modifier = Modifier.testTag("settings_language_row"),
        )
      }
    }
  }
}
