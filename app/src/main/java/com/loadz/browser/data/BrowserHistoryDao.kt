package com.loadz.browser.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.loadz.data.db.BrowserHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BrowserHistoryDao {
  @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC")
  fun observeAll(): Flow<List<BrowserHistoryEntity>>

  @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC LIMIT :limit")
  fun observeRecent(limit: Int): Flow<List<BrowserHistoryEntity>>

  @Query("SELECT * FROM browser_history WHERE url = :url LIMIT 1")
  suspend fun findByUrl(url: String): BrowserHistoryEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: BrowserHistoryEntity)

  @Query("DELETE FROM browser_history WHERE id = :id")
  suspend fun deleteById(id: String)

  @Query("DELETE FROM browser_history WHERE visitedAt < :olderThanMillis")
  suspend fun deleteOlderThan(olderThanMillis: Long)

  @Query("DELETE FROM browser_history")
  suspend fun clearAll()
}
