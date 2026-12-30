package com.loadz.data.repository

import com.loadz.data.db.DownloadTaskDao
import com.loadz.data.db.DownloadTaskEntity
import com.loadz.domain.model.AudioBitratePreset
import com.loadz.domain.model.AudioChannelMode
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.AudioSampleRate
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import com.loadz.domain.model.QualityPreset
import com.loadz.domain.model.SubtitleMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DownloadRepository(private val dao: DownloadTaskDao) {

  val allTasks: Flow<List<DownloadTaskRecord>> = dao.observeAllTasks().map { list ->
    list.map { it.toDomain() }
  }

  val completedTasks: Flow<List<DownloadTaskRecord>> = dao.observeCompletedTasks().map { list ->
    list.map { it.toDomain() }
  }

  suspend fun getTask(id: String): DownloadTaskRecord? = dao.getTaskById(id)?.toDomain()

  /** How many downloads are still working, without reading the rows to find out. */
  suspend fun activeTaskCount(): Int = dao.countActiveTasks()

  suspend fun getTasksByPlaylistId(playlistId: String): List<DownloadTaskRecord> =
    dao.getTasksByPlaylistId(playlistId).map { it.toDomain() }

  suspend fun getInterruptedTasks(): List<DownloadTaskRecord> =
    dao.getInterruptedActiveTasks().map { it.toDomain() }

  suspend fun upsert(record: DownloadTaskRecord) = dao.upsert(record.toEntity())

  suspend fun updateProgress(
    id: String,
    status: DownloadStatus,
    progressPercent: Float,
    downloadedBytes: Long,
    estimatedTotalBytes: Long?,
    speedBps: Long?,
    etaSeconds: Long?,
  ) {
    dao.updateProgress(
      id = id,
      status = status,
      progressPercent = progressPercent,
      downloadedBytes = downloadedBytes,
      estimatedTotalBytes = estimatedTotalBytes,
      speedBps = speedBps,
      etaSeconds = etaSeconds,
      updatedAt = System.currentTimeMillis(),
    )
  }

  suspend fun deleteTask(id: String) = dao.deleteById(id)
}

fun DownloadTaskEntity.toDomain(): DownloadTaskRecord = DownloadTaskRecord(
  id = id,
  sourceUrl = sourceUrl,
  extractorKey = extractorKey,
  title = title,
  thumbnailUrl = thumbnailUrl,
  durationSeconds = durationSeconds,
  selectedFormatId = selectedFormatId,
  videoFormatId = videoFormatId,
  audioFormatId = audioFormatId,
  container = container,
  qualityLabel = qualityLabel,
  isAudioOnly = isAudioOnly,
  requiresMerge = requiresMerge,
  outputFileName = outputFileName,
  temporaryFilePath = temporaryFilePath,
  finalUri = finalUri,
  status = status,
  progressPercent = progressPercent,
  downloadedBytes = downloadedBytes,
  estimatedTotalBytes = estimatedTotalBytes,
  speedBytesPerSecond = speedBytesPerSecond,
  etaSeconds = etaSeconds,
  supportsResume = supportsResume,
  createdAt = createdAt,
  updatedAt = updatedAt,
  lastErrorCode = lastErrorCode,
  lastErrorMessage = lastErrorMessage,
  lastErrorDetail = lastErrorDetail,
  expectsAudio = expectsAudio,
  preset = runCatching { QualityPreset.valueOf(preset) }.getOrDefault(QualityPreset.BEST_AVAILABLE),
  audioOutputFormat = runCatching { AudioOutputFormat.valueOf(audioOutputFormat) }.getOrDefault(AudioOutputFormat.M4A),
  audioBitratePreset = runCatching { AudioBitratePreset.valueOf(audioBitratePreset) }.getOrDefault(AudioBitratePreset.ORIGINAL),
  audioSampleRate = runCatching { AudioSampleRate.valueOf(audioSampleRate) }.getOrDefault(AudioSampleRate.ORIGINAL),
  audioChannelMode = runCatching { AudioChannelMode.valueOf(audioChannelMode) }.getOrDefault(AudioChannelMode.ORIGINAL),
  playlistId = playlistId,
  playlistTitle = playlistTitle,
  playlistIndex = playlistIndex,
  downloadSubtitles = downloadSubtitles,
  subtitleMode = runCatching { SubtitleMode.valueOf(subtitleMode) }.getOrDefault(SubtitleMode.SIDE_CAR),
  subtitleLanguage = subtitleLanguage,
  subtitleSidecarUri = subtitleSidecarUri,
)

fun DownloadTaskRecord.toEntity(): DownloadTaskEntity = DownloadTaskEntity(
  id = id,
  sourceUrl = sourceUrl,
  extractorKey = extractorKey,
  title = title,
  thumbnailUrl = thumbnailUrl,
  durationSeconds = durationSeconds,
  selectedFormatId = selectedFormatId,
  videoFormatId = videoFormatId,
  audioFormatId = audioFormatId,
  container = container,
  qualityLabel = qualityLabel,
  isAudioOnly = isAudioOnly,
  requiresMerge = requiresMerge,
  outputFileName = outputFileName,
  temporaryFilePath = temporaryFilePath,
  finalUri = finalUri,
  status = status,
  progressPercent = progressPercent,
  downloadedBytes = downloadedBytes,
  estimatedTotalBytes = estimatedTotalBytes,
  speedBytesPerSecond = speedBytesPerSecond,
  etaSeconds = etaSeconds,
  supportsResume = supportsResume,
  createdAt = createdAt,
  updatedAt = updatedAt,
  lastErrorCode = lastErrorCode,
  lastErrorMessage = lastErrorMessage,
  lastErrorDetail = lastErrorDetail,
  expectsAudio = expectsAudio,
  preset = preset.name,
  audioOutputFormat = audioOutputFormat.name,
  audioBitratePreset = audioBitratePreset.name,
  audioSampleRate = audioSampleRate.name,
  audioChannelMode = audioChannelMode.name,
  playlistId = playlistId,
  playlistTitle = playlistTitle,
  playlistIndex = playlistIndex,
  downloadSubtitles = downloadSubtitles,
  subtitleMode = subtitleMode.name,
  subtitleLanguage = subtitleLanguage,
  subtitleSidecarUri = subtitleSidecarUri,
)
