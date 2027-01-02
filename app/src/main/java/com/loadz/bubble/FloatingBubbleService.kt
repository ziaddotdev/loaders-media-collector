package com.loadz.bubble

import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.loadz.ExternalShareActivity
import com.loadz.MainActivity
import com.loadz.R

/**
 * The floating ball: a small circle that sits over other apps and starts a download from whatever
 * link is on the clipboard.
 *
 * It is opt-in and it only exists while the user has granted "display over other apps", because that
 * is the permission the system requires to draw over another app. When it is not granted nothing is
 * started and the app falls back to its notifications, which is how every download already reports.
 */
class FloatingBubbleService : Service() {

  private var windowManager: WindowManager? = null
  private var bubble: View? = null
  private var panel: View? = null
  private var params: WindowManager.LayoutParams? = null
  private var expanded = false

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    if (!canDrawOverOtherApps(this)) {
      stopSelf()
      return
    }
    windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    showBubble()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (!canDrawOverOtherApps(this)) {
      stopSelf()
      return START_NOT_STICKY
    }
    return START_STICKY
  }

  override fun onDestroy() {
    removePanel()
    bubble?.let { view -> runCatching { windowManager?.removeView(view) } }
    bubble = null
    super.onDestroy()
  }

  private fun showBubble() {
    val manager = windowManager ?: return
    val size = (56 * resources.displayMetrics.density).toInt()
    val circle = GradientDrawable().apply {
      shape = GradientDrawable.OVAL
      setColor(Color.parseColor("#111318"))
      setStroke((2 * resources.displayMetrics.density).toInt(), Color.parseColor("#F5C518"))
    }
    val icon = ImageView(this).apply {
      setImageResource(R.drawable.ic_loaders_symbol)
      setColorFilter(Color.WHITE)
      layoutParams = FrameLayout.LayoutParams(
        (size * 0.55f).toInt(),
        (size * 0.55f).toInt(),
        Gravity.CENTER,
      )
    }
    val root = FrameLayout(this).apply {
      background = circle
      contentDescription = getString(R.string.bubble_content_description)
      addView(icon)
      setOnTouchListener(DragTouchListener())
      setOnClickListener { togglePanel() }
    }
    val layoutParams = WindowManager.LayoutParams(
      size,
      size,
      overlayWindowType(),
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
      android.graphics.PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = resources.displayMetrics.widthPixels - size - (12 * resources.displayMetrics.density).toInt()
      y = (resources.displayMetrics.heightPixels * 0.35f).toInt()
    }
    runCatching { manager.addView(root, layoutParams) }
      .onSuccess {
        bubble = root
        params = layoutParams
      }
  }

  private fun togglePanel() {
    if (expanded) {
      removePanel()
      return
    }
    val manager = windowManager ?: return
    val density = resources.displayMetrics.density
    val card = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      background = GradientDrawable().apply {
        cornerRadius = 18 * density
        setColor(Color.parseColor("#1B1D22"))
        setStroke(density.toInt(), Color.parseColor("#3A3D44"))
      }
      setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (10 * density).toInt())
      addView(panelButton(getString(R.string.bubble_paste_download)) { downloadFromClipboard() })
      addView(panelButton(getString(R.string.bubble_open_app)) { openApp() })
    }
    val layoutParams = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      overlayWindowType(),
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
      android.graphics.PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      val bubbleParams = params
      x = ((bubbleParams?.x ?: 0) - (150 * density).toInt()).coerceAtLeast(0)
      y = bubbleParams?.y ?: 0
    }
    runCatching { manager.addView(card, layoutParams) }.onSuccess {
      panel = card
      expanded = true
    }
  }

  private fun panelButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
    text = label
    setTextColor(Color.WHITE)
    textSize = 15f
    setPadding(0, (10 * resources.displayMetrics.density).toInt(), 0, (10 * resources.displayMetrics.density).toInt())
    setOnClickListener {
      removePanel()
      onClick()
    }
  }

  private fun removePanel() {
    panel?.let { view -> runCatching { windowManager?.removeView(view) } }
    panel = null
    expanded = false
  }

  /** Reads the clipboard and hands the link to the same share path a share sheet would use. */
  private fun downloadFromClipboard() {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim()
    if (text.isNullOrBlank() || !text.startsWith("http", ignoreCase = true)) {
      openApp()
      return
    }
    val intent = Intent(this, ExternalShareActivity::class.java).apply {
      action = Intent.ACTION_SEND
      type = "text/plain"
      putExtra(Intent.EXTRA_TEXT, text)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { startActivity(intent) }.onFailure { openApp() }
  }

  private fun openApp() {
    val intent = Intent(this, MainActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
    runCatching { startActivity(intent) }
  }

  private fun overlayWindowType(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
      @Suppress("DEPRECATION")
      WindowManager.LayoutParams.TYPE_PHONE
    }

  /** Drags the ball around and snaps it to whichever side it was let go nearest. */
  private inner class DragTouchListener : View.OnTouchListener {
    private var startX = 0
    private var startY = 0
    private var touchX = 0f
    private var touchY = 0f
    private var dragged = false

    override fun onTouch(view: View, event: MotionEvent): Boolean {
      val layoutParams = params ?: return false
      val manager = windowManager ?: return false
      when (event.action) {
        MotionEvent.ACTION_DOWN -> {
          startX = layoutParams.x
          startY = layoutParams.y
          touchX = event.rawX
          touchY = event.rawY
          dragged = false
          return false
        }

        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - touchX).toInt()
          val dy = (event.rawY - touchY).toInt()
          if (!dragged && (kotlin.math.abs(dx) > 12 || kotlin.math.abs(dy) > 12)) dragged = true
          if (dragged) {
            layoutParams.x = startX + dx
            layoutParams.y = startY + dy
            runCatching { manager.updateViewLayout(view, layoutParams) }
          }
          return dragged
        }

        MotionEvent.ACTION_UP -> {
          if (dragged) {
            val screenWidth = resources.displayMetrics.widthPixels
            val size = layoutParams.width
            layoutParams.x = if (layoutParams.x + size / 2 < screenWidth / 2) {
              (8 * resources.displayMetrics.density).toInt()
            } else {
              screenWidth - size - (8 * resources.displayMetrics.density).toInt()
            }
            runCatching { manager.updateViewLayout(view, layoutParams) }
          }
          return dragged
        }
      }
      return false
    }
  }

  companion object {
    fun canDrawOverOtherApps(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun start(context: Context) {
      if (!canDrawOverOtherApps(context)) return
      runCatching { context.startService(Intent(context, FloatingBubbleService::class.java)) }
    }

    fun stop(context: Context) {
      runCatching { context.stopService(Intent(context, FloatingBubbleService::class.java)) }
    }
  }
}
