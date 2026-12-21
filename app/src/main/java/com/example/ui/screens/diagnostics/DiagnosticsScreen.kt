package com.example.ui.screens.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.LoadersTopBar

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
  val shareSubject = stringResource(R.string.diagnostics_share_subject)
  val copiedMessage = stringResource(R.string.diagnostics_copied)

  Column(modifier = modifier.fillMaxSize()) {
    LoadersTopBar(
      title = stringResource(R.string.diagnostics_title),
      onNavigateBack = onNavigateBack,
      actions = {
        IconButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            copyToClipboard(context, uiState.report)
            onShowMessage(copiedMessage)
          },
          modifier = Modifier.testTag("diagnostics_copy_button"),
        ) {
          Icon(
            imageVector = Icons.Default.ContentCopy,
            contentDescription = stringResource(R.string.diagnostics_copy),
          )
        }
        IconButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            shareReport(context, uiState.report, shareSubject)
          },
          modifier = Modifier.testTag("diagnostics_share_button"),
        ) {
          Icon(
            imageVector = Icons.Default.Share,
            contentDescription = stringResource(R.string.diagnostics_share),
          )
        }
      },
    )

    if (uiState.lines.isEmpty()) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = stringResource(R.string.diagnostics_empty),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .testTag("diagnostics_log_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      ) {
        items(uiState.lines) { line ->
          Text(
            text = line,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 2.dp),
          )
        }
      }
    }
  }
}

private fun copyToClipboard(context: Context, report: String) {
  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  clipboard.setPrimaryClip(ClipData.newPlainText("LOADERS diagnostics", report))
}

private fun shareReport(context: Context, report: String, subject: String) {
  val intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_SUBJECT, subject)
    putExtra(Intent.EXTRA_TEXT, report)
  }
  context.startActivity(Intent.createChooser(intent, subject))
}
