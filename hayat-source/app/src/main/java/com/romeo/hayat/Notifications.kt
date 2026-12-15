package com.romeo.hayat

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat

/**
 * The last few notifications seen while notification access is on.
 * Kept only in memory (never written to disk, never sent to any cloud service).
 */
object NotificationLog {
    private const val MAX = 30
    private val items = ArrayDeque<String>()

    @Synchronized
    fun add(line: String) {
        items.addFirst(line)
        while (items.size > MAX) items.removeLast()
    }

    @Synchronized
    fun recent(n: Int): List<String> = items.take(n)

    @Synchronized
    fun clear() {
        items.clear()
    }
}

/** WhatsApp auto reply with a fixed message, only for contacts the user switched on. */
object AutoReply {
    private const val GAP = 10 * 60 * 1000L
    private val last = HashMap<String, Long>()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("hayat_autoreply", Context.MODE_PRIVATE)

    fun handle(ctx: Context, t: String, l: String): String? {
        if (l == "auto reply list") {
            val all = prefs(ctx).all
            if (all.isEmpty()) return "Auto reply kisi ke liye on nahi."
            return "Auto reply on hai:\n" + all.entries.joinToString("\n") { "- ${it.key}: ${it.value}" }
        }
        if (l == "auto reply off") {
            prefs(ctx).edit().clear().apply()
            return "Sab auto reply band kar diye."
        }
        if (l.startsWith("auto reply off ")) {
            val name = l.substring(15).trim()
            if (!prefs(ctx).contains(name)) return "'$name' ke liye auto reply on nahi tha."
            prefs(ctx).edit().remove(name).apply()
            return "$name ka auto reply band."
        }
        if (l.startsWith("auto reply on ")) {
            val rest = t.substring(14)
            val name = rest.substringBefore(":").trim().lowercase()
            val msg = rest.substringAfter(":", "").trim()
            if (name.isEmpty() || msg.isEmpty())
                return "Aise likhein: auto reply on Ali: main abhi busy hoon"
            prefs(ctx).edit().putString(name, msg).apply()
            val access = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
            return "$name ke liye auto reply on." +
                if (access) "" else " Pehle notification access dein: notifications settings"
        }
        return null
    }

    fun onNotification(ctx: Context, sbn: StatusBarNotification) {
        if (sbn.packageName != "com.whatsapp" && sbn.packageName != "com.whatsapp.w4b") return
        val n = sbn.notification
        if (n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)) return
        val name = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()?.lowercase() ?: return
        val msg = prefs(ctx).getString(name, null) ?: return
        val now = System.currentTimeMillis()
        if (now - (last[name] ?: 0L) < GAP) return
        val action = n.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() } ?: return
        val inputs = action.remoteInputs ?: return
        val data = Bundle()
        inputs.forEach { data.putCharSequence(it.resultKey, msg) }
        val intent = Intent()
        RemoteInput.addResultsToIntent(inputs, intent, data)
        action.actionIntent.send(ctx, 0, intent)
        last[name] = now
    }
}

/** Needs the user to switch it on in Android settings (notifications settings command opens them). */
class HayatNotificationService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            if (sbn.packageName == packageName) return
            AutoReply.onNotification(this, sbn)
            val extras = sbn.notification.extras
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            if (title.isBlank() && text.isBlank()) return
            val label = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
            } catch (e: Exception) {
                sbn.packageName
            }
            val body = if (text.isBlank()) title else "$title - $text"
            NotificationLog.add("$label: $body".take(200))
        } catch (e: Exception) {
            // Ignore notifications we cannot read.
        }
    }
}
