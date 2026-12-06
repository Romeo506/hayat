package com.romeo.hayat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Work tracker: projects, leads (possible clients / opportunities) and time tracking.
 * Everything is stored in a private SQLite database on the phone and works offline.
 * It also forwards file commands to [Workspace].
 */
object Work {

    /** 65 minutes -> "1 ghanta 5 minute". */
    fun formatDuration(ms: Long): String {
        val totalMin = ms / 60_000L
        if (totalMin < 1) return "1 minute se kam"
        val h = totalMin / 60
        val m = totalMin % 60
        if (h == 0L) return "$m minute"
        val hours = if (h == 1L) "1 ghanta" else "$h ghante"
        return if (m == 0L) hours else "$hours $m minute"
    }

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "hayat_work.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE projects (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, done INTEGER NOT NULL, created INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE leads (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, closed INTEGER NOT NULL, created INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE timelog (id INTEGER PRIMARY KEY AUTOINCREMENT, task TEXT NOT NULL, started INTEGER NOT NULL, stopped INTEGER NOT NULL)")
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

    private fun fmtDate(ms: Long): String = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(ms))

    // ---------- Projects ----------
    private fun addProject(ctx: Context, name: String): Long {
        val v = ContentValues().apply {
            put("name", name.take(200))
            put("done", 0)
            put("created", System.currentTimeMillis())
        }
        return db(ctx).insert("projects", null, v)
    }

    private fun projects(ctx: Context, limit: Int): List<Triple<Long, String, Boolean>> {
        val out = mutableListOf<Triple<Long, String, Boolean>>()
        db(ctx).rawQuery("SELECT id, name, done FROM projects ORDER BY done, id DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) out.add(Triple(c.getLong(0), c.getString(1), c.getInt(2) == 1))
        }
        return out
    }

    private fun finishProject(ctx: Context, id: Long): Boolean {
        val v = ContentValues().apply { put("done", 1) }
        return db(ctx).update("projects", v, "id=? AND done=0", arrayOf(id.toString())) > 0
    }

    // ---------- Leads ----------
    private fun addLead(ctx: Context, text: String): Long {
        val v = ContentValues().apply {
            put("text", text.take(300))
            put("closed", 0)
            put("created", System.currentTimeMillis())
        }
        return db(ctx).insert("leads", null, v)
    }

    private fun leads(ctx: Context, limit: Int): List<Triple<Long, String, Boolean>> {
        val out = mutableListOf<Triple<Long, String, Boolean>>()
        db(ctx).rawQuery("SELECT id, text, closed FROM leads ORDER BY closed, id DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) out.add(Triple(c.getLong(0), c.getString(1), c.getInt(2) == 1))
        }
        return out
    }

    private fun closeLead(ctx: Context, id: Long): Boolean {
        val v = ContentValues().apply { put("closed", 1) }
        return db(ctx).update("leads", v, "id=? AND closed=0", arrayOf(id.toString())) > 0
    }

    // ---------- Time tracking ----------
    /** The running timer as (task, start time), or null. */
    private fun running(ctx: Context): Pair<String, Long>? {
        db(ctx).rawQuery("SELECT task, started FROM timelog WHERE stopped=0 ORDER BY id DESC LIMIT 1", null).use { c ->
            return if (c.moveToFirst()) Pair(c.getString(0), c.getLong(1)) else null
        }
    }

    private fun startTimer(ctx: Context, task: String) {
        val v = ContentValues().apply {
            put("task", task.take(200))
            put("started", System.currentTimeMillis())
            put("stopped", 0)
        }
        db(ctx).insert("timelog", null, v)
    }

    /** Stops the running timer. Returns (task, duration in ms), or null if nothing was running. */
    private fun stopTimer(ctx: Context): Pair<String, Long>? {
        val r = running(ctx) ?: return null
        val now = System.currentTimeMillis()
        val v = ContentValues().apply { put("stopped", now) }
        db(ctx).update("timelog", v, "stopped=0", null)
        return Pair(r.first, now - r.second)
    }

    /** Finished entries, newest first: (task, start time, duration in ms). */
    private fun recentTime(ctx: Context, n: Int): List<Triple<String, Long, Long>> {
        val out = mutableListOf<Triple<String, Long, Long>>()
        db(ctx).rawQuery("SELECT task, started, stopped - started FROM timelog WHERE stopped>0 ORDER BY id DESC LIMIT ?", arrayOf(n.toString())).use { c ->
            while (c.moveToNext()) out.add(Triple(c.getString(0), c.getLong(1), c.getLong(2)))
        }
        return out
    }

    private fun weekTotal(ctx: Context): Long {
        val since = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        db(ctx).rawQuery("SELECT COALESCE(SUM(stopped - started),0) FROM timelog WHERE stopped>0 AND started>=?", arrayOf(since.toString())).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    private fun idOf(t: String): Long? = t.substringAfterLast(" ").removePrefix("#").toLongOrNull()

    /** Returns a reply if the text is a file, project, lead or timer command, otherwise null. */
    fun handle(ctx: Context, t: String, l: String): String? {
        try {
            // ---- Files ----
            Workspace.handle(ctx, t, l)?.let { return it }

            // ---- Projects ----
            if (l.startsWith("project add ")) {
                val name = t.substring(12).trim()
                if (name.isEmpty()) return "Project ka naam likhein, masalan: project add Ali ki website"
                return "Project save ho gaya: #${addProject(ctx, name)} $name"
            }
            if (l == "project list" || l == "projects" || l == "project") {
                val items = projects(ctx, 15)
                if (items.isEmpty()) return "Abhi koi project nahi. Likhein: project add Ali ki website"
                return "Projects:\n" + items.joinToString("\n") { "#${it.first} ${it.second} " + (if (it.third) "(mukammal)" else "(chal raha hai)") } +
                    "\n\nMukammal karne ke liye: project done 2"
            }
            if (l.startsWith("project done ")) {
                val id = idOf(t) ?: return "Number batayein, masalan: project done 2"
                return if (finishProject(ctx, id)) "Project #$id mukammal mark kar diya." else "Project #$id nahi mila ya pehle se mukammal hai."
            }

            // ---- Leads (possible clients / opportunities) ----
            if (l.startsWith("lead add ")) {
                val text = t.substring(9).trim()
                if (text.isEmpty()) return "Likhein: lead add Sara ko logo chahiye, WhatsApp par baat karni hai"
                return "Lead save ho gayi: #${addLead(ctx, text)} $text"
            }
            if (l == "lead list" || l == "leads" || l == "lead") {
                val items = leads(ctx, 15)
                if (items.isEmpty()) return "Abhi koi lead nahi. Likhein: lead add Sara ko logo chahiye"
                return "Leads:\n" + items.joinToString("\n") { "#${it.first} ${it.second} " + (if (it.third) "(band)" else "(khuli)") } +
                    "\n\nBand karne ke liye: lead close 2"
            }
            if (l.startsWith("lead close ")) {
                val id = idOf(t) ?: return "Number batayein, masalan: lead close 2"
                return if (closeLead(ctx, id)) "Lead #$id band kar di." else "Lead #$id nahi mili ya pehle se band hai."
            }

            // ---- Time tracking ----
            if (l.startsWith("timer start ")) {
                val task = t.substring(12).trim()
                if (task.isEmpty()) return "Likhein: timer start Ali ki website"
                val r = running(ctx)
                if (r != null) return "Pehle se chal raha hai: ${r.first} (${formatDuration(System.currentTimeMillis() - r.second)} se). Rokne ke liye: timer stop"
                startTimer(ctx, task)
                return "Timer shuru: $task. Rokne ke liye: timer stop"
            }
            if (l == "timer stop") {
                val r = stopTimer(ctx) ?: return "Koi timer nahi chal raha."
                return "Timer ruk gaya: ${r.first} - ${formatDuration(r.second)}."
            }
            if (l == "timer") {
                val r = running(ctx) ?: return "Koi timer nahi chal raha. Shuru karne ke liye: timer start Ali ki website"
                return "Chal raha hai: ${r.first} (${formatDuration(System.currentTimeMillis() - r.second)} se)."
            }
            if (l == "timer report") {
                val rows = recentTime(ctx, 10)
                if (rows.isEmpty()) return "Abhi koi mukammal time record nahi. Likhein: timer start Ali ki website"
                return "Aakhri kaam ka waqt:\n" + rows.joinToString("\n") { "${it.first} - ${formatDuration(it.third)} (${fmtDate(it.second)})" } +
                    "\n\nPichle 7 din ka total: ${formatDuration(weekTotal(ctx))}"
            }
        } catch (e: Exception) {
            return "Work tracker mein masla: ${e.message}"
        }
        return null
    }
}
