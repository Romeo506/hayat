package com.romeo.hayat

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import java.util.Calendar

data class EarningItem(val id: Long, val amount: Double, val note: String, val paid: Boolean)

/** Personal earnings tracker. Stored only in a private SQLite database on the phone. */
object Earnings {

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "hayat_earnings.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE earnings (id INTEGER PRIMARY KEY AUTOINCREMENT, amount REAL NOT NULL, " +
                    "note TEXT NOT NULL, paid INTEGER NOT NULL, created INTEGER NOT NULL)"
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

    fun add(ctx: Context, amount: Double, note: String, paid: Boolean): Long {
        val v = ContentValues().apply {
            put("amount", amount)
            put("note", note.trim().take(200))
            put("paid", if (paid) 1 else 0)
            put("created", System.currentTimeMillis())
        }
        return db(ctx).insert("earnings", null, v)
    }

    fun list(ctx: Context, limit: Int): List<EarningItem> {
        val out = mutableListOf<EarningItem>()
        db(ctx).rawQuery(
            "SELECT id, amount, note, paid FROM earnings ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(EarningItem(c.getLong(0), c.getDouble(1), c.getString(2), c.getInt(3) == 1))
        }
        return out
    }

    fun markPaid(ctx: Context, id: Long): Boolean {
        val v = ContentValues().apply { put("paid", 1) }
        return db(ctx).update("earnings", v, "id=? AND paid=0", arrayOf(id.toString())) > 0
    }

    fun delete(ctx: Context, id: Long): Boolean =
        db(ctx).delete("earnings", "id=?", arrayOf(id.toString())) > 0

    private fun sum(ctx: Context, sql: String, args: Array<String>): Double {
        db(ctx).rawQuery(sql, args).use { c -> return if (c.moveToFirst()) c.getDouble(0) else 0.0 }
    }

    /** Returns (received this month, received all time, still pending). */
    fun totals(ctx: Context): Triple<Double, Double, Double> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val month = sum(ctx, "SELECT COALESCE(SUM(amount),0) FROM earnings WHERE paid=1 AND created>=?",
            arrayOf(cal.timeInMillis.toString()))
        val all = sum(ctx, "SELECT COALESCE(SUM(amount),0) FROM earnings WHERE paid=1", emptyArray())
        val pending = sum(ctx, "SELECT COALESCE(SUM(amount),0) FROM earnings WHERE paid=0", emptyArray())
        return Triple(month, all, pending)
    }

    /** Entries whose note starts with [name] (the first word of the note is the client): (received, pending, count). */
    fun clientTotals(ctx: Context, name: String): Triple<Double, Double, Int> {
        val like = name.trim().lowercase() + "%"
        db(ctx).rawQuery(
            "SELECT COALESCE(SUM(CASE WHEN paid=1 THEN amount END),0), " +
                "COALESCE(SUM(CASE WHEN paid=0 THEN amount END),0), COUNT(*) " +
                "FROM earnings WHERE lower(note) LIKE ?",
            arrayOf(like)
        ).use { c ->
            return if (c.moveToFirst()) Triple(c.getDouble(0), c.getDouble(1), c.getInt(2)) else Triple(0.0, 0.0, 0)
        }
    }
}

/** Extra local commands: earnings, work tracker, reminders, notifications, agent history, skills and help. */
object Extras {

    /** "5000" or "5,000" or "12.5" -> number; anything else -> null. */
    fun parseAmount(s: String): Double? = s.replace(",", "").trim().toDoubleOrNull()

    fun fmt(d: Double): String =
        if (d % 1.0 == 0.0) "Rs ${d.toLong()}" else "Rs ${"%.2f".format(d)}"

    private const val HELP =
        "HAYAT ki commands:\n" +
        "- call Ali / Ali ko call karo (call se pehle poochti hai)\n" +
        "- whatsapp Ali salam\n" +
        "- torch on / torch off\n" +
        "- open camera / youtube naat\n" +
        "- emergency (aap ke number par SMS + location)\n" +
        "- yaad rakho ... | yaadein | bhool jao 3 | yaad badlo 3 text\n" +
        "- reminder 10 minute chai | reminder 2 ghante namaz | reminders | reminder cancel 3\n" +
        "- kamai add 5000 Ali website | baqaya 3000 Sara logo | kamai list | kamai total | kamai paid 2 | kamai delete 2\n" +
        "- kamai client Ali (us client ka hisaab) | kamai export (CSV text)\n" +
        "- project add Ali ki website | project list | project done 2\n" +
        "- lead add Sara ko logo chahiye | lead list | lead close 2\n" +
        "- timer start Ali ki website | timer stop | timer | timer report\n" +
        "- notifications settings | notifications | notifications clear\n" +
        "- agent <maqsad> (plan banati hai, aap ki haan par chalati hai) | agent history\n" +
        "- skill add <github link> | skills | skill remove <naam>\n" +
        "- hadith ..., price AAPL, research ..., image ... (Online AI mode)"

    fun handle(ctx: Context, t: String, l: String): String? {
        try {
            if (l == "help" || l == "commands") return HELP

            // ---- Skills ----
            Skills.handle(ctx, t, l)?.let { return it }

            // ---- Projects, leads, time tracking ----
            Work.handle(ctx, t, l)?.let { return it }

            // ---- Agent history ----
            if (l == "agent") {
                return "Aise likhein: agent 30 minute ka reminder chai ka lagao aur kamai total batao. Pichle kaam dekhne ke liye: agent history"
            }
            if (l == "agent history") {
                val runs = AgentHistory.recent(ctx, 5)
                if (runs.isEmpty()) return "Abhi tak koi agent kaam nahi chala."
                return "Pichle agent kaam:\n\n" + runs.joinToString("\n\n") { "#${it.first} ${it.second}\n${it.third}" }
            }

            // ---- Notifications (memory only) ----
            if (l == "notifications settings") {
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return "Settings khol di hain, wahan HAYAT ke samne switch on karein."
            }
            if (l == "notifications clear") {
                NotificationLog.clear()
                return "Notifications ki list saaf kar di."
            }
            if (l == "notifications" || l == "notification") {
                val enabled = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
                if (!enabled) return "Notification access band hai. Likhein: notifications settings, phir wahan HAYAT ko on karein."
                val items = NotificationLog.recent(10)
                if (items.isEmpty()) return "Abhi koi nayi notification nahi aayi (HAYAT sirf access on hone ke baad ki notifications dekhti hai)."
                return "Aakhri notifications:\n" + items.joinToString("\n") { "- $it" } +
                    "\n\nYe sirf phone ki memory mein hain, kahin save ya cloud ko nahi jatin. Saaf karne ke liye: notifications clear"
            }

            // ---- Reminders ----
            if (l == "reminders") {
                val items = Reminders.pending(ctx)
                if (items.isEmpty()) return "Koi reminder baaki nahi. Likhein: reminder 10 minute chai"
                return "Baaki reminders:\n" + items.joinToString("\n") {
                    "#${it.id} ${Reminders.timeLabel(it.at)} - ${it.text}"
                } + "\n\nRadd karne ke liye: reminder cancel 3"
            }
            if (l.startsWith("reminder cancel ")) {
                val id = t.substringAfterLast(" ").removePrefix("#").toLongOrNull()
                    ?: return "Number batayein, masalan: reminder cancel 3"
                return if (Reminders.cancel(ctx, id)) "Reminder #$id radd kar diya." else "Reminder #$id nahi mila."
            }
            if (l.startsWith("reminder ") || l.startsWith("yaad dilao ")) {
                val rest = (if (l.startsWith("yaad dilao ")) t.substring(11) else t.substring(9)).trim()
                val parsed = Reminders.parseDelay(rest)
                    ?: return "Aise likhein: reminder 10 minute chai peeni hai (ya: reminder 2 ghante namaz)"
                val at = System.currentTimeMillis() + parsed.first
                val id = Reminders.add(ctx, at, parsed.second)
                return "Theek hai, ${Reminders.timeLabel(at)} par yaad dilaungi: ${parsed.second} (#$id)"
            }

            // ---- Earnings ----
            if (l.startsWith("kamai client ")) {
                val name = t.substring(13).trim()
                if (name.isEmpty()) return "Client ka naam likhein, masalan: kamai client Ali"
                val (paid, pending, n) = Earnings.clientTotals(ctx, name)
                if (n == 0) return "'$name' ki koi entry nahi mili. (Entry ke note ka pehla lafz client ka naam hota hai, masalan: kamai add 5000 Ali website)"
                return "$name ka hisaab ($n entries):\nMil gaye: ${fmt(paid)}\nBaqaya: ${fmt(pending)}"
            }
            if (l == "kamai export") {
                val items = Earnings.list(ctx, 500).reversed()
                if (items.isEmpty()) return "Abhi koi kamai save nahi."
                return "id,raqam,halat,note\n" + items.joinToString("\n") {
                    "${it.id},${it.amount},${if (it.paid) "mil gaye" else "baqaya"},${it.note.replace(",", " ")}"
                } + "\n\n(Is text ko dabakar select karke copy kar lein.)"
            }
            if (l.startsWith("kamai add ") || l.startsWith("baqaya ")) {
                val paid = l.startsWith("kamai add ")
                val rest = (if (paid) t.substring(10) else t.substring(7)).trim()
                val amount = parseAmount(rest.substringBefore(" "))
                if (amount == null || amount <= 0.0)
                    return "Raqam likhein, masalan: kamai add 5000 Ali website"
                val note = rest.substringAfter(" ", "").trim().ifEmpty { "-" }
                val id = Earnings.add(ctx, amount, note, paid)
                return if (paid) "Kamai save ho gayi: #$id ${fmt(amount)} - $note"
                else "Baqaya (abhi milna baaki) save: #$id ${fmt(amount)} - $note"
            }

            if (l == "kamai" || l == "kamai list") {
                val items = Earnings.list(ctx, 15)
                if (items.isEmpty()) return "Abhi koi kamai save nahi. Likhein: kamai add 5000 Ali website"
                return "Aakhri kamai:\n" + items.joinToString("\n") {
                    "#${it.id} ${fmt(it.amount)} - ${it.note} " + (if (it.paid) "(mil gaye)" else "(baqaya)")
                } + "\n\nBaqaya mil jaye to: kamai paid 2"
            }

            if (l == "kamai total") {
                val (month, all, pending) = Earnings.totals(ctx)
                return "Is mahine ki kamai: ${fmt(month)}\nTotal kamai: ${fmt(all)}\nBaqaya (milna baaki): ${fmt(pending)}"
            }

            if (l.startsWith("kamai paid ")) {
                val id = t.substringAfterLast(" ").removePrefix("#").toLongOrNull()
                    ?: return "Number batayein, masalan: kamai paid 2"
                return if (Earnings.markPaid(ctx, id)) "#$id ko 'mil gaye' mark kar diya."
                else "#$id nahi mili ya pehle se mil chuki hai."
            }

            if (l.startsWith("kamai delete ")) {
                val id = t.substringAfterLast(" ").removePrefix("#").toLongOrNull()
                    ?: return "Number batayein, masalan: kamai delete 2"
                return if (Earnings.delete(ctx, id)) "#$id mita di." else "#$id nahi mili."
            }
        } catch (e: Exception) {
            return "Command mein masla: ${e.message}"
        }
        return null
    }
}
