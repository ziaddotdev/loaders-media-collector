package com.loadz

import android.app.Application
import android.os.SystemClock
import androidx.work.Configuration
import com.loadz.core.CrashReporter
import com.loadz.download.DownloadForegroundService
import com.loadz.ui.screens.diagnostics.DiagnosticsShare
import com.loadz.updates.ComponentUpdateWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class LoadersApplication : Application(), Configuration.Provider {

  lateinit var container: AppContainer
    private set

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override val workManagerConfiguration: Configuration
    get() = Configuration.Builder().build()

  override fun onCreate() {
    super.onCreate()
    processStartElapsedMs = SystemClock.elapsedRealtime()
    container = AppContainer(this)
    // Before anything else that could throw: from here on, a crash leaves a redacted report behind.
    CrashReporter(
      diagnosticsLog = container.diagnosticsLog,
      failureStore = container.updateFailureStore,
    ).install()
    DownloadForegroundService.ensureNotificationChannels(this)

    appScope.launch {
      runCatching { DiagnosticsShare.pruneCache(this@LoadersApplication) }
      runCatching { container.downloadEngine.initialize() }
      runCatching { container.componentUpdateManager.seedInitialComponentsIfNeeded() }
      runCatching {
        // أي UPDATING عند بدء العملية محاولة ميتة: مفيش تحديث بيكمّل بعد قتل العملية.
        container.componentRepository.sweepStaleUpdating(Long.MAX_VALUE)
      }
      runCatching {
        container.downloadQueueManager.restoreInterruptedTasksOnStartup(allowAutoStartService = true)
      }

      runCatching {
        val settings = container.settingsDataStore.settingsFlow.first()
        ComponentUpdateWorker.schedule(
          context = this@LoadersApplication,
          enabled = settings.autoCheckUpdates,
          wifiOnly = settings.wifiOnlyUpdates,
        )
        if (settings.autoCheckUpdates && (!settings.wifiOnlyUpdates || container.networkMonitor.isUnmeteredWifi())) {
          val hasActiveDownloads = container.downloadRepository.allTasks.first().any { it.status.isActiveWork }
          if (!hasActiveDownloads) {
            container.componentUpdateManager.syncNeededUpdates()
          }
        }
      }
    }
  }

  companion object {
    @Volatile
    var processStartElapsedMs: Long = SystemClock.elapsedRealtime()
      private set
  }
}
