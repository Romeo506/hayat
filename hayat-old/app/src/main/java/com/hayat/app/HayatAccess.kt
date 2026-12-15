package com.hayat.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.graphics.Bitmap
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Optional helper (user must switch it on in Phone Settings > Accessibility).
 * Used ONLY to read the visible text on screen when you ask about your screen,
 * and to lock the phone / press Back / Home on your command.
 */
class HayatAccess : AccessibilityService() {

    companion object {
        @Volatile var instance: HayatAccess? = null

        fun isOn(): Boolean = instance != null

        /** null = service is off. Empty string = nothing readable on screen. */
        fun readScreen(): String? = instance?.dump()

        fun lock(): Boolean {
            if (Build.VERSION.SDK_INT < 28) return false
            return instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) ?: false
        }

        /** Waits for WhatsApp's chat screen and presses its Send button. */
        fun autoSendWhatsApp(onResult: (Boolean) -> Unit) {
            val svc = instance
            if (svc == null) {
                onResult(false)
                return
            }
            svc.sendLoop(0, onResult)
        }

        // ---- Screen control (agent): numbered screen list + tap/type/scroll
        class AgentScreen(val pkg: String, val text: String)

        fun agentSnapshot(): AgentScreen? = instance?.buildSnapshot()
        fun agentClick(id: Int): Boolean = instance?.clickIndex(id) ?: false
        fun agentType(text: String, id: Int?): Boolean = instance?.typeText(text, id) ?: false
        fun agentScroll(down: Boolean): Boolean = instance?.scrollScreen(down) ?: false

        /** Screen par woh button dhoond kar dabata hai jis ke text / description mein yeh alfaaz hon (bina AI ke). */
        fun clickLabel(labels: List<String>): Boolean = instance?.clickByLabel(labels) ?: false

        /** Reels / Shorts ke liye: ungli se uper (agli) ya neeche (pichli) swipe. */
        fun swipe(next: Boolean): Boolean = instance?.swipeGesture(next) ?: false

        /** Screen ki tasveer (Android 11+). Na mile to null. */
        fun screenshot(onResult: (Bitmap?) -> Unit) {
            val svc = instance
            if (svc == null || Build.VERSION.SDK_INT < 30) {
                onResult(null)
                return
            }
            svc.shot(onResult)
        }

        fun back(): Boolean = instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ?: false
        fun home(): Boolean = instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) ?: false
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private val h = Handler(Looper.getMainLooper())

    private fun swipeGesture(next: Boolean): Boolean {
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val a = dm.heightPixels * (if (next) 0.78f else 0.28f)
        val b = dm.heightPixels * (if (next) 0.26f else 0.78f)
        val p = Path().apply { moveTo(x, a); lineTo(x, b) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 260)).build()
        return dispatchGesture(g, null, null)
    }

    @androidx.annotation.RequiresApi(30)
    private fun shot(onResult: (Bitmap?) -> Unit) {
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    var bmp: Bitmap? = null
                    try {
                        val hb = result.hardwareBuffer
                        bmp = Bitmap.wrapHardwareBuffer(hb, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                        hb.close()
                    } catch (_: Exception) {
                    }
                    onResult(bmp)
                }

                override fun onFailure(errorCode: Int) {
                    onResult(null)
                }
            })
        } catch (_: Exception) {
            onResult(null)
        }
    }

    /**
     * Asli app ki screen (HAYAT ki apni screen, status bar ya notification nahi).
     * Pehle sab windows mein se sab se upar wali dusri app, warna active window.
     */
    private fun appRoot(): AccessibilityNodeInfo? {
        try {
            val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.layer }
            for (w in apps) {
                val r = w.root ?: continue
                if (r.packageName?.toString() != packageName) return r
            }
        } catch (_: Exception) {
        }
        return rootInActiveWindow
    }

    private fun sendLoop(tries: Int, onResult: (Boolean) -> Unit) {
        h.postDelayed({
            if (tryClickSend()) onResult(true)
            else if (tries >= 20) onResult(false)
            else sendLoop(tries + 1, onResult)
        }, if (tries == 0) 1500L else 600L)
    }

    private fun clickByLabel(labels: List<String>): Boolean {
        val root = appRoot() ?: return false
        var hit: AccessibilityNodeInfo? = null
        fun walk(n: AccessibilityNodeInfo?, d: Int) {
            if (n == null || hit != null || d > 40) return
            val t = ((n.text?.toString() ?: "") + " " + (n.contentDescription?.toString() ?: "")).trim().lowercase()
            if (t.isNotEmpty() && n.isVisibleToUser && labels.any { t == it || (t.contains(it) && t.length <= it.length + 14) }) {
                hit = n
                return
            }
            for (i in 0 until n.childCount) walk(n.getChild(i), d + 1)
        }
        walk(root, 0)
        val h = hit ?: return false
        return clickNode(h)
    }

    private fun clickNode(n: AccessibilityNodeInfo): Boolean {
        var x: AccessibilityNodeInfo? = n
        var d = 0
        while (x != null && d < 4) {
            if (x.isClickable) return x.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            x = x.parent
            d++
        }
        return false
    }

    private fun findSendByDescription(n: AccessibilityNodeInfo?, depth: Int): Boolean {
        if (n == null || depth > 30) return false
        val d = n.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        if ((d == "send" || d == "send message" || d == "بھیجیں") && n.isEnabled && clickNode(n)) return true
        for (i in 0 until n.childCount) if (findSendByDescription(n.getChild(i), depth + 1)) return true
        return false
    }

    private fun tryClickSend(): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString() ?: ""
        if (!pkg.startsWith("com.whatsapp")) return false
        for (id in listOf("$pkg:id/send", "com.whatsapp:id/send")) {
            val list = root.findAccessibilityNodeInfosByViewId(id) ?: continue
            for (n in list) if (n.isEnabled && clickNode(n)) return true
        }
        return findSendByDescription(root, 0)
    }

    // ------------------------------------------------------------ Screen control (agent)

    private var snapNodes: List<AccessibilityNodeInfo> = emptyList()

    private fun buildSnapshot(): AgentScreen? {
        val root = appRoot() ?: return null
        val pkg = root.packageName?.toString() ?: ""
        val nodes = ArrayList<AccessibilityNodeInfo>()
        val sb = StringBuilder()
        collect(root, nodes, sb, 0)
        snapNodes = nodes
        val text = sb.toString().replace(cardLike, "[hidden]").replace(digitsLike, "[hidden]")
        return AgentScreen(pkg, text)
    }

    private fun collect(n: AccessibilityNodeInfo?, out: ArrayList<AccessibilityNodeInfo>, sb: StringBuilder, depth: Int) {
        if (n == null || out.size >= 80 || depth > 40) return
        if (n.isVisibleToUser && !n.isPassword) {
            val t = n.text?.toString()?.trim().orEmpty()
            val d = n.contentDescription?.toString()?.trim().orEmpty()
            val label = (if (t.isNotEmpty()) t else d).replace("\n", " ").take(60)
            val kind = when {
                n.isEditable -> "input"
                n.isClickable -> "button"
                n.isScrollable -> "scroll"
                else -> "text"
            }
            if (label.isNotEmpty() || n.isEditable) {
                out.add(n)
                sb.append('#').append(out.size - 1).append(' ').append(kind).append(": ").append(label).append('\n')
            }
        }
        for (i in 0 until n.childCount) collect(n.getChild(i), out, sb, depth + 1)
    }

    private fun tapAt(x: Float, y: Float): Boolean {
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 60)).build()
        return dispatchGesture(g, null, null)
    }

    private fun clickIndex(id: Int): Boolean {
        val node = snapNodes.getOrNull(id) ?: return false
        if (clickNode(node)) return true
        val r = Rect()
        node.getBoundsInScreen(r)
        if (r.width() <= 0 || r.height() <= 0) return false
        return tapAt(r.exactCenterX(), r.exactCenterY())
    }

    private fun findEditable(n: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
        if (n == null || depth > 40) return null
        if (n.isEditable && n.isVisibleToUser && !n.isPassword) return n
        for (i in 0 until n.childCount) {
            val f = findEditable(n.getChild(i), depth + 1)
            if (f != null) return f
        }
        return null
    }

    private fun typeText(text: String, id: Int?): Boolean {
        var target: AccessibilityNodeInfo? = id?.let { snapNodes.getOrNull(it) }
        if (target == null || !target.isEditable) target = findEditable(appRoot(), 0)
        if (target == null) return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findScrollable(n: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
        if (n == null || depth > 40) return null
        if (n.isScrollable && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) {
            val f = findScrollable(n.getChild(i), depth + 1)
            if (f != null) return f
        }
        return null
    }

    private fun scrollScreen(down: Boolean): Boolean {
        val sc = findScrollable(appRoot(), 0)
        if (sc != null) {
            val act = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if (sc.performAction(act)) return true
        }
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val from = dm.heightPixels * (if (down) 0.75f else 0.3f)
        val to = dm.heightPixels * (if (down) 0.3f else 0.75f)
        val p = Path().apply { moveTo(x, from); lineTo(x, to) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 350)).build()
        return dispatchGesture(g, null, null)
    }

    // Privacy: lambay number (card, phone), OTP jaise 4+ digits AI ko bhejne se pehle chhupa diye jate hain.
    private val cardLike = Regex("(?:\\d[ -]?){12,19}")
    private val digitsLike = Regex("\\d{4,}")

    private fun dump(): String {
        val root = appRoot() ?: return ""
        val sb = StringBuilder()
        walk(root, sb, 0)
        return sb.toString().trim().take(4000)
            .replace(cardLike, "[hidden]")
            .replace(digitsLike, "[hidden]")
    }

    private fun walk(n: AccessibilityNodeInfo?, sb: StringBuilder, depth: Int) {
        if (n == null || sb.length > 4000 || depth > 40) return
        if (n.isVisibleToUser && !n.isPassword) {
            val t = n.text?.toString()?.trim().orEmpty()
            val d = n.contentDescription?.toString()?.trim().orEmpty()
            val s = if (t.isNotEmpty()) t else d
            if (s.isNotEmpty()) sb.append(s).append('\n')
        }
        for (i in 0 until n.childCount) walk(n.getChild(i), sb, depth + 1)
    }
}
