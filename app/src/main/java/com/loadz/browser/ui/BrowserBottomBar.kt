package com.loadz.browser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.ui.components.LoadersTooltipIconButton
import com.loadz.ui.components.rememberReduceMotion
import com.loadz.ui.theme.LocalIsDarkTheme
import com.loadz.ui.theme.PillShape

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BrowserBottomBar(
  hasUrl: Boolean,
  canGoBack: Boolean,
  canGoForward: Boolean,
  tabCount: Int,
  isAnalyzingMedia: Boolean,
  onBack: () -> Unit,
  onForward: () -> Unit,
  onHome: () -> Unit,
  onTabs: () -> Unit,
  onAnalyzeMedia: () -> Unit,
  modifier: Modifier = Modifier,
  applyBottomBarPadding: Boolean = true,
) {
  val isDark = LocalIsDarkTheme.current
  val haptics = LocalHapticFeedback.current
  val reduceMotion = rememberReduceMotion()
  val backLabel = stringResource(R.string.browser_page_back)
  val forwardLabel = stringResource(R.string.browser_page_forward)
  val homeLabel = stringResource(R.string.browser_home)
  val tabsLabel = stringResource(R.string.browser_tabs_title)

  Column(modifier = modifier.fillMaxWidth()) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    BottomAppBar(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      contentColor = MaterialTheme.colorScheme.onSurface,
      tonalElevation = 0.dp,
      contentPadding = PaddingValues(horizontal = 4.dp),
      windowInsets = if (applyBottomBarPadding) {
        BottomAppBarDefaults.windowInsets
      } else {
        WindowInsets(0, 0, 0, 0)
      },
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        LoadersTooltipIconButton(
          tooltipText = backLabel,
          onClick = onBack,
          enabled = canGoBack,
          modifier = Modifier.testTag("browser_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = backLabel,
          )
        }
        LoadersTooltipIconButton(
          tooltipText = forwardLabel,
          onClick = onForward,
          enabled = canGoForward,
          modifier = Modifier.testTag("browser_forward_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = forwardLabel,
          )
        }
        LoadersTooltipIconButton(
          tooltipText = homeLabel,
          onClick = onHome,
          modifier = Modifier.testTag("browser_home_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Home,
            contentDescription = homeLabel,
          )
        }
        LoadersTooltipIconButton(
          tooltipText = tabsLabel,
          onClick = onTabs,
          modifier = Modifier
            .semantics { contentDescription = "$tabsLabel: $tabCount" }
            .testTag("browser_tabs_button"),
        ) {
          BadgedBox(
            badge = {
              if (tabCount > 1) {
                Badge(
                  containerColor = MaterialTheme.colorScheme.secondaryContainer,
                  contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                  Text(tabCount.coerceAtMost(99).toString())
                }
              }
            },
          ) {
            Icon(
              imageVector = Icons.Outlined.Tab,
              contentDescription = null,
            )
          }
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onAnalyzeMedia()
          },
          enabled = hasUrl && !isAnalyzingMedia,
          shape = PillShape,
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = if (isDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
            contentColor = if (isDark) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondary,
          ),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("browser_analyze_media_button"),
        ) {
          if (isAnalyzingMedia) {
            val indicatorColor = if (isDark) {
              MaterialTheme.colorScheme.onPrimary
            } else {
              MaterialTheme.colorScheme.onSecondary
            }
            if (reduceMotion) {
              LoadingIndicator(
                progress = { 0.5f },
                modifier = Modifier.size(18.dp),
                color = indicatorColor,
              )
            } else {
              LoadingIndicator(
                modifier = Modifier.size(18.dp),
                color = indicatorColor,
              )
            }
          } else {
            Icon(
              imageVector = Icons.Default.Download,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
          }
          Spacer(Modifier.width(6.dp))
          Text(
            text = stringResource(
              if (isAnalyzingMedia) R.string.browser_analyzing_media else R.string.browser_analyze_media,
            ),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(Modifier.width(4.dp))
      }
    }
  }
}
