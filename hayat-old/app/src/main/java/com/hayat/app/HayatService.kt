package com.hayat.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Keeps HAYAT alive in the background until you press Stop in the notification.
 * Shows a floating mic button over other apps (if "Display over other apps" is allowed).
 */
class HayatService : Service() {

    companion object {
        const val ACTION_STOP = "com.hayat.app.STOP"
        const val ACTION_TALK = "com.hayat.app.TALK"
        const val ACTION_SCREEN = "com.hayat.app.SCREEN"
        private const val CHANNEL = "hayat_bg"
        private const val NOTIF_ID = 7

        fun start(c: android.content.Context) {
            androidx.core.content.ContextCompat.startForegroundService(
                c, Intent(c, HayatService::class.java)
            )
        }

        fun stop(c: android.content.Context) {
            c.stopService(Intent(c, HayatService::class.java))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var scope: CoroutineScope? = null
    private var wm: WindowManager? = null
    private var root: LinearLayout? = null
    private var circle: TextView? = null
    private var captionView: TextView? = null
    private var trashView: TextView? = null
    private var foregroundStarted = false
    private val hideCaption = Runnable { captionView?.visibility = View.GONE }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Brain.init(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        if (!foregroundStarted) {
            if (!startAsForeground()) {
                stopSelf()
                return START_NOT_STICKY
            }
            foregroundStarted = true
            Brain.serviceOn = true
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            addBubble()
            observe()
            if (Store.wake(this)) Brain.startWake()
        }
        when (action) {
            ACTION_TALK -> if (!Brain.toggleListening()) openApp(true)
            ACTION_SCREEN -> Brain.send("Meri screen par kya hai? Mukhtasar batao.")
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
        true
    } catch (e: Exception) {
        Brain.addSystem("Background service shuru nahi ho saki: ${e.javaClass.simpleName}")
        false
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "HAYAT background", NotificationManager.IMPORTANCE_LOW)
            )
        }
        fun svc(action: String, code: Int): PendingIntent = PendingIntent.getService(
            this, code, Intent(this, HayatService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("HAYAT chal rahi hai")
            .setContentText("\"Hayat\" bol kar bulayein. Band karne ke liye ⏹ Stop dabayein")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "🎤 Bolo", svc(ACTION_TALK, 1))
            .addAction(0, "👁 Screen", svc(ACTION_SCREEN, 2))
            .addAction(0, "⏹ Stop", svc(ACTION_STOP, 3))
            .build()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun openApp(needMic: Boolean) {
        Brain.needMic = needMic
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        } catch (_: Exception) {
            Brain.addSystem("Mic permission ke liye HAYAT app kholein.")
        }
    }

    private fun addBubble() {
        if (!Settings.canDrawOverlays(this)) return
        val manager = getSystemService(WINDOW_SERVICE) as WindowManager

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val c = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 22f
            setTextColor(Color.WHITE)
        }
        val cap = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            visibility = View.GONE
            maxWidth = dp(240)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(0xE6151030.toInt())
                cornerRadius = dp(14).toFloat()
            }
        }
        col.addView(c, LinearLayout.LayoutParams(dp(56), dp(56)))
        col.addView(
            cap,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        )

        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(240)
        }

        val trash = TextView(this).apply {
            text = "✕"
            textSize = 26f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xE6EF4444.toInt())
            }
        }
        val tlp = WindowManager.LayoutParams(
            dp(72), dp(72), type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(70)
        }
        trashView = trash
        var trashOn = false
        fun showTrash() {
            if (!trashOn) {
                try { manager.addView(trash, tlp); trashOn = true } catch (_: Exception) {}
            }
        }
        fun hideTrash() {
            if (trashOn) {
                try { manager.removeView(trash) } catch (_: Exception) {}
                trashOn = false
            }
        }
        var near = false

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        var downTime = 0L
        c.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = lp.x; startY = lp.y
                    moved = false
                    downTime = e.eventTime
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > dp(10) || abs(dy) > dp(10)) moved = true
                    if (moved) {
                        lp.x = startX + dx.toInt()
                        lp.y = startY + dy.toInt()
                        try { manager.updateViewLayout(col, lp) } catch (_: Exception) {}
                        showTrash()
                        val dm = resources.displayMetrics
                        val bx = lp.x + dp(28)
                        val by = lp.y + dp(28)
                        val tx = dm.widthPixels / 2
                        val ty = dm.heightPixels - dp(70) - dp(36)
                        // Neeche ke 20% hisse mein chhodne se bhi band ho jata hai (✕ na dikhe tab bhi)
                        near = hypot((bx - tx).toFloat(), (by - ty).toFloat()) < dp(110) || by > dm.heightPixels * 0.8f
                        trash.scaleX = if (near) 1.35f else 1f
                        trash.scaleY = if (near) 1.35f else 1f
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    hideTrash()
                    if (moved && near) {
                        near = false
                        shutdown()
                        return@setOnTouchListener true
                    }
                    if (!moved) {
                        if (e.eventTime - downTime > 600) Brain.stopAll() else onBubbleTap()
                    }
                    true
                }
                else -> false
            }
        }

        try {
            manager.addView(col, lp)
        } catch (e: Exception) {
            return
        }
        wm = manager
        root = col
        circle = c
        captionView = cap
        updateBubble(Brain.orbState)
        col.visibility = if (Brain.uiVisible) View.GONE else View.VISIBLE
    }

    private fun onBubbleTap() {
        if (!Brain.toggleListening()) {
            Brain.addSystem("Mic permission chahiye. HAYAT app mein Control page par Microphone on karein.")
            openApp(true)
        }
    }

    private fun observe() {
        val s = scope ?: return
        s.launch { snapshotFlow { Brain.orbState }.collect { updateBubble(it) } }
        s.launch { snapshotFlow { Brain.caption }.collect { showCaption(it) } }
        s.launch {
            snapshotFlow { Brain.uiVisible }.collect {
                root?.visibility = if (it) View.GONE else View.VISIBLE
            }
        }
    }

    private fun updateBubble(state: Int) {
        val v = circle ?: return
        val (colors, label) = when (state) {
            1 -> intArrayOf(0xFFEF4444.toInt(), 0xFFF97316.toInt()) to "■"
            2 -> intArrayOf(0xFFF59E0B.toInt(), 0xFFFDE047.toInt()) to "…"
            3 -> intArrayOf(0xFF22D3EE.toInt(), 0xFF7C3AED.toInt()) to "🔊"
            else -> intArrayOf(0xFFD946EF.toInt(), 0xFF22D3EE.toInt()) to "🎤"
        }
        v.text = label
        v.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            shape = GradientDrawable.OVAL
        }
    }

    private fun showCaption(t: String) {
        val v = captionView ?: return
        handler.removeCallbacks(hideCaption)
        if (t.isBlank()) {
            v.visibility = View.GONE
            return
        }
        v.text = if (t.length > 220) t.take(220) + "…" else t
        v.visibility = View.VISIBLE
        handler.postDelayed(hideCaption, 8000)
    }

    private fun teardown() {
        handler.removeCallbacksAndMessages(null)
        scope?.cancel()
        scope = null
        Brain.stopWake()
        root?.let {
            try { wm?.removeView(it) } catch (_: Exception) {}
        }
        trashView?.let {
            try { wm?.removeView(it) } catch (_: Exception) {}
        }
        trashView = null
        root = null
        circle = null
        captionView = null
        Brain.serviceOn = false
    }

    private fun shutdown() {
        Brain.stopAll()
        teardown()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }
}
