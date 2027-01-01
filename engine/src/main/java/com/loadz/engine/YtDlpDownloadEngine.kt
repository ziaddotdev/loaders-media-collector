package com.loadz.engine

import android.os.SystemClock
import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.core.Formatters
import com.loadz.core.NetworkMonitor
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.format.FormatSelectionRules
import com.loadz.domain.format.PlaylistAndSubtitleRules
import com.loadz.domain.media.AudioConversionOptions
import com.loadz.domain.media.MediaMerger
import com.loadz.domain.model.AudioOutputFormat
import com.loadz.domain.model.DownloadProgressEvent
import com.loadz.domain.model.DownloadRequest
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.EngineInfo
import com.loadz.domain.model.FormatKind
import com.loadz.domain.model.MediaFormatItem
import com.loadz.domain.model.MediaInfoResult
import com.loadz.domain.model.PlaylistInfoResult
import com.loadz.domain.model.SubtitleMode
import com.loadz.engine.CancelledSignalException
import com.loadz.engine.PausedSignalException
import com.loadz.engine.UrlNormalizer
import com.loadz.engine.cookies.NetscapeCookies
import com.loadz.engine.process.CliProcessRunner
import com.loadz.engine.process.CookieProvider
import com.loadz.engine.process.ProcessRunner
import com.loadz.engine.process.YtDlpOutput
import com.loadz.engine.process.YtDlpProcess
import com.loadz.engine.process.YtDlpProgress
import com.loadz.engine.network.EngineNetworkPolicyProvider
import com.loadz.engine.network.withNetworkPolicy
import com.loadz.engine.process.YtDlpRequest
import com.loadz.engine.routing.PlatformRouter
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class YtDlpDownloadEngine(
  private val process: YtDlpProcess,
  private val cookieStore: CookieProvider,
  private val paths: EnginePaths,
  private val diagnosticsLog: DiagnosticsLog,
  private val mediaMerger: MediaMerger,
  private val extractExecutorOverride: (suspend (String) -> MediaInfoResult)? = null,
  private val bundledRestorer: BundledYtDlpRestorer? = null,
  /**
   * Runs the extractor as our own process instead of through youtubedl-android.
   *
   * Off by default and switched on from one place, because the two paths have to be compared on a
   * real device before the old one is removed: a download that starts, reports progress and cancels
   * correctly is the only proof that matters, and there is no device in the build.
   */
  private val useProcessPath: Boolean = false,
  private val runner: ProcessRunner = CliProcessRunner(),
  /**
   * Lets a download wait out a dropped connection instead of spending two short retries and
   * failing. Null in tests and in any caller that has no Android context; the short retry schedule
   * stays as the fallback there.
   */
  private val networkMonitor: NetworkMonitor? = null,
  /**
   * The proxy and speed ceiling the user set in Advanced settings. Read per request, so a change
   * lands on the next download without restarting the app.
   */
  private val networkPolicy: EngineNetworkPolicyProvider = EngineNetworkPolicyProvider.Off,
) : DownloadEngine {


  @Volatile private var cookiePurgeDone = false
  private val initMutex = Mutex()
  private val extractScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val extractMutex = Mutex()
  // Subtitle requests are serialized across concurrent downloads: the extractor rate-limits per
  // client, so two tasks asking at the same moment is what turns one 429 into a failed playlist.
  private val subtitleMutex = Mutex()
  private val inFlightExtractions = HashMap<String, InFlightExtraction>()

  @Volatile private var initialized = false
  @Volatile private var initErrorMessage: String? = null
  @Volatile private var cachedYtDlpVersion: String? = null
  @Volatile private var autoRestoreAttempted = false

  private val progressEvents = MutableSharedFlow<DownloadProgressEvent>(extraBufferCapacity = 64)
  private val extractCache = ConcurrentHashMap<String, MediaInfoResult>()
  private val pausedTasks = ConcurrentHashMap.newKeySet<String>()
  private val cancelledTasks = ConcurrentHashMap.newKeySet<String>()
  private val activeProcessIds = ConcurrentHashMap<String, String>()

  private class InFlightExtraction(
    val isFresh: Boolean,
    val deferred: Deferred<MediaInfoResult>,
    val refCount: AtomicInteger = AtomicInteger(0),
  )

  override suspend fun initialize(): EngineInfo = withContext(Dispatchers.IO) {
    initMutex.withLock {
      if (!initialized) {
        runInitAttempt()
        // A corrupt active binary is the one failure the app can repair by itself: put the copy
        // bundled in the APK back and try once more before reporting the engine as unavailable.
        if (!isEngineUsable() && restoreBundledIfCorrupt()) {
          runInitAttempt()
        }
      }
      buildEngineInfo()
    }
  }

  private suspend fun runInitAttempt() {
    try {
      process.initialize()
      initialized = true
      initErrorMessage = null
      cachedYtDlpVersion = resolveYtDlpVersion()
      diagnosticsLog.log("Engine", "Initialized yt-dlp (${cachedYtDlpVersion ?: "bundled"}) & FFmpeg")
    } catch (t: Throwable) {
      initialized = false
      cachedYtDlpVersion = null
      initErrorMessage = t.message
      diagnosticsLog.log("Engine", "Initialization failed: ${t.message}")
    }
  }

  private fun isEngineUsable(): Boolean = initialized && !cachedYtDlpVersion.isNullOrBlank()

  /**
   * One automatic restore per process, and only when the active binary is actually corrupt. The
   * retry keeps a device from staying stuck on an engine that cannot start after a bad write.
   */
  private fun restoreBundledIfCorrupt(): Boolean {
    val restorer = bundledRestorer ?: return false
    if (autoRestoreAttempted) return false
    if (!restorer.isActiveBinaryCorrupt()) return false
    autoRestoreAttempted = true
    diagnosticsLog.log("Engine", "Active yt-dlp is missing or corrupt; restoring the bundled copy")
    return restorer.restore().isSuccess
  }

  override suspend fun getEngineInfo(): EngineInfo = withContext(Dispatchers.IO) {
    if (!initialized && initErrorMessage == null) {
      initialize()
    } else {
      if (initialized) {
        val currentDirect = runCatching { process.version() }
          .getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        if (currentDirect != null) {
          cachedYtDlpVersion = currentDirect
        } else if (cachedYtDlpVersion.isNullOrBlank()) {
          cachedYtDlpVersion = resolveYtDlpVersion()
        }
      }
      buildEngineInfo()
    }
  }

  override suspend fun refreshYtDlpVersion(): String? = withContext(Dispatchers.IO) {
    val info = initialize()
    if (!info.isInitialized) return@withContext null
    val probed = probeYtDlpVersionCli()
      ?: runCatching { process.version() }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    if (probed != null) {
      cachedYtDlpVersion = probed
    }
    probed
  }

  override fun getCachedYtDlpVersion(): String? = cachedYtDlpVersion

  private suspend fun resolveYtDlpVersion(): String? {
    val direct = runCatching { process.version() }.getOrNull()
      ?.trim()?.takeIf { it.isNotEmpty() }
      ?: runCatching { process.versionName() }.getOrNull()
        ?.trim()?.takeIf { it.isNotEmpty() }
    if (direct != null) return direct
    return probeYtDlpVersionCli()
  }

  private fun probeYtDlpVersionCli(): String? {
    return runCatching {
      val req = YtDlpRequest().apply {
        addOption("--version")
      }
      val resp = YoutubeDL.getInstance().execute(req.toLegacy(), "loaders_version_probe_${System.nanoTime()}", null)
      resp.out.trim().lineSequence().firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()
  }

  private fun buildEngineInfo(): EngineInfo {
    val ytVer = if (initialized) {
      cachedYtDlpVersion ?: "bundled"
    } else {
      "unavailable"
    }
    return EngineInfo(
      isInitialized = initialized,
      ytDlpVersion = ytVer,
      wrapperVersion = "0.18.1",
      ffmpegVersion = if (initialized) "0.18.1-ffmpeg" else "unavailable",
      jsRuntimeInfo = "yt-dlp-ejs / QuickJS",
      initError = initErrorMessage,
    )
  }

  override suspend fun extractMedia(url: String): MediaInfoResult {
    return extractMediaInternal(url = url, forceRefresh = false)
  }

  override suspend fun extractMediaFresh(url: String): MediaInfoResult {
    return extractMediaInternal(url = url, forceRefresh = true)
  }

  override suspend fun extractPlaylist(url: String): PlaylistInfoResult = withContext(Dispatchers.IO) {
    val normalized = normalizeUrl(url) ?: throw AppError(ErrorCode.INVALID_URL)
    val info = initialize()
    if (!info.isInitialized) {
      throw AppError(ErrorCode.ENGINE_INCOMPATIBLE, info.initError)
    }
    val startMs = SystemClock.elapsedRealtime()
    try {
      val primaryReq = buildPlaylistExtractRequest(normalized, useFallbackYoutubeClients = false)
      val primaryResp = runCatching {
        YoutubeDL.getInstance().execute(primaryReq.toLegacy(), "loaders_playlist_${System.nanoTime()}", null)
      }.getOrNull()
      val primaryParsed = primaryResp?.out?.let {
        PlaylistAndSubtitleRules.parsePlaylistJson(it, normalized)
      }
      val chosen = if (primaryParsed != null && primaryParsed.entries.isNotEmpty()) {
        primaryParsed
      } else if (isYouTubeUrl(normalized)) {
        diagnosticsLog.log("YouTube", "Retrying playlist extraction with fallback player clients")
        val fallbackReq = buildPlaylistExtractRequest(normalized, useFallbackYoutubeClients = true)
        val fallbackResp = YoutubeDL.getInstance().execute(fallbackReq.toLegacy(), "loaders_playlist_fb_${System.nanoTime()}", null)
        PlaylistAndSubtitleRules.parsePlaylistJson(fallbackResp.out, normalized)
      } else {
        primaryParsed ?: PlaylistInfoResult(
          playlistId = PlaylistAndSubtitleRules.extractPlaylistIdFromUrl(normalized) ?: normalized.hashCode().toString(),
          title = "",
          sourceUrl = normalized,
          entries = emptyList(),
        )
      }
      val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
      diagnosticsLog.log("Engine", "Extracted playlist in ${elapsed}ms entries=${chosen.entries.size}")
      chosen
    } catch (t: Throwable) {
      if (t is CancellationException) throw t
      val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
      diagnosticsLog.log("Engine", "Playlist extraction failed after ${elapsed}ms: ${t.message}")
      throw AppError.fromEngineThrowable(t)
    }
  }

  override fun invalidateExtractCache(url: String) {
    val normalized = normalizeUrl(url) ?: url.trim()
    extractCache.remove(normalized)
  }

  private suspend fun extractMediaInternal(url: String, forceRefresh: Boolean): MediaInfoResult {
    val normalized = normalizeUrl(url)
      ?: throw AppError(ErrorCode.INVALID_URL)

    if (forceRefresh) {
      extractCache.remove(normalized)
    } else {
      val cached = extractCache[normalized]
      if (cached != null && isMetadataCacheValid(cached)) {
        diagnosticsLog.log(
          "Engine",
          "Extract cache hit: durationMs=0 extractor=${cached.extractorKey} formats=${cached.formats.size} cacheHit=true fallback=false",
        )
        return cached
      }
    }

    val entry = extractMutex.withLock {
      val existing = inFlightExtractions[normalized]
      if (existing != null && existing.deferred.isActive && (!forceRefresh || existing.isFresh)) {
        existing.refCount.incrementAndGet()
        existing
      } else {
        lateinit var created: InFlightExtraction
        val deferred = extractScope.async {
          performExtraction(normalized)
        }
        created = InFlightExtraction(isFresh = forceRefresh, deferred = deferred)
        created.refCount.incrementAndGet()
        inFlightExtractions[normalized] = created
        deferred.invokeOnCompletion {
          extractScope.launchClearInFlight(normalized, created)
        }
        created
      }
    }

    return try {
      entry.deferred.await()
    } catch (c: CancellationException) {
      val remaining = entry.refCount.decrementAndGet()
      if (remaining <= 0) {
        extractMutex.withLock {
          if (inFlightExtractions[normalized] === entry && entry.refCount.get() <= 0) {
            entry.deferred.cancel()
            inFlightExtractions.remove(normalized)
          }
        }
      }
      throw c
    } finally {
      if (entry.deferred.isCompleted) {
        entry.refCount.decrementAndGet()
      }
    }
  }

  private fun CoroutineScope.launchClearInFlight(key: String, entry: InFlightExtraction) {
    extractMutex.tryLock().let { acquired ->
      if (acquired) {
        try {
          if (inFlightExtractions[key] === entry) {
            inFlightExtractions.remove(key)
          }
        } finally {
          extractMutex.unlock()
        }
      }
    }
    // Always remove reliably if tryLock missed while coroutine exited
    extractCache[key]?.let { /* cached by performExtraction */ }
    if (inFlightExtractions[key] === entry) {
      // Launch non-blocking cleanup if lock was contended
      extractScope.launch {
        extractMutex.withLock {
          if (inFlightExtractions[key] === entry) {
            inFlightExtractions.remove(key)
          }
        }
      }
    }
  }

  private suspend fun performExtraction(normalizedUrl: String): MediaInfoResult = withContext(Dispatchers.IO) {
    val startMs = SystemClock.elapsedRealtime()
    extractExecutorOverride?.let { overrideExec ->
      val result = overrideExec(normalizedUrl)
      extractCache[normalizedUrl] = result
      val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
      diagnosticsLog.log(
        "Engine",
        "Extracted in ${elapsed}ms extractor=${result.extractorKey} formats=${result.formats.size} cacheHit=false fallback=false",
      )
      return@withContext result
    }

    val info = initialize()
    if (!info.isInitialized) {
      throw AppError(ErrorCode.ENGINE_INCOMPATIBLE, info.initError)
    }

    var usedFallback = false
    try {
      val primaryMedia = runCatching {
        extractSingleVideoViaJson(normalizedUrl, useFallbackYoutubeClients = false)
      }.getOrNull()

      val primaryFormats = primaryMedia?.formats.orEmpty()
      val needsYoutubeFallback = isYouTubeUrl(normalizedUrl) && (
        primaryMedia == null ||
          primaryFormats.isEmpty() ||
          primaryFormats.none { it.kind == FormatKind.AUDIO_ONLY } ||
          primaryFormats.none { it.kind == FormatKind.AUDIO_ONLY || it.kind == FormatKind.VIDEO_WITH_AUDIO }
      )

      val fallbackReason = when {
        primaryMedia == null -> "primary extractor failed"
        primaryFormats.isEmpty() -> "no formats returned"
        primaryFormats.none { it.kind == FormatKind.AUDIO_ONLY } -> "missing audio-only stream"
        else -> "missing playable audio/muxed track"
      }

      val fallbackMedia = if (needsYoutubeFallback) {
        usedFallback = true
        diagnosticsLog.log("YouTube", "Switching to fallback player clients during extract: reason=$fallbackReason")
        runCatching {
          extractSingleVideoViaJson(normalizedUrl, useFallbackYoutubeClients = true)
        }.getOrElse { fallbackErr ->
          if (primaryMedia == null) throw fallbackErr else null
        }
      } else {
        null
      }

      val chosen = primaryMedia ?: fallbackMedia
        ?: run {
          val legacyInfo = YoutubeDL.getInstance().getInfo(buildExtractRequest(normalizedUrl, useFallbackYoutubeClients = false).toLegacy())
          MediaInfoResult(
            sourceUrl = normalizedUrl,
            extractorKey = legacyInfo.extractorKey?.takeIf { it.isNotBlank() }
              ?: legacyInfo.extractor?.takeIf { it.isNotBlank() }
              ?: "generic",
            title = legacyInfo.title?.takeIf { it.isNotBlank() } ?: "media_${System.currentTimeMillis()}",
            uploader = legacyInfo.uploader?.takeIf { it.isNotBlank() },
            thumbnailUrl = legacyInfo.thumbnail?.takeIf { it.isNotBlank() },
            durationSeconds = legacyInfo.duration.takeIf { it > 0 }?.toLong(),
            formats = mapVideoFormats(legacyInfo),
          )
        }
      val fallbackFormats = fallbackMedia?.formats.orEmpty()
      val mappedFormats = mergeExtractedFormats(primaryFormats.ifEmpty { chosen.formats }, fallbackFormats)
      val mergedSubtitleInfo = if (chosen.subtitleInfo.hasAnySubtitles) {
        chosen.subtitleInfo
      } else {
        fallbackMedia?.subtitleInfo ?: chosen.subtitleInfo
      }

      val result = chosen.copy(
        sourceUrl = normalizedUrl,
        formats = mappedFormats,
        subtitleInfo = mergedSubtitleInfo,
      )
      extractCache[normalizedUrl] = result
      val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
      diagnosticsLog.log(
        "Engine",
        "Extracted in ${elapsed}ms extractor=${result.extractorKey} formats=${result.formats.size} cacheHit=false fallback=$usedFallback",
      )
      result
    } catch (t: Throwable) {
      if (t is CancellationException) throw t
      val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
      diagnosticsLog.log("Engine", "Extraction failed after ${elapsed}ms: ${t.message}")
      throw AppError.fromEngineThrowable(t)
    }
  }

  // Public so the app's unit tests can exercise it directly; not part of the engine's intended API.
  fun isMetadataCacheValid(
    result: MediaInfoResult,
    nowMillis: Long = System.currentTimeMillis(),
  ): Boolean {
    val ageMs = nowMillis - result.extractedAtMillis
    if (ageMs >= CACHE_TTL_MS) return false
    val nowSec = nowMillis / 1000L
    val anyStreamExpired = result.formats.any { fmt ->
      val url = fmt.directUrl ?: return@any false
      val expireEpoch = EXPIRE_PARAM_REGEX.find(url)?.groupValues?.getOrNull(1)?.toLongOrNull()
        ?: return@any false
      // Refresh before CDN expiry buffer (60s safety margin)
      expireEpoch - nowSec < 60L
    }
    return !anyStreamExpired
  }

  private fun mapVideoFormats(videoInfo: com.yausername.youtubedl_android.mapper.VideoInfo): List<MediaFormatItem> {
    return videoInfo.formats.orEmpty().mapNotNull { fmt ->
      val formatId = fmt.formatId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
      val ext = fmt.ext?.takeIf { it.isNotBlank() } ?: "mp4"
      val height = fmt.height.takeIf { it > 0 }
      val width = fmt.width.takeIf { it > 0 }
      val asr = fmt.asr.takeIf { it > 0 }
      val abr = fmt.abr.takeIf { it > 0 }
      val kind = FormatSelectionRules.classifyFormat(
        vcodec = fmt.vcodec,
        acodec = fmt.acodec,
        ext = ext,
        height = height,
        width = width,
        asr = asr,
        abr = abr,
        formatNote = fmt.formatNote,
      ) ?: return@mapNotNull null
      val fps = fmt.fps.takeIf { it > 0 }
      val bytes = fmt.fileSize.takeIf { it > 0L }
        ?: fmt.fileSizeApproximate.takeIf { it > 0L }
      val tbr = fmt.tbr.toDouble().takeIf { it > 0.0 }
        ?: abr?.toDouble()
      MediaFormatItem(
        formatId = formatId,
        ext = ext,
        resolutionLabel = FormatSelectionRules.resolutionLabelFor(height, width, kind, fmt.formatNote),
        height = height,
        width = width,
        fps = fps,
        vcodec = fmt.vcodec?.takeIf { it.isNotBlank() && !it.equals("none", true) },
        acodec = fmt.acodec?.takeIf { it.isNotBlank() && !it.equals("none", true) },
        tbrKbps = tbr,
        estimatedBytes = bytes,
        kind = kind,
        formatNote = fmt.formatNote?.takeIf { it.isNotBlank() },
        directUrl = fmt.url?.takeIf { it.isNotBlank() },
        abrKbps = abr?.toDouble(),
        asrHz = asr,
      )
    }.sortedWith(
      compareByDescending<MediaFormatItem> { it.height ?: 0 }
        .thenByDescending { it.fps ?: 0 }
        .thenByDescending { it.tbrKbps ?: 0.0 },
    )
  }

  private fun mergeExtractedFormats(
    primary: List<MediaFormatItem>,
    fallback: List<MediaFormatItem>,
  ): List<MediaFormatItem> {
    if (fallback.isEmpty()) return primary
    if (primary.isEmpty()) return fallback
    val seen = LinkedHashMap<String, MediaFormatItem>()
    (primary + fallback).forEach { item ->
      val key = "${item.formatId}|${item.ext.lowercase(Locale.US)}|${item.kind}"
      seen.putIfAbsent(key, item)
    }
    return seen.values.sortedWith(
      compareByDescending<MediaFormatItem> { it.height ?: 0 }
        .thenByDescending { it.fps ?: 0 }
        .thenByDescending { it.tbrKbps ?: 0.0 },
    )
  }

  override suspend fun listFormats(url: String): List<MediaFormatItem> = extractMedia(url).formats

  override suspend fun startDownload(
    request: DownloadRequest,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String> = executeDownload(request, CONCURRENT_FRAGMENTS_DEFAULT, onProgress)

  override suspend fun resume(
    request: DownloadRequest,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String> = executeDownload(request.copy(isResume = true), CONCURRENT_FRAGMENTS_DEFAULT, onProgress)

  suspend fun startDownloadWithPolicy(
    request: DownloadRequest,
    concurrentFragments: Int,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String> = executeDownload(request, concurrentFragments.coerceIn(1, 8), onProgress)

  suspend fun resumeWithPolicy(
    request: DownloadRequest,
    concurrentFragments: Int,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String> = executeDownload(
    request.copy(isResume = true),
    concurrentFragments.coerceIn(1, 8),
    onProgress,
  )

  private suspend fun executeDownload(
    request: DownloadRequest,
    concurrentFragments: Int,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String> = withContext(Dispatchers.IO) {
    pausedTasks.remove(request.taskId)
    cancelledTasks.remove(request.taskId)

    val info = initialize()
    if (!info.isInitialized) {
      return@withContext Result.failure(AppError(ErrorCode.ENGINE_INCOMPATIBLE, info.initError))
    }

    val startMs = SystemClock.elapsedRealtime()
    val tempDir = File(request.tempDirPath).apply { mkdirs() }
    val outputTemplate = File(tempDir, "$TEMP_BASE_NAME.%(ext)s").absolutePath

    var primaryResult = runDownloadAttemptWithBackoff(
      request = request,
      formatSelector = request.selectedFormatId,
      outputTemplate = outputTemplate,
      concurrentFragments = concurrentFragments,
      useFallbackYoutubeClients = false,
      onProgress = onProgress,
    )

    var firstError: Throwable? = null
    if (primaryResult.isSuccess) {
      val finalized = finalizeProducedMedia(request, tempDir, onProgress)
      if (finalized.isSuccess) {
        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
        diagnosticsLog.log("Download", "Task ${request.taskId} completed in ${elapsed}ms")
        return@withContext withBestEffortSubtitles(request, tempDir, finalized)
      }
      firstError = finalized.exceptionOrNull()
    } else {
      firstError = primaryResult.exceptionOrNull()
    }

    if (firstError is PausedSignalException || firstError is CancelledSignalException) {
      return@withContext Result.failure(firstError)
    }

    if (primaryResult.isFailure && canRescueDownloadedStreams(request, tempDir)) {
      diagnosticsLog.log("Download", "Rescuing downloaded streams for task ${request.taskId} via FfmpegMediaMerger")
      val rescueResult = finalizeProducedMedia(request, tempDir, onProgress)
      if (rescueResult.isSuccess) {
        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
        diagnosticsLog.log("Download", "Task ${request.taskId} rescued in ${elapsed}ms")
        return@withContext withBestEffortSubtitles(request, tempDir, rescueResult)
      }
      firstError = rescueResult.exceptionOrNull() ?: firstError
    }

    if (isYouTubeUrl(request.sourceUrl) && shouldRetryWithFallbackYoutubeClient(firstError)) {
      val mappedReason = firstError?.let { AppError.fromEngineThrowable(it).code.name } ?: "UNKNOWN"
      diagnosticsLog.log(
        "Download",
        "Retrying task ${request.taskId} using fallback YouTube player clients (reason=$mappedReason)",
      )
      val fallbackFormat = fallbackFormatSelector(request, firstError)
      if (fallbackFormat != request.selectedFormatId) {
        // Format selector changed; purge partial chunks that belong to a different format
        tempDir.listFiles().orEmpty().forEach { runCatching { it.deleteRecursively() } }
      }
      val fallbackResult = runDownloadAttemptWithBackoff(
        request = request,
        formatSelector = fallbackFormat,
        outputTemplate = outputTemplate,
        concurrentFragments = concurrentFragments,
        useFallbackYoutubeClients = true,
        onProgress = onProgress,
      )
      if (fallbackResult.isSuccess) {
        val finalizedFallback = finalizeProducedMedia(request, tempDir, onProgress)
        if (finalizedFallback.isSuccess) {
          val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
          diagnosticsLog.log("Download", "Task ${request.taskId} fallback completed in ${elapsed}ms")
          return@withContext withBestEffortSubtitles(request, tempDir, finalizedFallback)
        }
        val mappedVerify = AppError.fromEngineThrowable(
          finalizedFallback.exceptionOrNull() ?: firstError ?: Exception("Verification failed"),
        )
        return@withContext Result.failure(mappedVerify)
      }
      val secondError = fallbackResult.exceptionOrNull()
      if (secondError is PausedSignalException || secondError is CancelledSignalException) {
        return@withContext Result.failure(secondError)
      }
      if (canRescueDownloadedStreams(request, tempDir)) {
        val rescueResult = finalizeProducedMedia(request, tempDir, onProgress)
        if (rescueResult.isSuccess) {
          return@withContext withBestEffortSubtitles(request, tempDir, rescueResult)
        }
      }
      val mappedSecond = AppError.fromEngineThrowable(secondError ?: firstError ?: Exception("Download failed"))
      diagnosticsLog.log("Download", "Task ${request.taskId} fallback failed [${mappedSecond.code}]: ${mappedSecond.technicalDetail}")
      return@withContext Result.failure(mappedSecond)
    }

    val mappedFirst = AppError.fromEngineThrowable(firstError ?: Exception("Download failed"))
    diagnosticsLog.log("Download", "Task ${request.taskId} failed [${mappedFirst.code}]: ${mappedFirst.technicalDetail}")
    Result.failure(mappedFirst)
  }

  private suspend fun runDownloadAttemptWithBackoff(
    request: DownloadRequest,
    formatSelector: String,
    outputTemplate: String,
    concurrentFragments: Int,
    useFallbackYoutubeClients: Boolean,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<Unit> {
    var attempt = 0
    var activeRequest = request
    // The last real progress this task reported, so a retry shows where the download actually is
    // instead of snapping the bar back to zero.
    var lastDownloadedBytes = 0L
    var lastTotalBytes: Long = request.estimatedTotalBytes ?: 0L
    val progressSink: suspend (DownloadProgressEvent) -> Unit = { event ->
      if (event.downloadedBytes > 0L) lastDownloadedBytes = event.downloadedBytes
      event.estimatedTotalBytes?.let { lastTotalBytes = it }
      onProgress(event)
    }
    while (true) {
      val res = runDownloadAttempt(
        request = activeRequest,
        formatSelector = formatSelector,
        outputTemplate = outputTemplate,
        concurrentFragments = concurrentFragments,
        useFallbackYoutubeClients = useFallbackYoutubeClients,
        onProgress = progressSink,
      )
      if (res.isSuccess) return res
      val err = res.exceptionOrNull()
      if (err is PausedSignalException || err is CancelledSignalException) return res

      val mapped = err?.let { AppError.fromEngineThrowable(it) }

      // A dropped connection is waited out on the platform's callback. The .part files stay where
      // they are, so the wait costs nothing but time; the short schedule below remains the
      // fallback for callers with no Android context to ask.
      val monitor = networkMonitor
      if (mapped?.code == ErrorCode.NETWORK_LOST && monitor != null) {
        onProgress(
          DownloadProgressEvent(
            taskId = request.taskId,
            status = DownloadStatus.RETRY_WAITING,
            progressPercent = if (lastTotalBytes > 0L) {
              (lastDownloadedBytes.toDouble() / lastTotalBytes.toDouble() * 100.0).toFloat()
                .coerceIn(0f, 100f)
            } else {
              0f
            },
            downloadedBytes = lastDownloadedBytes,
            estimatedTotalBytes = lastTotalBytes,
            speedBytesPerSecond = null,
            etaSeconds = null,
          ),
        )
        diagnosticsLog.log(
          "Download",
          "Connection dropped on task ${request.taskId}; waiting up to ${NETWORK_WAIT_LIMIT_MS / 1000}s for it to come back (keeping .part files)",
        )
        val backOnline = monitor.awaitOnline(NETWORK_WAIT_LIMIT_MS)
        if (pausedTasks.remove(request.taskId)) return Result.failure(PausedSignalException())
        if (cancelledTasks.remove(request.taskId)) return Result.failure(CancelledSignalException())
        if (!backOnline) {
          diagnosticsLog.log(
            "Download",
            "Still offline after ${NETWORK_WAIT_LIMIT_MS / 1000}s on task ${request.taskId}; the queue picks it up when the network returns",
          )
          return res
        }
        activeRequest = activeRequest.copy(isResume = true)
        continue
      }
      // Rate limiting needs a far longer pause than a dropped connection. The short 1.5s/3.5s
      // retries burned the whole budget while the extractor was still throttling the client.
      val backoffSchedule = when (mapped?.code) {
        ErrorCode.RATE_LIMITED -> RATE_LIMIT_BACKOFF_MS
        ErrorCode.NETWORK_LOST -> TRANSIENT_RETRY_BACKOFF_MS
        else -> null
      }
      if (backoffSchedule == null || attempt >= backoffSchedule.size) {
        return res
      }

      val delayMs = jitteredBackoff(backoffSchedule[attempt])
      attempt++
      diagnosticsLog.log(
        "Download",
        "Transient ${mapped?.code} on task ${request.taskId}; backing off ${delayMs}ms before retry #$attempt (keeping .part files)",
      )
      onProgress(
        DownloadProgressEvent(
          taskId = request.taskId,
          status = DownloadStatus.RETRY_WAITING,
          progressPercent = 0f,
          downloadedBytes = 0L,
          estimatedTotalBytes = request.estimatedTotalBytes,
          speedBytesPerSecond = null,
          etaSeconds = null,
        ),
      )
      delay(delayMs)
      if (pausedTasks.remove(request.taskId)) return Result.failure(PausedSignalException())
      if (cancelledTasks.remove(request.taskId)) return Result.failure(CancelledSignalException())
      // Continue from existing .part chunks
      activeRequest = activeRequest.copy(isResume = true)
    }
  }

  /**
   * Subtitle download is its own best-effort step, run after the media is already on disk. A
   * subtitle failure (rate limiting, no track for the language) must never fail a download whose
   * video and audio were verified.
   */
  private suspend fun withBestEffortSubtitles(
    request: DownloadRequest,
    tempDir: File,
    result: Result<String>,
  ): Result<String> {
    if (result.isSuccess) {
      try {
        fetchSubtitleBestEffort(request, tempDir)
      } catch (c: CancellationException) {
        throw c
      } catch (t: Throwable) {
        diagnosticsLog.log("Download", "Subtitle step crashed for task ${request.taskId}: ${t.message}")
      }
    }
    return result
  }

  private suspend fun fetchSubtitleBestEffort(request: DownloadRequest, tempDir: File) {
    if (!request.downloadSubtitles) return
    if (request.isAudioOnly) return
    // EMBED tracks are muxed by the media command on purpose; there is no sidecar to fetch here.
    if (request.subtitleMode == SubtitleMode.EMBED) return
    val language = request.subtitleLanguage?.trim()?.takeIf { it.isNotEmpty() } ?: return
    if (existingSubtitleFile(tempDir) != null) return

    subtitleMutex.withLock {
      if (existingSubtitleFile(tempDir) != null) return
      // Ask for exactly one kind of track: the manual one when it exists, auto-generated only
      // when the manual request produced nothing.
      if (!requestSubtitleTrack(request, tempDir, language, autoGenerated = false)) {
        requestSubtitleTrack(request, tempDir, language, autoGenerated = true)
      }
    }
  }

  private suspend fun requestSubtitleTrack(
    request: DownloadRequest,
    tempDir: File,
    language: String,
    autoGenerated: Boolean,
  ): Boolean {
    var attempt = 0
    while (true) {
      val failure = runCatching {
        executeSubtitleCommand(request, tempDir, language, autoGenerated)
      }.exceptionOrNull()
      if (existingSubtitleFile(tempDir) != null) return true

      val rateLimited = failure != null &&
        AppError.fromEngineThrowable(failure).code == ErrorCode.RATE_LIMITED
      if (!rateLimited || attempt >= SUBTITLE_RATE_LIMIT_BACKOFF_MS.size) {
        val reason = failure?.message?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
        diagnosticsLog.log(
          "Download",
          "No ${if (autoGenerated) "auto" else "manual"} subtitle track ($language) for task ${request.taskId}$reason",
        )
        return false
      }
      val waitMs = jitteredBackoff(SUBTITLE_RATE_LIMIT_BACKOFF_MS[attempt])
      attempt++
      diagnosticsLog.log(
        "Download",
        "Subtitle step rate-limited for task ${request.taskId}; waiting ${waitMs}ms before retry #$attempt",
      )
      delay(waitMs)
      if (pausedTasks.remove(request.taskId)) return false
      if (cancelledTasks.remove(request.taskId)) return false
    }
  }

  private fun executeSubtitleCommand(
    request: DownloadRequest,
    tempDir: File,
    language: String,
    autoGenerated: Boolean,
  ) {
    val outputTemplate = File(tempDir, "$TEMP_BASE_NAME.%(ext)s").absolutePath
    val subtitleRequest = YtDlpRequest(request.sourceUrl).apply {
      attachBrowserCookies(request.sourceUrl)
      withNetworkPolicy(networkPolicy.current(), download = false)
      addOption("--cache-dir", ytDlpCacheDir().absolutePath)
      addOption("--skip-download")
      addOption("--no-playlist")
      addOption("--no-mtime")
      addOption("--no-warnings")
      addOption("--socket-timeout", "25")
      addOption("--retries", "3")
      if (autoGenerated) addOption("--write-auto-subs") else addOption("--write-subs")
      addOption("--sub-langs", language)
      addOption("--sub-format", "srt/vtt/best")
      addOption("--convert-subs", "srt")
      // Keep the subtitle burst slow enough that it does not read as scraping.
      addOption("--sleep-subtitles", "2")
      addOption("-o", outputTemplate)
      if (isYouTubeUrl(request.sourceUrl)) {
        addOption("--remote-components", "ejs:github")
      }
    }
    diagnosticsLog.log(
      "Download",
      "Fetching ${if (autoGenerated) "auto" else "manual"} subtitles ($language) for task ${request.taskId}",
    )
    YoutubeDL.getInstance().execute(subtitleRequest.toLegacy(), "${request.taskId}_sub_${System.nanoTime()}", null)
  }

  private fun existingSubtitleFile(dir: File): File? =
    dir.listFiles().orEmpty().firstOrNull {
      it.isFile && it.length() > 0L && it.extension.lowercase(Locale.US) in SUBTITLE_EXTENSIONS
    }

  private fun jitteredBackoff(baseMs: Long): Long =
    baseMs + Random.nextLong(0L, (baseMs / 5L).coerceAtLeast(1L))

  private fun canRescueDownloadedStreams(request: DownloadRequest, tempDir: File): Boolean {
    val files = tempDir.listFiles().orEmpty()
    val hasPendingPart = files.any { it.isFile && (it.name.endsWith(".part", true) || it.name.endsWith(".ytdl", true)) }
    if (hasPendingPart) return false
    val mediaCount = files.count { it.isFile && it.length() > 0L && isCandidateMediaFile(it) }
    return when {
      request.isAudioOnly -> mediaCount >= 1
      request.requiresMerge -> mediaCount >= 2
      else -> false
    }
  }

  private fun ytDlpCacheDir(): File = process.cacheDirectory.apply { mkdirs() }

  /** The host of a link, for a log line; the cookie store's own rule stays on the Android side. */
  private fun cookieStoreHostOf(url: String): String? = runCatching { URI(url).host }.getOrNull()

  private suspend fun runDownloadAttempt(
    request: DownloadRequest,
    formatSelector: String,
    outputTemplate: String,
    concurrentFragments: Int,
    useFallbackYoutubeClients: Boolean,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<Unit> {
    val ytRequest = buildDownloadRequest(
      request = request,
      formatSelector = formatSelector,
      outputTemplate = outputTemplate,
      concurrentFragments = concurrentFragments,
      useFallbackYoutubeClients = useFallbackYoutubeClients,
    )

    if (useProcessPath) {
      return runDownloadAttemptWithProcess(ytRequest, request, onProgress)
    }

    val attemptProcessId = "${request.taskId}_${System.nanoTime()}"
    activeProcessIds[request.taskId] = attemptProcessId
    return try {
      diagnosticsLog.log(
        "Download",
        "Starting task ${request.taskId} format=$formatSelector fallback=$useFallbackYoutubeClients resume=${request.isResume} fragments=$concurrentFragments",
      )
      YoutubeDL.getInstance().execute(ytRequest.toLegacy(), attemptProcessId) { progress, etaInSeconds, line ->
        val parsed = parseProgressLine(
          taskId = request.taskId,
          rawProgress = progress,
          rawEta = etaInSeconds,
          line = line,
          fallbackTotalBytes = request.estimatedTotalBytes,
        )
        progressEvents.tryEmit(parsed)
        runCatching {
          kotlinx.coroutines.runBlocking {
            onProgress(parsed)
          }
        }
      }
      when {
        pausedTasks.remove(request.taskId) -> Result.failure(PausedSignalException())
        cancelledTasks.remove(request.taskId) -> Result.failure(CancelledSignalException())
        else -> Result.success(Unit)
      }
    } catch (t: Throwable) {
      when {
        pausedTasks.remove(request.taskId) -> Result.failure(PausedSignalException())
        cancelledTasks.remove(request.taskId) -> Result.failure(CancelledSignalException())
        else -> Result.failure(t)
      }
    } finally {
      activeProcessIds.remove(request.taskId, attemptProcessId)
    }
  }

  /**
   * The same download, run as our own process instead of through the library.
   *
   * It reads progress from the extractor's own output and maps a non-zero exit to the app's error
   * codes the same way the library path does, so a screen cannot tell which path ran. Kept beside
   * the library path on purpose: a real device decides which one ships.
   */
  private suspend fun runDownloadAttemptWithProcess(
    ytRequest: YtDlpRequest,
    request: DownloadRequest,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    val attemptProcessId = "${request.taskId}_${System.nanoTime()}"
    activeProcessIds[request.taskId] = attemptProcessId
    try {
      diagnosticsLog.log(
        "Download",
        "Starting task ${request.taskId} on the process path (${ytRequest.arguments.size} args)",
      )
      val outcome = runner.run(
        ytRequest.toCommand(
          binary = paths.ytDlpBinary,
          workingDirectory = processWorkingDirectory(),
          environment = processEnvironment(),
        ),
      ) { line ->
        if (YtDlpOutput.isProgressLine(line)) {
          val parsed = YtDlpProgress.parse(
            taskId = request.taskId,
            rawPercent = YtDlpOutput.percentOf(line),
            rawEta = YtDlpOutput.etaSecondsOf(line),
            line = line,
            fallbackTotalBytes = request.estimatedTotalBytes,
          )
          progressEvents.tryEmit(parsed)
          runCatching { kotlinx.coroutines.runBlocking { onProgress(parsed) } }
        }
      }
      when {
        pausedTasks.remove(request.taskId) -> Result.failure(PausedSignalException())
        cancelledTasks.remove(request.taskId) -> Result.failure(CancelledSignalException())
        outcome.isSuccess -> Result.success(Unit)
        else -> Result.failure(
          AppError.fromEngineThrowable(Exception(outcome.output.takeLast(4_000).ifBlank { outcome.error })),
        )
      }
    } catch (t: Throwable) {
      when {
        pausedTasks.remove(request.taskId) -> Result.failure(PausedSignalException())
        cancelledTasks.remove(request.taskId) -> Result.failure(CancelledSignalException())
        else -> Result.failure(t)
      }
    } finally {
      activeProcessIds.remove(request.taskId, attemptProcessId)
    }
  }

  /** Somewhere the extractor can write its part files; it must be a directory that exists. */
  private fun processWorkingDirectory(): File =
    File(paths.cacheDir, "ytdlp_work").apply { mkdirs() }

  /**
   * What the extractor needs in its environment to find the bundled interpreter and libraries,
   * the same list the FFmpeg merge uses. Without it the binary starts and cannot import anything.
   */
  private fun processEnvironment(): Map<String, String> {
    val packages = paths.packagesDir
    val libraryPath = listOf(
      File(packages, "ffmpeg/usr/lib"),
      File(packages, "python/usr/lib"),
      File(packages, "aria2c/usr/lib"),
      paths.nativeLibraryDir,
    ).joinToString(":") { it.absolutePath }
    return mapOf("LD_LIBRARY_PATH" to libraryPath)
  }

  /**
   * Hands yt-dlp the cookies the in-app browser holds for this link's site, with the same user agent
   * that browser used, so a page the user signed in to downloads instead of answering 403. No cookie
   * value is ever logged: only the host and how many cookies were attached.
   */
  private fun YtDlpRequest.attachBrowserCookies(url: String) {
    if (!cookiePurgeDone) {
      cookiePurgeDone = true
      runCatching { cookieStore.purgeStale() }
    }
    val file = runCatching { cookieStore.cookieFileForUrl(url) }.getOrNull() ?: return
    addOption("--cookies", file.absolutePath)
    cookieStore.browserUserAgent()?.let { addOption("--user-agent", it) }
    val count = NetscapeCookies.count(runCatching { file.readText() }.getOrDefault(""))
    diagnosticsLog.log("Cookies", "using $count cookies for ${cookieStoreHostOf(url) ?: "unknown host"}")
  }

  /**
   * The request the engine uses for a download. Internal so a unit test can assert the exact
   * options that go to yt-dlp instead of trusting a copy of them.
   */
  // Public so the app's unit tests can exercise it directly; not part of the engine's intended API.
  fun buildDownloadRequest(
    request: DownloadRequest,
    formatSelector: String,
    outputTemplate: String,
    concurrentFragments: Int,
    useFallbackYoutubeClients: Boolean,
  ): YtDlpRequest {
    return YtDlpRequest(request.sourceUrl).apply {
      attachBrowserCookies(request.sourceUrl)
      withNetworkPolicy(networkPolicy.current(), download = true)
      addOption("-f", formatSelector)
      addOption("-o", outputTemplate)
      addOption("--cache-dir", ytDlpCacheDir().absolutePath)
      addOption("--no-playlist")
      // A post that carries several videos answers with one item per video, and the queue tracks one
      // file per task, so exactly one item is fetched: the one the user picked, or the first when
      // nothing was picked. A real playlist link (list=...) is left alone: its entries are
      // downloaded one by one from the playlist screen.
      val chosenItem = request.playlistItemIndex
      if (chosenItem != null) {
        addOption("--playlist-items", chosenItem.toString())
      } else if (PlaylistAndSubtitleRules.extractPlaylistIdFromUrl(request.sourceUrl) == null) {
        addOption("--playlist-items", PLAYLIST_ITEMS)
      }
      addOption("--newline")
      addOption("--continue")
      addOption("--no-mtime")
      addOption("--no-warnings")
      addOption("--socket-timeout", "25")
      addOption("--retries", "3")
      addOption("--fragment-retries", "3")
      addOption("--concurrent-fragments", concurrentFragments.toString())
      if (useFallbackYoutubeClients) {
        addOption("--extractor-args", FALLBACK_YOUTUBE_EXTRACTOR_ARGS)
      } else {
        addOption("--remote-components", "ejs:github")
      }
      if (!request.isAudioOnly) {
        addOption("--merge-output-format", request.container.ifBlank { "mp4" })
        // Sidecar subtitles are fetched separately, as a best-effort step after the media lands
        // (see withBestEffortSubtitles). Only EMBED mode still rides along with the media command,
        // because the track has to be muxed into the same output file.
        val embeddedSubtitleLanguage = request.subtitleLanguage
        if (request.downloadSubtitles &&
          request.subtitleMode == SubtitleMode.EMBED &&
          !embeddedSubtitleLanguage.isNullOrBlank()
        ) {
          val subLang = embeddedSubtitleLanguage.trim()
          addOption("--write-subs")
          addOption("--write-auto-subs")
          addOption("--sub-langs", subLang)
          addOption("--sub-format", "srt/vtt/best")
          addOption("--convert-subs", "srt")
          addOption("--embed-subs")
        }
      }
    }
  }

  /**
   * The request the engine uses for extraction. Internal for the same reason as
   * [buildDownloadRequest].
   *
   * `--playlist-items 1` is not cosmetic. `YoutubeDL.getInfo` parses yt-dlp's `--dump-json` output
   * with a single-object mapper, and for a source that resolves to a playlist yt-dlp prints one JSON
   * object per item: the parse then fails with "Unable to parse video information" and the app shows
   * a generic extraction failure. Asking for one item keeps the output a single object, which is
   * what makes a multi-video tweet downloadable at all.
   */
  // Public so the app's unit tests can exercise it directly; not part of the engine's intended API.
  fun buildExtractRequest(url: String, useFallbackYoutubeClients: Boolean): YtDlpRequest {
    return YtDlpRequest(url).apply {
      attachBrowserCookies(url)
      withNetworkPolicy(networkPolicy.current(), download = false)
      addOption("--cache-dir", ytDlpCacheDir().absolutePath)
      addOption("--no-playlist")
      addOption("--socket-timeout", "25")
      addOption("--no-warnings")
      if (useFallbackYoutubeClients) {
        addOption("--extractor-args", FALLBACK_YOUTUBE_EXTRACTOR_ARGS)
      } else {
        addOption("--remote-components", "ejs:github")
      }
    }
  }

  private fun buildPlaylistExtractRequest(url: String, useFallbackYoutubeClients: Boolean): YtDlpRequest {
    return YtDlpRequest(url).apply {
      attachBrowserCookies(url)
      withNetworkPolicy(networkPolicy.current(), download = false)
      addOption("--cache-dir", ytDlpCacheDir().absolutePath)
      addOption("--flat-playlist")
      addOption("--dump-single-json")
      addOption("--skip-download")
      addOption("--socket-timeout", "25")
      addOption("--no-warnings")
      if (useFallbackYoutubeClients) {
        addOption("--extractor-args", FALLBACK_YOUTUBE_EXTRACTOR_ARGS)
      } else {
        addOption("--remote-components", "ejs:github")
      }
    }
  }

  private fun extractSingleVideoViaJson(url: String, useFallbackYoutubeClients: Boolean): MediaInfoResult {
    val req = buildExtractRequest(url, useFallbackYoutubeClients).apply {
      addOption("--dump-single-json")
      addOption("--skip-download")
    }
    val resp = YoutubeDL.getInstance().execute(req.toLegacy(), "loaders_extract_${System.nanoTime()}", null)
    val parsed = PlaylistAndSubtitleRules.parseSingleVideoJson(resp.out, url)
    if (parsed != null) return parsed
    // A single post can resolve to a playlist when it carries more than one video, and a playlist
    // object has no formats of its own. A real playlist link keeps its playlist (the screen lists
    // the entries); a post is fetched as its first item so it still downloads instead of failing.
    val firstItemOnly = looksLikePlaylist(resp.out) &&
      PlaylistAndSubtitleRules.extractPlaylistIdFromUrl(url) == null
    // The post answered with one item per video. Keep those entries so the screen can show them
    // and let the user pick, instead of quietly downloading the first one.
    val postPlaylist = if (firstItemOnly) {
      PlaylistAndSubtitleRules.parsePlaylistJson(resp.out, url, keepEntriesWithoutUrl = true)
        .takeIf { it.entries.size > 1 }
    } else {
      null
    }
    if (firstItemOnly) {
      diagnosticsLog.log("Engine", "Source resolved to a playlist; extracting its first item")
      val firstItemReq = req.apply { addOption("--playlist-items", PLAYLIST_ITEMS) }
      val firstItemResp = YoutubeDL.getInstance().execute(firstItemReq.toLegacy(), "loaders_extract_first_${System.nanoTime()}", null)
      PlaylistAndSubtitleRules.parseSingleVideoJson(firstItemResp.out, url)
        ?.let { return it.copy(postPlaylist = postPlaylist) }
    }
    // getInfo runs --dump-json, which prints one object per item, so the single-item guard has to be
    // on this request too or the mapper fails to parse the multi-item output.
    val legacyReq = buildExtractRequest(url, useFallbackYoutubeClients).apply {
      if (firstItemOnly) addOption("--playlist-items", PLAYLIST_ITEMS)
    }
    val legacy = YoutubeDL.getInstance().getInfo(legacyReq.toLegacy())
    return MediaInfoResult(
      postPlaylist = postPlaylist,
      sourceUrl = url,
      extractorKey = legacy.extractorKey?.takeIf { it.isNotBlank() }
        ?: legacy.extractor?.takeIf { it.isNotBlank() }
        ?: "generic",
      title = legacy.title?.takeIf { it.isNotBlank() } ?: "media_${System.currentTimeMillis()}",
      uploader = legacy.uploader?.takeIf { it.isNotBlank() },
      thumbnailUrl = legacy.thumbnail?.takeIf { it.isNotBlank() },
      durationSeconds = legacy.duration.takeIf { it > 0 }?.toLong(),
      formats = mapVideoFormats(legacy),
    )
  }

  private fun looksLikePlaylist(json: String): Boolean =
    json.contains("\"_type\"") && json.contains("playlist")

  private fun isYouTubeUrl(url: String): Boolean {
    return PlatformRouter.isYouTubeUrl(url)
  }

  private fun shouldRetryWithFallbackYoutubeClient(t: Throwable?): Boolean {
    if (t == null) return false
    val mapped = AppError.fromEngineThrowable(t)
    return mapped.code == ErrorCode.URL_EXPIRED ||
      mapped.code == ErrorCode.ENGINE_INCOMPATIBLE ||
      mapped.code == ErrorCode.NO_SUITABLE_FORMAT ||
      mapped.code == ErrorCode.EXTRACT_FAILED ||
      mapped.code == ErrorCode.SITE_REJECTED ||
      mapped.code == ErrorCode.MERGE_FAILED ||
      mapped.code == ErrorCode.VERIFY_FAILED
  }

  private fun fallbackFormatSelector(request: DownloadRequest, firstError: Throwable?): String {
    val msg = firstError?.message?.lowercase(Locale.US).orEmpty()
    val mappedCode = firstError?.let { AppError.fromEngineThrowable(it).code }
    val needFlexibleSelector = "requested format" in msg ||
      "not available" in msg ||
      mappedCode == ErrorCode.NO_SUITABLE_FORMAT ||
      mappedCode == ErrorCode.URL_EXPIRED ||
      mappedCode == ErrorCode.VERIFY_FAILED
    if (!needFlexibleSelector) {
      return request.selectedFormatId
    }
    if (request.isAudioOnly) {
      return when (request.audioOutputFormat) {
        AudioOutputFormat.MP3 -> "bestaudio[ext=mp3]/bestaudio/bv*+ba/b"
        AudioOutputFormat.OPUS -> "bestaudio[ext=opus]/bestaudio[acodec*=opus]/bestaudio/bv*+ba/b"
        AudioOutputFormat.M4A -> "bestaudio[ext=m4a]/bestaudio/bv*+ba/b"
      }
    }
    val height = HEIGHT_REGEX.find(request.qualityLabel)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val heightFilter = if (height != null && height > 0) "[height<=?$height]" else ""
    // The tail must never be a bare "best": yt-dlp's "best" means the best *muxed* format, and a
    // source that publishes video and audio as separate streams has none, so it answers "Requested
    // format is not available" instead of downloading what it has. "bv*+ba/b" is yt-dlp's own
    // default chain and covers muxed, split and video-only sources.
    if (!request.expectsAudio) {
      return "bestvideo${heightFilter}/bv*+ba/b"
    }
    return if (request.container.equals("mp4", ignoreCase = true)) {
      "bestvideo${heightFilter}[ext=mp4][vcodec^=avc1]+bestaudio[ext=m4a]/" +
        "bestvideo${heightFilter}[ext=mp4][vcodec^=avc]+bestaudio[ext=m4a]/" +
        "bestvideo${heightFilter}[ext=mp4]+bestaudio[ext=m4a]/" +
        "bestvideo${heightFilter}+bestaudio/bv*+ba/b"
    } else {
      "bestvideo${heightFilter}+bestaudio/bv*+ba/b"
    }
  }

  override suspend fun pause(taskId: String): Boolean = withContext(Dispatchers.IO) {
    pausedTasks.add(taskId)
    val procId = activeProcessIds[taskId] ?: taskId
    runCatching { YoutubeDL.getInstance().destroyProcessById(procId) }.getOrDefault(false)
  }

  override suspend fun cancel(taskId: String): Boolean = withContext(Dispatchers.IO) {
    cancelledTasks.add(taskId)
    val procId = activeProcessIds[taskId] ?: taskId
    runCatching { YoutubeDL.getInstance().destroyProcessById(procId) }.getOrDefault(false)
  }

  override fun observeProgress(taskId: String): Flow<DownloadProgressEvent> {
    return progressEvents.filter { it.taskId == taskId }
  }

  // Public so the app's unit tests can exercise it directly; not part of the engine's intended API.
  suspend fun finalizeProducedMedia(
    request: DownloadRequest,
    tempDir: File,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
  ): Result<String> {
    val mediaFiles = tempDir.listFiles().orEmpty()
      .filter { it.isFile && it.length() > 0L && isCandidateMediaFile(it) }

    if (mediaFiles.isEmpty()) {
      return Result.failure(AppError(ErrorCode.VERIFY_FAILED, "Output file missing after yt-dlp execution"))
    }

    val mergedCandidate = mediaFiles.firstOrNull { it.nameWithoutExtension == TEMP_BASE_NAME }

    // Audio-only downloads: verify audio exists and extract/convert cleanly (never convert a silent video)
    if (request.isAudioOnly) {
      val sourceAudioFile = mergedCandidate ?: mediaFiles.maxByOrNull { it.length() }
        ?: return Result.failure(AppError(ErrorCode.VERIFY_FAILED, "Downloaded audio file missing"))
      val info = mediaMerger.inspect(sourceAudioFile)
      if (!info.isValid || !info.hasAudioTrack) {
        return Result.failure(AppError(ErrorCode.SOURCE_NO_AUDIO, "Source media has no audio track"))
      }

      val conversionOptions = AudioConversionOptions(
        targetFormat = request.audioOutputFormat,
        bitratePreset = request.audioBitratePreset,
        sampleRate = request.audioSampleRate,
        channelMode = request.audioChannelMode,
      )
      val targetExt = request.audioOutputFormat.ext.ifBlank {
        request.container.lowercase(Locale.US).ifBlank { "m4a" }
      }

      val alreadyPureTargetAudio = !conversionOptions.requiresReencode &&
        info.hasAudioTrack &&
        !info.hasVideoTrack &&
        sourceAudioFile.extension.equals(targetExt, ignoreCase = true) &&
        (targetExt != "mp3" || hasValidMp3Header(sourceAudioFile, info.mimeType))

      if (alreadyPureTargetAudio) {
        return Result.success(sourceAudioFile.absolutePath)
      }

      diagnosticsLog.log("Download", "Extracting clean audio ($targetExt, opts=$conversionOptions) from ${sourceAudioFile.name}")
      onProgress(
        DownloadProgressEvent(
          taskId = request.taskId,
          status = DownloadStatus.MERGING,
          progressPercent = 98f,
          downloadedBytes = sourceAudioFile.length(),
          estimatedTotalBytes = sourceAudioFile.length(),
          speedBytesPerSecond = null,
          etaSeconds = null,
        ),
      )
      val targetAudioFile = File(tempDir, "$TEMP_BASE_NAME.$targetExt")
      val extractResult = mediaMerger.extractAudio(sourceAudioFile, targetAudioFile, conversionOptions)
      if (extractResult.isSuccess) {
        val produced = extractResult.getOrThrow()
        if (sourceAudioFile.absolutePath != produced.absolutePath) {
          sourceAudioFile.delete()
        }
        return Result.success(produced.absolutePath)
      }
      return Result.failure(
        extractResult.exceptionOrNull() ?: AppError(ErrorCode.MERGE_FAILED, "Audio extraction failed"),
      )
    }

    // Video downloads: prefer verified already-merged base file when it is the sole output
    if (mergedCandidate != null && mediaFiles.size == 1) {
      return finalizeVideoCandidate(request, mergedCandidate, tempDir, onProgress)
    }

    // If yt-dlp left separate unmerged video & audio files (e.g. media.f137.mp4 + media.f140.m4a), merge via FfmpegMediaMerger
    if (mediaFiles.size >= 2) {
      if (mergedCandidate != null) {
        val mergedInfo = mediaMerger.inspect(mergedCandidate)
        if (mergedInfo.isValid && mergedInfo.hasVideoTrack && (!request.expectsAudio || mergedInfo.hasAudioTrack)) {
          return finalizeVideoCandidate(request, mergedCandidate, tempDir, onProgress, preInspected = mergedInfo)
        }
      }

      var videoOnlyFile: File? = null
      var audioOnlyFile: File? = null
      var alreadyMuxed: File? = null

      for (file in mediaFiles.sortedByDescending { it.length() }) {
        val info = mediaMerger.inspect(file)
        if (!info.isValid) continue
        if (info.hasVideoTrack && info.hasAudioTrack) {
          if (alreadyMuxed == null) alreadyMuxed = file
        } else if (info.hasVideoTrack && videoOnlyFile == null) {
          videoOnlyFile = file
        } else if (info.hasAudioTrack && audioOnlyFile == null) {
          audioOnlyFile = file
        }
      }

      if (videoOnlyFile != null && audioOnlyFile != null) {
        diagnosticsLog.log("Download", "Detected unmerged streams (${videoOnlyFile.name} + ${audioOnlyFile.name}); merging via FfmpegMediaMerger")
        onProgress(
          DownloadProgressEvent(
            taskId = request.taskId,
            status = DownloadStatus.MERGING,
            progressPercent = 98f,
            downloadedBytes = videoOnlyFile.length() + audioOnlyFile.length(),
            estimatedTotalBytes = videoOnlyFile.length() + audioOnlyFile.length(),
            speedBytesPerSecond = null,
            etaSeconds = null,
          ),
        )
        val mergeStartMs = SystemClock.elapsedRealtime()
        val targetExt = request.container.lowercase(Locale.US).ifBlank { "mp4" }
        val mergedOutput = File(tempDir, "$TEMP_BASE_NAME.$targetExt")
        val mergeResult = mediaMerger.merge(videoOnlyFile, audioOnlyFile, mergedOutput)
        val mergeElapsed = (SystemClock.elapsedRealtime() - mergeStartMs).coerceAtLeast(0L)
        if (mergeResult.isSuccess) {
          val finalMerged = mergeResult.getOrThrow()
          diagnosticsLog.log("Download", "FFmpeg merge completed in ${mergeElapsed}ms for task ${request.taskId}")
          if (videoOnlyFile.absolutePath != finalMerged.absolutePath) videoOnlyFile.delete()
          if (audioOnlyFile.absolutePath != finalMerged.absolutePath) audioOnlyFile.delete()
          return finalizeVideoCandidate(request, finalMerged, tempDir, onProgress)
        }
        return Result.failure(
          mergeResult.exceptionOrNull() ?: AppError(ErrorCode.MERGE_FAILED, "Unmerged stream merge failed"),
        )
      }

      if (alreadyMuxed != null) {
        return finalizeVideoCandidate(request, alreadyMuxed, tempDir, onProgress)
      }
    }

    val best = mergedCandidate ?: mediaFiles.maxByOrNull { it.length() }
    return if (best != null && best.exists() && best.length() > 0L) {
      finalizeVideoCandidate(request, best, tempDir, onProgress)
    } else {
      Result.failure(AppError(ErrorCode.VERIFY_FAILED, "Output file missing after yt-dlp execution"))
    }
  }

  private suspend fun finalizeVideoCandidate(
    request: DownloadRequest,
    candidateFile: File,
    tempDir: File,
    onProgress: suspend (DownloadProgressEvent) -> Unit,
    preInspected: com.loadz.domain.media.MediaInspectionResult? = null,
  ): Result<String> {
    val info = preInspected ?: mediaMerger.inspect(candidateFile)
    if (!info.isValid || !info.hasVideoTrack) {
      return Result.failure(AppError(ErrorCode.VERIFY_FAILED, info.detail ?: "Output file missing valid video track"))
    }
    if (request.requiresMerge && request.audioFormatId != null && !info.hasAudioTrack) {
      return Result.failure(AppError(ErrorCode.VERIFY_FAILED, "Downloaded video is missing its audio track"))
    }
    if (request.expectsAudio && !info.hasAudioTrack) {
      return Result.failure(AppError(ErrorCode.SOURCE_NO_AUDIO, "Source video has no audio track"))
    }

    val preserveEmbeddedSubs = request.downloadSubtitles &&
      request.subtitleMode == SubtitleMode.EMBED &&
      !request.subtitleLanguage.isNullOrBlank()
    val targetsMp4 = request.container.equals("mp4", ignoreCase = true) ||
      !request.container.equals("webm", ignoreCase = true)
    if (targetsMp4 && !preserveEmbeddedSubs && !mediaMerger.isWhatsAppCompatibleVideo(candidateFile)) {
      diagnosticsLog.log(
        "Download",
        "Normalizing ${candidateFile.name} (v=${info.videoCodec ?: "?"}, a=${info.audioCodec ?: "?"}) for universal MP4/WhatsApp compatibility",
      )
      onProgress(
        DownloadProgressEvent(
          taskId = request.taskId,
          status = DownloadStatus.MERGING,
          progressPercent = 98f,
          downloadedBytes = candidateFile.length(),
          estimatedTotalBytes = candidateFile.length(),
          speedBytesPerSecond = null,
          etaSeconds = null,
        ),
      )
      val compatTemp = File(tempDir, "$TEMP_BASE_NAME.compat.mp4")
      val compatResult = mediaMerger.ensureWhatsAppCompatibleMp4(
        sourceFile = candidateFile,
        outputFile = compatTemp,
        expectsAudio = request.expectsAudio,
      )
      if (compatResult.isSuccess) {
        val produced = compatResult.getOrThrow()
        val finalTarget = File(tempDir, "$TEMP_BASE_NAME.mp4")
        val finalFile = if (produced.absolutePath == finalTarget.absolutePath) {
          produced
        } else {
          if (candidateFile.absolutePath != produced.absolutePath && candidateFile.absolutePath != finalTarget.absolutePath) {
            runCatching { candidateFile.delete() }
          }
          if (finalTarget.exists()) runCatching { finalTarget.delete() }
          if (produced.renameTo(finalTarget)) {
            finalTarget
          } else {
            produced.copyTo(finalTarget, overwrite = true)
            runCatching { produced.delete() }
            finalTarget
          }
        }
        if (candidateFile.absolutePath != finalFile.absolutePath) {
          runCatching { candidateFile.delete() }
        }
        return Result.success(finalFile.absolutePath)
      }
      diagnosticsLog.log(
        "Download",
        "MP4 compatibility normalization skipped/failed for task ${request.taskId}: ${compatResult.exceptionOrNull()?.message}",
      )
    }

    return Result.success(candidateFile.absolutePath)
  }

  private fun hasValidMp3Header(file: File, mimeType: String?): Boolean {
    if (mimeType != null && !mimeType.equals("audio/mpeg", true) && !mimeType.equals("audio/mp3", true)) {
      return false
    }
    return runCatching {
      file.inputStream().use { input ->
        val header = ByteArray(16)
        val read = input.read(header)
        if (read < 3) return@use false
        val hasId3 = header[0] == 'I'.code.toByte() &&
          header[1] == 'D'.code.toByte() &&
          header[2] == '3'.code.toByte()
        val hasMpegSync = (header[0].toInt() and 0xFF) == 0xFF &&
          (header[1].toInt() and 0xE0) == 0xE0
        hasId3 || hasMpegSync
      }
    }.getOrDefault(false)
  }

  private fun isCandidateMediaFile(file: File): Boolean {
    val name = file.name.lowercase(Locale.US)
    if (".temp." in name || ".tmp." in name) return false
    val excludedSuffixes = listOf(
      ".part", ".ytdl", ".temp", ".tmp",
      ".jpg", ".jpeg", ".webp", ".png",
      ".vtt", ".srt", ".ass", ".lrc", ".json", ".description",
    )
    return excludedSuffixes.none { name.endsWith(it) }
  }

  /**
   * Turns one progress line into the event a screen shows. The rule itself lives in
   * [YtDlpProgress], where it is tested on a JVM; this keeps the signature the engine and its
   * tests already use.
   */
  internal fun parseProgressLine(
    taskId: String,
    rawProgress: Float,
    rawEta: Long,
    line: String,
    fallbackTotalBytes: Long?,
  ): DownloadProgressEvent = YtDlpProgress.parse(
    taskId = taskId,
    rawPercent = rawProgress.takeIf { it in 0f..100f }?.toString(),
    rawEta = rawEta,
    line = line,
    fallbackTotalBytes = fallbackTotalBytes,
  )

  /**
   * The same request in the old library's type, for the path that keeps running until the process
   * path has been proven on a device. Both paths run the same options in the same order.
   */
  private fun YtDlpRequest.toLegacy(): YoutubeDLRequest =
    YoutubeDLRequest(url?.let { listOf(it) } ?: emptyList()).apply {
      // Not optionList.forEach { addOption(it) }: the library stores options in a map keyed by the
      // option name and drops empty arguments, so feeding it one token at a time turns
      // "--retries 3 --fragment-retries 3" into "--retries --fragment-retries 3 3". addCommands
      // appends the tokens verbatim, in order, which is the same command line the process path runs.
      addCommands(optionList)
    }

  companion object {
    private const val TEMP_BASE_NAME = "media"
    private const val CONCURRENT_FRAGMENTS_DEFAULT = 4

    /** Only the first item of a multi-item source is fetched; see [buildExtractRequest]. */
    internal const val PLAYLIST_ITEMS = "1"
    private val TRANSIENT_RETRY_BACKOFF_MS = longArrayOf(1500L, 3500L)

    /**
     * How long one task waits for a dropped connection before it hands the job back to the queue,
     * which starts it again when the network returns. Long enough to cover a tunnel or a lift,
     * short enough that a task does not sit in a foreground service all night waiting.
     */
    private const val NETWORK_WAIT_LIMIT_MS = 5L * 60L * 1000L
    private val RATE_LIMIT_BACKOFF_MS = longArrayOf(5000L, 20000L, 60000L)
    private val SUBTITLE_RATE_LIMIT_BACKOFF_MS = longArrayOf(5000L, 20000L, 60000L)
    private val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass")
    private const val FALLBACK_YOUTUBE_EXTRACTOR_ARGS = "youtube:player_client=android_vr,tv_simply,web_embedded,mweb"
    private val CACHE_TTL_MS = TimeUnit.MINUTES.toMillis(10)
    private val EXPIRE_PARAM_REGEX = Regex("""(?:[?&])expire=(\d{9,12})""", RegexOption.IGNORE_CASE)
    private val HEIGHT_REGEX = Regex("""(\d{3,4})p""")

    /**
     * Kept on the engine so existing callers and tests keep a single entry point; the rule itself
     * lives in [UrlNormalizer], where the routing layer can reach it without Android.
     */
    fun normalizeUrl(rawUrl: String): String? = UrlNormalizer.normalizeUrl(rawUrl)
  }
}
