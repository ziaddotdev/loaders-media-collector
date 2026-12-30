package com.loadz

import com.loadz.core.CrashReporter
import com.loadz.core.DiagnosticsLog
import com.loadz.domain.updates.UpdateFailureStore
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashReporterTest {

  @get:Rule
  val tmp = TemporaryFolder()

  @Test
  fun `a crash is written to the log and survives the process in the failure store`() {
    val log = DiagnosticsLog()
    val store = UpdateFailureStore(tmp.newFolder("diagnostics"))
    val reporter = CrashReporter(log, store)

    val crash = IllegalStateException("boom at https://example.com/watch?v=secret")
    reporter.record(Thread.currentThread(), crash, at = 1_700_000_000_000L)

    val entries = log.snapshot().entries
    assertTrue("the crash is in the log", entries.any { it.tag == "Crash" })
    assertTrue("the stack is kept", entries.any { it.stack.isNotEmpty() })

    val persisted = store.read()
    assertTrue("the crash outlives the process", persisted != null)
    assertTrue(persisted!!.frames.isNotEmpty())
    // The store redacts: a URL's query never reaches the file.
    assertTrue(!persisted.message.contains("secret"))
  }

  @Test
  fun `a crash with no failure store still reaches the log`() {
    val log = DiagnosticsLog()
    CrashReporter(log).record(Thread.currentThread(), RuntimeException("no store"))
    assertTrue(log.snapshot().entries.any { it.tag == "Crash" })
  }
}
