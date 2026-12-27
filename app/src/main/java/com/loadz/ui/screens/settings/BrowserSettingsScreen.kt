package com.loadz.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.domain.model.BrowserHomePageMode
import com.loadz.domain.model.ExternalLinkPolicy
import com.loadz.domain.model.SearchEngineOption
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersSelectableOptionRow
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTopBar

/**
 * Callbacks the browser settings screen needs, so the screen can be rendered from a ui state alone.
 */
class BrowserSettingsActions(
  val setJavaScriptEnabled: (Boolean) -> Unit = {},
  val setCookiesEnabled: (Boolean) -> Unit = {},
  val setSafeBrowsingEnabled: (Boolean) -> Unit = {},
  val setHomePage: (BrowserHomePageMode, String?) -> Unit = { _, _ -> },
  val clearHistory: () -> Unit = {},
  val clearSiteData: () -> Unit = {},
  val setSearchEngine: (SearchEngineOption) -> Unit = {},
  val setExternalLinkPolicy: (ExternalLinkPolicy) -> Unit = {},
)

@Composable
fun BrowserSettingsScreen(
  viewModel: SettingsViewModel,
  onNavigateBack: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  LaunchedEffect(uiState.actionMessage) {
    uiState.actionMessage?.let {
      onShowMessage(it)
      viewModel.consumeMessage()
    }
  }

  BrowserSettingsContent(
    uiState = uiState,
    actions = remember(viewModel) {
      BrowserSettingsActions(
        setJavaScriptEnabled = { viewModel.setBrowserJavaScriptEnabled(it) },
        setCookiesEnabled = { viewModel.setBrowserCookiesEnabled(it) },
        setSafeBrowsingEnabled = { viewModel.setBrowserSafeBrowsingEnabled(it) },
        setHomePage = { a, b -> viewModel.setBrowserHomePage(a, b) },
        clearHistory = { viewModel.clearBrowserHistory() },
        clearSiteData = { viewModel.clearBrowserSiteData() },
        setSearchEngine = { viewModel.setBrowserSearchEngine(it) },
        setExternalLinkPolicy = { viewModel.setBrowserExternalLinkPolicy(it) },
      )
    },
    onNavigateBack = onNavigateBack,
    onShowMessage = onShowMessage,
    modifier = modifier,
  )
}

@Composable
fun BrowserSettingsContent(
  uiState: SettingsUiState,
  actions: BrowserSettingsActions,
  onNavigateBack: () -> Unit,
  onShowMessage: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val settings = uiState.settings
  val haptics = LocalHapticFeedback.current

  var showSearchEngineSheet by remember { mutableStateOf(false) }
  var showBrowserHomeDialog by remember { mutableStateOf(false) }
  var showClearHistoryDialog by remember { mutableStateOf(false) }
  var showClearSiteDataDialog by remember { mutableStateOf(false) }


  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.settings_section_browser),
        onNavigateBack = onNavigateBack,
      )
    },
  ) { padding ->
    LazyColumn(
      modifier = Modifier
        .widthIn(max = LoadersAdaptiveSpecs.ContentMaxWidth)
        .fillMaxSize()
        .testTag("settings_lazy_list"),
      contentPadding = padding,
    ) {
      item {
        SettingsPickerRow(
          titleRes = R.string.settings_browser_search_engine,
          currentLabel = settings.browser.searchEngine.displayName,
          leadingIcon = Icons.Outlined.Search,
          onClick = { showSearchEngineSheet = true },
          modifier = Modifier.testTag("settings_browser_search_engine_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        val customHomeUrl = settings.browser.customHomeUrl
        val homePageLabel = if (settings.browser.homePageMode == BrowserHomePageMode.CUSTOM_URL &&
          !customHomeUrl.isNullOrBlank()
        ) {
          customHomeUrl
        } else {
          stringResource(R.string.settings_browser_home_internal)
        }
        SettingsPickerRow(
          titleRes = R.string.settings_browser_home_page,
          currentLabel = homePageLabel,
          leadingIcon = Icons.Outlined.Home,
          onClick = { showBrowserHomeDialog = true },
          modifier = Modifier.testTag("settings_browser_home_page_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SettingsSegmentedRow(
          titleRes = R.string.settings_browser_external_links,
          leadingIcon = Icons.AutoMirrored.Filled.OpenInNew,
          options = listOf(
            ExternalLinkPolicy.ASK to stringResource(R.string.settings_browser_external_ask),
            ExternalLinkPolicy.BLOCK to stringResource(R.string.settings_browser_external_block),
          ),
          selected = settings.browser.externalLinkPolicy,
          onSelect = actions.setExternalLinkPolicy,
          modifier = Modifier.testTag("settings_browser_external_links_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SettingsSwitchRow(
          titleRes = R.string.settings_browser_js,
          supportingRes = R.string.settings_browser_js_desc,
          leadingIcon = Icons.Outlined.Code,
          checked = settings.browser.javaScriptEnabled,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setJavaScriptEnabled(it)
          },
          modifier = Modifier.testTag("settings_browser_js_switch"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SettingsSwitchRow(
          titleRes = R.string.settings_browser_cookies,
          supportingRes = R.string.settings_browser_cookies_desc,
          leadingIcon = Icons.Outlined.Cookie,
          checked = settings.browser.cookiesEnabled,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setCookiesEnabled(it)
          },
          modifier = Modifier.testTag("settings_browser_cookies_switch"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SettingsSwitchRow(
          titleRes = R.string.settings_browser_safe_browsing,
          supportingRes = R.string.settings_browser_safe_browsing_desc,
          leadingIcon = Icons.Outlined.Shield,
          checked = settings.browser.safeBrowsingEnabled,
          onChange = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.setSafeBrowsingEnabled(it)
          },
          modifier = Modifier.testTag("settings_browser_safe_browsing_switch"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        ListItem(
          headlineContent = { Text(stringResource(R.string.settings_browser_clear_history)) },
          leadingContent = { Icon(Icons.Outlined.History, contentDescription = null) },
          colors = transparentSettingsListItemColors(),
          modifier = Modifier
            .fillMaxWidth()
            .clickable { showClearHistoryDialog = true }
            .testTag("settings_browser_clear_history_row"),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        ListItem(
          headlineContent = { Text(stringResource(R.string.settings_browser_clear_site_data)) },
          supportingContent = { Text(stringResource(R.string.settings_browser_clear_site_data_desc)) },
          leadingContent = { Icon(Icons.Outlined.DeleteSweep, contentDescription = null) },
          colors = transparentSettingsListItemColors(),
          modifier = Modifier
            .fillMaxWidth()
            .clickable { showClearSiteDataDialog = true }
            .testTag("settings_browser_clear_site_data_row"),
        )
      }
    }
  }

  if (showSearchEngineSheet) {
    SettingsChoiceSheet(
      title = stringResource(R.string.settings_browser_search_engine),
      options = SearchEngineOption.entries.map { it to it.displayName },
      selected = settings.browser.searchEngine,
      onSelect = actions.setSearchEngine,
      onDismiss = { showSearchEngineSheet = false },
    )
  }

  if (showBrowserHomeDialog) {
    var mode by remember { mutableStateOf(settings.browser.homePageMode) }
    var urlText by remember { mutableStateOf(settings.browser.customHomeUrl.orEmpty()) }
    var urlError by remember { mutableStateOf(false) }
    val invalidUrlMsg = stringResource(R.string.browser_bookmark_invalid_url)

    AlertDialog(
      onDismissRequest = { showBrowserHomeDialog = false },
      tonalElevation = 0.dp,
      title = { Text(stringResource(R.string.settings_browser_home_page)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs)) {
          LoadersSelectableOptionRow(
            label = stringResource(R.string.settings_browser_home_internal),
            selected = mode == BrowserHomePageMode.INTERNAL_HOME,
            onClick = {
              mode = BrowserHomePageMode.INTERNAL_HOME
              urlError = false
            },
          )
          LoadersSelectableOptionRow(
            label = stringResource(R.string.settings_browser_home_custom),
            selected = mode == BrowserHomePageMode.CUSTOM_URL,
            onClick = { mode = BrowserHomePageMode.CUSTOM_URL },
          )
          if (mode == BrowserHomePageMode.CUSTOM_URL) {
            OutlinedTextField(
              value = urlText,
              onValueChange = {
                urlText = it
                urlError = false
              },
              placeholder = { Text(stringResource(R.string.settings_browser_home_custom_hint)) },
              isError = urlError,
              supportingText = if (urlError) { { Text(invalidUrlMsg) } } else null,
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .semantics {
                  if (urlError) error(invalidUrlMsg)
                },
            )
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (mode == BrowserHomePageMode.CUSTOM_URL) {
              val trimmed = urlText.trim()
              if (!BrowserUrlPolicy.isHttpOrHttps(trimmed)) {
                urlError = true
                return@TextButton
              }
              actions.setHomePage(BrowserHomePageMode.CUSTOM_URL, trimmed)
            } else {
              actions.setHomePage(BrowserHomePageMode.INTERNAL_HOME, settings.browser.customHomeUrl)
            }
            showBrowserHomeDialog = false
          },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.browser_bookmark_save))
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showBrowserHomeDialog = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }

  if (showClearHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showClearHistoryDialog = false },
      tonalElevation = 0.dp,
      title = { Text(stringResource(R.string.browser_history_clear_all)) },
      text = { Text(stringResource(R.string.browser_history_clear_confirm)) },
      confirmButton = {
        TextButton(
          onClick = {
            showClearHistoryDialog = false
            actions.clearHistory()
          },
        ) {
          Text(stringResource(R.string.dialog_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearHistoryDialog = false }) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }

  if (showClearSiteDataDialog) {
    AlertDialog(
      onDismissRequest = { showClearSiteDataDialog = false },
      tonalElevation = 0.dp,
      title = { Text(stringResource(R.string.settings_browser_clear_site_data)) },
      text = { Text(stringResource(R.string.settings_browser_clear_site_data_confirm)) },
      confirmButton = {
        TextButton(
          onClick = {
            showClearSiteDataDialog = false
            actions.clearSiteData()
          },
        ) {
          Text(stringResource(R.string.dialog_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearSiteDataDialog = false }) {
          Text(stringResource(R.string.dialog_cancel))
        }
      },
    )
  }
}
