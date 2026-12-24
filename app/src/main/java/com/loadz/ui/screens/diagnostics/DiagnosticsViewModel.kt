package com.loadz.ui.screens.diagnostics

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.loadz.core.DiagnosticsLog
import com.loadz.domain.engine.DownloadEngine
import com.loadz.domain.model.AppFacts
import com.loadz.domain.model.DeviceFacts
import com.loadz.domain.model.DiagnosticsComponentInfo
import com.loadz.domain.model.DiagnosticsEnvironment
import com.loadz.domain.model.DiagnosticsSnapshot
import com.loadz.domain.model.DisplayFacts
import com.loadz.domain.model.MemoryFacts
import com.loadz.domain.model.SandboxPaths
import com.loadz.domain.model.StorageFacts
import com.loadz.domain.model.UpdateFailure
import com.loadz.domain.model.UserEvent
import com.loadz.domain.updates.ComponentUpdateManager
import com.loadz.domain.updates.UpdateFailureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class DiagnosticsUiState(
  val report: String = "",
  val lines: List<String> = emptyList(),
  val byteSize: Int = 0,
  val formattedSize: String = "0 B",
  val isLogEmpty: Boolean = true,
  val isBuilding: Boolean = false,
  val buildError: String? = null,
)

@OptIn(FlowPreview::class)
class DiagnosticsViewModel(
  private val diagnosticsLog: DiagnosticsLog,
  private val updateManager: ComponentUpdateManager,
  private val sandboxPaths: SandboxPaths,
  private val environmentCollector: EnvironmentCollector,
  private val appFactsCollector: AppFactsCollector,
  private val deviceCollector: DeviceCollector,
  private val displayCollector: DisplayCollector,
  private val storageCollector: StorageCollector,
  private val memoryCollector: MemoryCollector,
  private val componentCollector: ComponentCollector,
  private val failureCollector: FailureCollector,
  private val logCollector: LogCollector,
) : ViewModel() {

  private val _uiState = MutableStateFlow(DiagnosticsUiState(isBuilding = true))
  val uiState: StateFlow<DiagnosticsUiState> = _uiState.asStateFlow()

  private var lastEnvironment = DiagnosticsEnvironment()

  init {
    diagnosticsLog.userEvent(TAG, UserEvent.OPENED_DIAGNOSTICS)
    refresh()
    viewModelScope.launch {
      combine(
        diagnosticsLog.snapshots,
        updateManager.observeComponents(),
      ) { logSnap, _ -> logSnap }
        .debounce(250L)
        .collect {
          buildReportAsync()
        }
    }
  }

  fun refresh() {
    diagnosticsLog.userEvent(TAG, UserEvent.REFRESHED_DIAGNOSTICS)
    viewModelScope.launch {
      buildReportAsync()
    }
  }

  fun clearLog() {
    diagnosticsLog.clear()
    diagnosticsLog.userEvent(TAG, UserEvent.CLEARED_LOG)
    viewModelScope.launch {
      buildReportAsync()
    }
  }

  fun recordUserEvent(event: UserEvent) {
    diagnosticsLog.userEvent(TAG, event)
  }

  private suspend fun buildReportAsync() {
    _uiState.value = _uiState.value.copy(isBuilding = true, buildError = null)
    val result = withContext(Dispatchers.Default) {
      runCatching {
        val env = collectSafe(lastEnvironment) { environmentCollector.collect() }.also {
          lastEnvironment = it
        }
        val app = collectSafe(AppFacts(unavailableReason = "timeout")) { appFactsCollector.collect() }
        val device = collectSafe(DeviceFacts(unavailableReason = "timeout")) { deviceCollector.collect() }
        val display = collectSafe(DisplayFacts(unavailableReason = "timeout")) { displayCollector.collect() }
        val memory = collectSafe(MemoryFacts(unavailableReason = "timeout")) { memoryCollector.collect() }

        val storage = withContext(Dispatchers.IO) {
          collectSafeWithReason(
            onError = { reason -> StorageFacts(unavailableReason = reason) },
            block = { storageCollector.collect() },
          )
        }

        var componentsError: String? = null
        val components: List<DiagnosticsComponentInfo> = withContext(Dispatchers.IO) {
          runCatching {
            withTimeout(COLLECTOR_TIMEOUT_MS) { componentCollector.collect() }
          }.getOrElse { err ->
            componentsError = reasonOf(err)
            emptyList()
          }
        }

        val lastFailure: UpdateFailure? = withContext(Dispatchers.IO) {
          collectSafe(null) { failureCollector.collect() }
        }

        val logSnap = collectSafe(DiagnosticsLog.Snapshot()) { logCollector.collect() }

        val snapshot = DiagnosticsSnapshot(
          environment = env,
          app = app,
          device = device,
          display = display,
          storage = storage,
          memory = memory,
          components = components,
          componentsUnavailableReason = componentsError,
          lastFailure = lastFailure,
          log = logSnap.entries,
          droppedLogEntries = logSnap.dropped,
          sandboxPaths = sandboxPaths,
        )

        val report = DiagnosticsReport.build(snapshot)
        val lines = report.lines()
        val byteSize = report.toByteArray(Charsets.UTF_8).size
        DiagnosticsUiState(
          report = report,
          lines = lines,
          byteSize = byteSize,
          formattedSize = DiagnosticsReport.formatSummarySize(byteSize),
          isLogEmpty = logSnap.entries.isEmpty(),
          isBuilding = false,
          buildError = null,
        )
      }
    }

    result.onSuccess { state ->
      _uiState.value = state
    }.onFailure { err ->
      val fallback = DiagnosticsReport.buildMinimalErrorReport(
        environment = lastEnvironment,
        errorType = err.javaClass.simpleName ?: "Error",
      )
      val bytes = fallback.toByteArray(Charsets.UTF_8).size
      _uiState.value = DiagnosticsUiState(
        report = fallback,
        lines = fallback.lines(),
        byteSize = bytes,
        formattedSize = DiagnosticsReport.formatSummarySize(bytes),
        isLogEmpty = true,
        isBuilding = false,
        buildError = err.javaClass.simpleName ?: "Error",
      )
    }
  }

  private suspend fun <T> collectSafe(fallback: T, block: suspend () -> T): T {
    return runCatching {
      withTimeout(COLLECTOR_TIMEOUT_MS) { block() }
    }.getOrDefault(fallback)
  }

  private suspend fun <T> collectSafeWithReason(
    onError: (String) -> T,
    block: suspend () -> T,
  ): T {
    return runCatching {
      withTimeout(COLLECTOR_TIMEOUT_MS) { block() }
    }.getOrElse { err ->
      onError(reasonOf(err))
    }
  }

  private fun reasonOf(throwable: Throwable): String {
    return if (throwable is TimeoutCancellationException) {
      "timeout"
    } else {
      throwable.javaClass.simpleName ?: "error"
    }
  }

  class Factory(
    private val appContext: Context,
    private val diagnosticsLog: DiagnosticsLog,
    private val updateManager: ComponentUpdateManager,
    private val downloadEngine: DownloadEngine,
    private val failureStore: UpdateFailureStore,
    private val sandboxPaths: SandboxPaths,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      val ctx = appContext.applicationContext
      return DiagnosticsViewModel(
        diagnosticsLog = diagnosticsLog,
        updateManager = updateManager,
        sandboxPaths = sandboxPaths,
        environmentCollector = EnvironmentCollector(ctx),
        appFactsCollector = AppFactsCollector(ctx),
        deviceCollector = DeviceCollector(),
        displayCollector = DisplayCollector(ctx),
        storageCollector = StorageCollector(ctx),
        memoryCollector = MemoryCollector(ctx),
        componentCollector = ComponentCollector(updateManager, downloadEngine),
        failureCollector = FailureCollector(failureStore),
        logCollector = LogCollector(diagnosticsLog),
      ) as T
    }
  }

  companion object {
    private const val TAG = "Settings"
    private const val COLLECTOR_TIMEOUT_MS = 1_000L
  }
}
