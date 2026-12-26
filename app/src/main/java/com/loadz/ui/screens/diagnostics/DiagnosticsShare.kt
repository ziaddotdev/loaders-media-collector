package com.loadz.ui.screens.diagnostics

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.core.content.FileProvider
import com.loadz.BuildConfig
import com.loadz.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface ShareResult {
  data class Launched(val viaFile: Boolean) : ShareResult
  data object NoTarget : ShareResult
  data class Failed(val reason: String) : ShareResult
}

object DiagnosticsShare {
  const val TEXT_SHARE_LIMIT_BYTES = 64 * 1024 // 64 KiB
  private const val DIAGNOSTICS_CACHE_DIR = "diagnostics"
  private const val MAX_CACHED_FILES = 5
  private const val MAX_FILE_AGE_MS = 24L * 60L * 60L * 1000L

  fun buildSubject(context: Context, nowMillis: Long = System.currentTimeMillis()): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    return context.getString(
      R.string.diagnostics_share_subject,
      BuildConfig.VERSION_NAME,
      BuildConfig.VERSION_CODE,
      sdf.format(Date(nowMillis)),
    )
  }

  fun copy(context: Context, report: String): Boolean {
    return runCatching {
      val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return@runCatching false
      val clip = ClipData.newPlainText("LOADERS diagnostics", report)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
          putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
      }
      clipboard.setPrimaryClip(clip)
      true
    }.getOrDefault(false)
  }

  fun share(
    context: Context,
    report: String,
    subject: String,
    chooserTitle: String,
    nowMillis: Long = System.currentTimeMillis(),
  ): ShareResult {
    val byteSize = report.toByteArray(Charsets.UTF_8).size
    return if (byteSize <= TEXT_SHARE_LIMIT_BYTES) {
      launchTextShare(context, report, subject, chooserTitle)
    } else {
      val fileResult = writeReportFile(context, report, nowMillis)
      if (fileResult == null) {
        if (byteSize <= TEXT_SHARE_LIMIT_BYTES) {
          launchTextShare(context, report, subject, chooserTitle)
        } else {
          ShareResult.Failed("write_failed")
        }
      } else {
        launchFileShare(context, fileResult, subject, chooserTitle)
      }
    }
  }

  fun pruneCache(context: Context, nowMillis: Long = System.currentTimeMillis()) {
    runCatching {
      val dir = File(context.cacheDir, DIAGNOSTICS_CACHE_DIR)
      if (!dir.isDirectory) return
      val files = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }
        ?: return
      files.forEachIndexed { index, file ->
        val tooOld = (nowMillis - file.lastModified()) > MAX_FILE_AGE_MS
        val overLimit = index >= MAX_CACHED_FILES
        if (tooOld || overLimit) {
          runCatching { file.delete() }
        }
      }
    }
  }

  private fun launchTextShare(
    context: Context,
    report: String,
    subject: String,
    chooserTitle: String,
  ): ShareResult {
    return try {
      val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, report)
      }
      val chooser = Intent.createChooser(intent, chooserTitle).apply {
        if (context !is android.app.Activity) {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      }
      context.startActivity(chooser)
      ShareResult.Launched(viaFile = false)
    } catch (_: ActivityNotFoundException) {
      ShareResult.NoTarget
    } catch (t: Throwable) {
      ShareResult.Failed(t.javaClass.simpleName ?: "share_error")
    }
  }

  private fun launchFileShare(
    context: Context,
    file: File,
    subject: String,
    chooserTitle: String,
  ): ShareResult {
    val uri = runCatching {
      FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
    }.getOrNull() ?: return ShareResult.Failed("uri_failed")

    return try {
      val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("LOADERS diagnostics", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      val chooser = Intent.createChooser(intent, chooserTitle).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is android.app.Activity) {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      }
      context.startActivity(chooser)
      ShareResult.Launched(viaFile = true)
    } catch (_: ActivityNotFoundException) {
      ShareResult.NoTarget
    } catch (t: Throwable) {
      ShareResult.Failed(t.javaClass.simpleName ?: "share_error")
    }
  }

  private fun writeReportFile(context: Context, report: String, nowMillis: Long): File? {
    return runCatching {
      val dir = File(context.cacheDir, DIAGNOSTICS_CACHE_DIR)
      if (!dir.exists() && !dir.mkdirs()) return@runCatching null
      val sdf = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
      val file = File(dir, "LOADERS-diagnostics-${sdf.format(Date(nowMillis))}.txt")
      file.writeText(report, Charsets.UTF_8)
      file
    }.getOrNull()
  }
}
