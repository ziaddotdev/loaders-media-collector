package com.loadz.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ComponentDao {
  @Query("SELECT * FROM component_info ORDER BY componentType ASC")
  fun observeComponents(): Flow<List<ComponentInfoEntity>>

  @Query("SELECT * FROM component_info ORDER BY componentType ASC")
  suspend fun getAllOnce(): List<ComponentInfoEntity>

  @Query("SELECT * FROM component_info WHERE componentId = :id")
  suspend fun getById(id: String): ComponentInfoEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(items: List<ComponentInfoEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(item: ComponentInfoEntity)

  @Query("UPDATE component_info SET updateStatus = 'FAILED', updateAttemptStartedAt = NULL WHERE componentId = :id")
  suspend fun markFailed(id: String)

  @Query("UPDATE component_info SET updateAttemptStartedAt = :ts WHERE componentId = :id")
  suspend fun markAttemptStarted(id: String, ts: Long)

  @Query(
    "UPDATE component_info SET updateStatus = 'FAILED', updateAttemptStartedAt = NULL " +
      "WHERE componentId = :id AND updateStatus = 'UPDATING' AND updateAttemptStartedAt = :ts",
  )
  suspend fun clearAttemptIfStuck(id: String, ts: Long)

  @Query(
    "UPDATE component_info SET updateStatus = 'FAILED', updateAttemptStartedAt = NULL " +
      "WHERE updateStatus = 'UPDATING' AND (updateAttemptStartedAt IS NULL OR updateAttemptStartedAt < :olderThan)",
  )
  suspend fun sweepStaleUpdating(olderThan: Long): Int

  @Query("SELECT * FROM update_history ORDER BY timestamp DESC LIMIT 50")
  fun observeHistory(): Flow<List<UpdateHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHistory(entry: UpdateHistoryEntity)
}
