package com.loadz

import com.loadz.core.DiagnosticsLog
import com.loadz.core.DiagnosticsSettings
import com.loadz.domain.model.FailurePhase
import com.loadz.domain.model.LogLevel
import com.loadz.domain.model.UserEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsLogTest {

  @Test
  fun enforces512CharacterCapPerEntry() {
    val log = DiagnosticsLog(isDebugBuild = true)
    val longMessage = "a ".repeat(400) // 800 chars, not matched by 32-char opaque token rule
    log.log(LogLevel.INFO, "Engine", longMessage)

    val entry = log.snapshot().entries.single()
    assertEquals(512, entry.message.length)
    assertTrue(entry.message.endsWith("…"))
  }

  @Test
  fun evictsOldestWhenExceeding1000Entries() {
    val log = DiagnosticsLog(capacity = 1_000, isDebugBuild = true)
    for (i in 1..1_050) {
      log.log(LogLevel.INFO, "Queue", "entry #$i")
    }
    val snap = log.snapshot()
    assertEquals(1_000, snap.entries.size)
    assertEquals(50, snap.dropped)
    assertEquals("entry #51", snap.entries.first().message)
    assertEquals("entry #1050", snap.entries.last().message)
  }

  @Test
  fun evictsOldestWhenExceedingByteCeiling() {
    val log = DiagnosticsLog(
      capacity = 1_000,
      maxEntryChars = 512,
      maxTotalBytes = 1_024,
      isDebugBuild = true,
    )
    val msg = "x ".repeat(150) // ~300 bytes each
    repeat(10) { i ->
      log.log(LogLevel.INFO, "MediaMerger", "$i $msg")
    }
    val snap = log.snapshot()
    assertTrue(snap.dropped > 0)
    val totalBytes = snap.entries.sumOf { it.message.toByteArray(Charsets.UTF_8).size }
    assertTrue("Expected totalBytes <= 1024 but was $totalBytes", totalBytes <= 1_024)
  }

  @Test
  fun errorWritePublishesSnapshotImmediately() {
    val log = DiagnosticsLog(
      isDebugBuild = false,
      publishIntervalMs = 60_000L, // large interval to ensure immediate publish is independent of tick
    )
    log.log(LogLevel.INFO, "Engine", "buffered info")
    assertTrue(log.snapshots.value.entries.isEmpty())

    log.log(LogLevel.ERROR, "Updates", "boom")
    val published = log.snapshots.value.entries
    assertEquals(2, published.size)
    assertEquals("boom", published.last().message)
  }

  @Test
  fun dropsDebugAndVerboseInReleaseUnlessVerboseToggleEnabled() {
    val settings = DiagnosticsSettings(initialVerbose = false)
    val log = DiagnosticsLog(settings = settings, isDebugBuild = false)

    log.log(LogLevel.VERBOSE, "Download", "v1")
    log.log(LogLevel.DEBUG, "Download", "d1")
    log.log(LogLevel.INFO, "Download", "i1")
    assertEquals(1, log.snapshot().entries.size)
    assertEquals("i1", log.snapshot().entries.first().message)

    settings.setVerboseLogging(true)
    log.log(LogLevel.VERBOSE, "Download", "v2")
    log.log(LogLevel.DEBUG, "Download", "d2")
    assertEquals(3, log.snapshot().entries.size)
    assertEquals(listOf("i1", "v2", "d2"), log.snapshot().entries.map { it.message })
  }

  @Test
  fun clearEmptiesBufferAndResetsDroppedCount() {
    val log = DiagnosticsLog(capacity = 5, isDebugBuild = true)
    repeat(8) { i -> log.log(LogLevel.INFO, "Queue", "m$i") }
    assertEquals(3, log.snapshot().dropped)

    log.clear()
    val snap = log.snapshot()
    assertTrue(snap.entries.isEmpty())
    assertEquals(0, snap.dropped)
  }

  @Test
  fun logExceptionAndUserEventRecordStructuredMetadata() {
    val log = DiagnosticsLog(isDebugBuild = true)
    val ex = IllegalStateException("failed for https://example.com/private?sig=secret")
    log.logException("Updates", FailurePhase.VERIFY, ex)
    log.userEvent("Settings", UserEvent.OPENED_DIAGNOSTICS)

    val entries = log.snapshot().entries
    assertEquals(2, entries.size)
    assertEquals(LogLevel.ERROR, entries[0].level)
    assertTrue(entries[0].message.contains("[VERIFY]"))
    assertTrue(entries[0].message.contains("IllegalStateException"))
    assertTrue(entries[0].message.contains("https://example.com/…"))
    assertEquals("event=OPENED_DIAGNOSTICS", entries[1].message)
  }
}
