package com.romeo.hayat

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Build
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReminderItem(val id: Long, val text: String, val at: Long)

/**
 * Reminders: saved in a private SQLite database and scheduled with AlarmManager.
 * When the time comes a notification is shown. Works offline and in Private Local mode.
 * Android may deliver a reminder a little late to save battery (it is not an exact alarm).
 */
object Reminders {

    private const val CHANNEL = "hayat_reminders"
    private const val DEFAULT_TEXT = "Yaad dihani hai"
    private const val MAX_MS = 30L * 24 * 60 * 60 * 1000

    private val units = mapOf(
        "minute" to 60_000L, "minutes" to 60_000L, "min" to 60_000L, "mint" to 60_000L,
        "ghanta" to 3_600_000L, "ghante" to 3_600_000L, "ghanty" to 3_600_000L,
        "hour" to 3_600_000L, "hours" to 3_600_000L, "hr" to 3_600_000L
    )

    /**
     * "10 minute chai peeni hai" -> (600000 ms, "chai peeni hai").
     * Returns null if the text is not in the form <number> <unit> [message], or the delay is over 30 days.
     */
    fun parseDelay(s: String): Pair<Long, String>? {
        val parts = s.trim().split(" ").filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val n = parts[0].toLongOrNull() ?: return null
        val unit = units[parts[1].lowercase()] ?: return null
        if (n <= 0) return null
        val ms = n * unit
        if (ms > MAX_MS) return null
        val text = parts.drop(2).joinToString(" ").ifBlank { DEFAULT_TEXT }
        return Pair(ms, text)
    }

    fun timeLabel(at: Long): String = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(at))

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "hayat_reminders.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, " +
                    "at INTEGER NOT NULL, done INTEGER NOT NULL)"
            )
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }

    @Volatile private var helper: Helper? = null

    private fun db(ctx: Context): SQLiteDatabase {
        val h = helper ?: synchronized(this) {
            helper ?: Helper(ctx.applicationContext).also { helper = it }
        }
        return h.writableDatabase
    }

    private fun pendingIntent(ctx: Context, id: Long, text: String): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).putExtra("id", id).putExtra("text", text)
        return PendingIntent.getBroadcast(
            ctx, id.toInt(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun schedule(ctx: Context, id: Long, at: Long, text: String) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent(ctx, id, text))
    }

    fun add(ctx: Context, at: Long, text: String): Long {
        val app = ctx.applicationContext
        val v = ContentValues().apply {
            put("text", text.trim().take(200))
            put("at", at)
            put("done", 0)
        }
        val id = db(app).insert("reminders", null, v)
        schedule(app, id, at, text.trim().take(200))
        return id
    }

    fun pending(ctx: Context): List<ReminderItem> {
        val out = mutableListOf<ReminderItem>()
        db(ctx).rawQuery("SELECT id, text, at FROM reminders WHERE done=0 ORDER BY at", null).use { c ->
            while (c.moveToNext()) out.add(ReminderItem(c.getLong(0), c.getString(1), c.getLong(2)))
        }
        return out
    }

    fun cancel(ctx: Context, id: Long): Boolean {
        val app = ctx.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(app, id, ""))
        val v = ContentValues().apply { put("done", 1) }
        return db(app).update("reminders", v, "id=? AND done=0", arrayOf(id.toString())) > 0
    }

    fun markDone(ctx: Context, id: Long) {
        val v = ContentValues().apply { put("done", 1) }
        db(ctx).update("reminders", v, "id=?", arrayOf(id.toString()))
    }

    /** After a phone restart Android forgets alarms: schedule them again, and report any that were missed. */
    fun rescheduleAll(ctx: Context) {
        val now = System.currentTimeMillis()
        for (r in pending(ctx)) {
            if (r.at > now) {
                schedule(ctx, r.id, r.at, r.text)
            } else {
                notify(ctx, r.id.toInt(), "(chhoota hua) " + r.text)
                markDone(ctx, r.id)
            }
        }
    }

    fun notify(ctx: Context, id: Int, text: String) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "HAYAT reminders", NotificationManager.IMPORTANCE_HIGH)
                )
            }
            val open = PendingIntent.getActivity(
                ctx, 0,
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("HAYAT yaad dilati hai")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(open)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(id, n)
        } catch (e: Exception) {
            // Notification permission denied or notifications blocked.
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", -1L)
        val text = intent.getStringExtra("text") ?: "Yaad dihani hai"
        Reminders.notify(context, if (id >= 0) id.toInt() else 0, text)
        if (id >= 0) {
            try { Reminders.markDone(context, id) } catch (e: Exception) { /* ignore */ }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            try { Reminders.rescheduleAll(context) } catch (e: Exception) { /* ignore */ }
        }
    }
}
