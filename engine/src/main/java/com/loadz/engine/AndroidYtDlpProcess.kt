package com.loadz.engine

import android.content.Context
import com.loadz.engine.process.YtDlpProcess
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File

/**
 * The one place that turns a Context into the engine's process: the youtubedl-android singleton,
 * its bundled interpreter, and the executable directory the APK unpacks them into.
 *
 * Nothing above this class needs a Context, and nothing here decides anything: it answers the
 * questions in [YtDlpProcess] and starts the extractor once.
 */
class AndroidYtDlpProcess(context: Context) : YtDlpProcess {

  private val appContext = context.applicationContext

  override fun initialize() {
    YoutubeDL.getInstance().init(appContext)
    FFmpeg.getInstance().init(appContext)
  }

  override fun initializeFfmpeg() {
    FFmpeg.getInstance().init(appContext)
  }

  override suspend fun version(): String? =
    runCatching { YoutubeDL.getInstance().version(appContext) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

  override suspend fun versionName(): String? =
    runCatching { YoutubeDL.getInstance().versionName(appContext) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

  override val cacheDirectory: File
    get() = File(appContext.cacheDir, "ytdlp_cache").apply { mkdirs() }

  override val binaryDirectory: File?
    get() = appContext.applicationInfo?.nativeLibraryDir?.let { File(it) }
}
