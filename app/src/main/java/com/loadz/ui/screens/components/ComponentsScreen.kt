package com.loadz.ui.screens.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.domain.model.ComponentRecord
import com.loadz.domain.model.ComponentUpdateStatus
import com.loadz.domain.model.ComponentUpdateStrategy
import com.loadz.ui.components.ComponentDetailsSheet
import com.loadz.ui.components.ComponentStatusBadge
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.components.RockyEngineWordmark
import com.loadz.ui.components.rememberReduceMotion
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.PillShape

@Composable
fun ComponentsScreen(
  viewModel: ComponentsViewModel,
  onNavigateBack: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  LaunchedEffect(uiState.actionMessage) {
    uiState.actionMessage?.let {
      onShowMessage(it)
      viewModel.consumeMessage()
    }
  }

  ComponentsScreenContent(
    uiState = uiState,
    onNavigateBack = onNavigateBack,
    onCheckAll = viewModel::checkAll,
    onUpdateAllNeeded = viewModel::updateAllNeeded,
    onUpdateComponent = viewModel::updateComponent,
    onRollbackComponent = viewModel::rollbackComponent,
    onOpenUrl = { url ->
      runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
      }
    },
    modifier = modifier,
  )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ComponentsScreenContent(
  uiState: ComponentsUiState,
  onNavigateBack: () -> Unit,
  onCheckAll: () -> Unit,
  onUpdateAllNeeded: () -> Unit,
  onUpdateComponent: (String) -> Unit,
  onRollbackComponent: (String) -> Unit,
  onOpenUrl: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val reduceMotion = rememberReduceMotion()
  var selectedComponent by remember { mutableStateOf<ComponentRecord?>(null) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.components_title),
        onNavigateBack = onNavigateBack,
        actions = {
          TextButton(
            onClick = onCheckAll,
            enabled = !uiState.isChecking && !uiState.isSyncingAll,
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("check_all_components_button"),
          ) {
            if (uiState.isChecking) {
              if (reduceMotion) {
                LoadingIndicator(
                  progress = { 0.5f },
                  color = LocalContentColor.current,
                  modifier = Modifier.size(18.dp),
                )
              } else {
                LoadingIndicator(
                  color = LocalContentColor.current,
                  modifier = Modifier.size(18.dp),
                )
              }
              Spacer(Modifier.width(LoadersSpacing.xxs))
            } else {
              Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(LoadersSpacing.xxs))
            }
            Text(stringResource(R.string.components_check_all))
          }
        },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .widthIn(max = LoadersAdaptiveSpecs.ContentMaxWidth)
        .fillMaxSize(),
      contentPadding = PaddingValues(
        start = LoadersSpacing.md,
        top = innerPadding.calculateTopPadding() + LoadersSpacing.sm,
        end = LoadersSpacing.md,
        bottom = innerPadding.calculateBottomPadding() + LoadersSpacing.md,
      ),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      item {
        RockyEngineWordmark(
          width = 140.dp,
          modifier = Modifier.padding(bottom = LoadersSpacing.xs),
        )
      }
      item {
        val hasNeeded = uiState.neededUpdateCount > 0
        val sizeText = if (uiState.neededDownloadBytes > 0L) {
          AndroidFormatters.formatBytes(context, uiState.neededDownloadBytes)
        } else {
          uiState.neededUpdateCount.toString()
        }
        Surface(
          color = if (hasNeeded) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
          } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
          },
          shape = MaterialTheme.shapes.large,
          tonalElevation = 0.dp,
          shadowElevation = 0.dp,
          modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = LoadersSpacing.xs),
        ) {
          Column(
            modifier = Modifier.padding(LoadersSpacing.md),
            verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
            ) {
              Icon(
                imageVector = if (hasNeeded) Icons.Default.CloudDownload else Icons.Default.CheckCircle,
                contentDescription = null,
                tint = if (hasNeeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
              )
              Text(
                text = if (hasNeeded) {
                  stringResource(R.string.components_needed_summary_title, sizeText)
                } else {
                  stringResource(R.string.components_up_to_date_summary_title)
                },
                style = MaterialTheme.typography.titleSmall,
              )
            }
            Text(
              text = if (hasNeeded) {
                stringResource(R.string.components_needed_summary_body)
              } else {
                stringResource(R.string.components_up_to_date_summary_body)
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // An engine that is months old fails on sites that changed underneath it. The app can
            // read that age off the version string, so it says so instead of waiting for a failure.
            uiState.staleEngineDays?.let { days ->
              Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("engine_old_warning"),
              ) {
                Icon(
                  imageVector = Icons.Default.Build,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = stringResource(R.string.components_engine_old_warning, days),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }
            }
            if (hasNeeded) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
              ) {
                Button(
                  onClick = onUpdateAllNeeded,
                  enabled = !uiState.isSyncingAll && !uiState.isChecking,
                  shape = PillShape,
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("update_all_needed_button"),
                ) {
                  if (uiState.isSyncingAll) {
                    if (reduceMotion) {
                      LoadingIndicator(
                        progress = { 0.5f },
                        color = LocalContentColor.current,
                        modifier = Modifier.size(18.dp),
                      )
                    } else {
                      LoadingIndicator(
                        color = LocalContentColor.current,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                    Spacer(Modifier.width(LoadersSpacing.xxs))
                  } else {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(LoadersSpacing.xxs))
                  }
                  Text(
                    if (uiState.neededDownloadBytes > 0L) {
                      stringResource(
                        R.string.components_update_needed_action,
                        AndroidFormatters.formatBytes(context, uiState.neededDownloadBytes),
                      )
                    } else {
                      stringResource(R.string.components_update_needed_no_size)
                    },
                  )
                }
              }
            }
          }
        }
      }

      items(uiState.components, key = { it.componentId }) { component ->
        ListItem(
          headlineContent = { Text(component.displayName) },
          supportingContent = {
            val latest = component.latestKnownVersion
            Text(
              text = if (latest.isNullOrBlank() || component.installedVersion == latest) {
                component.installedVersion
              } else {
                stringResource(R.string.components_version_arrow, component.installedVersion, latest)
              },
              style = MaterialTheme.typography.bodySmall,
            )
          },
          leadingContent = {
            Icon(
              imageVector = Icons.Default.Build,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
          },
          trailingContent = {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
            ) {
              ComponentStatusBadge(status = component.updateStatus)
              if (component.updateStrategy == ComponentUpdateStrategy.RUNTIME_UPDATABLE &&
                component.updateStatus == ComponentUpdateStatus.UPDATE_AVAILABLE &&
                !component.downloadAssetUrl.isNullOrBlank()
              ) {
                IconButton(
                  onClick = { onUpdateComponent(component.componentId) },
                  modifier = Modifier.testTag("update_button_${component.componentId}"),
                ) {
                  Icon(
                    imageVector = Icons.Default.SystemUpdate,
                    contentDescription = stringResource(R.string.components_update_action),
                  )
                }
              }
            }
          },
          modifier = Modifier
            .fillMaxWidth()
            .clickable { selectedComponent = component }
            .testTag("component_row_${component.componentId}"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
      }
    }
  }

  selectedComponent?.let { component ->
    ComponentDetailsSheet(
      component = component,
      history = uiState.history,
      onDismiss = { selectedComponent = null },
      onRollback = { onRollbackComponent(component.componentId) },
      onUpdate = { onUpdateComponent(component.componentId) },
      onOpenUrl = onOpenUrl,
    )
  }
}

@Preview(showBackground = true)
@Composable
private fun ComponentsScreenPreview() {
  LoadersTheme {
    ComponentsScreenContent(
      uiState = ComponentsUiState(),
      onNavigateBack = {},
      onCheckAll = {},
      onUpdateAllNeeded = {},
      onUpdateComponent = {},
      onRollbackComponent = {},
      onOpenUrl = {},
    )
  }
}
