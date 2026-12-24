package com.loadz.browser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.browser.domain.BrowserHistoryItem
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.core.Formatters
import com.loadz.ui.components.LoadersEmptyState
import com.loadz.ui.components.LoadersSectionHeader
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTooltipIconButton
import com.loadz.ui.components.LoadersTopBar
import java.util.Calendar

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowserHistoryScreen(
  historyItems: List<BrowserHistoryItem>,
  onOpenUrl: (String) -> Unit,
  onDeleteItem: (String) -> Unit,
  onClearAll: () -> Unit,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onNavigateBack)
  var showClearConfirm by remember { mutableStateOf(false) }

  val todayLabel = stringResource(R.string.browser_history_today)
  val yesterdayLabel = stringResource(R.string.browser_history_yesterday)
  val olderLabel = stringResource(R.string.browser_history_older)

  val groupedHistory = remember(historyItems, todayLabel, yesterdayLabel, olderLabel) {
    groupHistoryByDay(
      items = historyItems,
      todayLabel = todayLabel,
      yesterdayLabel = yesterdayLabel,
      olderLabel = olderLabel,
    )
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.browser_history_title),
        onNavigateBack = onNavigateBack,
        actions = {
          if (historyItems.isNotEmpty()) {
            val clearAllLabel = stringResource(R.string.browser_history_clear_all)
            LoadersTooltipIconButton(
              tooltipText = clearAllLabel,
              onClick = { showClearConfirm = true },
              modifier = Modifier.testTag("history_clear_all_button"),
            ) {
              Icon(
                imageVector = Icons.Default.DeleteSweep,
                contentDescription = clearAllLabel,
              )
            }
          }
        },
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      if (historyItems.isEmpty()) {
        LoadersEmptyState(
          icon = Icons.Default.History,
          title = stringResource(R.string.browser_history_title),
          body = stringResource(R.string.browser_history_empty),
          modifier = Modifier
            .widthIn(max = 720.dp)
            .padding(LoadersSpacing.md),
        )
      } else {
        LazyColumn(
          modifier = Modifier
            .widthIn(max = 720.dp)
            .fillMaxSize()
            .testTag("browser_history_list"),
          contentPadding = PaddingValues(bottom = LoadersSpacing.xl),
        ) {
          groupedHistory.forEach { (sectionLabel, itemsForDay) ->
            stickyHeader(key = "header_$sectionLabel") {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .background(MaterialTheme.colorScheme.background)
                  .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xxs),
              ) {
                LoadersSectionHeader(title = sectionLabel)
              }
            }
            items(itemsForDay, key = { it.id }) { item ->
              val host = BrowserUrlPolicy.extractHost(item.url) ?: item.url
              val deleteLabel = stringResource(R.string.action_delete)
              val dismissState = rememberSwipeToDismissBoxState()

              LaunchedEffect(dismissState.currentValue) {
                if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                  onDeleteItem(item.id)
                }
              }

              SwipeToDismissBox(
                state = dismissState,
                enableDismissFromStartToEnd = false,
                enableDismissFromEndToStart = true,
                backgroundContent = {
                  Row(
                    modifier = Modifier
                      .fillMaxSize()
                      .background(MaterialTheme.colorScheme.errorContainer)
                      .padding(horizontal = LoadersSpacing.lg),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      imageVector = Icons.Default.Delete,
                      contentDescription = deleteLabel,
                      tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                  }
                },
              ) {
                ListItem(
                  colors = ListItemDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.background,
                  ),
                  leadingContent = {
                    Icon(
                      imageVector = Icons.Outlined.Public,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(20.dp),
                    )
                  },
                  headlineContent = {
                    Text(
                      text = item.title?.takeIf { it.isNotBlank() } ?: host,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  supportingContent = {
                    Text(
                      text = "$host · ${Formatters.formatTimestamp(item.visitedAt)}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  trailingContent = {
                    LoadersTooltipIconButton(
                      tooltipText = deleteLabel,
                      onClick = { onDeleteItem(item.id) },
                      modifier = Modifier.testTag("delete_history_${item.id}"),
                    ) {
                      Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = deleteLabel,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  },
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenUrl(item.url) },
                )
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            }
          }
        }
      }
    }
  }

  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      tonalElevation = 0.dp,
      title = { Text(stringResource(R.string.browser_history_clear_all)) },
      text = { Text(stringResource(R.string.browser_history_clear_confirm)) },
      confirmButton = {
        TextButton(
          onClick = {
            showClearConfirm = false
            onClearAll()
          },
          modifier = Modifier.testTag("confirm_clear_history_button"),
        ) {
          Text(stringResource(R.string.dialog_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearConfirm = false }) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }
}

private fun groupHistoryByDay(
  items: List<BrowserHistoryItem>,
  todayLabel: String,
  yesterdayLabel: String,
  olderLabel: String,
): LinkedHashMap<String, List<BrowserHistoryItem>> {
  val now = Calendar.getInstance()
  val todayYear = now.get(Calendar.YEAR)
  val todayDay = now.get(Calendar.DAY_OF_YEAR)

  val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
  val yesterdayYear = yesterday.get(Calendar.YEAR)
  val yesterdayDay = yesterday.get(Calendar.DAY_OF_YEAR)

  val itemCal = Calendar.getInstance()
  val grouped = LinkedHashMap<String, MutableList<BrowserHistoryItem>>()

  for (item in items) {
    itemCal.timeInMillis = item.visitedAt
    val itemYear = itemCal.get(Calendar.YEAR)
    val itemDay = itemCal.get(Calendar.DAY_OF_YEAR)
    val bucket = when {
      itemYear == todayYear && itemDay == todayDay -> todayLabel
      itemYear == yesterdayYear && itemDay == yesterdayDay -> yesterdayLabel
      else -> olderLabel
    }
    grouped.getOrPut(bucket) { mutableListOf() }.add(item)
  }

  return LinkedHashMap<String, List<BrowserHistoryItem>>().apply {
    grouped.forEach { (key, list) -> put(key, list) }
  }
}
