package com.loadz.browser.domain

import kotlinx.coroutines.flow.Flow

interface BrowserRepository {
  fun observeHistory(): Flow<List<BrowserHistoryItem>>
  fun observeRecentHistory(limit: Int = 8): Flow<List<BrowserHistoryItem>>
  suspend fun recordVisit(url: String, title: String?)
  suspend fun deleteHistoryItem(id: String)
  suspend fun clearHistory()
  suspend fun pruneHistoryOlderThan(retentionMillis: Long)

  fun observeBookmarks(): Flow<List<BrowserBookmarkItem>>
  fun observeIsBookmarked(url: String): Flow<Boolean>
  suspend fun addOrUpdateBookmark(url: String, title: String): Boolean
  suspend fun updateBookmark(id: String, title: String, url: String): Boolean
  suspend fun removeBookmarkById(id: String)
  suspend fun removeBookmarkByUrl(url: String)
}
