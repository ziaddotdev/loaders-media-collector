package com.loadz.updates

import android.content.Context
import com.loadz.BuildConfig
import com.loadz.core.AppError
import com.loadz.core.DiagnosticsLog
import com.loadz.core.ErrorCode
import com.loadz.core.NetworkMonitor
import com.loadz.core.SafeNetworkGuard
import com.loadz.data.repository.ComponentRepository
import com.loadz.data.repository.DownloadRepository
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.model.ComponentRecord
import com.loadz.domain.model.ComponentType
import com.loadz.domain.model.ComponentUpdateStatus
import com.loadz.domain.model.ComponentUpdateStrategy
import com.loadz.domain.model.FailurePhase
import com.loadz.domain.model.UpdateHistoryRecord
import com.loadz.domain.updates.ComponentUpdateManager
import com.loadz.domain.updates.UpdateFailureStore
import com.loadz.domain.updates.UpdatePhase
import com.loadz.domain.updates.UpdateProgressState
import com.loadz.engine.BundledYtDlpRestorer
import com.loadz.engine.YtDlpBinary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class OfficialComponentUpdateManager(
  context: Context,
  private val componentRepository: ComponentRepository,
  private val downloadRepository: DownloadRepository,
  private val downloadEngine: DownloadEngine,
  private val networkMonitor: NetworkMonitor,
  private val diagnosticsLog: DiagnosticsLog,
  private val bundledRestorer: BundledYtDlpRestorer,
  customHttpClient: OkHttpClient? = null,
  private val updateFailureStore: UpdateFailureStore? = null,
) : ComponentUpdateManager {

  private val appContext = context.applicationContext
  private val httpClient = customHttpClient ?: OkHttpClient.Builder()
    .dns(SafeNetworkGuard.publicOnlyDns)
    .addNetworkInterceptor(SafeNetworkGuard.createUrlGuardInterceptor(requireHttps = true, trustedHostsOnly = true))
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(45, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

  private val json = Json { ignoreUnknownKeys = true }
  private val prefs = appContext.getSharedPreferences(LOADERS_UPDATE_PREFS, Context.MODE_PRIVATE)
  private val _autoRollbackNotice = MutableStateFlow(prefs.getBoolean(KEY_AUTO_ROLLBACK_NOTICE, false))
  override val autoRollbackNotice: Flow<Boolean> = _autoRollbackNotice.asStateFlow()

  private val _updateProgress = MutableStateFlow(UpdateProgressState())
  override val updateProgress: Flow<UpdateProgressState> = _updateProgress.asStateFlow()

  private val updateScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val updateMutex = Mutex()

  override fun startUpdateInBackground(componentId: String): Deferred<Result<Unit>> =
    updateScope.async { runUpdate(componentId) }

  override suspend fun resetUpdateState(componentId: String) {
    componentRepository.markFailed(componentId)
    _updateProgress.value = UpdateProgressState()
  }

  suspend fun runUpdate(componentId: String): Result<Unit> = withContext(Dispatchers.IO) {
    updateMutex.withLock { runUpdateLocked(componentId) }
  }

  private suspend fun runUpdateLocked(componentId: String): Result<Unit> {
    val activeDownloads = downloadRepository.allTasks.first().any { it.status.isActiveWork }
    if (activeDownloads) {
      return Result.failure(IllegalStateException("Active downloads in progress"))
    }

    val startedAt = System.currentTimeMillis()
    componentRepository.markAttemptStarted(componentId, startedAt)
    return try {
      val dl = downloadUpdateLocked(componentId)
      if (dl.isFailure) return failUpdate(componentId, dl.exceptionOrNull())

      val verify = verifyUpdateLocked(componentId)
      if (verify.isFailure) return failUpdate(componentId, verify.exceptionOrNull())

      applyUpdateLocked(componentId)
    } finally {
      withContext(NonCancellable) {
        componentRepository.clearAttemptIfStuck(componentId, startedAt)
        _updateProgress.value = UpdateProgressState()
      }
    }
  }

  private suspend fun failUpdate(componentId: String, error: Throwable?): Result<Unit> {
    withContext(NonCancellable) { componentRepository.markFailed(componentId) }
    return Result.failure(error ?: AppError(ErrorCode.UPDATE_CHECK_FAILED))
  }

  override suspend fun consumeAutoRollbackNotice() {
    prefs.edit().putBoolean(KEY_AUTO_ROLLBACK_NOTICE, false).apply()
    _autoRollbackNotice.value = false
  }

  override suspend fun seedInitialComponentsIfNeeded() = withContext(Dispatchers.IO) {
    val existing = componentRepository.getAllOnce().associateBy { it.componentId }
    val engineInfo = runCatching { downloadEngine.getEngineInfo() }.getOrNull()
    val ytVer = engineInfo?.ytDlpVersion?.takeIf { it != "unavailable" && it != "bundled" }
    val hasValidYtBackup = hasVerifiedBackupFile(ID_YT_DLP)

    val defaults = listOf(
      ComponentRecord(
        componentId = ID_YT_DLP,
        displayName = "yt-dlp",
        installedVersion = ytVer ?: "bundled",
        latestKnownVersion = null,
        sourceRepository = "https://github.com/yt-dlp/yt-dlp",
        releasePageUrl = "https://github.com/yt-dlp/yt-dlp/releases",
        lastCheckedAt = null,
        lastUpdatedAt = null,
        updateStatus = ComponentUpdateStatus.UP_TO_DATE,
        checksum = null,
        componentType = ComponentType.YT_DLP,
        updateStrategy = ComponentUpdateStrategy.RUNTIME_UPDATABLE,
        canRollback = hasValidYtBackup,
      ),
      ComponentRecord(
        componentId = ID_EJS,
        displayName = "yt-dlp-ejs",
        installedVersion = "bundled",
        latestKnownVersion = null,
        sourceRepository = "https://github.com/yt-dlp/ejs",
        releasePageUrl = "https://github.com/yt-dlp/ejs/releases",
        lastCheckedAt = null,
        lastUpdatedAt = null,
        updateStatus = ComponentUpdateStatus.UP_TO_DATE,
        checksum = null,
        componentType = ComponentType.YT_DLP_EJS,
        updateStrategy = ComponentUpdateStrategy.APP_RELEASE_BUNDLED,
      ),
      ComponentRecord(
        componentId = ID_WRAPPER,
        displayName = "youtubedl-android",
        installedVersion = "0.18.1",
        latestKnownVersion = null,
        sourceRepository = "https://github.com/junkfood02/youtubedl-android",
        releasePageUrl = "https://github.com/junkfood02/youtubedl-android/releases",
        lastCheckedAt = null,
        lastUpdatedAt = null,
        updateStatus = ComponentUpdateStatus.UP_TO_DATE,
        checksum = null,
        componentType = ComponentType.ANDROID_WRAPPER,
        updateStrategy = ComponentUpdateStrategy.APP_RELEASE_BUNDLED,
      ),
      ComponentRecord(
        componentId = ID_FFMPEG,
        displayName = "FFmpeg",
        installedVersion = "0.18.1-ffmpeg",
        latestKnownVersion = null,
        sourceRepository = "https://ffmpeg.org/",
        releasePageUrl = "https://ffmpeg.org/download.html",
        lastCheckedAt = null,
        lastUpdatedAt = null,
        updateStatus = ComponentUpdateStatus.UP_TO_DATE,
        checksum = null,
        componentType = ComponentType.FFMPEG,
        updateStrategy = ComponentUpdateStrategy.APP_RELEASE_BUNDLED,
      ),
      ComponentRecord(
        componentId = ID_FFPROBE,
        displayName = "ffprobe",
        installedVersion = "0.18.1-ffprobe",
        latestKnownVersion = null,
        sourceRepository = "https://ffmpeg.org/",
        releasePageUrl = "https://ffmpeg.org/download.html",
        lastCheckedAt = null,
        lastUpdatedAt = null,
        updateStatus = ComponentUpdateStatus.UP_TO_DATE,
        checksum = null,
        componentType = ComponentType.FFPROBE,
        updateStrategy = ComponentUpdateStrategy.APP_RELEASE_BUNDLED,
      ),
      ComponentRecord(
        componentId = ID_JS_RUNTIME,
        displayName = "QuickJS Runtime",
        installedVersion = "0.18.1-quickjs",
        latestKnownVersion = null,
        sourceRepository = "https://github.com/quickjs-ng/quickjs",
        releasePageUrl = "https://github.com/quickjs-ng/quickjs/releases",
        lastCheckedAt = null,
        lastUpdatedAt = null,
        updateStatus = ComponentUpdateStatus.UP_TO_DATE,
        checksum = null,
        componentType = ComponentType.JS_RUNTIME,
        updateStrategy = ComponentUpdateStrategy.APP_RELEASE_BUNDLED,
      ),
    )

    val merged = defaults.map { def ->
      val old = existing[def.componentId]
      if (old == null) {
        def
      } else {
        val isBundled = def.updateStrategy == ComponentUpdateStrategy.APP_RELEASE_BUNDLED
        old.copy(
          installedVersion = when (def.componentId) {
            ID_YT_DLP -> ytVer ?: old.installedVersion
            else -> if (isBundled) def.installedVersion else old.installedVersion
          },
          latestKnownVersion = if (isBundled) null else old.latestKnownVersion,
          updateStatus = if (isBundled) ComponentUpdateStatus.UP_TO_DATE else old.updateStatus,
          downloadAssetUrl = if (isBundled) null else old.downloadAssetUrl,
          checksum = if (isBundled) null else old.checksum,
          updateSizeBytes = if (isBundled) null else old.updateSizeBytes,
          canRollback = if (def.componentId == ID_YT_DLP) hasValidYtBackup else false,
          sourceRepository = def.sourceRepository,
          releasePageUrl = def.releasePageUrl,
          updateStrategy = def.updateStrategy,
        )
      }
    }
    componentRepository.upsertAll(merged)
  }

  override fun observeComponents(): Flow<List<ComponentRecord>> = componentRepository.components

  override fun observeHistory(): Flow<List<UpdateHistoryRecord>> = componentRepository.history

  override suspend fun getInstalledComponents(): List<ComponentRecord> {
    seedInitialComponentsIfNeeded()
    return componentRepository.getAllOnce()
  }

  override suspend fun checkUpdates(): List<ComponentRecord> = withContext(Dispatchers.IO) {
    updateMutex.withLock { checkUpdatesLocked() }
  }

  private suspend fun checkUpdatesLocked(): List<ComponentRecord> {
    seedInitialComponentsIfNeeded()
    val currentList = componentRepository.getAllOnce()

    if (!networkMonitor.isOnline()) {
      val offlineList = currentList.map { comp ->
        if (comp.updateStrategy == ComponentUpdateStrategy.RUNTIME_UPDATABLE) {
          comp.copy(updateStatus = ComponentUpdateStatus.UNAVAILABLE)
        } else {
          comp
        }
      }
      componentRepository.upsertAll(offlineList)
      return offlineList
    }

    componentRepository.upsertAll(
      currentList.map { comp ->
        if (comp.updateStrategy == ComponentUpdateStrategy.RUNTIME_UPDATABLE) {
          comp.copy(updateStatus = ComponentUpdateStatus.CHECKING)
        } else {
          comp
        }
      },
    )

    val refreshedYtVer = runCatching { downloadEngine.refreshYtDlpVersion() }.getOrNull()
    val now = System.currentTimeMillis()
    val updated = currentList.map { rawComponent ->
      when {
        rawComponent.componentId == ID_YT_DLP -> {
          val component = if (!refreshedYtVer.isNullOrBlank()) {
            rawComponent.copy(installedVersion = refreshedYtVer)
          } else {
            rawComponent
          }
          checkYtDlpOfficialRelease(component)
        }
        else -> {
          // Bundled native/wrapper libraries update only via signed APK releases; do not spoof Maven metadata.
          rawComponent.copy(
            latestKnownVersion = null,
            lastCheckedAt = now,
            updateStatus = ComponentUpdateStatus.UP_TO_DATE,
            downloadAssetUrl = null,
            checksum = null,
            updateSizeBytes = null,
            canRollback = false,
          )
        }
      }
    }
    componentRepository.upsertAll(updated)
    return updated
  }

  private fun checkYtDlpOfficialRelease(component: ComponentRecord): ComponentRecord {
    val ownerRepo = "yt-dlp/yt-dlp"
    val apiResult = runCatching {
      val req = Request.Builder()
        .url("https://api.github.com/repos/$ownerRepo/releases/latest")
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", USER_AGENT)
        .build()

      httpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) error("GitHub API HTTP ${resp.code}")
        val body = resp.body?.string().orEmpty()
        val release = json.decodeFromString<GitHubReleaseDto>(body)
        if (release.prerelease || release.draft) {
          return@use component.copy(
            lastCheckedAt = System.currentTimeMillis(),
            updateStatus = ComponentUpdateStatus.UP_TO_DATE,
          )
        }

        val latestVer = release.tagName.removePrefix("v").trim()
        val targetAsset = release.assets.firstOrNull { it.name == "yt-dlp" }
        val checksum = fetchChecksumForAsset(release.assets, targetAsset?.name)
          ?: extractSha256FromDigest(targetAsset?.digest)
        val hasNewer = isNewerVersion(component.installedVersion, latestVer)
        val hasTrustedAsset = targetAsset != null &&
          SafeNetworkGuard.isTrustedOfficialUpdateUrl(targetAsset.browserDownloadUrl) &&
          isValidSha256Hex(checksum)

        if (hasNewer && !hasTrustedAsset) {
          diagnosticsLog.log("Updates", "yt-dlp $latestVer found without verified asset/SHA-256 checksum; refusing unverified update")
        }

        component.copy(
          latestKnownVersion = latestVer,
          releasePageUrl = release.htmlUrl.ifBlank { component.releasePageUrl },
          lastCheckedAt = System.currentTimeMillis(),
          updateStatus = when {
            !hasNewer -> ComponentUpdateStatus.UP_TO_DATE
            hasTrustedAsset -> ComponentUpdateStatus.UPDATE_AVAILABLE
            else -> ComponentUpdateStatus.FAILED
          },
          checksum = if (hasTrustedAsset) checksum else null,
          releaseNotes = release.body?.take(2000),
          updateSizeBytes = targetAsset?.size?.takeIf { it > 0L } ?: fetchHeadContentLength(targetAsset?.browserDownloadUrl),
          downloadAssetUrl = if (hasTrustedAsset) targetAsset.browserDownloadUrl else null,
        )
      }
    }

    if (apiResult.isSuccess) {
      return apiResult.getOrThrow()
    }

    diagnosticsLog.log(
      "Updates",
      "yt-dlp API check failed (${apiResult.exceptionOrNull()?.message}); using GitHub redirect fallback",
    )

    val webFallback = runCatching {
      val req = Request.Builder()
        .url("https://github.com/$ownerRepo/releases/latest")
        .header("User-Agent", USER_AGENT)
        .build()

      httpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) error("GitHub web HTTP ${resp.code}")
        val finalUrl = resp.request.url.toString()
        val tag = parseGitHubTagFromUrl(finalUrl)
          ?: error("Could not resolve release tag from $finalUrl")
        val latestVer = tag.removePrefix("v").trim()
        // yt-dlp official release assets always publish `yt-dlp` alongside `SHA2-256SUMS` for the resolved tag.
        val assetUrl = "https://github.com/$ownerRepo/releases/download/$tag/yt-dlp"
        val checksum = fetchChecksumFromUrl(
          sumsUrl = "https://github.com/$ownerRepo/releases/download/$tag/SHA2-256SUMS",
          assetName = "yt-dlp",
        )
        val hasNewer = isNewerVersion(component.installedVersion, latestVer)
        val hasTrustedAsset = isValidSha256Hex(checksum)
        val sizeBytes = if (hasTrustedAsset) fetchHeadContentLength(assetUrl) else null

        if (hasNewer && !hasTrustedAsset) {
          diagnosticsLog.log("Updates", "yt-dlp $latestVer SHA2-256SUMS unavailable; refusing unverified update")
        }

        component.copy(
          latestKnownVersion = latestVer,
          releasePageUrl = "https://github.com/$ownerRepo/releases/tag/$tag",
          lastCheckedAt = System.currentTimeMillis(),
          updateStatus = when {
            !hasNewer -> ComponentUpdateStatus.UP_TO_DATE
            hasTrustedAsset -> ComponentUpdateStatus.UPDATE_AVAILABLE
            else -> ComponentUpdateStatus.FAILED
          },
          checksum = if (hasTrustedAsset) checksum else null,
          updateSizeBytes = sizeBytes,
          downloadAssetUrl = if (hasTrustedAsset) assetUrl else null,
        )
      }
    }

    return webFallback.getOrElse { err ->
      diagnosticsLog.logException("Updates", FailurePhase.CHECK, err)
      updateFailureStore?.write(
        UpdateFailureStore.fromThrowable(FailurePhase.CHECK, err, componentId = component.componentId),
      )
      component.copy(
        lastCheckedAt = System.currentTimeMillis(),
        updateStatus = if (networkMonitor.isOnline()) ComponentUpdateStatus.FAILED else ComponentUpdateStatus.UNAVAILABLE,
      )
    }
  }

  override suspend fun downloadUpdate(componentId: String): Result<Unit> = withContext(Dispatchers.IO) {
    updateMutex.withLock { downloadUpdateLocked(componentId) }
  }

  private suspend fun downloadUpdateLocked(componentId: String): Result<Unit> {
    val activeDownloads = downloadRepository.allTasks.first().any { it.status.isActiveWork }
    if (activeDownloads) {
      return Result.failure(IllegalStateException("Active downloads in progress"))
    }

    val comp = componentRepository.getById(componentId)
      ?: return Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED))

    if (comp.updateStrategy != ComponentUpdateStrategy.RUNTIME_UPDATABLE) {
      return Result.failure(IllegalStateException("Component is bundled in signed app release"))
    }

    val assetUrl = comp.downloadAssetUrl?.trim()
      ?.takeIf { SafeNetworkGuard.isTrustedOfficialUpdateUrl(it) }
      ?: return Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, "Untrusted update download URL"))
    val expectedChecksum = comp.checksum?.trim()?.lowercase()
    if (!isValidSha256Hex(expectedChecksum)) {
      return Result.failure(AppError(ErrorCode.CHECKSUM_MISMATCH, "Missing verified SHA-256 checksum"))
    }

    return try {
      componentRepository.upsert(
        comp.copy(
          updateStatus = ComponentUpdateStatus.UPDATING,
          updateAttemptStartedAt = comp.updateAttemptStartedAt ?: System.currentTimeMillis(),
        ),
      )
      val stageDir = stagingDir(componentId).apply { mkdirs() }
      val partFile = File(stageDir, "staged_update.part")
      val metaFile = File(stageDir, "staged_update.meta.json")
      val stagedFile = File(stageDir, "staged_update.bin")

      val savedMeta = readPartMeta(metaFile)
      val existingLen = if (partFile.exists()) partFile.length() else 0L
      val canResumePartial = existingLen > 0L &&
        savedMeta != null &&
        savedMeta.url == assetUrl &&
        savedMeta.acceptRanges &&
        (!savedMeta.etag.isNullOrBlank() || !savedMeta.lastModified.isNullOrBlank()) &&
        (savedMeta.totalBytes == null || existingLen < savedMeta.totalBytes)

      if (!canResumePartial && partFile.exists()) {
        partFile.delete()
        metaFile.delete()
      }

      var resumeAttempted = canResumePartial
      var cleanRetryRequired = false

      if (resumeAttempted) {
        val resumeReq = Request.Builder()
          .url(assetUrl)
          .header("User-Agent", USER_AGENT)
          .header("Range", "bytes=$existingLen-")
          .build()

        httpClient.newCall(resumeReq).execute().use { resp ->
          when {
            resp.code == 206 && isRangeResumeValid(resp, savedMeta, existingLen) -> {
              val totalFromRange = parseTotalFromContentRange(resp.header("Content-Range"))
                ?: savedMeta.totalBytes
                ?: comp.updateSizeBytes
              writePartMeta(
                metaFile,
                PartialDownloadMeta(
                  url = assetUrl,
                  etag = resp.header("ETag") ?: savedMeta.etag,
                  lastModified = resp.header("Last-Modified") ?: savedMeta.lastModified,
                  acceptRanges = true,
                  totalBytes = totalFromRange,
                ),
              )
              streamToPartFile(
                componentId = componentId,
                resp = resp,
                partFile = partFile,
                append = true,
                startingOffset = existingLen,
                expectedTotalBytes = totalFromRange,
              )
            }
            resp.code == 200 -> {
              // Server sent full entity from byte 0 rather than 206 partial
              partFile.delete()
              metaFile.delete()
              val total = resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: comp.updateSizeBytes
              val acceptRanges = resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
              writePartMeta(
                metaFile,
                PartialDownloadMeta(
                  url = assetUrl,
                  etag = resp.header("ETag"),
                  lastModified = resp.header("Last-Modified"),
                  acceptRanges = acceptRanges,
                  totalBytes = total,
                ),
              )
              streamToPartFile(
                componentId = componentId,
                resp = resp,
                partFile = partFile,
                append = false,
                startingOffset = 0L,
                expectedTotalBytes = total,
              )
            }
            else -> {
              // Changed ETag/Last-Modified, invalid Content-Range, or HTTP 416: restart clean
              partFile.delete()
              metaFile.delete()
              cleanRetryRequired = true
            }
          }
        }
      }

      if (!resumeAttempted || cleanRetryRequired) {
        val cleanReq = Request.Builder()
          .url(assetUrl)
          .header("User-Agent", USER_AGENT)
          .build()

        httpClient.newCall(cleanReq).execute().use { resp ->
          if (!resp.isSuccessful) {
            if (resp.code == 403 || resp.code == 404 || resp.code == 410 || resp.code == 416) {
              partFile.delete()
              metaFile.delete()
            }
            error("HTTP ${resp.code} from ${resp.request.url.host}")
          }
          val total = resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: comp.updateSizeBytes
          val acceptRanges = resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
          writePartMeta(
            metaFile,
            PartialDownloadMeta(
              url = assetUrl,
              etag = resp.header("ETag"),
              lastModified = resp.header("Last-Modified"),
              acceptRanges = acceptRanges,
              totalBytes = total,
            ),
          )
          streamToPartFile(
            componentId = componentId,
            resp = resp,
            partFile = partFile,
            append = false,
            startingOffset = 0L,
            expectedTotalBytes = total,
          )
        }
      }

      if (!partFile.exists() || partFile.length() == 0L) {
        partFile.delete()
        metaFile.delete()
        error("Downloaded file was empty")
      }
      if (stagedFile.exists()) stagedFile.delete()
      if (!partFile.renameTo(stagedFile)) {
        partFile.copyTo(stagedFile, overwrite = true)
        partFile.delete()
      }
      metaFile.delete()
      Result.success(Unit)
    } catch (t: Throwable) {
      if (t is CancellationException) {
        withContext(NonCancellable) { componentRepository.markFailed(componentId) }
        throw t
      }
      diagnosticsLog.logException("Updates", FailurePhase.DOWNLOAD, t)
      updateFailureStore?.write(
        UpdateFailureStore.fromThrowable(FailurePhase.DOWNLOAD, t, componentId = componentId),
      )
      _updateProgress.value = UpdateProgressState()
      componentRepository.markFailed(componentId)
      Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, t.message))
    }
  }

  private fun streamToPartFile(
    componentId: String,
    resp: Response,
    partFile: File,
    append: Boolean,
    startingOffset: Long,
    expectedTotalBytes: Long?,
  ) {
    val stream = resp.body?.byteStream() ?: error("Empty update body")
    val buffer = ByteArray(UPDATE_BUFFER_BYTES)
    var totalRead = startingOffset
    var lastEmitTimeNs = System.nanoTime()
    var bytesSinceLastEmit = 0L

    _updateProgress.value = UpdateProgressState(
      componentId = componentId,
      phase = UpdatePhase.DOWNLOADING,
      bytesDownloaded = totalRead,
      totalBytes = expectedTotalBytes,
      speedBytesPerSecond = 0L,
    )

    FileOutputStream(partFile, append).use { out ->
      while (true) {
        val read = stream.read(buffer)
        if (read < 0) break
        if (read == 0) continue
        out.write(buffer, 0, read)
        totalRead += read
        bytesSinceLastEmit += read

        val nowNs = System.nanoTime()
        val elapsedNs = nowNs - lastEmitTimeNs
        if (elapsedNs >= PROGRESS_EMIT_INTERVAL_NS) {
          val speedBps = if (elapsedNs > 0L) {
            (bytesSinceLastEmit * 1_000_000_000L) / elapsedNs
          } else {
            0L
          }
          _updateProgress.value = UpdateProgressState(
            componentId = componentId,
            phase = UpdatePhase.DOWNLOADING,
            bytesDownloaded = totalRead,
            totalBytes = expectedTotalBytes,
            speedBytesPerSecond = speedBps,
          )
          lastEmitTimeNs = nowNs
          bytesSinceLastEmit = 0L
        }
      }
      out.flush()
    }

    _updateProgress.value = UpdateProgressState(
      componentId = componentId,
      phase = UpdatePhase.DOWNLOADING,
      bytesDownloaded = totalRead,
      totalBytes = expectedTotalBytes ?: totalRead,
      speedBytesPerSecond = 0L,
    )
  }

  private fun isRangeResumeValid(resp: Response, meta: PartialDownloadMeta, expectedOffset: Long): Boolean {
    val acceptRanges = resp.header("Accept-Ranges")
    if (acceptRanges != null && acceptRanges.equals("none", ignoreCase = true)) {
      return false
    }
    val contentRange = resp.header("Content-Range") ?: return false
    if (!contentRange.startsWith("bytes $expectedOffset-", ignoreCase = true)) {
      return false
    }
    val newEtag = resp.header("ETag")
    if (!meta.etag.isNullOrBlank() && !newEtag.isNullOrBlank() && meta.etag != newEtag) {
      return false
    }
    val newLastMod = resp.header("Last-Modified")
    if (!meta.lastModified.isNullOrBlank() && !newLastMod.isNullOrBlank() && meta.lastModified != newLastMod) {
      return false
    }
    if (!meta.etag.isNullOrBlank() && newEtag.isNullOrBlank() && !meta.lastModified.isNullOrBlank() && newLastMod.isNullOrBlank()) {
      return false
    }
    return true
  }

  private fun parseTotalFromContentRange(header: String?): Long? {
    if (header.isNullOrBlank()) return null
    val slashPart = header.substringAfter('/', missingDelimiterValue = "").trim()
    return slashPart.toLongOrNull()?.takeIf { it > 0L }
  }

  private fun readPartMeta(file: File): PartialDownloadMeta? {
    if (!file.exists()) return null
    return runCatching {
      json.decodeFromString<PartialDownloadMeta>(file.readText())
    }.getOrNull()
  }

  private fun writePartMeta(file: File, meta: PartialDownloadMeta) {
    runCatching {
      file.writeText(json.encodeToString(meta))
    }
  }

  override suspend fun verifyUpdate(componentId: String): Result<Unit> = withContext(Dispatchers.IO) {
    updateMutex.withLock { verifyUpdateLocked(componentId) }
  }

  private suspend fun verifyUpdateLocked(componentId: String): Result<Unit> {
    val comp = componentRepository.getById(componentId)
      ?: return Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED))

    if (comp.updateStrategy != ComponentUpdateStrategy.RUNTIME_UPDATABLE) {
      return Result.failure(IllegalStateException("Component is bundled in signed app release"))
    }

    val stagedFile = File(stagingDir(componentId), "staged_update.bin")
    if (!stagedFile.exists() || stagedFile.length() == 0L) {
      _updateProgress.value = UpdateProgressState()
      componentRepository.markFailed(componentId)
      return Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, "Staged update missing"))
    }

    _updateProgress.value = UpdateProgressState(
      componentId = componentId,
      phase = UpdatePhase.VERIFYING,
      bytesDownloaded = stagedFile.length(),
      totalBytes = stagedFile.length(),
    )

    if (componentId == ID_YT_DLP && !isValidYtDlpPayload(stagedFile)) {
      stagedFile.delete()
      _updateProgress.value = UpdateProgressState()
      componentRepository.markFailed(componentId)
      return Result.failure(AppError(ErrorCode.CHECKSUM_MISMATCH, "Invalid yt-dlp binary header"))
    }

    val expectedSha256 = comp.checksum?.trim()?.lowercase()
    if (!isValidSha256Hex(expectedSha256)) {
      stagedFile.delete()
      _updateProgress.value = UpdateProgressState()
      componentRepository.markFailed(componentId)
      componentRepository.addHistory(
        UpdateHistoryRecord(
          componentId = comp.componentId,
          componentName = comp.displayName,
          fromVersion = comp.installedVersion,
          toVersion = comp.latestKnownVersion ?: "unknown",
          sourceUrl = comp.releasePageUrl,
          succeeded = false,
          message = "Rejected update: missing official SHA-256 checksum",
          timestamp = System.currentTimeMillis(),
        ),
      )
      val err = AppError(ErrorCode.CHECKSUM_MISMATCH, "Missing official SHA-256 checksum")
      diagnosticsLog.logException("Updates", FailurePhase.VERIFY, err)
      updateFailureStore?.write(
        UpdateFailureStore.fromThrowable(FailurePhase.VERIFY, err, componentId = componentId),
      )
      return Result.failure(err)
    }

    val actualSha256 = computeSha256(stagedFile).lowercase()
    return if (actualSha256 == expectedSha256) {
      Result.success(Unit)
    } else {
      stagedFile.delete()
      _updateProgress.value = UpdateProgressState()
      componentRepository.markFailed(componentId)
      componentRepository.addHistory(
        UpdateHistoryRecord(
          componentId = comp.componentId,
          componentName = comp.displayName,
          fromVersion = comp.installedVersion,
          toVersion = comp.latestKnownVersion ?: "unknown",
          sourceUrl = comp.releasePageUrl,
          succeeded = false,
          message = "SHA-256 checksum mismatch",
          timestamp = System.currentTimeMillis(),
        ),
      )
      Result.failure(AppError(ErrorCode.CHECKSUM_MISMATCH))
    }
  }

  override suspend fun applyUpdate(componentId: String): Result<Unit> = withContext(Dispatchers.IO) {
    updateMutex.withLock { applyUpdateLocked(componentId) }
  }

  private suspend fun applyUpdateLocked(componentId: String): Result<Unit> {
    var comp = componentRepository.getById(componentId)
      ?: return Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED))

    if (comp.updateStrategy != ComponentUpdateStrategy.RUNTIME_UPDATABLE || componentId != ID_YT_DLP) {
      return Result.failure(IllegalStateException("Component is bundled in signed app release"))
    }

    val stagedFile = File(stagingDir(componentId), "staged_update.bin")
    if (!stagedFile.exists()) {
      componentRepository.markFailed(componentId)
      return Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, "Staged update missing"))
    }

    // Mandatory integrity verification even if a staged file already exists
    val verifyRes = verifyUpdateLocked(componentId)
    if (verifyRes.isFailure) return verifyRes
    comp = componentRepository.getById(componentId) ?: comp

    val previousVersion = comp.installedVersion
    val targetVersion = comp.latestKnownVersion ?: previousVersion

    return try {
      _updateProgress.value = UpdateProgressState(
        componentId = componentId,
        phase = UpdatePhase.INSTALLING,
        bytesDownloaded = stagedFile.length(),
        totalBytes = stagedFile.length(),
      )
      componentRepository.upsert(
        comp.copy(
          updateStatus = ComponentUpdateStatus.UPDATING,
          updateAttemptStartedAt = comp.updateAttemptStartedAt ?: System.currentTimeMillis(),
        ),
      )
      // Installing an engine update on a device whose engine does not start cannot be
      // verified afterwards, so refuse before touching the active binary.
      val engineInfo = downloadEngine.initialize()
      if (!engineInfo.isInitialized) {
        diagnosticsLog.log("Updates", "Update refused for $componentId: engine does not initialize")
        componentRepository.upsert(comp.copy(updateStatus = ComponentUpdateStatus.FAILED))
        return Result.failure(
          AppError(ErrorCode.UPDATE_CHECK_FAILED, "Engine does not initialize; fix the engine before updating it"),
        )
      }

      val ytdlpDir = File(appContext.noBackupFilesDir, "youtubedl-android/yt-dlp").apply { mkdirs() }
      val activeYtDlpFile = File(ytdlpDir, "yt-dlp")
      val backupDir = backupDir(componentId).apply { mkdirs() }
      val backupYtDlpFile = File(backupDir, "yt-dlp")

      // A restorable copy is a precondition, not an optimisation: without it a failed
      // health check leaves the device with no working engine at all.
      val canBackUp = activeYtDlpFile.exists() && isValidYtDlpPayload(activeYtDlpFile)
      if (!canBackUp) {
        diagnosticsLog.log("Updates", "Update refused for $componentId: no restorable copy of the current yt-dlp")
        componentRepository.upsert(comp.copy(updateStatus = ComponentUpdateStatus.FAILED))
        return Result.failure(
          AppError(ErrorCode.UPDATE_CHECK_FAILED, "No restorable copy of the current yt-dlp; update refused"),
        )
      }
      activeYtDlpFile.copyTo(backupYtDlpFile, overwrite = true)
      writeBackupSha256(backupYtDlpFile)

      replaceExecutableAtomically(stagedFile, activeYtDlpFile)
      stagedFile.delete()

      val verifiedVersion = downloadEngine.refreshYtDlpVersion()
        ?.takeIf { it.isNotBlank() && it != "unavailable" && it != "bundled" }

      if (verifiedVersion == null) {
        diagnosticsLog.log("Updates", "Post-update health check failed for yt-dlp $targetVersion; rolling back")
        val rollbackRes = rollbackLocked(componentId)
        if (rollbackRes.isSuccess) {
          prefs.edit().putBoolean(KEY_AUTO_ROLLBACK_NOTICE, true).apply()
          _autoRollbackNotice.value = true
        }
        componentRepository.addHistory(
          UpdateHistoryRecord(
            componentId = comp.componentId,
            componentName = comp.displayName,
            fromVersion = previousVersion,
            toVersion = targetVersion,
            sourceUrl = comp.releasePageUrl,
            succeeded = false,
            message = if (rollbackRes.isSuccess) {
              "Health check failed; rolled back to previous working version"
            } else {
              "Health check failed; rollback failed: ${rollbackRes.exceptionOrNull()?.message ?: "unknown error"}"
            },
            timestamp = System.currentTimeMillis(),
          ),
        )
        if (rollbackRes.isFailure) {
          // Keep canRollback so the user can retry once the engine is healthy again.
          componentRepository.upsert(
            comp.copy(updateStatus = ComponentUpdateStatus.FAILED, canRollback = true),
          )
        }
        return Result.failure(
          AppError(ErrorCode.UPDATE_CHECK_FAILED, "Health check failed after installing yt-dlp $targetVersion"),
        )
      }

      writeYtDlpSharedPrefs(verifiedVersion)
      val now = System.currentTimeMillis()
      val backupValid = hasVerifiedBackupFile(componentId)
      componentRepository.upsert(
        comp.copy(
          installedVersion = verifiedVersion,
          latestKnownVersion = verifiedVersion,
          lastUpdatedAt = now,
          updateStatus = ComponentUpdateStatus.UP_TO_DATE,
          updateAttemptStartedAt = null,
          canRollback = backupValid,
          downloadAssetUrl = null,
          checksum = null,
          updateSizeBytes = null,
        ),
      )
      componentRepository.addHistory(
        UpdateHistoryRecord(
          componentId = comp.componentId,
          componentName = comp.displayName,
          fromVersion = previousVersion,
          toVersion = verifiedVersion,
          sourceUrl = comp.releasePageUrl,
          succeeded = true,
          message = "Downloaded on demand, verified SHA-256, and passed binary health check",
          timestamp = now,
        ),
      )
      Result.success(Unit)
    } catch (t: Throwable) {
      if (t is CancellationException) {
        withContext(NonCancellable) { componentRepository.markFailed(componentId) }
        throw t
      }
      diagnosticsLog.logException("Updates", FailurePhase.INSTALL, t)
      updateFailureStore?.write(
        UpdateFailureStore.fromThrowable(FailurePhase.INSTALL, t, componentId = componentId),
      )
      componentRepository.markFailed(componentId)
      componentRepository.addHistory(
        UpdateHistoryRecord(
          componentId = comp.componentId,
          componentName = comp.displayName,
          fromVersion = previousVersion,
          toVersion = targetVersion,
          sourceUrl = comp.releasePageUrl,
          succeeded = false,
          message = t.message ?: "Apply failed",
          timestamp = System.currentTimeMillis(),
        ),
      )
      Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, t.message))
    } finally {
      _updateProgress.value = UpdateProgressState()
    }
  }

  override suspend fun syncNeededUpdates(): Result<Int> = withContext(Dispatchers.IO) {
    updateMutex.withLock {
      val hasActive = downloadRepository.allTasks.first().any { it.status.isActiveWork }
      if (hasActive) {
        return@withLock Result.failure(IllegalStateException("Active downloads in progress"))
      }
      val checked = checkUpdatesLocked()
      val needed = checked.filter {
        it.componentId == ID_YT_DLP &&
          it.updateStrategy == ComponentUpdateStrategy.RUNTIME_UPDATABLE &&
          it.updateStatus == ComponentUpdateStatus.UPDATE_AVAILABLE &&
          !it.downloadAssetUrl.isNullOrBlank() &&
          isValidSha256Hex(it.checksum)
      }
      var updatedCount = 0
      for (comp in needed) {
        val res = runUpdateLocked(comp.componentId)
        if (res.isFailure) return@withLock Result.failure(res.exceptionOrNull()!!)
        updatedCount++
      }
      Result.success(updatedCount)
    }
  }

  override suspend fun rollback(componentId: String): Result<Unit> = withContext(Dispatchers.IO) {
    updateMutex.withLock { rollbackLocked(componentId) }
  }

  private suspend fun rollbackLocked(componentId: String): Result<Unit> {
    val comp = componentRepository.getById(componentId)
      ?: return Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED))

    if (componentId != ID_YT_DLP) {
      return Result.failure(IllegalStateException("Rollback applies only to runtime-updatable engine"))
    }

    return try {
      val sourceBackup = findVerifiedBackupFile(componentId)
        ?: error("No verified backup available")

      val targetFile = File(appContext.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
      val targetDir = targetFile.parentFile
      targetDir?.mkdirs()
      val incoming = File(targetDir, "yt-dlp.restore")
      val previous = File(targetDir, "yt-dlp.previous")

      sourceBackup.copyTo(incoming, overwrite = true)
      incoming.setExecutable(true, false)
      if (targetFile.exists()) targetFile.copyTo(previous, overwrite = true)
      incoming.copyTo(targetFile, overwrite = true)
      targetFile.setExecutable(true, false)
      incoming.delete()

      val restoredVer = downloadEngine.refreshYtDlpVersion()
        ?.takeIf { it.isNotBlank() && it != "unavailable" && it != "bundled" }

      if (restoredVer == null) {
        // Put the device back exactly as it was and keep the backup so a retry can work.
        if (previous.exists()) {
          previous.copyTo(targetFile, overwrite = true)
          targetFile.setExecutable(true, false)
        }
        error("Could not verify engine after rollback; backup kept at ${sourceBackup.path}")
      }

      previous.delete()
      sourceBackup.delete()
      backupSha256File(sourceBackup).delete()
      writeYtDlpSharedPrefs(restoredVer)

      componentRepository.upsert(
        comp.copy(
          installedVersion = restoredVer,
          latestKnownVersion = null,
          updateStatus = ComponentUpdateStatus.UP_TO_DATE,
          updateAttemptStartedAt = null,
          canRollback = false,
          downloadAssetUrl = null,
          checksum = null,
          updateSizeBytes = null,
        ),
      )
      componentRepository.addHistory(
        UpdateHistoryRecord(
          componentId = comp.componentId,
          componentName = comp.displayName,
          fromVersion = comp.installedVersion,
          toVersion = restoredVer,
          sourceUrl = comp.releasePageUrl,
          succeeded = true,
          message = "Rolled back to previous verified working version",
          timestamp = System.currentTimeMillis(),
        ),
      )
      Result.success(Unit)
    } catch (t: Throwable) {
      diagnosticsLog.logException("Updates", FailurePhase.ROLLBACK, t)
      updateFailureStore?.write(
        UpdateFailureStore.fromThrowable(FailurePhase.ROLLBACK, t, componentId = componentId),
      )
      componentRepository.markFailed(componentId)
      Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, t.message))
    }
  }

  private fun hasVerifiedBackupFile(componentId: String): Boolean = findVerifiedBackupFile(componentId) != null

  override suspend fun restoreBundledEngine(): Result<String> = withContext(Dispatchers.IO) {
    updateMutex.withLock { restoreBundledEngineLocked() }
  }

  /**
   * Rewrites the active yt-dlp from the copy bundled in the APK. This is the way back for a device
   * whose engine cannot start because the active file was corrupted by an interrupted write or a
   * damaged download, and the rollback path (which needs a verified backup of a previous update)
   * cannot help it.
   */
  private suspend fun restoreBundledEngineLocked(): Result<String> {
    val hasActiveDownloads = downloadRepository.allTasks.first().any { it.status.isActiveWork }
    if (hasActiveDownloads) {
      return Result.failure(IllegalStateException("Active downloads in progress"))
    }

    val comp = componentRepository.getById(ID_YT_DLP)
    val restore = bundledRestorer.restore()
    if (restore.isFailure) {
      val cause = restore.exceptionOrNull() ?: IllegalStateException("Bundled restore failed")
      diagnosticsLog.log("Updates", "Bundled engine restore failed for $ID_YT_DLP: ${cause.message}")
      updateFailureStore?.write(
        UpdateFailureStore.fromThrowable(FailurePhase.ROLLBACK, cause, componentId = ID_YT_DLP),
      )
      componentRepository.markFailed(ID_YT_DLP)
      return Result.failure(AppError(ErrorCode.ENGINE_INCOMPATIBLE, cause.message))
    }

    val restoredVersion = downloadEngine.refreshYtDlpVersion()
      ?.takeIf { it.isNotBlank() && it != "unavailable" && it != "bundled" }
    if (restoredVersion == null) {
      diagnosticsLog.log("Updates", "Bundled yt-dlp restored but the engine still does not start")
      componentRepository.markFailed(ID_YT_DLP)
      return Result.failure(
        AppError(ErrorCode.ENGINE_INCOMPATIBLE, "Restored yt-dlp did not start"),
      )
    }

    writeYtDlpSharedPrefs(restoredVersion)
    val now = System.currentTimeMillis()
    if (comp != null) {
      componentRepository.upsert(
        comp.copy(
          installedVersion = restoredVersion,
          latestKnownVersion = null,
          lastUpdatedAt = now,
          updateStatus = ComponentUpdateStatus.UP_TO_DATE,
          updateAttemptStartedAt = null,
          canRollback = false,
          downloadAssetUrl = null,
          checksum = null,
          updateSizeBytes = null,
        ),
      )
      componentRepository.addHistory(
        UpdateHistoryRecord(
          componentId = comp.componentId,
          componentName = comp.displayName,
          fromVersion = comp.installedVersion,
          toVersion = restoredVersion,
          sourceUrl = comp.releasePageUrl,
          succeeded = true,
          message = "Restored the yt-dlp copy bundled with the app",
          timestamp = now,
        ),
      )
    }
    return Result.success(restoredVersion)
  }

  private fun backupSha256File(backupFile: File): File =
    File(backupFile.parentFile, "${backupFile.name}.sha256")

  private fun writeBackupSha256(backupFile: File) {
    runCatching { backupSha256File(backupFile).writeText(computeSha256(backupFile)) }
      .onFailure { diagnosticsLog.log("Updates", "Could not record backup SHA-256: ${it.message}") }
  }

  /**
   * True/false when a hash was recorded next to the backup, null when there is none
   * (legacy backups), in which case the payload header check alone decides.
   */
  private fun backupMatchesRecordedSha256(backupFile: File): Boolean? {
    val recorded = runCatching {
      backupSha256File(backupFile).takeIf { it.isFile }?.readText()?.trim()
    }.getOrNull()
    if (!isValidSha256Hex(recorded)) return null
    return computeSha256(backupFile).equals(recorded, ignoreCase = true)
  }

  private fun findVerifiedBackupFile(componentId: String): File? {
    val backupFile = File(backupDir(componentId), "yt-dlp")
    val legacyBackupFile = File(backupDir(componentId), "yt-dlp/yt-dlp")
    val candidate = when {
      backupFile.isFile -> backupFile
      legacyBackupFile.isFile -> legacyBackupFile
      else -> null
    }
    return candidate?.takeIf { isValidYtDlpPayload(it) && backupMatchesRecordedSha256(it) != false }
  }

  private fun writeYtDlpSharedPrefs(version: String) {
    appContext.getSharedPreferences(YTDL_SHARED_PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString("dlpVersion", version)
      .putString("dlpVersionName", version)
      .apply()
  }

  private fun replaceExecutableAtomically(source: File, target: File) {
    val parent = target.parentFile ?: error("Missing target parent directory")
    parent.mkdirs()
    val tempFile = File(parent, "${target.name}.tmp")
    if (tempFile.exists()) tempFile.delete()
    source.copyTo(tempFile, overwrite = true)
    tempFile.setExecutable(true, false)
    if (!tempFile.renameTo(target)) {
      source.copyTo(target, overwrite = true)
      target.setExecutable(true, false)
      tempFile.delete()
    }
  }

  private fun stagingDir(componentId: String) =
    SafeNetworkGuard.resolveConfinedChild(File(appContext.filesDir, "updates/staging"), componentId)

  private fun backupDir(componentId: String) =
    SafeNetworkGuard.resolveConfinedChild(File(appContext.filesDir, "updates/backup"), componentId)

  private fun fetchHeadContentLength(url: String?): Long? {
    if (!SafeNetworkGuard.isTrustedOfficialUpdateUrl(url)) return null
    val safeUrl = url!!
    return runCatching {
      val req = Request.Builder()
        .url(safeUrl)
        .head()
        .header("User-Agent", USER_AGENT)
        .build()
      httpClient.newCall(req).execute().use { resp ->
        resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L }
      }
    }.getOrNull()
  }

  private fun fetchChecksumForAsset(assets: List<GitHubAssetDto>, assetName: String?): String? {
    if (assetName == null) return null
    val sumsAsset = assets.firstOrNull {
      it.name.equals("SHA2-256SUMS", ignoreCase = true) || it.name.equals("SHA256SUMS", ignoreCase = true)
    } ?: return null
    if (!SafeNetworkGuard.isTrustedOfficialUpdateUrl(sumsAsset.browserDownloadUrl)) return null
    return fetchChecksumFromUrl(sumsAsset.browserDownloadUrl, assetName)
  }

  private fun fetchChecksumFromUrl(sumsUrl: String, assetName: String): String? {
    if (!SafeNetworkGuard.isTrustedOfficialUpdateUrl(sumsUrl)) return null
    return runCatching {
      val req = Request.Builder()
        .url(sumsUrl)
        .header("User-Agent", USER_AGENT)
        .build()
      httpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@runCatching null
        parseSha256SumsLine(resp.body?.string().orEmpty(), assetName)
      }
    }.getOrNull()
  }

  companion object {
    const val ID_YT_DLP = "yt-dlp"
    const val ID_WRAPPER = "youtubedl-android"
    const val ID_FFMPEG = "ffmpeg"
    const val ID_FFPROBE = "ffprobe"
    const val ID_EJS = "yt-dlp-ejs"
    const val ID_JS_RUNTIME = "quickjs"

    private const val USER_AGENT = "LOADERS-Android/${BuildConfig.VERSION_NAME}"
    private const val YTDL_SHARED_PREFS_NAME = "youtubedl-android"
    private const val LOADERS_UPDATE_PREFS = "loaders_update_state"
    private const val KEY_AUTO_ROLLBACK_NOTICE = "auto_rollback_notice"
    internal const val UPDATE_BUFFER_BYTES = 256 * 1024
    private const val PROGRESS_EMIT_INTERVAL_NS = 150_000_000L
    private val SHA256_HEX_REGEX = Regex("^[0-9a-fA-F]{64}$")

    fun isValidSha256Hex(value: String?): Boolean {
      return !value.isNullOrBlank() && SHA256_HEX_REGEX.matches(value.trim())
    }

    fun isNewerVersion(installed: String, latest: String): Boolean {
      val cleanLatest = latest.removePrefix("v").substringBefore("-").trim()
      if (cleanLatest.isBlank()) return false
      if (installed.isBlank() || installed == "bundled" || installed == "unavailable" || installed == "0.0.0-bundled") {
        return true
      }
      val cleanInstalled = installed.removePrefix("v").substringBefore("-").trim()
      if (cleanInstalled == cleanLatest) return false

      val partsA = cleanInstalled.split(".").mapNotNull { it.toIntOrNull() }
      val partsB = cleanLatest.split(".").mapNotNull { it.toIntOrNull() }
      if (partsA.isEmpty() || partsB.isEmpty()) return cleanLatest != cleanInstalled
      val maxLen = maxOf(partsA.size, partsB.size)
      for (i in 0 until maxLen) {
        val a = partsA.getOrElse(i) { 0 }
        val b = partsB.getOrElse(i) { 0 }
        if (b > a) return true
        if (b < a) return false
      }
      return false
    }

    fun parseMavenLatestVersion(xml: String): String? {
      val releaseMatch = Regex("""<release>([^<]+)</release>""").find(xml)?.groupValues?.getOrNull(1)
        ?: Regex("""<latest>([^<]+)</latest>""").find(xml)?.groupValues?.getOrNull(1)
      return releaseMatch?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun parseGitHubTagFromUrl(finalUrl: String): String? {
      val marker = "/releases/tag/"
      val idx = finalUrl.indexOf(marker)
      if (idx < 0) return null
      return finalUrl.substring(idx + marker.length)
        .substringBefore('?')
        .substringBefore('#')
        .trimEnd('/')
        .takeIf { it.isNotBlank() }
    }

    fun parseSha256SumsLine(body: String, assetName: String): String? {
      return body.lineSequence().firstNotNullOfOrNull { line ->
        val parts = line.trim().split(Regex("""\s+"""))
        val entryName = parts.getOrNull(1)?.removePrefix("*")?.substringAfterLast('/')
        if (parts.size >= 2 && entryName == assetName) parts[0] else null
      }
    }

    fun extractSha256FromDigest(digest: String?): String? {
      if (digest.isNullOrBlank()) return null
      return digest.trim().takeIf { it.startsWith("sha256:", ignoreCase = true) }
        ?.substringAfter(':')
        ?.trim()
        ?.takeIf { isValidSha256Hex(it) }
    }

    fun isValidYtDlpPayload(file: File): Boolean = YtDlpBinary.isValidPayload(file)

    fun computeSha256(file: File): String {
      val digest = MessageDigest.getInstance("SHA-256")
      file.inputStream().use { input ->
        val buf = ByteArray(16 * 1024)
        while (true) {
          val read = input.read(buf)
          if (read <= 0) break
          digest.update(buf, 0, read)
        }
      }
      return digest.digest().joinToString("") { "%02x".format(it) }
    }
  }

  @Serializable
  private data class PartialDownloadMeta(
    val url: String,
    val etag: String? = null,
    val lastModified: String? = null,
    val acceptRanges: Boolean = false,
    val totalBytes: Long? = null,
  )

  @Serializable
  private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val body: String? = null,
    val assets: List<GitHubAssetDto> = emptyList(),
  )

  @Serializable
  private data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    val digest: String? = null,
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
  )
}
