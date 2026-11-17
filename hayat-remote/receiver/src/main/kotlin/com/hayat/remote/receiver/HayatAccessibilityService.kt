package com.hayat.remote.receiver

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Mouse-pointer overlay drawn above every app. */
private class CursorView(context: Context) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(91, 140, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    override fun onDraw(canvas: Canvas) {
        canvas.scale(1.4f, 1.4f)
        val p = Path()
        p.moveTo(0f, 0f)
        p.lineTo(0f, 34f)
        p.lineTo(10f, 26f)
        p.lineTo(17f, 40f)
        p.lineTo(23f, 37f)
        p.lineTo(16f, 24f)
        p.lineTo(28f, 24f)
        p.close()
        canvas.drawPath(p, fill)
        canvas.drawPath(p, edge)
    }
}

/**
 * The only way a normal (non-system) app can act on other apps without root: Back/Home/Recents,
 * gestures (tap, long press, swipe), focus navigation, text entry and a cursor overlay.
 * Every method returns whether Android accepted the action; callers report that honestly.
 */
class HayatAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: HayatAccessibilityService? = null
    }

    private val main = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var cursor: CursorView? = null
    private var params: WindowManager.LayoutParams? = null

    @Volatile private var cx = 0f
    @Volatile private var cy = 0f
    @Volatile private var screenW = 1920
    @Volatile private var screenH = 1080

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealMetrics(dm)
        if (dm.widthPixels > 0 && dm.heightPixels > 0) {
            screenW = dm.widthPixels
            screenH = dm.heightPixels
        }
        cx = screenW / 2f
        cy = screenH / 2f
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        hideCursor()
        return super.onUnbind(intent)
    }

    // ---- mouse cursor -------------------------------------------------------------------

    fun showCursor() {
        main.post {
            if (cursor == null) {
                val v = CursorView(this)
                val lp = WindowManager.LayoutParams(
                    64,
                    64,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                )
                lp.gravity = Gravity.TOP or Gravity.START
                lp.x = cx.toInt()
                lp.y = cy.toInt()
                try {
                    wm?.addView(v, lp)
                    cursor = v
                    params = lp
                } catch (e: Exception) {
                    cursor = null
                    params = null
                }
            }
        }
    }

    fun hideCursor() {
        main.post {
            val v = cursor
            if (v != null) {
                try {
                    wm?.removeView(v)
                } catch (e: Exception) {
                    // already gone
                }
            }
            cursor = null
            params = null
        }
    }

    fun moveCursor(dx: Float, dy: Float) {
        cx = (cx + dx).coerceIn(0f, (screenW - 1).toFloat())
        cy = (cy + dy).coerceIn(0f, (screenH - 1).toFloat())
        main.post {
            val lp = params
            val v = cursor
            if (lp != null && v != null) {
                lp.x = cx.toInt()
                lp.y = cy.toInt()
                try {
                    wm?.updateViewLayout(v, lp)
                } catch (e: Exception) {
                    // view detached
                }
            }
        }
    }

    // ---- gestures -----------------------------------------------------------------------

    private fun gesture(path: Path, durationMs: Long): Boolean {
        val latch = CountDownLatch(1)
        var done = false
        main.post {
            val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
            val g = GestureDescription.Builder().addStroke(stroke).build()
            val accepted = dispatchGesture(
                g,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        done = true
                        latch.countDown()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        latch.countDown()
                    }
                },
                null,
            )
            if (!accepted) latch.countDown()
        }
        latch.await(3, TimeUnit.SECONDS)
        return done
    }

    fun tapCursor(longPress: Boolean): Boolean {
        val p = Path()
        p.moveTo(cx, cy)
        return gesture(p, if (longPress) 700L else 60L)
    }

    /** Positive dy swipes the finger down the screen, negative up (like a phone). */
    fun scroll(dy: Float): Boolean {
        val delta = dy * 3f
        if (kotlin.math.abs(delta) < 10f) return false
        val endY = (cy + delta).coerceIn(0f, (screenH - 1).toFloat())
        val p = Path()
        p.moveTo(cx, cy)
        p.lineTo(cx, endY)
        return gesture(p, 220L)
    }

    // ---- focus navigation and typing ----------------------------------------------------

    private fun find(node: AccessibilityNodeInfo, pred: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (pred(node)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = find(child, pred)
            if (hit != null) return hit
        }
        return null
    }

    private fun focusedNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)

    /** direction is one of View.FOCUS_UP / DOWN / LEFT / RIGHT. */
    fun focusMove(direction: Int): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = focusedNode(root)
        if (focused == null) {
            val first = find(root) { it.isFocusable && it.isVisibleToUser } ?: return false
            return first.performAction(AccessibilityNodeInfo.ACTION_FOCUS) ||
                first.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
        }
        val target = focused.focusSearch(direction) ?: return false
        return target.performAction(AccessibilityNodeInfo.ACTION_FOCUS) ||
            target.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
    }

    fun clickFocused(): Boolean {
        val root = rootInActiveWindow ?: return false
        var node: AccessibilityNodeInfo? = focusedNode(root)
        while (node != null) {
            if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            node = node.parent
        }
        return false
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: find(root) { it.isEditable && it.isFocused }
            ?: return false
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
