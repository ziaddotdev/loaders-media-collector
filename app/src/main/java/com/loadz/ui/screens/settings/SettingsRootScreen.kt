package com.loadz.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import com.loadz.engine.network.ProxyUrl
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersSectionHeader
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.navigation.LoadersRoute

@Composable
fun SettingsRootScreen(
  viewModel: SettingsViewModel,
  onNavigate: (LoadersRoute) -> Unit,
  modifier: Modifier = Modifier,
  verboseLogging: Boolean = false,
  onSetVerboseLogging: (Boolean) -> Unit = {},
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val settings = uiState.settings

  // The three network settings are dialogs rather than switches: each one has a value, and the row
  // shows what is in force.
  var showProxyDialog by remember { mutableStateOf(false) }
  var showSpeedDialog by remember { mutableStateOf(false) }
  var showDelayDialog by remember { mutableStateOf(false) }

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
        SettingsNavRow(
          icon = Icons.Outlined.Palette,
          label = stringResource(R.string.settings_section_appearance),
          onClick = { onNavigate(LoadersRoute.SettingsAppearance) },
          modifier = Modifier.testTag("settings_nav_appearance"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(
          icon = Icons.Outlined.Download,
          label = stringResource(R.string.settings_section_downloads),
          onClick = { onNavigate(LoadersRoute.SettingsDownloads) },
          modifier = Modifier.testTag("settings_nav_downloads"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(
          icon = Icons.Outlined.SystemUpdate,
          label = stringResource(R.string.settings_section_engines),
          onClick = { onNavigate(LoadersRoute.SettingsUpdates) },
          modifier = Modifier.testTag("settings_nav_updates"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        // Rocky Engine is the name of the engine layer; the parts it is made of, with their own
        // names and versions, live on their own screen so this list stays short.
        SettingsNavRow(
          icon = Icons.Outlined.Memory,
          label = stringResource(R.string.settings_section_rocky_engine),
          supportingText = stringResource(R.string.settings_rocky_engine_summary),
          onClick = { onNavigate(LoadersRoute.SettingsComponents) },
          modifier = Modifier.testTag("settings_rocky_engine_row"),
        )
      }

      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_browser))
        SettingsNavRow(
          icon = Icons.Outlined.Public,
          label = stringResource(R.string.settings_section_browser),
          onClick = { onNavigate(LoadersRoute.SettingsBrowser) },
          modifier = Modifier.testTag("settings_nav_browser"),
        )
      }

      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_advanced))
        SettingsNavRow(
          icon = Icons.Default.BugReport,
          label = stringResource(R.string.diagnostics_entry_title),
          supportingText = stringResource(R.string.diagnostics_entry_desc),
          onClick = { onNavigate(LoadersRoute.Diagnostics) },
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
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        // Off means the accelerometer is never registered, so nothing listens for a shake.
        SettingsSwitchRow(
          titleRes = R.string.settings_advanced_shake_to_report,
          supportingRes = R.string.settings_advanced_shake_to_report_desc,
          leadingIcon = Icons.Outlined.Vibration,
          checked = settings.shakeToReport,
          onChange = viewModel::setShakeToReport,
          modifier = Modifier.testTag("settings_shake_to_report"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsValueRow(
          icon = Icons.Outlined.VpnKey,
          label = stringResource(R.string.settings_advanced_proxy),
          supportingText = stringResource(R.string.settings_advanced_proxy_desc),
          value = settings.proxyUrl ?: stringResource(R.string.settings_advanced_off),
          onClick = { showProxyDialog = true },
          modifier = Modifier.testTag("settings_advanced_proxy"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsValueRow(
          icon = Icons.Outlined.Speed,
          label = stringResource(R.string.settings_advanced_speed_limit),
          supportingText = stringResource(R.string.settings_advanced_speed_limit_desc),
          value = if (settings.speedLimitKbps > 0) {
            stringResource(R.string.settings_network_value_kbps, settings.speedLimitKbps.toString())
          } else {
            stringResource(R.string.settings_advanced_off)
          },
          onClick = { showSpeedDialog = true },
          modifier = Modifier.testTag("settings_advanced_speed_limit"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsValueRow(
          icon = Icons.Outlined.HourglassEmpty,
          label = stringResource(R.string.settings_advanced_delay),
          supportingText = stringResource(R.string.settings_advanced_delay_desc),
          value = if (settings.delayBetweenDownloadsSeconds > 0) {
            stringResource(
              R.string.settings_network_value_seconds,
              settings.delayBetweenDownloadsSeconds.toString(),
            )
          } else {
            stringResource(R.string.settings_advanced_off)
          },
          onClick = { showDelayDialog = true },
          modifier = Modifier.testTag("settings_advanced_delay"),
        )
      }

      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_about))
        SettingsNavRow(
          icon = Icons.Outlined.VerifiedUser,
          label = stringResource(R.string.settings_app_license_title),
          supportingText = stringResource(
            if (settings.appLicenseAccepted) {
              R.string.settings_app_license_accepted_desc
            } else {
              R.string.settings_app_license_pending_desc
            },
          ),
          onClick = { onNavigate(LoadersRoute.SettingsAbout) },
          modifier = Modifier.testTag("settings_app_license_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(
          icon = Icons.Default.Email,
          label = stringResource(R.string.settings_support_title),
          supportingText = stringResource(R.string.settings_support_desc),
          onClick = { onNavigate(LoadersRoute.Support) },
          modifier = Modifier.testTag("settings_support_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(
          icon = Icons.Outlined.Info,
          label = stringResource(R.string.settings_section_about),
          onClick = { onNavigate(LoadersRoute.SettingsAbout) },
          modifier = Modifier.testTag("settings_nav_about"),
        )
      }
    }
  }

  if (showProxyDialog) {
    NetworkTextDialog(
      title = stringResource(R.string.settings_proxy_dialog_title),
      hint = stringResource(R.string.settings_proxy_dialog_hint),
      initialValue = settings.proxyUrl.orEmpty(),
      errorText = stringResource(R.string.settings_proxy_dialog_error),
      validate = { text -> text.isBlank() || ProxyUrl.normalize(text) != null },
      onDismiss = { showProxyDialog = false },
      onSave = { text ->
        viewModel.setProxyUrl(text)
        showProxyDialog = false
      },
    )
  }

  if (showSpeedDialog) {
    NetworkNumberDialog(
      title = stringResource(R.string.settings_speed_dialog_title),
      hint = stringResource(R.string.settings_speed_dialog_hint),
      initialValue = settings.speedLimitKbps.takeIf { it > 0 }?.toString().orEmpty(),
      errorText = stringResource(R.string.settings_speed_dialog_error),
      onDismiss = { showSpeedDialog = false },
      onSave = { value ->
        viewModel.setSpeedLimitKbps(value)
        showSpeedDialog = false
      },
    )
  }

  if (showDelayDialog) {
    NetworkNumberDialog(
      title = stringResource(R.string.settings_delay_dialog_title),
      hint = stringResource(R.string.settings_delay_dialog_hint),
      initialValue = settings.delayBetweenDownloadsSeconds.takeIf { it > 0 }?.toString().orEmpty(),
      errorText = stringResource(R.string.settings_delay_dialog_error),
      onDismiss = { showDelayDialog = false },
      onSave = { value ->
        viewModel.setDelayBetweenDownloadsSeconds(value)
        showDelayDialog = false
      },
    )
  }
}

/**
 * One text value, checked before it is saved. An empty field means "off", which is how a user
 * clears a proxy without hunting for a switch.
 */
@Composable
private fun NetworkTextDialog(
  title: String,
  hint: String,
  initialValue: String,
  errorText: String,
  validate: (String) -> Boolean,
  onDismiss: () -> Unit,
  onSave: (String) -> Unit,
) {
  var text by remember { mutableStateOf(initialValue) }
  var showError by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column {
        OutlinedTextField(
          value = text,
          onValueChange = {
            text = it
            showError = false
          },
          label = { Text(hint) },
          isError = showError,
          singleLine = true,
          modifier = Modifier.testTag("settings_network_text_field"),
        )
        if (showError) {
          Text(
            text = errorText,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = { if (validate(text)) onSave(text) else showError = true },
        modifier = Modifier.testTag("settings_network_save"),
      ) {
        Text(stringResource(R.string.settings_network_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
    },
  )
}

/** One whole number, where zero means "off". Anything that is not a number is refused, not guessed. */
@Composable
private fun NetworkNumberDialog(
  title: String,
  hint: String,
  initialValue: String,
  errorText: String,
  onDismiss: () -> Unit,
  onSave: (Int) -> Unit,
) {
  var text by remember { mutableStateOf(initialValue) }
  var showError by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column {
        OutlinedTextField(
          value = text,
          onValueChange = {
            text = it.filter(Char::isDigit)
            showError = false
          },
          label = { Text(hint) },
          isError = showError,
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.testTag("settings_network_number_field"),
        )
        if (showError) {
          Text(
            text = errorText,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          val value = if (text.isBlank()) 0 else text.toIntOrNull()
          if (value == null) showError = true else onSave(value)
        },
        modifier = Modifier.testTag("settings_network_save"),
      ) {
        Text(stringResource(R.string.settings_network_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
    },
  )
}
