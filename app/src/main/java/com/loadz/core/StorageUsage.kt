package com.loadz.core

import android.content.Context
import com.loadz.engine.EnginePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What the app is holding on the device, in the places it can clear by itself. */
data class StorageUsage(
  val appDataBytes: Long = 0L,
  val cacheBytes: Long = 0L,
  val engineBytes: Long = 0L,
  val temporaryBytes: Long = 0L,
)

/**
 * Reads the sizes behind the storage line in settings, and clears the temporary part of them.
 *
 * Until now there was no way to see what the app was using, and no way to reclaim it short of
 * clearing storage in Android's own settings, which throws away settings and history too. The
 * temporary files are the part that is safe to drop: staged fragments of finished downloads and
 * the extractor cache.
 */
class StorageUsageReader(context: Context) {
  private val appContext = context.applicationContext
  private val stagingDir = File(appContext.filesDir, STAGING_DIR)
  private val enginePaths = EnginePaths(
    nativeLibraryDir = File(appContext.applicationInfo?.nativeLibraryDir ?: appContext.filesDir.absolutePath),
    noBackupFilesDir = appContext.noBackupFilesDir,
    cacheDir = appContext.cacheDir,
    filesDir = appContext.filesDir,
  )

  suspend fun read(): StorageUsage = withContext(Dispatchers.IO) {
    StorageUsage(
      appDataBytes = sizeOf(appContext.filesDir),
      cacheBytes = sizeOf(appContext.cacheDir),
      engineBytes = sizeOf(File(appContext.noBackupFilesDir, ENGINE_DIR)),
      temporaryBytes = sizeOf(stagingDir) + sizeOf(enginePaths.ytDlpCacheDir),
    )
  }

  /**
   * Deletes the temporary files no task is using: the staging folder of every task that is not
   * running or paused, and the extractor cache. A paused task keeps its folder, because resuming
   * continues from exactly those bytes.
   *
   * Returns how many bytes were freed.
   */
  suspend fun clearTemporary(keepTaskIds: Set<String>): Long = withContext(Dispatchers.IO) {
    var freed = 0L
    stagingDir.listFiles().orEmpty().forEach { child ->
      if (child.name !in keepTaskIds) {
        freed += sizeOf(child)
        runCatching { child.deleteRecursively() }
      }
    }
    freed += sizeOf(enginePaths.ytDlpCacheDir)
    runCatching { enginePaths.ytDlpCacheDir.deleteRecursively() }
    freed
  }

  private fun sizeOf(root: File): Long {
    if (!root.exists()) return 0L
    var total = 0L
    var seen = 0
    val stack = ArrayDeque<File>()
    stack.addLast(root)
    while (stack.isNotEmpty()) {
      val current = stack.removeLast()
      val children = runCatching { current.listFiles() }.getOrNull() ?: continue
      for (child in children) {
        if (child.isDirectory) {
          stack.addLast(child)
        } else {
          total += child.length().coerceAtLeast(0L)
          seen++
          if (seen >= MAX_FILES) return total
        }
      }
    }
    return total
  }

  companion object {
    const val STAGING_DIR = "downloads_temp"
    const val ENGINE_DIR = "youtubedl-android"

    /** Enough to be honest about a phone's storage, few enough to stay off the main thread. */
    const val MAX_FILES = 10_000
  }
}
