package com.loadz.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.domain.updates.UpdatePhase
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersExpressiveProgressBar
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTooltipIconButton
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.components.loadersExpandEnter
import com.loadz.ui.components.loadersShrinkExit
import com.loadz.ui.components.rememberReduceMotion
import com.loadz.ui.theme.LocalIsDarkTheme
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
/**
 * Callbacks the engine updates screen needs, so the screen can be rendered from a ui state alone.
 */
class UpdatesSettingsActions(
  val primaryUpdateAction: () -> Unit = {},
  val restoreBundledEngine: () -> Unit = {},
  val setAutoCheckUpdates: (Boolean) -> Unit = {},
  val setWifiOnlyUpdates: (Boolean) -> Unit = {},
  val confirmRollback: () -> Unit = {},
  val dismissAutoRollbackNotice: () -> Unit = {},
)

@Composable
fun UpdatesSettingsScreen(
  viewModel: SettingsViewModel,
  onNavigateBack: () -> Unit,
  onShowMessage: (String) -> Unit,
  onNavigateToComponents: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  LaunchedEffect(uiState.actionMessage) {
    uiState.actionMessage?.let {
      onShowMessage(it)
      viewModel.consumeMessage()
    }
  }

  UpdatesSettingsContent(
    uiState = uiState,
    actions = remember(viewModel) {
      UpdatesSettingsActions(
        primaryUpdateAction = { viewModel.onPrimaryUpdateAction() },
        restoreBundledEngine = { viewModel.restoreBundledEngine() },
        setAutoCheckUpdates = { viewModel.setAutoCheckUpdates(it) },
        setWifiOnlyUpdates = { viewModel.setWifiOnlyUpdates(it) },
        confirmRollback = { viewModel.confirmRollbackLastUpdate() },
        dismissAutoRollbackNotice = { viewModel.dismissAutoRollbackNotice() },
      )
    },
    onNavigateBack = onNavigateBack,
    onShowMessage = onShowMessage,
    onNavigateToComponents = onNavigateToComponents,
    modifier = modifier,
  )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdatesSettingsContent(
  uiState: SettingsUiState,
  actions: UpdatesSettingsActions,
  onNavigateBack: () -> Unit,
  onShowMessage: (String) -> Unit = {},
  onNavigateToComponents: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val settings = uiState.settings
  val updates = uiState.updates
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val reduceMotion = rememberReduceMotion()
  val isDark = LocalIsDarkTheme.current
  var showRollbackDialog by remember { mutableStateOf(false) }


  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.settings_group_engine),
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
        SettingsNavRow(
          icon = Icons.Outlined.Memory,
          label = stringResource(R.string.settings_engine_components_row),
          supportingText = stringResource(R.string.settings_engine_components_row_desc),
          onClick = onNavigateToComponents,
          modifier = Modifier.testTag("settings_engine_components_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
      }
      item {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(LoadersSpacing.md),
          verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
        ) {
          AnimatedVisibility(
            visible = updates.autoRollbackNotice,
            enter = loadersExpandEnter(reduceMotion),
            exit = loadersShrinkExit(reduceMotion),
          ) {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = MaterialTheme.shapes.small,
              tonalElevation = 0.dp,
              shadowElevation = 0.dp,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_auto_rollback_notice"),
            ) {
              Row(
                modifier = Modifier.padding(start = LoadersSpacing.sm, end = LoadersSpacing.xxs, top = LoadersSpacing.xs, bottom = LoadersSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
              ) {
                Icon(
                  imageVector = Icons.Outlined.WarningAmber,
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
                  onClick = actions.dismissAutoRollbackNotice,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = closeLabel,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }

          val statusIcon = when (updates.status) {
            SimpleUpdateStatus.UPDATE_AVAILABLE -> Icons.Outlined.SystemUpdate
            SimpleUpdateStatus.UNAVAILABLE -> Icons.Outlined.CloudOff
            SimpleUpdateStatus.CHECKING, SimpleUpdateStatus.UPDATING -> Icons.Outlined.Refresh
            SimpleUpdateStatus.UP_TO_DATE -> Icons.Outlined.CheckCircle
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
              val sizeText = updates.updateSizeBytes?.takeIf { it > 0L }?.let { AndroidFormatters.formatBytes(context, it) }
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
            horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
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
              verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xxs),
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

              val dlBytesText = AndroidFormatters.formatBytes(context, progress.bytesDownloaded)
              val speedText = if (progress.speedBytesPerSecond > 0L) {
                AndroidFormatters.formatSpeed(context, progress.speedBytesPerSecond)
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
                      AndroidFormatters.formatBytes(context, total),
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

          val isBusy = updates.status == SimpleUpdateStatus.CHECKING || updates.status == SimpleUpdateStatus.UPDATING
          val buttonLabel = when (updates.status) {
            SimpleUpdateStatus.CHECKING -> stringResource(R.string.settings_update_checking)
            SimpleUpdateStatus.UPDATING -> stringResource(R.string.settings_update_updating)
            SimpleUpdateStatus.UPDATE_AVAILABLE -> {
              val sizeText = updates.updateSizeBytes?.takeIf { it > 0L }?.let { AndroidFormatters.formatBytes(context, it) }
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
              actions.primaryUpdateAction()
            },
            enabled = !isBusy,
            shape = PillShape,
            contentPadding = PaddingValues(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.sm),
            colors = ButtonDefaults.buttonColors(
              containerColor = if (useYellowButton) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
              contentColor = if (useYellowButton) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("settings_primary_update_button"),
          ) {
            if (isBusy) {
              val indicatorColor = if (useYellowButton) {
                MaterialTheme.colorScheme.onSecondary
              } else {
                MaterialTheme.colorScheme.onPrimary
              }
              if (reduceMotion) {
                LoadingIndicator(
                  progress = { 0.5f },
                  modifier = Modifier.size(20.dp),
                  color = indicatorColor,
                )
              } else {
                LoadingIndicator(
                  modifier = Modifier.size(20.dp),
                  color = indicatorColor,
                )
              }
            } else {
              Icon(
                imageVector = if (updates.status == SimpleUpdateStatus.UPDATE_AVAILABLE) {
                  Icons.Outlined.SystemUpdate
                } else {
                  Icons.Outlined.Refresh
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            }
            Spacer(Modifier.width(LoadersSpacing.xs))
            Text(text = buttonLabel, fontWeight = FontWeight.SemiBold)
          }

          if (updates.canRollback) {
            OutlinedButton(
              onClick = { showRollbackDialog = true },
              enabled = !isBusy,
              shape = PillShape,
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("settings_rollback_button"),
            ) {
              Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(LoadersSpacing.xs))
              Text(stringResource(R.string.settings_rollback_action))
            }
          }

          val isRestoringEngine = uiState.isRestoringBundledEngine
          OutlinedButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              actions.restoreBundledEngine()
            },
            enabled = !isBusy && !isRestoringEngine,
            shape = PillShape,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("settings_restore_bundled_engine_button"),
          ) {
            if (isRestoringEngine) {
              LoadingIndicator(
                progress = { 0.5f },
                modifier = Modifier.size(20.dp),
              )
            } else {
              Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(LoadersSpacing.xs))
            Text(
              text = if (isRestoringEngine) {
                stringResource(R.string.settings_restore_engine_restoring)
              } else {
                stringResource(R.string.settings_restore_engine_action)
              },
            )
          }

          Text(
            text = stringResource(R.string.settings_restore_engine_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("settings_restore_bundled_engine_hint"),
          )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SettingsSwitchRow(
          titleRes = R.string.settings_auto_check_updates,
          checked = settings.autoCheckUpdates,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setAutoCheckUpdates(it)
          },
          modifier = Modifier.testTag("settings_auto_check_updates"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        SettingsSwitchRow(
          titleRes = R.string.settings_wifi_only_updates,
          checked = settings.wifiOnlyUpdates,
          enabled = settings.autoCheckUpdates,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setWifiOnlyUpdates(it)
          },
          modifier = Modifier.testTag("settings_wifi_only_updates"),
        )
      }
    }
  }

  if (showRollbackDialog) {
    AlertDialog(
      onDismissRequest = { showRollbackDialog = false },
      tonalElevation = 0.dp,
      title = { Text(stringResource(R.string.settings_rollback_dialog_title)) },
      text = { Text(stringResource(R.string.settings_rollback_dialog_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            showRollbackDialog = false
            actions.confirmRollback()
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
}
