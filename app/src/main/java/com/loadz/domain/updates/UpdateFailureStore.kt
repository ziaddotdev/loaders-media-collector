package com.loadz.domain.updates

import com.loadz.core.Redactor
import com.loadz.domain.model.FailurePhase
import com.loadz.domain.model.UpdateFailure
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class UpdateFailureStore(
  private val dir: File,
) {
  private val lock = ReentrantLock()
  private val file: File get() = File(dir, FILE_NAME)
  private val json = Json { ignoreUnknownKeys = true }

  fun write(failure: UpdateFailure) {
    lock.withLock {
      runCatching {
        dir.mkdirs()
        val sanitized = sanitize(failure)
        var encoded = json.encodeToString(sanitized)
        if (encoded.toByteArray(Charsets.UTF_8).size > MAX_FILE_BYTES) {
          val trimmed = sanitized.copy(
            message = sanitized.message.take(250),
            frames = sanitized.frames.take(12),
            causes = sanitized.causes.take(1),
          )
          encoded = json.encodeToString(trimmed)
        }
        val tmp = File(dir, "$FILE_NAME.tmp")
        tmp.writeText(encoded, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
          tmp.copyTo(file, overwrite = true)
          tmp.delete()
        }
      }
    }
  }

  fun read(): UpdateFailure? = lock.withLock {
    runCatching {
      val f = file
      if (!f.isFile || f.length() == 0L) return@withLock null
      if (f.length() > MAX_FILE_BYTES * 2) return@withLock null
      json.decodeFromString<UpdateFailure>(f.readText(Charsets.UTF_8))
    }.getOrNull()
  }

  fun clear() {
    lock.withLock {
      runCatching {
        if (file.exists()) file.delete()
        val tmp = File(dir, "$FILE_NAME.tmp")
        if (tmp.exists()) tmp.delete()
      }
    }
  }

  private fun sanitize(failure: UpdateFailure): UpdateFailure {
    return failure.copy(
      message = Redactor.redact(failure.message).take(MAX_MESSAGE_CHARS),
      frames = failure.frames.take(MAX_FRAMES).map { Redactor.redact(it) },
      causes = failure.causes.take(MAX_CAUSES).map { Redactor.redact(it).take(MAX_MESSAGE_CHARS) },
    )
  }

  companion object {
    const val FILE_NAME = "last_failure.json"
    const val MAX_FILE_BYTES = 8 * 1024
    const val MAX_MESSAGE_CHARS = 500
    const val MAX_FRAMES = 30
    const val MAX_CAUSES = 3

    fun fromThrowable(
      phase: FailurePhase,
      throwable: Throwable,
      componentId: String? = null,
      taskId: String? = null,
      at: Long = System.currentTimeMillis(),
    ): UpdateFailure {
      val causes = mutableListOf<String>()
      var current = throwable.cause
      val seen = mutableSetOf<Throwable>(throwable)
      while (current != null && seen.add(current) && causes.size < MAX_CAUSES) {
        val causeMsg = current.message?.let { Redactor.redact(it).take(MAX_MESSAGE_CHARS) }.orEmpty()
        causes.add(
          if (causeMsg.isNotEmpty()) "${current.javaClass.name}: $causeMsg" else current.javaClass.name,
        )
        current = current.cause
      }
      return UpdateFailure(
        at = at,
        phase = phase,
        componentId = componentId,
        taskId = taskId,
        exceptionType = throwable.javaClass.name,
        message = Redactor.redact(throwable.message ?: throwable.javaClass.simpleName ?: "Failure")
          .take(MAX_MESSAGE_CHARS),
        frames = Redactor.filterStackFrames(throwable.stackTrace, MAX_FRAMES),
        causes = causes,
      )
    }
  }
}
