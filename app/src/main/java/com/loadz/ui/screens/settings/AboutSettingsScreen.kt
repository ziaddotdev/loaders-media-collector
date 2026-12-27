package com.loadz.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.core.AppLicenseInfo
import com.loadz.ui.components.AppLicenseDialog
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.components.RockyEngineWordmark
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent

/**
 * Callbacks the About screen needs. A holder of no-op lambdas so the screen can be rendered from
 * a ui state alone, in tests and previews, without a [SettingsViewModel].
 */
class AboutSettingsActions(
  val acceptAppLicense: () -> Unit = {},
)

@Composable
fun AboutSettingsScreen(
  viewModel: SettingsViewModel,
  onNavigateBack: () -> Unit,
  onNavigateToLicenses: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
  onNavigateToAppUpdate: (() -> Unit)? = null,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  LaunchedEffect(uiState.actionMessage) {
    uiState.actionMessage?.let {
      onShowMessage(it)
      viewModel.consumeMessage()
    }
  }

  AboutSettingsContent(
    uiState = uiState,
    actions = remember(viewModel) {
      AboutSettingsActions(acceptAppLicense = { viewModel.acceptAppLicense() })
    },
    onNavigateBack = onNavigateBack,
    onNavigateToLicenses = onNavigateToLicenses,
    onShowMessage = onShowMessage,
    modifier = modifier,
    onNavigateToAppUpdate = onNavigateToAppUpdate,
  )
}

@Composable
fun AboutSettingsContent(
  uiState: SettingsUiState,
  actions: AboutSettingsActions,
  onNavigateBack: () -> Unit,
  onNavigateToLicenses: () -> Unit,
  onShowMessage: (String) -> Unit = {},
  modifier: Modifier = Modifier,
  onNavigateToAppUpdate: (() -> Unit)? = null,
) {
  val settings = uiState.settings
  val context = LocalContext.current
  val repoOpenFailedMsg = stringResource(R.string.settings_app_repo_open_failed)

  var showAppLicenseDialog by remember { mutableStateOf(false) }
  var showPrivacyDialog by remember { mutableStateOf(false) }


  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.settings_section_about),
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
      if (onNavigateToAppUpdate != null) {
        item {
          ListItem(
            headlineContent = { Text(stringResource(R.string.settings_app_updates_row)) },
            supportingContent = { Text(stringResource(R.string.app_update_checking_short)) },
            leadingContent = { Icon(Icons.Default.Download, contentDescription = null) },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            colors = transparentSettingsListItemColors(),
            modifier = Modifier
              .fillMaxWidth()
              .clickable(onClick = onNavigateToAppUpdate)
              .testTag("settings_app_update_row"),
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
      }

      item {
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
          leadingContent = { Icon(Icons.Outlined.VerifiedUser, contentDescription = null) },
          trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
          colors = transparentSettingsListItemColors(),
          modifier = Modifier
            .fillMaxWidth()
            .clickable { showAppLicenseDialog = true }
            .testTag("settings_app_license_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        ListItem(
          headlineContent = { RockyEngineWordmark(width = 140.dp) },
          supportingContent = { Text(stringResource(R.string.settings_about_engine_body)) },
          leadingContent = { Icon(Icons.Outlined.Memory, contentDescription = null) },
          colors = transparentSettingsListItemColors(),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_about_engine_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        ListItem(
          headlineContent = { Text(stringResource(R.string.settings_app_repo_title)) },
          supportingContent = { Text(AppLicenseInfo.REPO_URL) },
          leadingContent = { Icon(Icons.Outlined.Code, contentDescription = null) },
          trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
          colors = transparentSettingsListItemColors(),
          modifier = Modifier
            .fillMaxWidth()
            .clickable {
              if (!AppLicenseInfo.openSafeExternalUrl(context, AppLicenseInfo.REPO_URL)) {
                onShowMessage(repoOpenFailedMsg)
              }
            }
            .testTag("settings_app_repo_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        ListItem(
          headlineContent = { Text(stringResource(R.string.settings_licenses_title)) },
          supportingContent = { Text(stringResource(R.string.settings_licenses_desc)) },
          leadingContent = { Icon(Icons.Outlined.Description, contentDescription = null) },
          trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
          colors = transparentSettingsListItemColors(),
          modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onNavigateToLicenses)
            .testTag("settings_licenses_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        ListItem(
          headlineContent = { Text(stringResource(R.string.settings_privacy_title)) },
          leadingContent = { Icon(Icons.Outlined.PrivacyTip, contentDescription = null) },
          colors = transparentSettingsListItemColors(),
          modifier = Modifier
            .fillMaxWidth()
            .clickable { showPrivacyDialog = true }
            .testTag("settings_privacy_row"),
        )
      }

      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = LoadersSpacing.lg),
          contentAlignment = Alignment.Center,
        ) {
          Surface(
            shape = PillShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xs),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
            ) {
              Icon(
                imageVector = Icons.Default.Favorite,
                contentDescription = null,
                tint = MaterialTheme.accentContent,
                modifier = Modifier.size(16.dp),
              )
              Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                  text = stringResource(R.string.settings_crafted_by),
                  style = MaterialTheme.typography.bodySmall,
                  fontWeight = FontWeight.Medium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // The signature reads the same everywhere: the Arabic line and the English line
                // both belong here, so the credit matches the Windows build exactly.
                val englishSignature = stringResource(R.string.settings_crafted_by_en)
                if (englishSignature != stringResource(R.string.settings_crafted_by)) {
                  Text(
                    text = englishSignature,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showAppLicenseDialog) {
    AppLicenseDialog(
      isMandatoryApproval = false,
      isAccepted = settings.appLicenseAccepted,
      initialLanguage = settings.language,
      onAccept = {
        actions.acceptAppLicense()
        showAppLicenseDialog = false
      },
      onDeclineOrClose = { showAppLicenseDialog = false },
    )
  }

  if (showPrivacyDialog) {
    AlertDialog(
      onDismissRequest = { showPrivacyDialog = false },
      tonalElevation = 0.dp,
      title = { Text(stringResource(R.string.settings_privacy_title)) },
      text = { Text(stringResource(R.string.settings_privacy_body)) },
      confirmButton = {
        TextButton(onClick = { showPrivacyDialog = false }) {
          Text(stringResource(R.string.format_close))
        }
      },
    )
  }
}
