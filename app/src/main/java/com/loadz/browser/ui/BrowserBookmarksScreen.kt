package com.loadz.browser.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.browser.domain.BrowserBookmarkItem
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.ui.components.LoadersEmptyState
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTooltipIconButton
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.theme.accentContent

@Composable
fun BrowserBookmarksScreen(
  bookmarks: List<BrowserBookmarkItem>,
  onOpenUrl: (String) -> Unit,
  onUpdateBookmark: (id: String, title: String, url: String, onInvalidUrl: () -> Unit) -> Unit,
  onDeleteBookmark: (String) -> Unit,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onNavigateBack)
  val context = LocalContext.current
  var editingBookmark by remember { mutableStateOf<BrowserBookmarkItem?>(null) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.browser_bookmarks_title),
        onNavigateBack = onNavigateBack,
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      if (bookmarks.isEmpty()) {
        LoadersEmptyState(
          icon = Icons.Default.Bookmarks,
          title = stringResource(R.string.browser_bookmarks_title),
          body = stringResource(R.string.browser_bookmarks_empty),
          modifier = Modifier
            .widthIn(max = 720.dp)
            .padding(LoadersSpacing.md),
        )
      } else {
        LazyColumn(
          modifier = Modifier
            .widthIn(max = 720.dp)
            .fillMaxSize()
            .testTag("browser_bookmarks_list"),
          contentPadding = PaddingValues(bottom = LoadersSpacing.xl),
        ) {
          items(bookmarks, key = { it.id }) { item ->
            val host = BrowserUrlPolicy.extractHost(item.url) ?: item.url
            var menuExpanded by remember(item.id) { mutableStateOf(false) }

            ListItem(
              colors = ListItemDefaults.colors(
                containerColor = MaterialTheme.colorScheme.background,
              ),
              leadingContent = {
                Icon(
                  imageVector = Icons.Default.Bookmark,
                  contentDescription = null,
                  tint = MaterialTheme.accentContent,
                  modifier = Modifier.size(20.dp),
                )
              },
              headlineContent = {
                Text(
                  text = item.title,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              supportingContent = {
                Text(
                  text = host,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              trailingContent = {
                Box {
                  val moreLabel = stringResource(R.string.action_more)
                  LoadersTooltipIconButton(
                    tooltipText = moreLabel,
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("bookmark_menu_${item.id}"),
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
                    DropdownMenuItem(
                      text = { Text(stringResource(R.string.action_open)) },
                      leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                      onClick = {
                        menuExpanded = false
                        onOpenUrl(item.url)
                      },
                    )
                    DropdownMenuItem(
                      text = { Text(stringResource(R.string.browser_bookmark_edit)) },
                      leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                      onClick = {
                        menuExpanded = false
                        editingBookmark = item
                      },
                      modifier = Modifier.testTag("edit_bookmark_${item.id}"),
                    )
                    DropdownMenuItem(
                      text = { Text(stringResource(R.string.error_copy_link)) },
                      leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                      onClick = {
                        menuExpanded = false
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText(item.title, item.url))
                      },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                      text = { Text(stringResource(R.string.action_delete)) },
                      leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                      onClick = {
                        menuExpanded = false
                        onDeleteBookmark(item.id)
                      },
                      modifier = Modifier.testTag("delete_bookmark_${item.id}"),
                    )
                  }
                }
              },
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenUrl(item.url) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
          }
        }
      }
    }
  }

  editingBookmark?.let { target ->
    var titleInput by remember(target.id) { mutableStateOf(target.title) }
    var urlInput by remember(target.id) { mutableStateOf(target.url) }
    var urlError by remember(target.id) { mutableStateOf(false) }
    val invalidUrlMessage = stringResource(R.string.browser_bookmark_invalid_url)

    AlertDialog(
      onDismissRequest = { editingBookmark = null },
      tonalElevation = 0.dp,
      title = { Text(stringResource(R.string.browser_bookmark_edit)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = titleInput,
            onValueChange = { titleInput = it },
            label = { Text(stringResource(R.string.browser_bookmark_title_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = urlInput,
            onValueChange = {
              urlInput = it
              urlError = false
            },
            label = { Text(stringResource(R.string.browser_bookmark_url_label)) },
            isError = urlError,
            supportingText = if (urlError) {
              { Text(invalidUrlMessage) }
            } else {
              null
            },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .semantics {
                if (urlError) {
                  error(invalidUrlMessage)
                }
              },
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (!BrowserUrlPolicy.isHttpOrHttps(urlInput)) {
              urlError = true
            } else {
              onUpdateBookmark(target.id, titleInput, urlInput) {
                urlError = true
              }
              editingBookmark = null
            }
          },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("save_bookmark_button"),
        ) {
          Text(stringResource(R.string.browser_bookmark_save))
        }
      },
      dismissButton = {
        TextButton(
          onClick = { editingBookmark = null },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }
}
