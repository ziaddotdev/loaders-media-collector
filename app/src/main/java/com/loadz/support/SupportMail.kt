package com.loadz.support

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.loadz.BuildConfig
import java.io.File

/**
 * Hands a report to the phone's mail app: recipient, subject and body are filled in, and the
 * screenshot rides along as a real attachment through the app's FileProvider.
 *
 * Nothing is sent from here. The mail app opens with the message ready and the person taps send,
 * which is the same rule the report screen already follows. When the phone has no mail app, or no
 * app accepts the message, [launch] returns false and the caller falls back to the support form.
 */
object SupportMail {

  fun hasMailApp(context: Context): Boolean = runCatching {
    context.packageManager
      .queryIntentActivities(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), 0)
      .isNotEmpty()
  }.getOrDefault(false)

  fun launch(context: Context, report: SupportReport, screenshot: File?): Boolean {
    if (!hasMailApp(context)) return false

    val attachment = screenshot?.takeIf { it.isFile }?.let { file ->
      runCatching {
        FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
      }.getOrNull()
    }

    val send = Intent(Intent.ACTION_SEND).apply {
      type = "message/rfc822"
      putExtra(Intent.EXTRA_EMAIL, arrayOf(SupportEmail.ADDRESS))
      putExtra(Intent.EXTRA_SUBJECT, SupportEmail.subject(report))
      putExtra(Intent.EXTRA_TEXT, SupportEmail.body(report))
      if (attachment != null) {
        putExtra(Intent.EXTRA_STREAM, attachment)
        clipData = ClipData.newRawUri("LOADERS screenshot", attachment)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      // Only mail apps should appear, even though the intent itself is a generic send.
      selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
      if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    val handled = runCatching {
      context.packageManager.queryIntentActivities(send, 0).isNotEmpty()
    }.getOrDefault(false)
    if (!handled) return false

    return runCatching {
      context.startActivity(send)
      true
    }.getOrDefault(false)
  }
}
