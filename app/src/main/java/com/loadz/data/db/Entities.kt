package com.loadz.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.loadz.domain.model.ComponentType
import com.loadz.domain.model.ComponentUpdateStatus
import com.loadz.domain.model.ComponentUpdateStrategy
import com.loadz.domain.model.DownloadStatus

@Entity(
  tableName = "download_tasks",
  // Every screen asks the table two questions: "what is still running" and "newest first". Without
  // these, each of those is a full scan of every row ever downloaded.
  indices = [
    Index(value = ["status"]),
    Index(value = ["createdAt"]),
    Index(value = ["playlistId"]),
  ],
)
data class DownloadTaskEntity(
  @PrimaryKey val id: String,
  val sourceUrl: String,
  val extractorKey: String,
  val title: String,
  val thumbnailUrl: String?,
  val durationSeconds: Long?,
  val selectedFormatId: String,
  val videoFormatId: String?,
  val audioFormatId: String?,
  val container: String,
  val qualityLabel: String,
  val isAudioOnly: Boolean,
  val requiresMerge: Boolean,
  val outputFileName: String,
  val temporaryFilePath: String,
  val finalUri: String?,
  val status: DownloadStatus,
  val progressPercent: Float,
  val downloadedBytes: Long,
  val estimatedTotalBytes: Long?,
  val speedBytesPerSecond: Long?,
  val etaSeconds: Long?,
  val supportsResume: Boolean,
  val createdAt: Long,
  val updatedAt: Long,
  val lastErrorCode: String?,
  val lastErrorMessage: String?,
  val lastErrorDetail: String? = null,
  val expectsAudio: Boolean = true,
  val preset: String = "BEST_AVAILABLE",
  val audioOutputFormat: String = "M4A",
  val audioBitratePreset: String = "ORIGINAL",
  val audioSampleRate: String = "ORIGINAL",
  val audioChannelMode: String = "ORIGINAL",
  val playlistId: String? = null,
  val playlistTitle: String? = null,
  val playlistIndex: Int? = null,
  val downloadSubtitles: Boolean = false,
  val subtitleMode: String = "SIDE_CAR",
  val subtitleLanguage: String? = null,
  val subtitleSidecarUri: String? = null,
)

@Entity(tableName = "component_info")
data class ComponentInfoEntity(
  @PrimaryKey val componentId: String,
  val displayName: String,
  val installedVersion: String,
  val latestKnownVersion: String?,
  val sourceRepository: String,
  val releasePageUrl: String,
  val lastCheckedAt: Long?,
  val lastUpdatedAt: Long?,
  val updateStatus: ComponentUpdateStatus,
  val checksum: String?,
  val componentType: ComponentType,
  val updateStrategy: ComponentUpdateStrategy,
  val releaseNotes: String?,
  val updateSizeBytes: Long?,
  val downloadAssetUrl: String?,
  val canRollback: Boolean,
  val updateAttemptStartedAt: Long? = null,
)

@Entity(tableName = "update_history")
data class UpdateHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val componentId: String,
  val componentName: String,
  val fromVersion: String,
  val toVersion: String,
  val sourceUrl: String,
  val succeeded: Boolean,
  val message: String,
  val timestamp: Long,
)

@Entity(
  tableName = "browser_history",
  indices = [
    Index(value = ["visitedAt"]),
    Index(value = ["url"]),
  ],
)
data class BrowserHistoryEntity(
  @PrimaryKey val id: String,
  val url: String,
  val title: String?,
  val visitedAt: Long,
  val visitCount: Int = 1,
)

@Entity(
  tableName = "browser_bookmarks",
  indices = [
    Index(value = ["url"], unique = true),
    Index(value = ["updatedAt"]),
  ],
)
data class BrowserBookmarkEntity(
  @PrimaryKey val id: String,
  val url: String,
  val title: String,
  val createdAt: Long,
  val updatedAt: Long,
)
