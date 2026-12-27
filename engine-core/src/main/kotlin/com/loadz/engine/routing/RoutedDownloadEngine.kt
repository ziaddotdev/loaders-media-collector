package com.loadz.engine.routing

import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.model.DownloadProgressEvent
import com.loadz.domain.model.DownloadRequest
import com.loadz.domain.model.EngineInfo
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.PlaylistInfoResult
import com.loadz.engine.pinterest.PinterestDiagnostics
import com.loadz.engine.pinterest.PinterestFeatureConfig
import com.loadz.engine.policy.ContentPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.merge
import java.util.concurrent.ConcurrentHashMap

class RoutedDownloadEngine(
  private val ytDlpEngine: DownloadEngine,
  youTubeProvider: PlatformDownloadProvider,
  pinterestProvider: PlatformDownloadProvider,
  genericProvider: PlatformDownloadProvider,
  private val diagnosticsLog: DiagnosticsLog,
  /**
   * The gate every link passes before it becomes work. Defaults to the shipped policy, which is on;
   * a fork that wants it off passes ContentPolicyConfig(blockAdultDomains = false).
   */
  private val contentPolicy: ContentPolicy = ContentPolicy.default(),
) : DownloadEngine {

  // Typed as the contract, not as the concrete provider: the router only ever dispatches by
  // platform, so it does not need to know which class answers for YouTube or Pinterest.
  private val youTubeProvider = youTubeProvider
  private val pinterestProvider = pinterestProvider
  private val genericProvider = genericProvider

  private val directProgressEvents = MutableSharedFlow<DownloadProgressEvent>(extraBufferCapacity = 64)
  private val activeTaskPlatforms = ConcurrentHashMap<String, PlatformType>()

  private fun refuseIfBlocked(url: String) {
    val refusal = contentPolicy.refusal(url) ?: return
    diagnosticsLog.log("Router", "Refused a link before extraction ${refusal.logLine()}")
    throw AppError(ErrorCode.ADULT_CONTENT_BLOCKED, refusal.detail)
  }

  fun resolveProvider(url: String): PlatformDownloadProvider {
    return when (PlatformRouter.classify(url)) {
      PlatformType.YOUTUBE -> youTubeProvider
      PlatformType.PINTEREST -> pinterestProvider
      PlatformType.GENERIC -> genericProvider
    }
  }

  override suspend fun initialize(): EngineInfo = ytDlpEngine.initialize()

  override suspend fun getEngineInfo(): EngineInfo = ytDlpEngine.getEngineInfo()

  override suspend fun refreshYtDlpVersion(): String? = ytDlpEngine.refreshYtDlpVersion()
  override fun getCachedYtDlpVersion(): String? = ytDlpEngine.getCachedYtDlpVersion()

  override suspend fun extractMedia(url: String): MediaInfoResult {
    refuseIfBlocked(url)
    if (PlatformRouter.classify(url) == PlatformType.PINTEREST && PinterestFeatureConfig.isTemporarilyPaused) {
      diagnosticsLog.log("Router", "Pinterest extract blocked (temporarily paused) urlType=${PinterestDiagnostics.classifyUrlType(url)}")
      throw AppError(ErrorCode.PINTEREST_PAUSED, "Pinterest support is temporarily paused")
    }
    val provider = resolveProvider(url)
    diagnosticsLog.log("Router", "Extract -> ${provider.platformType} (${provider.providerKey})")
    return provider.extractMedia(url, forceRefresh = false)
  }

  override suspend fun extractMediaFresh(url: String): MediaInfoResult {
    refuseIfBlocked(url)
    if (PlatformRouter.classify(url) == PlatformType.PINTEREST && PinterestFeatureConfig.isTemporarilyPaused) {
      diagnosticsLog.log("Router", "Pinterest fresh extract blocked (temporarily paused) urlType=${PinterestDiagnostics.classifyUrlType(url)}")
      throw AppError(ErrorCode.PINTEREST_PAUSED, "Pinterest support is temporarily paused")
    }
    val provider = resolveProvider(url)
    diagnosticsLog.log("Router", "Fresh extract -> ${provider.platformType} (${provider.providerKey})")
    return provider.extractMedia(url, forceRefresh = true)
  }

  override suspend fun extractPlaylist(url: String): PlaylistInfoResult {
    refuseIfBlocked(url)
    if (PlatformRouter.classify(url) == PlatformType.PINTEREST && PinterestFeatureConfig.isTemporarilyPaused) {
      diagnosticsLog.log("Router", "Pinterest playlist extract blocked (temporarily paused)")
      throw AppError(ErrorCode.PINTEREST_PAUSED, "Pinterest support is temporarily paused")
    }
    diagnosticsLog.log("Router", "Extract playlist -> ${PlatformRouter.classify(url)}")
    return ytDlpEngine.extractPlaylist(url)
  }

  override fun invalidateExtractCache(url: String) {
    resolveProvider(url).invalidateCache(url)
    ytDlpEngine.invalidateExtractCache(url)
  }

  override suspend fun listFormats(url: String): List<MediaFormatItem> {
    return extractMedia(url).formats
  }

  override suspend fun startDownload(
    request: DownloadRequest,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String> {
    contentPolicy.refusal(request.sourceUrl)?.let { refusal ->
      diagnosticsLog.log("Router", "Refused a link before download ${refusal.logLine()} task=${request.taskId}")
      return Result.failure(AppError(ErrorCode.ADULT_CONTENT_BLOCKED, refusal.detail))
    }
    if (PlatformRouter.classify(request.sourceUrl) == PlatformType.PINTEREST && PinterestFeatureConfig.isTemporarilyPaused) {
      diagnosticsLog.log("Router", "Pinterest download blocked (temporarily paused) task=${request.taskId}")
      return Result.failure(AppError(ErrorCode.PINTEREST_PAUSED, "Pinterest support is temporarily paused"))
    }
    val provider = resolveProvider(request.sourceUrl)
    activeTaskPlatforms[request.taskId] = provider.platformType
    diagnosticsLog.log("Router", "Download task=${request.taskId} -> ${provider.providerKey}")
    return try {
      provider.startDownload(request) { event ->
        directProgressEvents.tryEmit(event)
        onProgress(event)
      }
    } finally {
      activeTaskPlatforms.remove(request.taskId)
    }
  }

  override suspend fun resume(
    request: DownloadRequest,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String> {
    contentPolicy.refusal(request.sourceUrl)?.let { refusal ->
      diagnosticsLog.log("Router", "Refused a link before resume ${refusal.logLine()} task=${request.taskId}")
      return Result.failure(AppError(ErrorCode.ADULT_CONTENT_BLOCKED, refusal.detail))
    }
    if (PlatformRouter.classify(request.sourceUrl) == PlatformType.PINTEREST && PinterestFeatureConfig.isTemporarilyPaused) {
      diagnosticsLog.log("Router", "Pinterest resume blocked (temporarily paused) task=${request.taskId}")
      return Result.failure(AppError(ErrorCode.PINTEREST_PAUSED, "Pinterest support is temporarily paused"))
    }
    val provider = resolveProvider(request.sourceUrl)
    activeTaskPlatforms[request.taskId] = provider.platformType
    diagnosticsLog.log("Router", "Resume task=${request.taskId} -> ${provider.providerKey}")
    return try {
      provider.resume(request) { event ->
        directProgressEvents.tryEmit(event)
        onProgress(event)
      }
    } finally {
      activeTaskPlatforms.remove(request.taskId)
    }
  }

  override suspend fun pause(taskId: String): Boolean {
    return when (activeTaskPlatforms[taskId]) {
      PlatformType.PINTEREST -> pinterestProvider.pause(taskId)
      PlatformType.YOUTUBE -> youTubeProvider.pause(taskId)
      PlatformType.GENERIC -> genericProvider.pause(taskId)
      null -> pinterestProvider.pause(taskId) || ytDlpEngine.pause(taskId)
    }
  }

  override suspend fun cancel(taskId: String): Boolean {
    return when (activeTaskPlatforms[taskId]) {
      PlatformType.PINTEREST -> pinterestProvider.cancel(taskId)
      PlatformType.YOUTUBE -> youTubeProvider.cancel(taskId)
      PlatformType.GENERIC -> genericProvider.cancel(taskId)
      null -> pinterestProvider.cancel(taskId) || ytDlpEngine.cancel(taskId)
    }
  }

  override fun observeProgress(taskId: String): Flow<DownloadProgressEvent> {
    return merge(
      ytDlpEngine.observeProgress(taskId),
      directProgressEvents.filter { it.taskId == taskId },
    )
  }
}
