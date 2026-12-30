package com.loadz.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.engine.network.ProxyUrl
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersTopBar

/**
 * The Advanced page: the switches most people never touch, and the three network controls.
 *
 * It has its own page rather than sitting at the bottom of the settings list, so the main settings
 * screen stays a short list of groups and this one holds only what belongs to it.
 */
@Composable
fun AdvancedSettingsScreen(
  viewModel: SettingsViewModel,
  onNavigateBack: () -> Unit,
  onNavigateToDiagnostics: () -> Unit,
  verboseLogging: Boolean = false,
  onSetVerboseLogging: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val settings = uiState.settings

  var showProxyDialog by remember { mutableStateOf(false) }
  var showSpeedDialog by remember { mutableStateOf(false) }
  var showDelayDialog by remember { mutableStateOf(false) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.settings_group_advanced),
        onNavigateBack = onNavigateBack,
      )
    },
  ) { padding ->
    LazyColumn(
      modifier = Modifier
        .widthIn(max = LoadersAdaptiveSpecs.ContentMaxWidth)
        .fillMaxSize()
        .testTag("settings_advanced_list"),
      contentPadding = padding,
    ) {
      item {
        SettingsGroupHeader(
          title = stringResource(R.string.settings_group_advanced),
          description = stringResource(R.string.settings_group_advanced_desc),
        )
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
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsNavRow(
          icon = Icons.Default.BugReport,
          label = stringResource(R.string.diagnostics_entry_title),
          supportingText = stringResource(R.string.diagnostics_entry_desc),
          onClick = onNavigateToDiagnostics,
          modifier = Modifier.testTag("settings_diagnostics_row"),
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
internal fun NetworkTextDialog(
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
internal fun NetworkNumberDialog(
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
