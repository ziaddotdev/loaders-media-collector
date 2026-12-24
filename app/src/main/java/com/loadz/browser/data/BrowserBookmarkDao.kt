package com.loadz.browser.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.loadz.data.db.BrowserBookmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BrowserBookmarkDao {
  @Query("SELECT * FROM browser_bookmarks ORDER BY updatedAt DESC")
  fun observeAll(): Flow<List<BrowserBookmarkEntity>>

  @Query("SELECT * FROM browser_bookmarks WHERE url = :url LIMIT 1")
  suspend fun findByUrl(url: String): BrowserBookmarkEntity?

  @Query("SELECT EXISTS(SELECT 1 FROM browser_bookmarks WHERE url = :url)")
  fun observeIsBookmarked(url: String): Flow<Boolean>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: BrowserBookmarkEntity)

  @Query("UPDATE browser_bookmarks SET title = :title, url = :url, updatedAt = :updatedAt WHERE id = :id")
  suspend fun updateBookmark(id: String, title: String, url: String, updatedAt: Long)

  @Query("DELETE FROM browser_bookmarks WHERE id = :id")
  suspend fun deleteById(id: String)

  @Query("DELETE FROM browser_bookmarks WHERE url = :url")
  suspend fun deleteByUrl(url: String)
}
