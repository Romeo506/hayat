package com.hayat.remote.receiver

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.view.KeyEvent
import android.view.View
import com.hayat.remote.core.Ack
import com.hayat.remote.core.AckStatus
import com.hayat.remote.core.CommandMsg
import com.hayat.remote.core.Commands
import com.hayat.remote.core.Protocol
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Real key injection, only possible when the TV box is rooted (su present). */
object ShellInput {
    fun probe(): Boolean = try {
        val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
        if (!p.waitFor(5, TimeUnit.SECONDS)) {
            p.destroy()
            false
        } else {
            p.exitValue() == 0 && p.inputStream.bufferedReader().readText().contains("uid=0")
        }
    } catch (e: Exception) {
        false
    }

    fun key(code: Int): Boolean = try {
        val p = ProcessBuilder("su", "-c", "input keyevent $code").redirectErrorStream(true).start()
        if (!p.waitFor(3, TimeUnit.SECONDS)) {
            p.destroy()
            false
        } else {
            p.exitValue() == 0
        }
    } catch (e: Exception) {
        false
    }
}

/**
 * Executes remote commands on the TV box and answers honestly: EXECUTED only when Android
 * accepted the action, UNSUPPORTED with the exact missing requirement, FAILED when the action
 * was tried and did not work.
 */
class CommandExecutor(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Volatile private var root: Boolean? = null

    init {
        thread(isDaemon = true, name = "hayat-root-probe") { root = ShellInput.probe() }
    }

    private fun ok(c: CommandMsg, detail: String) = Ack(c.id, AckStatus.EXECUTED, detail)
    private fun fail(c: CommandMsg, detail: String) = Ack(c.id, AckStatus.FAILED, detail)
    private fun unsupported(c: CommandMsg, detail: String) = Ack(c.id, AckStatus.UNSUPPORTED, detail)
    private fun needA11y(c: CommandMsg) = unsupported(c, A11Y_OFF)
    private fun svc() = HayatAccessibilityService.instance

    fun execute(c: CommandMsg): Ack = when (c.cmd) {
        Commands.PING -> ok(c, "pong")
        Commands.CAPS -> ok(c, capabilities())
        Commands.STATE -> state(c)
        Commands.UP -> dpad(c, KeyEvent.KEYCODE_DPAD_UP, View.FOCUS_UP)
        Commands.DOWN -> dpad(c, KeyEvent.KEYCODE_DPAD_DOWN, View.FOCUS_DOWN)
        Commands.LEFT -> dpad(c, KeyEvent.KEYCODE_DPAD_LEFT, View.FOCUS_LEFT)
        Commands.RIGHT -> dpad(c, KeyEvent.KEYCODE_DPAD_RIGHT, View.FOCUS_RIGHT)
        Commands.OK -> select(c)
        Commands.BACK -> global(c, AccessibilityService.GLOBAL_ACTION_BACK, KeyEvent.KEYCODE_BACK)
        Commands.HOME -> global(c, AccessibilityService.GLOBAL_ACTION_HOME, KeyEvent.KEYCODE_HOME)
        Commands.RECENTS -> global(c, AccessibilityService.GLOBAL_ACTION_RECENTS, KeyEvent.KEYCODE_APP_SWITCH)
        Commands.POWER -> power(c)
        Commands.MENU -> rootKey(c, KeyEvent.KEYCODE_MENU, "Menu")
        Commands.ENTER -> rootKey(c, KeyEvent.KEYCODE_ENTER, "Enter")
        Commands.VOL_UP -> volume(c, AudioManager.ADJUST_RAISE)
        Commands.VOL_DOWN -> volume(c, AudioManager.ADJUST_LOWER)
        Commands.MUTE -> volume(c, AudioManager.ADJUST_TOGGLE_MUTE)
        Commands.PLAY -> media(c, KeyEvent.KEYCODE_MEDIA_PLAY)
        Commands.PAUSE -> media(c, KeyEvent.KEYCODE_MEDIA_PAUSE)
        Commands.PLAY_PAUSE -> media(c, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        Commands.STOP -> media(c, KeyEvent.KEYCODE_MEDIA_STOP)
        Commands.NEXT -> media(c, KeyEvent.KEYCODE_MEDIA_NEXT)
        Commands.PREV -> media(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        Commands.REWIND -> media(c, KeyEvent.KEYCODE_MEDIA_REWIND)
        Commands.FORWARD -> media(c, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
        Commands.APPS -> apps(c)
        Commands.LAUNCH -> launch(c)
        Commands.SEARCH -> search(c)
        Commands.TEXT -> text(c)
        Commands.MOUSE_MODE -> mouseMode(c)
        Commands.MOUSE_MOVE -> mouseMove(c)
        Commands.CLICK -> click(c, false)
        Commands.LONG_CLICK -> click(c, true)
        Commands.SCROLL -> scroll(c)
        else -> unsupported(c, "${c.cmd} is not a known command (protocol ${Protocol.VERSION})")
    }

    private fun capabilities(): String {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        return JSONObject()
            .put("sdk", Build.VERSION.SDK_INT)
            .put("model", Build.MODEL)
            .put("protocol", Protocol.VERSION)
            .put("accessibility", svc() != null)
            .put("rootShell", root?.toString() ?: "checking")
            .put("volume", "$cur/$max")
            .put("hdmiCec", "not available to apps")
            .toString()
    }

    /** Cheap status the phone polls: is accessibility on, and is a TV text field focused? */
    private fun state(c: CommandMsg): Ack {
        val o = JSONObject()
        val s = svc()
        if (s == null) {
            o.put("a11y", false).put("editing", false).put("text", "")
        } else {
            val (editing, text) = s.editState()
            o.put("a11y", true).put("editing", editing).put("text", text)
        }
        return ok(c, o.toString())
    }

    private fun dpad(c: CommandMsg, keyCode: Int, direction: Int): Ack {
        if (root == true && ShellInput.key(keyCode)) return ok(c, "Key sent through root shell")
        val s = svc() ?: return needA11y(c)
        return if (s.focusMove(direction)) {
            ok(c, "Focus moved")
        } else {
            fail(c, "Nothing focusable in that direction, or this screen has no focus navigation. Use the Touchpad tab here.")
        }
    }

    private fun select(c: CommandMsg): Ack {
        if (root == true && ShellInput.key(KeyEvent.KEYCODE_DPAD_CENTER)) return ok(c, "Key sent through root shell")
        val s = svc() ?: return needA11y(c)
        return if (s.clickFocused()) ok(c, "Clicked the focused item") else fail(c, "No focused item to click. Move focus first, or use the Touchpad tab.")
    }

    private fun global(c: CommandMsg, action: Int, keyCode: Int): Ack {
        val s = svc()
        if (s != null) return if (s.performGlobalAction(action)) ok(c, "Done") else fail(c, "Android refused the action")
        if (root == true && ShellInput.key(keyCode)) return ok(c, "Key sent through root shell")
        return needA11y(c)
    }

    private fun power(c: CommandMsg): Ack {
        val s = svc() ?: return needA11y(c)
        return if (s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)) {
            ok(c, "Power menu opened on the TV box (this is the box's menu, not the LCD's power)")
        } else {
            fail(c, "Android refused to open the power menu")
        }
    }

    private fun rootKey(c: CommandMsg, keyCode: Int, name: String): Ack =
        if (root == true && ShellInput.key(keyCode)) {
            ok(c, "Key sent through root shell")
        } else {
            unsupported(c, "$name needs root access on the TV box. Android does not let normal apps send this key.")
        }

    private fun volume(c: CommandMsg, adjust: Int): Ack {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, adjust, AudioManager.FLAG_SHOW_UI)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val muted = audio.isStreamMute(AudioManager.STREAM_MUSIC)
        return ok(c, "Volume $cur/$max" + if (muted) " (muted)" else "")
    }

    private fun media(c: CommandMsg, code: Int): Ack {
        val playing = audio.isMusicActive
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return ok(c, "Media key sent (audio was ${if (playing) "playing" else "not playing"}). Players that ignore media keys will not react.")
    }

    private fun apps(c: CommandMsg): Ack {
        val pm = app.packageManager
        val found = LinkedHashMap<String, String>()
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (info in pm.queryIntentActivities(intent, 0)) {
                val pkg = info.activityInfo.packageName
                if (!found.containsKey(pkg)) found[pkg] = info.loadLabel(pm).toString()
            }
        }
        val arr = JSONArray()
        found.entries.sortedBy { it.value.lowercase() }.take(250).forEach {
            arr.put(JSONObject().put("n", it.value).put("p", it.key))
        }
        return ok(c, arr.toString())
    }

    private fun launch(c: CommandMsg): Ack {
        val pkg = c.args.optString("pkg", "")
        if (pkg.isBlank()) return fail(c, "No app given")
        val pm = app.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg)
            ?: pm.getLaunchIntentForPackage(pkg)
            ?: return fail(c, "That app has no launchable screen")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            app.startActivity(intent)
            ok(c, "Launch requested for $pkg")
        } catch (e: Exception) {
            fail(c, e.message ?: "Could not start the app")
        }
    }

    /** Opens a YouTube (or web) search page on the box. Picking a result still needs a tap. */
    private fun search(c: CommandMsg): Ack {
        val q = c.args.optString("q", "").trim()
        if (q.isEmpty()) return fail(c, "Nothing to search for")
        val target = c.args.optString("target", "youtube")
        val enc = URLEncoder.encode(q, "UTF-8")
        val web = target == "web"
        val url = if (web) "https://www.google.com/search?q=$enc" else "https://www.youtube.com/results?search_query=$enc"
        val packages: List<String?> = if (web) {
            listOf(null)
        } else {
            listOf("com.google.android.youtube.tv", "com.liskovsoft.smarttubetv", "com.google.android.youtube", null)
        }
        for (pkg in packages) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pkg != null) intent.setPackage(pkg)
            try {
                app.startActivity(intent)
                return ok(c, "Opened ${if (web) "web" else "YouTube"} search for \"$q\" in ${pkg ?: "the default app"}. Choose a result on the TV.")
            } catch (e: Exception) {
                // try the next app
            }
        }
        return fail(c, "No app on the TV box could open the search page")
    }

    private fun text(c: CommandMsg): Ack {
        val s = svc() ?: return needA11y(c)
        val t = c.args.optString("text", "")
        return if (s.typeText(t)) {
            ok(c, "Text set in the focused field")
        } else {
            fail(c, "No focused text field on the TV. Open a search box and click it first.")
        }
    }

    private fun mouseMode(c: CommandMsg): Ack {
        val s = svc() ?: return needA11y(c)
        return if (c.args.optBoolean("on", false)) {
            s.showCursor()
            ok(c, "Cursor shown")
        } else {
            s.hideCursor()
            ok(c, "Cursor hidden")
        }
    }

    private fun mouseMove(c: CommandMsg): Ack {
        val s = svc() ?: return needA11y(c)
        s.moveCursor(c.args.optDouble("dx", 0.0).toFloat(), c.args.optDouble("dy", 0.0).toFloat())
        return ok(c, "")
    }

    private fun click(c: CommandMsg, long: Boolean): Ack {
        val s = svc() ?: return needA11y(c)
        return if (s.tapCursor(long)) ok(c, if (long) "Long press done" else "Click done") else fail(c, "Android did not accept the tap")
    }

    private fun scroll(c: CommandMsg): Ack {
        val s = svc() ?: return needA11y(c)
        return if (s.scroll(c.args.optDouble("dy", 0.0).toFloat())) ok(c, "Scrolled") else fail(c, "Scroll was not accepted here")
    }

    companion object {
        const val A11Y_OFF =
            "Accessibility service is off on the TV box. On the TV: Settings > Accessibility > HAYAT Receiver > turn On."
    }
}
