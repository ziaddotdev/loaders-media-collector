package com.loadz.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.loadz.domain.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {
  @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
  fun observeAllTasks(): Flow<List<DownloadTaskEntity>>

  @Query("SELECT * FROM download_tasks WHERE status = 'COMPLETED' ORDER BY updatedAt DESC")
  fun observeCompletedTasks(): Flow<List<DownloadTaskEntity>>

  @Query("SELECT * FROM download_tasks WHERE id = :id")
  suspend fun getTaskById(id: String): DownloadTaskEntity?

  @Query("SELECT * FROM download_tasks")
  suspend fun getAllTasksOnce(): List<DownloadTaskEntity>

  /**
   * The one question most callers had: is anything still running? They answered it by reading every
   * row and filtering in memory, twelve times over. This asks the database instead.
   */
  @Query(
    "SELECT COUNT(*) FROM download_tasks WHERE status IN ('QUEUED', 'EXTRACTING', 'READY', 'DOWNLOADING', 'MERGING', 'VERIFYING', 'RETRY_WAITING')",
  )
  suspend fun countActiveTasks(): Int

  @Query("SELECT * FROM download_tasks WHERE playlistId = :playlistId ORDER BY playlistIndex ASC, createdAt ASC")
  suspend fun getTasksByPlaylistId(playlistId: String): List<DownloadTaskEntity>

  @Query(
    "SELECT * FROM download_tasks WHERE status IN ('QUEUED', 'EXTRACTING', 'DOWNLOADING', 'MERGING', 'VERIFYING', 'RETRY_WAITING') ORDER BY createdAt ASC",
  )
  suspend fun getInterruptedActiveTasks(): List<DownloadTaskEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(task: DownloadTaskEntity)

  @Update
  suspend fun update(task: DownloadTaskEntity)

  @Query(
    "UPDATE download_tasks SET status = :status, progressPercent = :progressPercent, downloadedBytes = :downloadedBytes, estimatedTotalBytes = COALESCE(:estimatedTotalBytes, estimatedTotalBytes), speedBytesPerSecond = :speedBps, etaSeconds = :etaSeconds, updatedAt = :updatedAt WHERE id = :id",
  )
  suspend fun updateProgress(
    id: String,
    status: DownloadStatus,
    progressPercent: Float,
    downloadedBytes: Long,
    estimatedTotalBytes: Long?,
    speedBps: Long?,
    etaSeconds: Long?,
    updatedAt: Long,
  )

  @Query("DELETE FROM download_tasks WHERE id = :id")
  suspend fun deleteById(id: String)
}
