package com.example.ui.screens.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.DiagnosticsLog
import com.example.domain.model.ComponentRecord
import com.example.domain.updates.ComponentUpdateManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DiagnosticsUiState(
  val lines: List<String> = emptyList(),
  val report: String = "",
)

class DiagnosticsViewModel(
  private val diagnosticsLog: DiagnosticsLog,
  private val updateManager: ComponentUpdateManager,
  private val environment: DiagnosticsEnvironment,
) : ViewModel() {

  private val components = MutableStateFlow<List<ComponentRecord>>(emptyList())

  val uiState: StateFlow<DiagnosticsUiState> = combine(
    diagnosticsLog.entries,
    components,
  ) { logLines, records ->
    DiagnosticsUiState(
      lines = logLines,
      report = DiagnosticsReport.build(environment, records, logLines),
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = DiagnosticsUiState(
      report = DiagnosticsReport.build(environment, emptyList(), emptyList()),
    ),
  )

  init {
    viewModelScope.launch {
      components.value = runCatching { updateManager.observeComponents().first() }
        .getOrDefault(emptyList())
    }
  }

  fun clearLog() = diagnosticsLog.clear()

  class Factory(
    private val diagnosticsLog: DiagnosticsLog,
    private val updateManager: ComponentUpdateManager,
    private val environment: DiagnosticsEnvironment,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return DiagnosticsViewModel(diagnosticsLog, updateManager, environment) as T
    }
  }
}
