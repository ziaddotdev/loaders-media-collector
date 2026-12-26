package com.loadz.browser.downloads

import com.loadz.core.DiagnosticsLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/**
 * Keeps the direct-download list on disk so it survives the process being killed in the background.
 *
 * Only what is needed to show the list again and to resume is stored: the url, the file name, how
 * many bytes are on disk and the destination the user picked. A download that was running when the
 * process died comes back as paused, with its `.part` file still in place.
 */
class DirectDownloadStore(
  private val root: File,
  private val diagnosticsLog: DiagnosticsLog? = null,
) {

  private val file: File = File(root, FILE_NAME)

  fun load(): List<DirectDownloadTask> {
    if (!file.isFile) return emptyList()
    return runCatching {
      val array = Json.parseToJsonElement(file.readText()) as? JsonArray ?: return emptyList()
      array.mapNotNull { element -> (element as? JsonObject)?.toTask() }
    }.onFailure {
      diagnosticsLog?.log("BrowserDownload", "stored direct downloads could not be read")
    }.getOrDefault(emptyList())
  }

  fun save(tasks: List<DirectDownloadTask>) {
    runCatching {
      root.mkdirs()
      val array = buildJsonArray {
        tasks.forEach { task ->
          add(
            buildJsonObject {
              put("id", task.id)
              put("url", task.url)
              put("fileName", task.fileName)
              put("mimeType", task.mimeType)
              put("downloadedBytes", task.downloadedBytes)
              put("totalBytes", task.totalBytes)
              put("supportsRangeResume", task.supportsRangeResume)
              put("status", task.status.name)
              task.savedUri?.let { put("savedUri", it) }
              task.errorMessage?.let { put("errorMessage", it) }
              task.targetSafUri?.let { put("targetSafUri", it) }
            },
          )
        }
      }
      val temporary = File(root, "$FILE_NAME.tmp")
      temporary.writeText(array.toString())
      if (!temporary.renameTo(file)) {
        file.writeText(array.toString())
        temporary.delete()
      }
    }.onFailure {
      diagnosticsLog?.log("BrowserDownload", "direct downloads could not be saved: ${it.javaClass.simpleName}")
    }
  }

  private fun JsonObject.string(key: String): String? =
    runCatching { this[key]?.jsonPrimitive?.content }.getOrNull()

  private fun JsonObject.long(key: String): Long? =
    runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull()

  private fun JsonObject.toTask(): DirectDownloadTask? {
    val id = string("id")?.takeIf { it.isNotBlank() } ?: return null
    val url = string("url")?.takeIf { it.isNotBlank() } ?: return null
    val fileName = string("fileName")?.takeIf { it.isNotBlank() } ?: return null
    val storedStatus = string("status")
      ?.let { name -> DirectDownloadStatus.entries.firstOrNull { it.name == name } }
      ?: DirectDownloadStatus.FAILED
    // Work that was in flight when the process died is paused, not still running: nothing is
    // downloading any more, and pretending otherwise leaves a row that never moves.
    val status = when (storedStatus) {
      DirectDownloadStatus.QUEUED,
      DirectDownloadStatus.DOWNLOADING,
      DirectDownloadStatus.SAVING,
      -> DirectDownloadStatus.PAUSED
      else -> storedStatus
    }
    return DirectDownloadTask(
      id = id,
      url = url,
      fileName = fileName,
      mimeType = string("mimeType").orEmpty(),
      downloadedBytes = long("downloadedBytes") ?: 0L,
      totalBytes = long("totalBytes") ?: -1L,
      supportsRangeResume = string("supportsRangeResume")?.toBooleanStrictOrNull() ?: false,
      status = status,
      savedUri = string("savedUri"),
      errorMessage = string("errorMessage"),
      targetSafUri = string("targetSafUri"),
    )
  }

  companion object {
    private const val FILE_NAME = "tasks.json"
  }
}
