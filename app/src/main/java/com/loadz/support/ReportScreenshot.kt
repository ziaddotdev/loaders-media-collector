package com.loadz.support

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.core.content.FileProvider
import com.loadz.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * The screenshot a report carries: the app's own screen as it was when the phone was shaken.
 *
 * It is copied from this app's window with [PixelCopy], so no permission is involved and no other
 * app's screen or system bar can be captured. The file lives in the app cache, is handed out only
 * through [share] when the user taps share, and is cleaned up with the rest of the cache.
 */
object ReportScreenshot {

  const val CACHE_DIR = "report_screenshots"
  const val MAX_WIDTH_PX = 1080
  const val MAX_CACHED_FILES = 5
  const val MAX_AGE_MILLIS = 24L * 60L * 60L * 1000L
  private const val JPEG_QUALITY = 90

  /** Copies the current screen and writes it to the cache. Null when nothing could be copied. */
  suspend fun capture(activity: Activity, nowMillis: Long = System.currentTimeMillis()): File? {
    val bitmap = captureBitmap(activity) ?: return null
    return withContext(Dispatchers.IO) { write(activity, bitmap, nowMillis) }
  }

  private suspend fun captureBitmap(activity: Activity): Bitmap? = withContext(Dispatchers.Main) {
    val window = activity.window ?: return@withContext null
    val view = window.decorView
    val width = view.width
    val height = view.height
    if (width <= 0 || height <= 0) return@withContext null
    // PixelCopy is API 26; below that the window is drawn straight into the bitmap.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return@withContext drawView(view, width, height)

    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val copied = suspendCancellableCoroutine<Boolean> { continuation ->
      val listener = PixelCopy.OnPixelCopyFinishedListener { result ->
        if (continuation.isActive) continuation.resume(result == PixelCopy.SUCCESS)
      }
      try {
        PixelCopy.request(window, bitmap, listener, Handler(Looper.getMainLooper()))
      } catch (t: Throwable) {
        if (continuation.isActive) continuation.resume(false)
      }
    }
    // A window that refuses PixelCopy (a secure window, for instance) can still be drawn.
    if (copied) bitmap else drawView(view, width, height)
  }

  private fun drawView(view: View, width: Int, height: Int): Bitmap? = runCatching {
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
      view.draw(Canvas(bitmap))
    }
  }.getOrNull()

  private fun write(context: Context, source: Bitmap, nowMillis: Long): File? = runCatching {
    val scaled = scaleDown(source)
    val dir = File(context.cacheDir, CACHE_DIR)
    if (!dir.isDirectory && !dir.mkdirs()) return@runCatching null
    prune(dir, nowMillis)
    val file = File(dir, fileName(nowMillis))
    file.outputStream().use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
    if (scaled !== source) scaled.recycle()
    source.recycle()
    file.takeIf { it.length() > 0L }
  }.getOrNull()

  private fun scaleDown(source: Bitmap): Bitmap {
    if (source.width <= MAX_WIDTH_PX) return source
    val ratio = MAX_WIDTH_PX.toFloat() / source.width
    val height = (source.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(source, MAX_WIDTH_PX, height, true)
  }

  fun fileName(nowMillis: Long): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(nowMillis))
    return "LOADERS-report-$stamp.jpg"
  }

  /** Keeps the newest [MAX_CACHED_FILES] screenshots that are younger than [MAX_AGE_MILLIS]. */
  fun prune(dir: File, nowMillis: Long) {
    val files = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }
      ?: return
    files.forEachIndexed { index, file ->
      val tooOld = nowMillis - file.lastModified() > MAX_AGE_MILLIS
      if (index >= MAX_CACHED_FILES || tooOld) {
        runCatching { file.delete() }
      }
    }
  }

  fun delete(path: String?) {
    if (path.isNullOrBlank()) return
    runCatching { File(path).delete() }
  }

  /**
   * The share chooser for the screenshot, as an intent the caller can launch with its own result
   * callback. The GitHub route needs that: the picture has to be saved somewhere the browser's file
   * picker can see before the issue form opens.
   */
  fun shareChooserIntent(context: Context, file: File, subject: String, chooserTitle: String): Intent? {
    if (!file.isFile) return null
    val uri = runCatching {
      FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
    }.getOrNull() ?: return null
    val send = Intent(Intent.ACTION_SEND).apply {
      type = "image/jpeg"
      putExtra(Intent.EXTRA_SUBJECT, subject)
      putExtra(Intent.EXTRA_STREAM, uri)
      clipData = ClipData.newRawUri("LOADERS screenshot", uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(send, chooserTitle).apply {
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  /** Opens the share sheet with the screenshot, so it can be sent with the report. */
  fun share(context: Context, file: File, subject: String, chooserTitle: String): Boolean {
    if (!file.isFile) return false
    val uri = runCatching {
      FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
    }.getOrNull() ?: return false

    return runCatching {
      val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("LOADERS screenshot", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      val chooser = Intent.createChooser(intent, chooserTitle).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(chooser)
      true
    }.getOrDefault(false)
  }
}
