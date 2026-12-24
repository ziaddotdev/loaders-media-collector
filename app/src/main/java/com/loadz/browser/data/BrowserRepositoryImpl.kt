package com.loadz.browser.data

import com.loadz.browser.domain.BrowserBookmarkItem
import com.loadz.browser.domain.BrowserHistoryItem
import com.loadz.browser.domain.BrowserRepository
import com.loadz.browser.domain.BrowserUrlPolicy
import com.loadz.data.db.BrowserBookmarkEntity
import com.loadz.data.db.BrowserHistoryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.UUID

class BrowserRepositoryImpl(
  private val historyDao: BrowserHistoryDao,
  private val bookmarkDao: BrowserBookmarkDao,
) : BrowserRepository {

  override fun observeHistory(): Flow<List<BrowserHistoryItem>> =
    historyDao.observeAll().map { rows -> rows.map { it.toDomain() } }

  override fun observeRecentHistory(limit: Int): Flow<List<BrowserHistoryItem>> =
    historyDao.observeRecent(limit).map { rows -> rows.map { it.toDomain() } }

  override suspend fun recordVisit(url: String, title: String?) {
    val sanitized = BrowserUrlPolicy.sanitizeUrlForHistory(url) ?: return
    val existing = historyDao.findByUrl(sanitized)
    val now = System.currentTimeMillis()
    val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
    if (existing != null) {
      historyDao.upsert(
        existing.copy(
          title = cleanTitle ?: existing.title,
          visitedAt = now,
          visitCount = existing.visitCount + 1,
        ),
      )
    } else {
      historyDao.upsert(
        BrowserHistoryEntity(
          id = UUID.randomUUID().toString(),
          url = sanitized,
          title = cleanTitle,
          visitedAt = now,
          visitCount = 1,
        ),
      )
    }
  }

  override suspend fun deleteHistoryItem(id: String) {
    historyDao.deleteById(id)
  }

  override suspend fun clearHistory() {
    historyDao.clearAll()
  }

  override suspend fun pruneHistoryOlderThan(retentionMillis: Long) {
    if (retentionMillis <= 0L) return
    val cutoff = System.currentTimeMillis() - retentionMillis
    historyDao.deleteOlderThan(cutoff)
  }

  override fun observeBookmarks(): Flow<List<BrowserBookmarkItem>> =
    bookmarkDao.observeAll().map { rows -> rows.map { it.toDomain() } }

  override fun observeIsBookmarked(url: String): Flow<Boolean> {
    if (!BrowserUrlPolicy.isHttpOrHttps(url)) return flowOf(false)
    return bookmarkDao.observeIsBookmarked(url.trim())
  }

  override suspend fun addOrUpdateBookmark(url: String, title: String): Boolean {
    val trimmedUrl = url.trim()
    if (!BrowserUrlPolicy.isHttpOrHttps(trimmedUrl)) return false
    val now = System.currentTimeMillis()
    val cleanTitle = title.trim().ifEmpty {
      BrowserUrlPolicy.extractHost(trimmedUrl) ?: trimmedUrl
    }
    val existing = bookmarkDao.findByUrl(trimmedUrl)
    if (existing != null) {
      bookmarkDao.updateBookmark(
        id = existing.id,
        title = cleanTitle,
        url = trimmedUrl,
        updatedAt = now,
      )
    } else {
      bookmarkDao.upsert(
        BrowserBookmarkEntity(
          id = UUID.randomUUID().toString(),
          url = trimmedUrl,
          title = cleanTitle,
          createdAt = now,
          updatedAt = now,
        ),
      )
    }
    return true
  }

  override suspend fun updateBookmark(id: String, title: String, url: String): Boolean {
    val trimmedUrl = url.trim()
    if (!BrowserUrlPolicy.isHttpOrHttps(trimmedUrl)) return false
    val cleanTitle = title.trim().ifEmpty {
      BrowserUrlPolicy.extractHost(trimmedUrl) ?: trimmedUrl
    }
    val duplicate = bookmarkDao.findByUrl(trimmedUrl)
    if (duplicate != null && duplicate.id != id) {
      // Prevent accidental duplicate URLs by removing the old duplicate and keeping edited entry
      bookmarkDao.deleteById(duplicate.id)
    }
    bookmarkDao.updateBookmark(
      id = id,
      title = cleanTitle,
      url = trimmedUrl,
      updatedAt = System.currentTimeMillis(),
    )
    return true
  }

  override suspend fun removeBookmarkById(id: String) {
    bookmarkDao.deleteById(id)
  }

  override suspend fun removeBookmarkByUrl(url: String) {
    bookmarkDao.deleteByUrl(url.trim())
  }

  private fun BrowserHistoryEntity.toDomain(): BrowserHistoryItem =
    BrowserHistoryItem(
      id = id,
      url = url,
      title = title,
      visitedAt = visitedAt,
      visitCount = visitCount,
    )

  private fun BrowserBookmarkEntity.toDomain(): BrowserBookmarkItem =
    BrowserBookmarkItem(
      id = id,
      url = url,
      title = title,
      createdAt = createdAt,
      updatedAt = updatedAt,
    )
}
