package com.loadz.ui.screens.updates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.loadz.domain.updates.app.AppRelease
import com.loadz.domain.updates.app.AppUpdateChecker
import com.loadz.domain.updates.app.AppUpdateFailure
import com.loadz.domain.updates.app.AppUpdateInstaller
import com.loadz.domain.updates.app.AppUpdateState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppUpdateViewModel(
  private val checker: AppUpdateChecker,
  private val installer: AppUpdateInstaller,
  private val installedVersionName: String,
) : ViewModel() {

  private val state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
  val uiState: StateFlow<AppUpdateState> = state.asStateFlow()

  private var downloadJob: kotlinx.coroutines.Job? = null

  fun check() {
    val current = state.value
    if (current is AppUpdateState.Checking || current is AppUpdateState.Downloading) return
    viewModelScope.launch {
      state.value = AppUpdateState.Checking
      checker.latestRelease(installedVersionName).fold(
        onSuccess = { release ->
          state.value = if (release == null) AppUpdateState.UpToDate else AppUpdateState.Available(release)
        },
        onFailure = { state.value = AppUpdateState.Failed(AppUpdateFailure.NETWORK) },
      )
    }
  }

  fun download() {
    val release = (state.value as? AppUpdateState.Available)?.release
      ?: (state.value as? AppUpdateState.Failed)?.release
      ?: return
    if (downloadJob?.isActive == true) return
    downloadJob = viewModelScope.launch {
      state.value = AppUpdateState.Downloading(release, 0f, 0L, release.apkSizeBytes)
      val downloaded = installer.download(release) { downloadedBytes, totalBytes ->
        val percent = if (totalBytes != null && totalBytes > 0L) {
          (downloadedBytes.toFloat() / totalBytes.toFloat() * 100f).coerceIn(0f, 100f)
        } else {
          0f
        }
        state.value = AppUpdateState.Downloading(release, percent, downloadedBytes, totalBytes)
      }
      val file = downloaded.getOrElse { error ->
        state.value = AppUpdateState.Failed(
          failure = (error as? AppUpdateChecker.UpdateError)?.failure ?: AppUpdateFailure.DOWNLOAD_FAILED,
          release = release,
        )
        return@launch
      }
      val digest = installer.verify(file, release).getOrElse { error ->
        state.value = AppUpdateState.Failed(
          failure = (error as? AppUpdateChecker.UpdateError)?.failure ?: AppUpdateFailure.VERIFICATION,
          release = release,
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

  class Factory(
    private val checker: AppUpdateChecker,
    private val installer: AppUpdateInstaller,
    private val installedVersionName: String,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return AppUpdateViewModel(checker, installer, installedVersionName) as T
    }
  }
}

/** Shown on Home while a newer release is known. */
data class AppUpdateBanner(val versionName: String)
