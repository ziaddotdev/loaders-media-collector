package com.loadz.browser.tabs

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

data class BrowserTabsSnapshot(
  val tabs: List<BrowserTabState> = emptyList(),
  val activeTabId: String? = null,
) {
  val activeTab: BrowserTabState?
    get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
}

/**
 * Manages browser tab metadata and enforces a strict cap on active live WebView instances
 * by notifying listeners when tabs are evicted or closed.
 */
class BrowserTabManager(
  private val maxActiveWebViews: Int = DEFAULT_MAX_ACTIVE_WEBVIEWS,
) {
  private val _snapshot = MutableStateFlow(
    BrowserTabsSnapshot().let {
      val initial = createTabState(initialUrl = null, isIncognito = false)
      BrowserTabsSnapshot(tabs = listOf(initial), activeTabId = initial.id)
    },
  )
  val snapshot: StateFlow<BrowserTabsSnapshot> = _snapshot.asStateFlow()

  private val mruOrder = ArrayDeque<String>()
  private val _evictTabEvents = MutableStateFlow<List<String>>(emptyList())
  val evictTabEvents: StateFlow<List<String>> = _evictTabEvents.asStateFlow()

  init {
    _snapshot.value.activeTabId?.let { mruOrder.addLast(it) }
  }

  fun openNewTab(
    initialUrl: String? = null,
    isIncognito: Boolean = false,
    activate: Boolean = true,
  ): BrowserTabState {
    val tab = createTabState(initialUrl = initialUrl, isIncognito = isIncognito)
    _snapshot.update { current ->
      val updated = current.tabs + tab
      BrowserTabsSnapshot(
        tabs = updated,
        activeTabId = if (activate || current.activeTabId == null) tab.id else current.activeTabId,
      )
    }
    if (activate) {
      touchTabMru(tab.id)
    }
    return tab
  }

  fun selectTab(tabId: String) {
    _snapshot.update { current ->
      if (current.tabs.none { it.id == tabId }) current
      else current.copy(activeTabId = tabId)
    }
    touchTabMru(tabId)
  }

  fun updateTab(tabId: String, transform: (BrowserTabState) -> BrowserTabState) {
    _snapshot.update { current ->
      val idx = current.tabs.indexOfFirst { it.id == tabId }
      if (idx < 0) return@update current
      val mutable = current.tabs.toMutableList()
      mutable[idx] = transform(mutable[idx])
      current.copy(tabs = mutable)
    }
  }

  fun closeTab(tabId: String): Boolean {
    var closedLastPrivate = false
    val hadTab = _snapshot.value.tabs.any { it.id == tabId }
    if (!hadTab) return false

    _snapshot.update { current ->
      val closing = current.tabs.firstOrNull { it.id == tabId }
      val remaining = current.tabs.filterNot { it.id == tabId }
      if (closing?.isIncognito == true && remaining.none { it.isIncognito }) {
        closedLastPrivate = true
      }
      if (remaining.isEmpty()) {
        val fallback = createTabState(initialUrl = null, isIncognito = false)
        mruOrder.clear()
        mruOrder.addLast(fallback.id)
        BrowserTabsSnapshot(tabs = listOf(fallback), activeTabId = fallback.id)
      } else {
        mruOrder.remove(tabId)
        val nextActive = if (current.activeTabId == tabId) {
          remaining.lastOrNull()?.id
        } else {
          current.activeTabId
        }
        nextActive?.let { touchTabMruLocked(it) }
        BrowserTabsSnapshot(tabs = remaining, activeTabId = nextActive)
      }
    }
    enqueueEviction(tabId)
    return closedLastPrivate
  }

  fun closeAllTabs(createFreshNormalTab: Boolean = true): Boolean {
    val hadIncognito = _snapshot.value.tabs.any { it.isIncognito }
    val oldIds = _snapshot.value.tabs.map { it.id }
    mruOrder.clear()
    _snapshot.value = if (createFreshNormalTab) {
      val fresh = createTabState(initialUrl = null, isIncognito = false)
      mruOrder.addLast(fresh.id)
      BrowserTabsSnapshot(tabs = listOf(fresh), activeTabId = fresh.id)
    } else {
      BrowserTabsSnapshot()
    }
    oldIds.forEach { enqueueEviction(it) }
    return hadIncognito
  }

  fun consumeEvictions(tabIds: List<String>) {
    if (tabIds.isEmpty()) return
    _evictTabEvents.update { current -> current.filterNot { it in tabIds } }
  }

  fun activeTabIdsWithinPool(): Set<String> {
    return mruOrder.takeLast(maxActiveWebViews).toSet()
  }

  private fun touchTabMru(tabId: String) {
    touchTabMruLocked(tabId)
    while (mruOrder.size > maxActiveWebViews) {
      val evicted = mruOrder.removeFirst()
      enqueueEviction(evicted)
    }
  }

  private fun touchTabMruLocked(tabId: String) {
    mruOrder.remove(tabId)
    mruOrder.addLast(tabId)
  }

  private fun enqueueEviction(tabId: String) {
    _evictTabEvents.update { current ->
      if (tabId in current) current else current + tabId
    }
  }

  private fun createTabState(initialUrl: String?, isIncognito: Boolean): BrowserTabState {
    return BrowserTabState(
      id = UUID.randomUUID().toString(),
      url = initialUrl,
      title = null,
      isLoading = false,
      progress = 0,
      isIncognito = isIncognito,
    )
  }

  companion object {
    const val DEFAULT_MAX_ACTIVE_WEBVIEWS = 3
  }
}
