package com.loadz.ui.screens.diagnostics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.domain.model.UserEvent
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.theme.TechnicalMonoStyle

@Composable
fun DiagnosticsScreen(
  viewModel: DiagnosticsViewModel,
  onNavigateBack: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  var showClearConfirm by remember { mutableStateOf(false) }

  val copiedMsg = stringResource(R.string.diagnostics_copied)
  val copyFailedMsg = stringResource(R.string.diagnostics_copy_failed)
  val writeFailedMsg = stringResource(R.string.diagnostics_write_failed)
  val noTargetMsg = stringResource(R.string.diagnostics_share_no_target)
  val shareChooserTitle = stringResource(R.string.diagnostics_share)

  fun performCopy() {
    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    val ok = DiagnosticsShare.copy(context, uiState.report)
    if (ok) {
      viewModel.recordUserEvent(UserEvent.COPIED_REPORT)
      onShowMessage(copiedMsg)
    } else {
      onShowMessage(copyFailedMsg)
    }
  }

  fun performShare() {
    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    val subject = DiagnosticsShare.buildSubject(context)
    when (val result = DiagnosticsShare.share(context, uiState.report, subject, shareChooserTitle)) {
      is ShareResult.Launched -> {
        viewModel.recordUserEvent(
          if (result.viaFile) UserEvent.SHARED_REPORT_FILE else UserEvent.SHARED_REPORT_TEXT,
        )
      }
      ShareResult.NoTarget -> {
        val copied = DiagnosticsShare.copy(context, uiState.report)
        onShowMessage(if (copied) noTargetMsg else copyFailedMsg)
      }
      is ShareResult.Failed -> {
        onShowMessage(writeFailedMsg)
      }
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.diagnostics_title),
        onNavigateBack = onNavigateBack,
        actions = {
          IconButton(
            onClick = ::performCopy,
            enabled = uiState.report.isNotEmpty(),
            modifier = Modifier.testTag("diagnostics_copy_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.ContentCopy,
              contentDescription = stringResource(R.string.diagnostics_copy),
            )
          }
          IconButton(
            onClick = ::performShare,
            enabled = uiState.report.isNotEmpty(),
            modifier = Modifier.testTag("diagnostics_share_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Share,
              contentDescription = stringResource(R.string.diagnostics_share),
            )
          }
        },
      )
    },
  ) { padding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = LoadersAdaptiveSpecs.ContentMaxWidth)
          .fillMaxSize(),
      ) {
        // One-line summary bar under the top bar
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xs),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(
              R.string.diagnostics_summary,
              uiState.lines.size,
              uiState.formattedSize,
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("diagnostics_summary_text"),
          )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        if (uiState.buildError != null) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xs),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xs),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = stringResource(R.string.diagnostics_build_error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
              )
              TextButton(
                onClick = viewModel::refresh,
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text(stringResource(R.string.diagnostics_retry))
              }
            }
          }
        }

        if (uiState.isLogEmpty && uiState.lines.isNotEmpty()) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xs),
          ) {
            Text(
              text = stringResource(R.string.diagnostics_empty),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
              modifier = Modifier
                .fillMaxWidth()
                .padding(LoadersSpacing.sm)
                .testTag("diagnostics_empty"),
            )
          }
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
          LazyColumn(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .testTag("diagnostics_log_list"),
            contentPadding = PaddingValues(
              horizontal = LoadersSpacing.md,
              vertical = LoadersSpacing.xs,
            ),
          ) {
            itemsIndexed(
              items = uiState.lines,
              key = { index, _ -> index },
            ) { _, line ->
              val isHeader = line.startsWith("[") && line.endsWith("]")
              Text(
                text = line,
                style = TechnicalMonoStyle,
                color = if (isHeader) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 2.dp),
              )
            }

            item {
              Spacer(modifier = Modifier.height(LoadersSpacing.sm))
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = LoadersSpacing.xs),
                contentAlignment = Alignment.Center,
              ) {
                TextButton(
                  onClick = { showClearConfirm = true },
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("diagnostics_clear_log_button"),
                ) {
                  Text(stringResource(R.string.diagnostics_clear_log))
                }
              }
            }
          }
        }
      }
    }
  }

  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      title = { Text(stringResource(R.string.diagnostics_clear_log_title)) },
      text = { Text(stringResource(R.string.diagnostics_clear_log_confirm)) },
      confirmButton = {
        TextButton(
          onClick = {
            showClearConfirm = false
            viewModel.clearLog()
          },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.diagnostics_clear_log))
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showClearConfirm = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(android.R.string.cancel))
        }
      },
    )
  }
}
