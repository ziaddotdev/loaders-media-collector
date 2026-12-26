package com.loadz.ui.screens.updates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.loadz.core.DiagnosticsLog
import com.loadz.domain.updates.app.AppRelease
import com.loadz.domain.updates.app.AppUpdateChecker
import com.loadz.domain.updates.app.AppUpdateFailure
import com.loadz.domain.updates.app.AppUpdateInstaller
import com.loadz.domain.updates.app.AppUpdateState
import com.loadz.domain.updates.app.AppUpdateStore
import com.loadz.domain.updates.app.AppVersion
import com.loadz.domain.updates.app.KnownRelease
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppUpdateViewModel(
  private val checker: AppUpdateChecker,
  private val installer: AppUpdateInstaller,
  private val store: AppUpdateStore,
  private val diagnosticsLog: DiagnosticsLog,
  private val installedVersionName: String,
) : ViewModel() {

  private val state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
  val uiState: StateFlow<AppUpdateState> = state.asStateFlow()

  private val partialBytesState = MutableStateFlow(0L)

  /** Bytes already on disk for the release we know about, so the screen can offer Resume. */
  val partialBytes: StateFlow<Long> = partialBytesState.asStateFlow()

  private var known: KnownRelease? = null

  /**
   * The banner text: the newest release we have seen that is still newer than the installed build.
   * It comes from the saved record, so it is there the moment the app opens, and it stays until an
   * install actually catches up with it.
   */
  val bannerVersion: StateFlow<String?> = combine(store.knownRelease, state) { saved, _ ->
    known = saved
    val candidate = saved ?: return@combine null
    if (AppVersion.isNewer(candidate.versionName, installedVersionName)) candidate.versionName else null
  }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

  init {
    viewModelScope.launch {
      store.knownRelease.collect { saved ->
        known = saved
        partialBytesState.value = saved?.let { installer.partialBytes(it.toRelease()) } ?: 0L
        if (saved != null && !AppVersion.isNewer(saved.versionName, installedVersionName)) {
          // The installed build caught up: nothing left to offer.
          store.clear()
          installer.clearPartial(saved.toRelease())
          partialBytesState.value = 0L
        }
      }
    }
  }

  fun check() {
    val current = state.value
    if (current is AppUpdateState.Checking ||
      current is AppUpdateState.Downloading ||
      current is AppUpdateState.Retrying
    ) {
      return
    }
    viewModelScope.launch {
      state.value = AppUpdateState.Checking
      checker.latestRelease(installedVersionName).fold(
        onSuccess = { release ->
          if (release == null) {
            store.clear()
            partialBytesState.value = 0L
            state.value = AppUpdateState.UpToDate
          } else {
            store.save(release, System.currentTimeMillis())
            partialBytesState.value = installer.partialBytes(release)
            state.value = AppUpdateState.Available(release)
          }
        },
        // A failed check keeps whatever we already knew: the banner does not disappear because
        // the phone is offline.
        onFailure = { state.value = AppUpdateState.Failed(AppUpdateFailure.NETWORK) },
      )
    }
  }

  private var downloadJob: Job? = null

  private fun releaseToOffer(): AppRelease? =
    (state.value as? AppUpdateState.Available)?.release
      ?: (state.value as? AppUpdateState.Failed)?.release
      ?: known?.toRelease()

  /** Picks up where a stopped download left off, or starts one when there is nothing to resume. */
  fun resumeOrDownload() {
    val release = releaseToOffer() ?: return
    download(resume = installer.partialBytes(release) > 0L)
  }

  fun download(resume: Boolean = false) {
    val release = releaseToOffer() ?: return
    if (downloadJob?.isActive == true) return
    downloadJob = viewModelScope.launch {
      var attempt = 0
      var startFrom = if (resume) installer.partialBytes(release) else 0L
      while (true) {
        attempt++
        state.value = AppUpdateState.Downloading(release, 0f, startFrom, release.apkSizeBytes)
        val result = installer.download(
          release = release,
          onProgress = { downloadedBytes, totalBytes ->
            val percent = if (totalBytes != null && totalBytes > 0L) {
              (downloadedBytes.toFloat() / totalBytes.toFloat() * 100f).coerceIn(0f, 100f)
            } else {
              0f
            }
            state.value = AppUpdateState.Downloading(release, percent, downloadedBytes, totalBytes)
          },
          resume = startFrom > 0L,
        )
        partialBytesState.value = installer.partialBytes(release)
        val failure = (result.exceptionOrNull() as? AppUpdateChecker.UpdateError)?.failure
        if (result.isSuccess) break

        val retryable = failure == AppUpdateFailure.DOWNLOAD_FAILED || failure == AppUpdateFailure.PARTIAL_FILE
        diagnosticsLog.log(
          "AppUpdate",
          "download attempt $attempt/$MAX_DOWNLOAD_ATTEMPTS failed: ${failure ?: AppUpdateFailure.DOWNLOAD_FAILED}" +
            " (kept ${partialBytesState.value} bytes, retryable=$retryable)",
        )
        if (!retryable || attempt >= MAX_DOWNLOAD_ATTEMPTS) {
          state.value = AppUpdateState.Failed(
            failure = failure ?: AppUpdateFailure.DOWNLOAD_FAILED,
            release = release,
          )
          return@launch
        }
        val waitSeconds = RETRY_DELAYS_SECONDS[(attempt - 1).coerceAtMost(RETRY_DELAYS_SECONDS.lastIndex)]
        state.value = AppUpdateState.Retrying(
          release = release,
          attempt = attempt,
          maxAttempts = MAX_DOWNLOAD_ATTEMPTS,
          downloadedBytes = partialBytesState.value,
          totalBytes = release.apkSizeBytes,
        )
        kotlinx.coroutines.delay(waitSeconds * 1000L)
        startFrom = installer.partialBytes(release)
        diagnosticsLog.log("AppUpdate", "retrying download (attempt ${attempt + 1}/$MAX_DOWNLOAD_ATTEMPTS) from $startFrom bytes")
      }

      val file = installer.apkFileFor(release)
      val digest = installer.verify(file, release).getOrElse { error ->
        val updateError = error as? AppUpdateChecker.UpdateError
        state.value = AppUpdateState.Failed(
          failure = updateError?.failure ?: AppUpdateFailure.VERIFICATION,
          release = release,
          detail = updateError?.detail,
        )
        return@launch
      }
      state.value = if (installer.canInstallPackages()) {
        AppUpdateState.ReadyToInstall(release, file, digest)
      } else {
        AppUpdateState.NeedsInstallPermission(release, file, digest)
      }
    }
  }

  fun openInstaller() {
    val ready = state.value as? AppUpdateState.ReadyToInstall ?: return
    if (!installer.canInstallPackages()) {
      state.value = AppUpdateState.NeedsInstallPermission(ready.release, ready.apkFile, ready.sha256)
      return
    }
    installer.openInstaller(ready.apkFile)
  }

  fun openInstallPermissionSettings() {
    installer.openInstallPermissionSettings()
  }

  /** Called when the screen comes back to the foreground after the user changed the setting. */
  fun refreshInstallPermission() {
    val waiting = state.value as? AppUpdateState.NeedsInstallPermission ?: return
    if (installer.canInstallPackages()) {
      state.value = AppUpdateState.ReadyToInstall(waiting.release, waiting.apkFile, waiting.sha256)
    }
  }

  val installedVersion: String get() = installedVersionName

  companion object {
    const val MAX_DOWNLOAD_ATTEMPTS = 3
    val RETRY_DELAYS_SECONDS = intArrayOf(2, 5, 10)
  }

  class Factory(
    private val checker: AppUpdateChecker,
    private val installer: AppUpdateInstaller,
    private val store: AppUpdateStore,
    private val diagnosticsLog: DiagnosticsLog,
    private val installedVersionName: String,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return AppUpdateViewModel(checker, installer, store, diagnosticsLog, installedVersionName) as T
    }
  }
}
