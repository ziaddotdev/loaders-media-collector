package com.loadz.engine

import java.io.File
import java.io.InputStream

/**
 * File-level rules for the yt-dlp executable the engine runs.
 *
 * The active copy lives in `noBackupFilesDir/youtubedl-android/yt-dlp/yt-dlp` and is written by
 * youtubedl-android on first init, then replaced by on-demand updates. An interrupted write, a
 * truncated download or storage corruption can leave a file that is still there but no longer a
 * runnable yt-dlp. Every path that touches the active copy goes through the checks here so the
 * engine, the updater and the bundled restore agree on what "corrupt" means.
 */
object YtDlpBinary {

  const val FILE_NAME = "yt-dlp"

  /** Scratch name used while a fresh copy is being staged next to the active binary. */
  const val RESTORE_TEMP_NAME = "yt-dlp.restore"

  /** The bundled payload is a Python zipapp of several megabytes; anything this small is truncated. */
  const val MIN_PAYLOAD_BYTES = 100_000L

  private const val COPY_BUFFER_BYTES = 64 * 1024

  /**
   * A usable payload is large enough to be a real yt-dlp and starts with either the Python shebang
   * (`#!/usr/bin/env python3`) or a ZIP local-file header, since the official asset is a zipapp.
   */
  fun isValidPayload(file: File): Boolean {
    if (!file.isFile || file.length() < MIN_PAYLOAD_BYTES) return false
    val header = ByteArray(4)
    val read = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
    if (read < 2) return false
    val isShebang = header[0] == '#'.code.toByte() && header[1] == '!'.code.toByte()
    val isZip = header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
    return isShebang || isZip
  }

  /**
   * Writes the bundled payload over [activeFile], replacing it atomically where the filesystem
   * allows and removing the old file first so a corrupt copy can never survive a partial install.
   *
   * The bundled payload is validated in a scratch file before the active copy is touched: if the
   * payload itself is unusable the active file is left exactly as it was and the call fails, so a
   * broken bundle cannot make a recoverable device worse.
   */
  fun installBundled(openBundled: () -> InputStream, activeFile: File): Result<Long> {
    val parent = activeFile.parentFile
      ?: return Result.failure(IllegalStateException("Missing yt-dlp directory"))
    if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
      return Result.failure(IllegalStateException("Could not create yt-dlp directory"))
    }

    val scratch = File(parent, RESTORE_TEMP_NAME)
    return try {
      scratch.delete()
      val copied = openBundled().use { input ->
        var total = 0L
        scratch.outputStream().use { output ->
          val buffer = ByteArray(COPY_BUFFER_BYTES)
          while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
            total += read
          }
          output.flush()
        }
        total
      }

      if (!isValidPayload(scratch)) {
        scratch.delete()
        return Result.failure(IllegalStateException("Bundled yt-dlp payload is unusable"))
      }
      scratch.setExecutable(true, false)

      if (activeFile.exists()) activeFile.delete()
      if (activeFile.exists() || !scratch.renameTo(activeFile)) {
        // The old file could not be removed, or the rename was refused: overwrite it in place.
        scratch.copyTo(activeFile, overwrite = true)
        scratch.delete()
      }
      activeFile.setExecutable(true, false)

      if (!isValidPayload(activeFile)) {
        return Result.failure(IllegalStateException("Restored yt-dlp failed validation"))
      }
      Result.success(copied)
    } catch (t: Throwable) {
      scratch.delete()
      Result.failure(t)
    }
  }
}
