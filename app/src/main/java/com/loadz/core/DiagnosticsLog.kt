package com.loadz.core

import com.loadz.domain.model.FailurePhase
import com.loadz.domain.model.LogEntry
import com.loadz.domain.model.LogLevel
import com.loadz.domain.model.UserEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class DiagnosticsLog(
  private val capacity: Int = DEFAULT_CAPACITY,
  private val maxEntryChars: Int = DEFAULT_MAX_ENTRY_CHARS,
  private val maxTotalBytes: Int = DEFAULT_MAX_TOTAL_BYTES,
  private val settings: DiagnosticsSettings = DiagnosticsSettings(),
  private val isDebugBuild: Boolean = false,
  private val publishIntervalMs: Long = DEFAULT_PUBLISH_INTERVAL_MS,
) {
  data class Snapshot(
    val entries: List<LogEntry> = emptyList(),
    val dropped: Int = 0,
  )

  private val lock = ReentrantLock()
  private val buffer = ArrayDeque<LogEntry>(capacity.coerceAtLeast(1))
  private var nextSeq = 1L
  private var dropped = 0
  private var bytes = 0

  private val dirty = AtomicBoolean(false)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  private val _snapshots = MutableStateFlow(Snapshot())
  val snapshots: StateFlow<Snapshot> = _snapshots.asStateFlow()

  /** Backwards-compatible formatted line stream for existing callers and tests. */
  val entries: StateFlow<List<String>> = _snapshots
    .map { snap -> snap.entries.map(::formatLine) }
    .stateIn(scope, SharingStarted.Eagerly, emptyList())

  init {
    scope.launch {
      while (true) {
        delay(publishIntervalMs)
        if (_snapshots.subscriptionCount.value > 0 && dirty.compareAndSet(true, false)) {
          publishNow()
        }
      }
    }
  }

  fun log(tag: String, message: String) {
    log(LogLevel.INFO, tag, message)
  }

  fun log(level: LogLevel, tag: String, message: String, stack: List<String> = emptyList()) {
    if (!shouldRecord(level)) return
    val sanitizedTag = sanitizeTag(tag)
    val sanitizedMessage = capText(Redactor.redact(message), maxEntryChars)
    val sanitizedStack = if (level == LogLevel.ERROR || level == LogLevel.ASSERT) {
      stack.take(MAX_STACK_FRAMES).map { capText(Redactor.redact(it), maxEntryChars) }
    } else {
      emptyList()
    }

    val entryBytes = estimateBytes(sanitizedMessage, sanitizedStack)
    val now = System.currentTimeMillis()
    var immediatePublish = false

    lock.withLock {
      val entry = LogEntry(
        seq = nextSeq++,
        at = now,
        level = level,
        tag = sanitizedTag,
        message = sanitizedMessage,
        stack = sanitizedStack,
      )
      buffer.addLast(entry)
      bytes += entryBytes
      evictLocked()
      if (level == LogLevel.ERROR || level == LogLevel.ASSERT) {
        immediatePublish = true
      } else {
        dirty.set(true)
      }
    }

    if (immediatePublish) {
      dirty.set(false)
      publishNow()
    }
  }

  fun logException(tag: String, phase: FailurePhase, throwable: Throwable) {
    val type = throwable.javaClass.name
    val redactedMsg = throwable.message?.let { Redactor.redact(it) }.orEmpty()
    val summary = if (redactedMsg.isNotEmpty()) {
      "[$phase] $type: $redactedMsg"
    } else {
      "[$phase] $type"
    }
    val frames = Redactor.filterStackFrames(throwable.stackTrace, MAX_STACK_FRAMES)
    log(LogLevel.ERROR, tag, summary, frames)
  }

  fun userEvent(tag: String, event: UserEvent) {
    log(LogLevel.INFO, tag, "event=${event.name}")
  }

  fun snapshot(): Snapshot = lock.withLock {
    Snapshot(
      entries = buffer.toList(),
      dropped = dropped,
    )
  }

  fun clear() {
    lock.withLock {
      buffer.clear()
      bytes = 0
      dropped = 0
    }
    dirty.set(false)
    publishNow()
  }

  private fun shouldRecord(level: LogLevel): Boolean {
    return when (level) {
      LogLevel.VERBOSE, LogLevel.DEBUG -> isDebugBuild || settings.isVerboseLoggingEnabled()
      LogLevel.INFO, LogLevel.WARN, LogLevel.ERROR, LogLevel.ASSERT -> true
    }
  }

  private fun evictLocked() {
    while (buffer.size > capacity || (bytes > maxTotalBytes && buffer.size > 1)) {
      val oldest = buffer.removeFirst()
      bytes = (bytes - estimateBytes(oldest.message, oldest.stack)).coerceAtLeast(0)
      dropped++
    }
  }

  private fun publishNow() {
    _snapshots.value = snapshot()
  }

  private fun estimateBytes(message: String, stack: List<String>): Int {
    var total = message.toByteArray(Charsets.UTF_8).size
    for (frame in stack) {
      total += frame.toByteArray(Charsets.UTF_8).size
    }
    return total
  }

  companion object {
    const val DEFAULT_CAPACITY = 1_000
    const val DEFAULT_MAX_ENTRY_CHARS = 512
    const val DEFAULT_MAX_TOTAL_BYTES = 512 * 1024
    const val MAX_STACK_FRAMES = 30
    const val DEFAULT_PUBLISH_INTERVAL_MS = 250L

    private val INVALID_TAG_CHARS = Regex("[^A-Za-z0-9_-]")

    fun sanitizeTag(tag: String): String {
      val cleaned = tag.replace(INVALID_TAG_CHARS, "").take(32)
      return cleaned.ifEmpty { "App" }
    }

    fun capText(text: String, maxChars: Int): String {
      if (maxChars <= 0) return ""
      return if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
    }

    fun redactSensitive(input: String): String = capText(Redactor.redact(input), DEFAULT_MAX_ENTRY_CHARS)

    fun formatLine(entry: LogEntry): String {
      val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
      return "${timeFmt.format(Date(entry.at))} ${entry.level.short}/${entry.tag} ${entry.message}"
    }
  }
}
