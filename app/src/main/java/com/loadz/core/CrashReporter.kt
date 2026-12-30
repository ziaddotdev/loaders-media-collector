package com.loadz.core

import android.os.Process
import com.loadz.domain.model.FailurePhase
import com.loadz.domain.updates.UpdateFailureStore
import kotlin.system.exitProcess

/**
 * Records an uncaught exception before the process dies, then hands it to whatever handler was
 * installed before, so Android still kills the app the normal way.
 *
 * Without this, a crash left nothing behind: the log is in memory, the process that holds it is
 * the one going down, and the diagnostics screen opens afterwards on an empty buffer. The report
 * is written twice on purpose: into the log the diagnostics screen reads, and through the
 * redacting failure store into a file that outlives the process, which is the copy that is still
 * there the next time the app opens.
 */
class CrashReporter(
  private val diagnosticsLog: DiagnosticsLog,
  private val failureStore: UpdateFailureStore? = null,
) {

  /** Installs the handler. Safe to call more than once: the previous handler is what it wraps. */
  fun install() {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      runCatching { record(thread, throwable) }
      if (previous != null) {
        previous.uncaughtException(thread, throwable)
      } else {
        Process.killProcess(Process.myPid())
        exitProcess(CRASH_EXIT_CODE)
      }
    }
  }

  /** Visible for tests: everything the handler does except taking the process down. */
  internal fun record(thread: Thread, throwable: Throwable, at: Long = System.currentTimeMillis()) {
    diagnosticsLog.logException(TAG, FailurePhase.OTHER, throwable)
    diagnosticsLog.log(
      "Crash",
      "uncaught exception on thread ${thread.name} (${throwable.javaClass.name})",
    )
    // Redacted and capped by the store itself; the file is what survives the process.
    failureStore?.write(UpdateFailureStore.fromThrowable(FailurePhase.OTHER, throwable, at = at))
  }

  private companion object {
    const val TAG = "Crash"

    /** The exit code Android's own handler uses when it is replaced rather than wrapped. */
    const val CRASH_EXIT_CODE = 10
  }
}
