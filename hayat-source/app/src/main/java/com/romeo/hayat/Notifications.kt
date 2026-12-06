package com.romeo.hayat

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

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

/** Needs the user to switch it on in Android settings (notifications settings command opens them). */
class HayatNotificationService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            if (sbn.packageName == packageName) return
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
