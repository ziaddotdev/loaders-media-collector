package com.loadz.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Session-scoped diagnostics settings. Resets to off on every process start so a release build
 * cannot remain stuck in verbose logging indefinitely.
 */
class DiagnosticsSettings(
  initialVerbose: Boolean = false,
) {
  private val _verboseLogging = MutableStateFlow(initialVerbose)
  val verboseLogging: StateFlow<Boolean> = _verboseLogging.asStateFlow()

  fun setVerboseLogging(enabled: Boolean) {
    _verboseLogging.value = enabled
  }

  fun isVerboseLoggingEnabled(): Boolean = _verboseLogging.value
}
