package com.loadz.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.loadz.LoadersApplication
import com.loadz.MainActivity
import com.loadz.R
import com.loadz.browser.downloads.DirectDownloadStatus
import com.loadz.browser.downloads.DirectDownloadTask
import com.loadz.core.AndroidFormatters
import com.loadz.core.DiagnosticsLog
import com.loadz.core.Formatters
import com.loadz.domain.model.LogLevel
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.DownloadTaskRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var observerJob: Job? = null
  /** The last status seen per task, so a finish is noticed once instead of on every emission. */
  private val lastStatuses = mutableMapOf<String, DownloadStatus>()
  private lateinit var notificationManager: NotificationManager

  override fun onCreate() {
    super.onCreate()
    notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    ensureNotificationChannels(this)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val app = application as? LoadersApplication ?: return START_NOT_STICKY
    val queueManager = app.container.downloadQueueManager

    when (intent?.action) {
      ACTION_PAUSE -> {
        intent.getStringExtra(EXTRA_TASK_ID)?.let { queueManager.pause(it) }
      }
      ACTION_RESUME -> {
        intent.getStringExtra(EXTRA_TASK_ID)?.let { queueManager.resume(it) }
      }
      ACTION_CANCEL -> {
        intent.getStringExtra(EXTRA_TASK_ID)?.let { queueManager.cancel(it) }
      }
    }

    startForegroundPlaceholder()
    observeActiveDownloads(app)
    return START_NOT_STICKY
  }

  private fun startForegroundPlaceholder() {
    val notification = NotificationCompat.Builder(this, CHANNEL_DOWNLOADS)
      .setSmallIcon(R.drawable.ic_launcher_monochrome)
      .setContentTitle(getString(R.string.app_name))
      .setContentText(getString(R.string.status_downloading))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(openDownloadsPendingIntent())
      .build()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID_PROGRESS,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
      )
    } else {
      startForeground(NOTIFICATION_ID_PROGRESS, notification)
    }
  }

  private fun observeActiveDownloads(app: LoadersApplication) {
    if (observerJob?.isActive == true) return
    observerJob = serviceScope.launch {
      // Browser file downloads ride along with the queue: both are work the user expects to keep
      // running after they leave the app, so one service and one notification cover them.
      combine(
        app.container.downloadQueueManager.tasksFlow,
        app.container.directFileDownloadManager.tasks,
      ) { queued, direct -> queued to direct }.collect { (tasks, directTasks) ->
        val settings = app.container.settingsDataStore.settingsFlow.first()
        postResultNotifications(tasks, settings.notificationsEnabled)
        val active = tasks.filter { it.status.isActiveWork }
        val activeDirect = directTasks.filter { it.status.isDirectActive }
        if (active.isEmpty() && activeDirect.isEmpty()) {
          stopForeground(STOP_FOREGROUND_REMOVE)
          stopSelf()
          return@collect
        }

        if (settings.notificationsEnabled) {
          val notification = if (active.isNotEmpty()) {
            val primary = active.firstOrNull { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.MERGING }
              ?: active.first()
            buildProgressNotification(primary, active.size)
          } else {
            buildDirectNotification(activeDirect)
          }
          notificationManager.notify(NOTIFICATION_ID_PROGRESS, notification)
        }
      }
    }
  }

  private fun buildDirectNotification(tasks: List<DirectDownloadTask>): Notification {
    val primary = tasks.firstOrNull { it.status == DirectDownloadStatus.DOWNLOADING } ?: tasks.first()
    val details = buildString {
      if (tasks.size > 1) append(getString(R.string.notif_active_extra, tasks.size) + " · ")
      primary.progressFraction?.let { append("${(it * 100).toInt().coerceIn(0, 100)}%") }
    }
    return NotificationCompat.Builder(this, CHANNEL_DOWNLOADS)
      .setSmallIcon(R.drawable.ic_launcher_monochrome)
      .setContentTitle(getString(R.string.notif_downloading_title, primary.fileName))
      .setContentText(details)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(openDownloadsPendingIntent())
      .build()
  }

  private val DirectDownloadStatus.isDirectActive: Boolean
    get() = this == DirectDownloadStatus.QUEUED ||
      this == DirectDownloadStatus.DOWNLOADING ||
      this == DirectDownloadStatus.SAVING

  private fun buildProgressNotification(task: DownloadTaskRecord, activeCount: Int): Notification {
    val title = when (task.status) {
      DownloadStatus.MERGING, DownloadStatus.VERIFYING -> getString(R.string.notif_merging_title, task.title)
      else -> getString(R.string.notif_downloading_title, task.title)
    }

    val details = buildString {
      if (activeCount > 1) {
        append(getString(R.string.notif_active_extra, activeCount) + " · ")
      }
      val pct = task.progressPercent.toInt().coerceIn(0, 100)
      if (pct > 0) append("$pct%")
      val speed = task.speedBytesPerSecond?.let { AndroidFormatters.formatSpeed(this@DownloadForegroundService, it) }
      if (!speed.isNullOrBlank()) {
        if (isNotEmpty()) append(" · ")
        append(speed)
      }
      val eta = task.etaSeconds?.let { Formatters.formatDurationSeconds(it) }
      if (!eta.isNullOrBlank()) {
        if (isNotEmpty()) append(" · ")
        append(getString(R.string.task_eta_estimate, eta))
      }
    }.ifBlank { task.qualityLabel }

    val builder = NotificationCompat.Builder(this, CHANNEL_DOWNLOADS)
      .setSmallIcon(R.drawable.ic_launcher_monochrome)
      .setContentTitle(title)
      .setContentText(details)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(openDownloadsPendingIntent())
      .setStyle(NotificationCompat.BigTextStyle().bigText(details))
      .setProgress(
        100,
        task.progressPercent.toInt().coerceIn(0, 100),
        task.status == DownloadStatus.QUEUED ||
          task.status == DownloadStatus.EXTRACTING ||
          task.status == DownloadStatus.MERGING ||
          task.status == DownloadStatus.VERIFYING ||
          task.progressPercent <= 0f,
      )

    if (task.status == DownloadStatus.PAUSED) {
      builder.addAction(
        0,
        getString(R.string.action_resume),
        serviceActionPendingIntent(ACTION_RESUME, task.id, 101),
      )
    } else if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
      builder.addAction(
        0,
        getString(R.string.action_pause),
        serviceActionPendingIntent(ACTION_PAUSE, task.id, 102),
      )
    }

    builder.addAction(
      0,
      getString(R.string.action_cancel),
      serviceActionPendingIntent(ACTION_CANCEL, task.id, 103),
    )

    return builder.build()
  }

  /**
   * A finished or failed download gets its own notification. Fast share never opens the popup, so
   * without this the shade simply goes quiet and the user has no way back to what they asked for.
   * Each task keeps its own notification id so two finishes do not overwrite each other.
   */
  private fun postResultNotifications(tasks: List<DownloadTaskRecord>, notificationsEnabled: Boolean) {
    tasks.forEach { task ->
      val previous = lastStatuses[task.id]
      lastStatuses[task.id] = task.status
      if (!notificationsEnabled) return@forEach

      when (DownloadResultRules.resultFor(previous, task.status)) {
        DownloadResult.SAVED -> notifySaved(task)
        DownloadResult.FAILED -> notifyFailed(task)
        null -> Unit
      }
    }
  }

  private fun notifySaved(task: DownloadTaskRecord) {
    val size = task.estimatedTotalBytes?.takeIf { it > 0L }?.let {
      AndroidFormatters.formatBytes(this, it)
    } ?: task.downloadedBytes.takeIf { it > 0L }?.let {
      AndroidFormatters.formatBytes(this, it)
    }
    val text = listOfNotNull(task.qualityLabel?.takeIf { it.isNotBlank() }, size)
      .joinToString(" · ")
      .ifBlank { getString(R.string.notif_saved_body) }

    val notification = NotificationCompat.Builder(this, CHANNEL_RESULTS)
      .setSmallIcon(R.drawable.ic_launcher_monochrome)
      .setContentTitle(getString(R.string.notif_completed_title, task.title))
      .setContentText(text)
      .setStyle(NotificationCompat.BigTextStyle().bigText(text))
      .setAutoCancel(true)
      .setContentIntent(openPlayerPendingIntent(task.id))
      .addAction(0, getString(R.string.notif_action_play), openPlayerPendingIntent(task.id))
      .build()
    notificationManager.notify(resultNotificationId(task.id), notification)
  }

  private fun notifyFailed(task: DownloadTaskRecord) {
    val reason = task.lastErrorMessage?.takeIf { it.isNotBlank() }
      ?: getString(R.string.notif_failed_body)
    val notification = NotificationCompat.Builder(this, CHANNEL_RESULTS)
      .setSmallIcon(R.drawable.ic_launcher_monochrome)
      .setContentTitle(getString(R.string.notif_failed_title, task.title))
      .setContentText(reason)
      .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
      .setAutoCancel(true)
      .setContentIntent(openDownloadsPendingIntent())
      .addAction(0, getString(R.string.notif_action_open), openDownloadsPendingIntent())
      .build()
    notificationManager.notify(resultNotificationId(task.id), notification)
  }

  private fun resultNotificationId(taskId: String): Int = RESULT_ID_BASE + (taskId.hashCode() and 0x0FFF)

  private fun openPlayerPendingIntent(taskId: String): PendingIntent {
    val intent = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(MainActivity.EXTRA_OPEN_PLAYER_TASK, taskId)
    }
    return PendingIntent.getActivity(
      this,
      taskId.hashCode(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun openDownloadsPendingIntent(): PendingIntent {
    val intent = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_OPEN_DOWNLOADS, true)
    }
    return PendingIntent.getActivity(
      this,
      1,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun serviceActionPendingIntent(action: String, taskId: String, reqCode: Int): PendingIntent {
    val intent = Intent(this, DownloadForegroundService::class.java).apply {
      this.action = action
      putExtra(EXTRA_TASK_ID, taskId)
    }
    return PendingIntent.getService(
      this,
      reqCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  override fun onDestroy() {
    observerJob?.cancel()
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    const val CHANNEL_DOWNLOADS = "loaders_downloads"
    const val CHANNEL_UPDATES = "loaders_updates"
    const val CHANNEL_RESULTS = "loaders_download_results"
    /** Result notifications live above the progress one so the two never overwrite each other. */
    private const val RESULT_ID_BASE = 2000
    const val NOTIFICATION_ID_PROGRESS = 4001
    const val EXTRA_TASK_ID = "extra_task_id"
    const val EXTRA_OPEN_DOWNLOADS = "extra_open_downloads"

    private const val ACTION_PAUSE = "com.loadz.download.ACTION_PAUSE"
    private const val ACTION_RESUME = "com.loadz.download.ACTION_RESUME"
    private const val ACTION_CANCEL = "com.loadz.download.ACTION_CANCEL"

    /**
     * Starts the progress service.
     *
     * Android 12+ refuses a foreground service started from the background, and the old code hid
     * that in a bare runCatching: the download ran on with no notification and no visible progress.
     * Pass a [diagnosticsLog] to record the refusal instead of losing it.
     */
    fun start(context: Context, diagnosticsLog: DiagnosticsLog? = null) {
      val intent = Intent(context, DownloadForegroundService::class.java)
      try {
        ContextCompat.startForegroundService(context, intent)
      } catch (t: Throwable) {
        diagnosticsLog?.log(
          LogLevel.ERROR,
          "Service",
          "startForegroundService was refused: ${t::class.java.simpleName}: ${t.message}",
        )
      }
    }

    fun ensureNotificationChannels(context: Context) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val downloadsChannel = NotificationChannel(
          CHANNEL_DOWNLOADS,
          context.getString(R.string.notif_channel_downloads_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = context.getString(R.string.notif_channel_downloads_desc)
        }
        val updatesChannel = NotificationChannel(
          CHANNEL_UPDATES,
          context.getString(R.string.notif_channel_updates_name),
          NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
          description = context.getString(R.string.notif_channel_updates_desc)
        }
        val resultsChannel = NotificationChannel(
          CHANNEL_RESULTS,
          context.getString(R.string.notif_channel_results_name),
          NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
          description = context.getString(R.string.notif_channel_results_desc)
        }
        nm.createNotificationChannel(downloadsChannel)
        nm.createNotificationChannel(resultsChannel)
        nm.createNotificationChannel(updatesChannel)
      }
    }
  }
}
