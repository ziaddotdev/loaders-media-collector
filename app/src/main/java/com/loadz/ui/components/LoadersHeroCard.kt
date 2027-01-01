package com.loadz.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.core.Formatters
import com.loadz.ui.theme.PillShape

/** Extracted Home URL/search analysis hero card (TASK-14). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoadersHeroCard(
  urlInput: String,
  clipboardUrl: String?,
  errorMessage: String?,
  isAnalyzing: Boolean,
  analysisPhase: AnalyzerPhase,
  isLinkInput: Boolean,
  useAccentHighlight: Boolean,
  reduceMotion: Boolean,
  onUrlChanged: (String) -> Unit,
  onClearUrl: () -> Unit,
  onAnalyze: () -> Unit,
  onSearchInBrowser: (String) -> Unit,
  onPasteFromClipboard: () -> Unit,
  onApplyDetectedClipboard: () -> Unit,
  onOpenUrlInBrowser: (String) -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val copiedFeedback = stringResource(R.string.link_copied_msg)
  val borderColor = if (errorMessage != null) {
    MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
  } else {
    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
  }

  Card(
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    elevation = CardDefaults.cardElevation(
      defaultElevation = 0.dp,
      pressedElevation = 0.dp,
      focusedElevation = 0.dp,
      hoveredElevation = 0.dp,
      draggedElevation = 0.dp,
      disabledElevation = 0.dp,
    ),
    border = BorderStroke(width = 1.dp, color = borderColor),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
    ) {
      LoadersLinkInput(
        value = urlInput,
        onValueChange = onUrlChanged,
        onClear = onClearUrl,
        onSubmit = {
          if (isLinkInput) {
            onAnalyze()
          } else if (urlInput.isNotBlank()) {
            onSearchInBrowser(urlInput)
          }
        },
        errorMessage = errorMessage,
        isPasteHighlighted = analysisPhase == AnalyzerPhase.Pasting,
        isLinkInput = isLinkInput,
        reduceMotion = reduceMotion,
      )

      // Up-front, before anything fails: a sign-in wall is the most common reason a link refuses,
      // and learning that from an error message costs the user the paste and the retry.
      if (errorMessage == null) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("home_signin_hint"),
          verticalAlignment = Alignment.Top,
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
        ) {
          Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
          )
          Text(
            text = stringResource(R.string.home_signin_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      AnimatedVisibility(
        visible = errorMessage != null,
        enter = loadersExpandEnter(reduceMotion),
        exit = loadersShrinkExit(reduceMotion),
      ) {
        errorMessage?.let { msg ->
          Column(verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs)) {
            LoadersErrorState(
              message = msg,
              onRetry = if (isLinkInput) onAnalyze else null,
            )
            val recoverableUrl = remember(urlInput) {
              val trimmed = urlInput.trim()
              BrowserUrlPolicy.normalizeWebLinkOrNull(trimmed)
                ?.takeIf { Formatters.isValidHttpUrl(it) }
            }
            if (recoverableUrl != null) {
              FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
              ) {
                OutlinedButton(
                  onClick = { onOpenUrlInBrowser(recoverableUrl) },
                  shape = PillShape,
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("error_open_browser_button"),
                ) {
                  Icon(
                    imageVector = Icons.Default.OpenInBrowser,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(LoadersSpacing.xs))
                  Text(stringResource(R.string.error_open_in_browser))
                }
                OutlinedButton(
                  onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("link", recoverableUrl))
                    onShowMessage(copiedFeedback)
                  },
                  shape = PillShape,
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("error_copy_link_button"),
                ) {
                  Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(LoadersSpacing.xs))
                  Text(stringResource(R.string.error_copy_link))
                }
              }
            }
          }
        }
      }

      AnimatedVisibility(
        visible = clipboardUrl != null,
        enter = loadersExpandEnter(reduceMotion),
        exit = loadersShrinkExit(reduceMotion),
      ) {
        clipboardUrl?.let { clipUrl ->
          AssistChip(
            onClick = onApplyDetectedClipboard,
            shape = PillShape,
            colors = AssistChipDefaults.assistChipColors(
              containerColor = MaterialTheme.colorScheme.secondaryContainer,
              labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
              leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            border = null,
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.ContentPaste,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            },
            label = {
              Text(
                text = bidiIsolateLtr(clipUrl),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("clipboard_banner_paste"),
          )
        }
      }

      val effectivePhase = when {
        analysisPhase != AnalyzerPhase.Idle -> analysisPhase
        isAnalyzing -> AnalyzerPhase.Analyzing
        else -> AnalyzerPhase.Idle
      }
      val showAnalysisProgress = effectivePhase == AnalyzerPhase.Analyzing ||
        effectivePhase == AnalyzerPhase.ResolvingFormats
      AnimatedVisibility(
        visible = showAnalysisProgress,
        enter = loadersExpandEnter(reduceMotion),
        exit = loadersShrinkExit(reduceMotion),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs)) {
          LoadersExpressiveProgressBar(
            progress = null,
            isActive = true,
            reduceMotion = reduceMotion,
          )
          AnimatedContent(
            targetState = effectivePhase,
            transitionSpec = {
              if (reduceMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
              } else {
                fadeIn(tween(LoadersMotionSpecs.DURATION_FAST)) togetherWith
                  fadeOut(tween(LoadersMotionSpecs.DURATION_FAST))
              }
            },
            label = "analysisPhaseLabel",
          ) { phase ->
            val label = when (phase) {
              AnalyzerPhase.ResolvingFormats -> stringResource(R.string.phase_fetching_formats)
              AnalyzerPhase.Ready -> stringResource(R.string.phase_analysis_complete)
              else -> stringResource(R.string.phase_checking_link)
            }
            Text(
              text = label,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val pasteInteraction = remember { MutableInteractionSource() }
        FilledTonalButton(
          onClick = onPasteFromClipboard,
          interactionSource = pasteInteraction,
          shape = PillShape,
          contentPadding = PaddingValues(horizontal = LoadersSpacing.md, vertical = 14.dp),
          colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
          ),
          modifier = Modifier
            .heightIn(min = 52.dp)
            .expressivePressFeedback(pasteInteraction, reduceMotion = reduceMotion)
            .testTag("paste_button"),
        ) {
          Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(LoadersSpacing.xs))
          Text(stringResource(R.string.home_paste_button))
        }

        if (isLinkInput || isAnalyzing) {
          LoadersPrimaryButton(
            text = stringResource(R.string.home_analyze_button),
            loadingText = stringResource(R.string.home_analyzing),
            completedText = stringResource(R.string.phase_analysis_complete),
            onClick = onAnalyze,
            enabled = !isAnalyzing && urlInput.isNotBlank(),
            phase = effectivePhase,
            leadingIcon = Icons.Default.Link,
            useAccentHighlight = useAccentHighlight,
            reduceMotion = reduceMotion,
            modifier = Modifier
              .weight(1f)
              .testTag("analyze_button"),
          )
        } else {
          LoadersPrimaryButton(
            text = stringResource(R.string.home_search_button),
            onClick = { onSearchInBrowser(urlInput) },
            enabled = urlInput.isNotBlank(),
            phase = AnalyzerPhase.Idle,
            leadingIcon = Icons.Default.Search,
            useAccentHighlight = useAccentHighlight,
            reduceMotion = reduceMotion,
            modifier = Modifier
              .weight(1f)
              .testTag("home_search_button"),
          )
        }
      }
    }
  }
}
