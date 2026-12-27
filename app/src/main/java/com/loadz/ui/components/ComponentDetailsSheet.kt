package com.loadz.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.domain.model.ComponentRecord
import com.loadz.domain.model.ComponentUpdateStatus
import com.loadz.domain.model.ComponentUpdateStrategy
import com.loadz.domain.model.UpdateHistoryRecord
import com.loadz.ui.theme.PillShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComponentDetailsSheet(
  component: ComponentRecord,
  history: List<UpdateHistoryRecord>,
  onDismiss: () -> Unit,
  onRollback: () -> Unit,
  onUpdate: () -> Unit,
  onOpenUrl: (String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current
  val componentHistory = remember(history, component.componentId) {
    history.filter { it.componentId == component.componentId }
  }
  var selectedTab by remember(component.componentId) { mutableIntStateOf(0) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = MaterialTheme.shapes.large,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = LoadersSpacing.md)
        .padding(bottom = LoadersSpacing.lg),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = component.displayName,
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        ComponentStatusBadge(status = component.updateStatus)
      }

      SecondaryTabRow(
        selectedTabIndex = selectedTab,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      ) {
        Tab(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          text = { Text(stringResource(R.string.components_tab_info)) },
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          text = { Text(stringResource(R.string.components_tab_history)) },
        )
      }

      if (selectedTab == 0) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
        ) {
          DetailInfoRow(
            label = stringResource(R.string.components_installed_ver, component.installedVersion),
            supporting = component.latestKnownVersion?.let {
              stringResource(R.string.components_latest_ver, it)
            },
          )

          val lastChecked = component.lastCheckedAt?.let { Formatters.formatTimestamp(it) }
            ?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.components_never_checked)
          DetailInfoRow(
            label = stringResource(R.string.components_last_checked, lastChecked),
            supporting = component.lastUpdatedAt?.let { Formatters.formatTimestamp(it) },
          )

          component.updateSizeBytes?.takeIf { it > 0L }?.let { bytes ->
            Text(
              text = stringResource(R.string.components_size_label, AndroidFormatters.formatBytes(context, bytes)),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          val checksum = component.checksum
          if (!checksum.isNullOrBlank()) {
            val shortChecksum = checksum.take(12)
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${stringResource(R.string.components_checksum_label)}: $shortChecksum",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
              )
              IconButton(onClick = { clipboard.setText(AnnotatedString(checksum)) }) {
                Icon(
                  imageVector = Icons.Default.ContentCopy,
                  contentDescription = stringResource(R.string.components_copy_checksum),
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }

          TextButton(
            onClick = { onOpenUrl(component.sourceRepository) },
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(LoadersSpacing.xxs))
            Text(
              text = stringResource(R.string.components_source_label, component.sourceRepository),
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Text(
            text = if (component.updateStrategy == ComponentUpdateStrategy.APP_RELEASE_BUNDLED) {
              stringResource(R.string.components_bundled_note)
            } else {
              stringResource(R.string.components_runtime_note)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          val releaseNotes = component.releaseNotes
          if (!releaseNotes.isNullOrBlank()) {
            Text(
              text = releaseNotes,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(top = LoadersSpacing.xs),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs, Alignment.End),
        ) {
          if (component.canRollback) {
            OutlinedButton(
              onClick = {
                onRollback()
                onDismiss()
              },
              shape = PillShape,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(LoadersSpacing.xxs))
              Text(stringResource(R.string.components_rollback))
            }
          }
          if (component.updateStrategy == ComponentUpdateStrategy.RUNTIME_UPDATABLE &&
            (component.updateStatus == ComponentUpdateStatus.UPDATE_AVAILABLE ||
              component.updateStatus == ComponentUpdateStatus.FAILED) &&
            !component.downloadAssetUrl.isNullOrBlank()
          ) {
            Button(
              onClick = {
                onUpdate()
                onDismiss()
              },
              shape = PillShape,
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(LoadersSpacing.xxs))
              Text(stringResource(R.string.components_update_action))
            }
          }
        }
      } else {
        if (componentHistory.isEmpty()) {
          Text(
            text = stringResource(R.string.components_no_history),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = LoadersSpacing.md),
          )
        } else {
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 360.dp),
          ) {
            items(componentHistory, key = { it.id }) { entry ->
              ListItem(
                leadingContent = {
                  Icon(
                    imageVector = if (entry.succeeded) Icons.Default.CheckCircle else Icons.Default.Error,
                    contentDescription = null,
                    tint = if (entry.succeeded) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                  )
                },
                headlineContent = {
                  Text(
                    text = stringResource(R.string.components_version_arrow, entry.fromVersion, entry.toVersion),
                    style = MaterialTheme.typography.labelLarge,
                  )
                },
                supportingContent = {
                  Text(
                    text = "${entry.message} · ${Formatters.formatTimestamp(entry.timestamp)}",
                    style = MaterialTheme.typography.bodySmall,
                  )
                },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun DetailInfoRow(
  label: String,
  supporting: String?,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    if (!supporting.isNullOrBlank()) {
      Text(
        text = supporting,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
