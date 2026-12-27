package com.loadz.browser.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.browser.tabs.BrowserTabState
import com.loadz.ui.components.LoadersTooltipIconButton
import com.loadz.ui.components.bidiIsolateLtr
import com.loadz.ui.components.loadersExpandEnter
import com.loadz.ui.components.loadersShrinkExit
import com.loadz.ui.components.rememberReduceMotion
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent

@Composable
fun BrowserAddressBar(
  activeTab: BrowserTabState?,
  isPrivateIsolated: Boolean,
  isBookmarked: Boolean,
  onNavigateBackToApp: () -> Unit,
  onSubmitAddress: (String) -> Unit,
  onPasteFromClipboard: () -> String?,
  onReloadOrStop: () -> Unit,
  onToggleBookmark: () -> Unit,
  onNewNormalTab: () -> Unit,
  onNewPrivateTab: () -> Unit,
  onOpenBookmarks: () -> Unit,
  onOpenHistory: () -> Unit,
  onOpenDirectDownloads: () -> Unit,
  onOpenInExternalBrowser: () -> Unit,
  onShowPrivateInfo: () -> Unit,
  modifier: Modifier = Modifier,
  applyStatusBarPadding: Boolean = true,
  onAddressFocusChanged: (Boolean) -> Unit = {},
) {
  val focusManager = LocalFocusManager.current
  val reduceMotion = rememberReduceMotion()
  val currentUrl = activeTab?.url.orEmpty()
  val hasValidUrl = BrowserUrlPolicy.isHttpOrHttps(currentUrl)
  val isIncognito = activeTab?.isIncognito == true
  var isFocused by remember { mutableStateOf(false) }
  var inputText by remember(currentUrl, activeTab?.id) {
    mutableStateOf(currentUrl)
  }
  var menuExpanded by remember { mutableStateOf(false) }

  LaunchedEffect(isFocused, currentUrl) {
    if (!isFocused) {
      inputText = currentUrl
    }
  }

  val hostLabel = remember(currentUrl) {
    BrowserUrlPolicy.extractHost(currentUrl)
  }
  val isHttps = currentUrl.startsWith("https://", ignoreCase = true)

  Surface(
    color = if (isIncognito) {
      MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
      MaterialTheme.colorScheme.surfaceContainerLowest
    },
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        val backLabel = stringResource(R.string.browser_back_app)
        LoadersTooltipIconButton(
          tooltipText = backLabel,
          onClick = onNavigateBackToApp,
          modifier = Modifier.testTag("browser_exit_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = backLabel,
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }

        // Unified address/search pill
        Surface(
          shape = PillShape,
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          tonalElevation = 0.dp,
          shadowElevation = 0.dp,
          border = BorderStroke(
            width = 1.dp,
            color = if (isFocused) {
              MaterialTheme.colorScheme.secondary
            } else {
              MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            },
          ),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (!isIncognito) {
              Icon(
                imageVector = if (isHttps) Icons.Default.Lock else Icons.Default.Public,
                contentDescription = null,
                tint = if (isHttps) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
            } else {
              Icon(
                imageVector = Icons.Outlined.VisibilityOff,
                contentDescription = stringResource(
                  if (isPrivateIsolated) R.string.browser_private_badge else R.string.browser_private_limited_badge,
                ),
                tint = MaterialTheme.accentContent,
                modifier = Modifier.size(16.dp),
              )
            }

            Box(
              modifier = Modifier.weight(1f),
              contentAlignment = Alignment.CenterStart,
            ) {
              if (!isFocused && hostLabel != null) {
                Text(
                  text = bidiIsolateLtr(hostLabel),
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.Medium,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(
                      role = Role.Button,
                      onClickLabel = stringResource(R.string.browser_address_hint),
                    ) {
                      inputText = currentUrl
                      isFocused = true
                    }
                    .padding(vertical = 14.dp),
                )
              }

              BasicTextField(
                value = if (isFocused || hostLabel == null) inputText else "",
                onValueChange = { inputText = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                  color = MaterialTheme.colorScheme.onSurface,
                  textDirection = TextDirection.Ltr,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                keyboardOptions = KeyboardOptions(
                  keyboardType = KeyboardType.Uri,
                  imeAction = ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(
                  onSearch = {
                    focusManager.clearFocus()
                    onSubmitAddress(inputText)
                  },
                ),
                decorationBox = { inner ->
                  if (inputText.isEmpty() && (isFocused || hostLabel == null)) {
                    Text(
                      text = stringResource(R.string.browser_address_hint),
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  inner()
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .onFocusChanged { focusState ->
                    isFocused = focusState.isFocused
                    onAddressFocusChanged(focusState.isFocused)
                  }
                  .testTag("browser_address_input"),
              )
            }

            if (isFocused && inputText.isNotEmpty()) {
              IconButton(
                onClick = { inputText = "" },
                modifier = Modifier.testTag("browser_clear_address_button"),
              ) {
                Icon(
                  imageVector = Icons.Default.Close,
                  contentDescription = stringResource(R.string.browser_clear_address),
                  modifier = Modifier.size(16.dp),
                )
              }
            } else if (isFocused || currentUrl.isEmpty()) {
              IconButton(
                onClick = {
                  val pasted = onPasteFromClipboard()
                  if (!pasted.isNullOrBlank()) {
                    inputText = pasted
                    focusManager.clearFocus()
                    onSubmitAddress(pasted)
                  }
                },
                modifier = Modifier.testTag("browser_paste_button"),
              ) {
                Icon(
                  imageVector = Icons.Default.ContentPaste,
                  contentDescription = stringResource(R.string.browser_paste_go),
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }

        // Reload / Stop button
        val reloadLabel = stringResource(
          if (activeTab?.isLoading == true) R.string.browser_stop else R.string.browser_reload,
        )
        LoadersTooltipIconButton(
          tooltipText = reloadLabel,
          onClick = onReloadOrStop,
          enabled = hasValidUrl,
          modifier = Modifier.testTag("browser_top_reload_button"),
        ) {
          Icon(
            imageVector = if (activeTab?.isLoading == true) Icons.Default.Close else Icons.Default.Refresh,
            contentDescription = reloadLabel,
          )
        }

        // Single overflow menu holding secondary browser actions
        Box {
          val moreLabel = stringResource(R.string.browser_more_menu)
          LoadersTooltipIconButton(
            tooltipText = moreLabel,
            onClick = { menuExpanded = true },
            modifier = Modifier.testTag("browser_more_button"),
          ) {
            Icon(
              imageVector = Icons.Default.MoreVert,
              contentDescription = moreLabel,
            )
          }

          DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
          ) {
            if (hasValidUrl) {
              DropdownMenuItem(
                text = {
                  Text(
                    stringResource(
                      if (isBookmarked) R.string.browser_bookmark_remove else R.string.browser_bookmark_add,
                    ),
                  )
                },
                leadingIcon = {
                  Icon(
                    imageVector = if (isBookmarked) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = null,
                  )
                },
                onClick = {
                  menuExpanded = false
                  onToggleBookmark()
                },
                modifier = Modifier.testTag("browser_bookmark_toggle_button"),
              )
              DropdownMenuItem(
                text = { Text(stringResource(R.string.browser_open_in_external)) },
                leadingIcon = {
                  Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                },
                onClick = {
                  menuExpanded = false
                  onOpenInExternalBrowser()
                },
              )
              HorizontalDivider()
            }
            DropdownMenuItem(
              text = { Text(stringResource(R.string.browser_tabs_new)) },
              leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onNewNormalTab()
              },
            )
            DropdownMenuItem(
              text = { Text(stringResource(R.string.browser_tabs_new_private)) },
              leadingIcon = { Icon(Icons.Outlined.VisibilityOff, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onNewPrivateTab()
              },
            )
            HorizontalDivider()
            DropdownMenuItem(
              text = { Text(stringResource(R.string.browser_bookmarks)) },
              leadingIcon = { Icon(Icons.Default.Bookmarks, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onOpenBookmarks()
              },
            )
            DropdownMenuItem(
              text = { Text(stringResource(R.string.browser_history)) },
              leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onOpenHistory()
              },
            )
            DropdownMenuItem(
              text = { Text(stringResource(R.string.browser_direct_downloads)) },
              leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onOpenDirectDownloads()
              },
            )
            if (isIncognito) {
              HorizontalDivider()
              DropdownMenuItem(
                text = { Text(stringResource(R.string.browser_private_info_title)) },
                leadingIcon = { Icon(Icons.Default.Shield, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onShowPrivateInfo()
                },
              )
            }
          }
        }
      }

      if (isIncognito) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
          horizontalArrangement = Arrangement.Start,
        ) {
          AssistChip(
            onClick = onShowPrivateInfo,
            shape = PillShape,
            elevation = AssistChipDefaults.assistChipElevation(elevation = 0.dp),
            colors = AssistChipDefaults.assistChipColors(
              containerColor = MaterialTheme.colorScheme.secondaryContainer,
              labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
              leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            border = null,
            label = {
              Text(
                text = stringResource(R.string.browser_private_chip),
                style = MaterialTheme.typography.labelMedium,
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.VisibilityOff,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            },
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("browser_private_chip"),
          )
        }
      }

      AnimatedVisibility(
        visible = activeTab?.isLoading == true,
        enter = loadersExpandEnter(reduceMotion),
        exit = loadersShrinkExit(reduceMotion),
      ) {
        val progressFraction = ((activeTab?.progress ?: 0).coerceIn(5, 100)) / 100f
        LinearProgressIndicator(
          progress = { progressFraction },
          color = MaterialTheme.accentContent,
          trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp),
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
  }
}
