package com.loadz.browser.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.browser.tabs.BrowserTabState
import com.loadz.ui.components.LoadersEmptyState
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.theme.PillShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserTabSwitcherSheet(
  tabs: List<BrowserTabState>,
  activeTabId: String?,
  isPrivateIsolated: Boolean,
  onSelectTab: (String) -> Unit,
  onCloseTab: (String) -> Unit,
  onCloseAllTabs: () -> Unit,
  onNewNormalTab: () -> Unit,
  onNewPrivateTab: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showPrivateOnly by remember(activeTabId) {
    mutableStateOf(tabs.firstOrNull { it.id == activeTabId }?.isIncognito == true)
  }

  val normalTabs = remember(tabs) { tabs.filterNot { it.isIncognito } }
  val privateTabs = remember(tabs) { tabs.filter { it.isIncognito } }
  val displayedTabs = if (showPrivateOnly) privateTabs else normalTabs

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
        .padding(horizontal = LoadersSpacing.lg)
        .padding(bottom = LoadersSpacing.xl),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.browser_tabs_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        TextButton(
          onClick = {
            onCloseAllTabs()
            onDismiss()
          },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("tabs_close_all_button"),
        ) {
          Text(stringResource(R.string.browser_tabs_close_all))
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
      ) {
        FilterChip(
          selected = !showPrivateOnly,
          onClick = { showPrivateOnly = false },
          shape = PillShape,
          elevation = FilterChipDefaults.filterChipElevation(elevation = 0.dp),
          label = {
            Text("${stringResource(R.string.browser_tabs_normal)} (${normalTabs.size})")
          },
          leadingIcon = {
            Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(18.dp))
          },
          modifier = Modifier.heightIn(min = 48.dp),
        )
        FilterChip(
          selected = showPrivateOnly,
          onClick = { showPrivateOnly = true },
          shape = PillShape,
          elevation = FilterChipDefaults.filterChipElevation(elevation = 0.dp),
          label = {
            Text("${stringResource(R.string.browser_tabs_private)} (${privateTabs.size})")
          },
          leadingIcon = {
            Icon(Icons.Outlined.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
          },
          modifier = Modifier.heightIn(min = 48.dp),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
      ) {
        FilledTonalButton(
          onClick = {
            onNewNormalTab()
            onDismiss()
          },
          shape = PillShape,
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("tabs_new_normal_button"),
        ) {
          Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.browser_tabs_new), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FilledTonalButton(
          onClick = {
            onNewPrivateTab()
            onDismiss()
          },
          shape = PillShape,
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("tabs_new_private_button"),
        ) {
          Icon(Icons.Outlined.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.browser_tabs_new_private), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }

      if (displayedTabs.isEmpty()) {
        LoadersEmptyState(
          icon = if (showPrivateOnly) Icons.Outlined.VisibilityOff else Icons.Outlined.Public,
          title = stringResource(
            if (showPrivateOnly) R.string.browser_tabs_private else R.string.browser_tabs_normal,
          ),
          body = stringResource(R.string.browser_tabs_empty_title),
        )
      } else {
        LazyVerticalGrid(
          columns = GridCells.Fixed(2),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp)
            .testTag("tabs_switcher_list"),
          horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
          verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
        ) {
          items(displayedTabs, key = { it.id }) { tab ->
            val isSelected = tab.id == activeTabId
            val host = BrowserUrlPolicy.extractHost(tab.url)
            val title = tab.title?.takeIf { it.isNotBlank() }
              ?: host
              ?: stringResource(R.string.browser_tabs_empty_title)

            Card(
              shape = MaterialTheme.shapes.medium,
              colors = CardDefaults.cardColors(
                containerColor = if (isSelected) {
                  MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                } else {
                  MaterialTheme.colorScheme.surfaceContainerLowest
                },
              ),
              elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
              border = BorderStroke(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) {
                  MaterialTheme.colorScheme.secondary
                } else {
                  MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                },
              ),
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  onSelectTab(tab.id)
                  onDismiss()
                }
                .testTag("tab_item_${tab.id}"),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(start = LoadersSpacing.sm, end = 4.dp, top = LoadersSpacing.sm, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = if (tab.isIncognito) Icons.Outlined.VisibilityOff else Icons.Outlined.Public,
                    contentDescription = null,
                    tint = if (tab.isIncognito) {
                      MaterialTheme.colorScheme.secondary
                    } else {
                      MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(16.dp),
                  )
                  if (tab.isIncognito) {
                    Surface(
                      shape = PillShape,
                      color = MaterialTheme.colorScheme.surfaceContainerHighest,
                      tonalElevation = 0.dp,
                      shadowElevation = 0.dp,
                    ) {
                      Text(
                        text = stringResource(
                          if (isPrivateIsolated) R.string.browser_private_badge else R.string.browser_private_limited_badge,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                      )
                    }
                  }
                }
                Text(
                  text = title,
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = LoadersSpacing.xs),
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = host.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  IconButton(
                    onClick = { onCloseTab(tab.id) },
                    modifier = Modifier.testTag("close_tab_${tab.id}"),
                  ) {
                    Icon(
                      imageVector = Icons.Default.Close,
                      contentDescription = stringResource(R.string.browser_tabs_close),
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
