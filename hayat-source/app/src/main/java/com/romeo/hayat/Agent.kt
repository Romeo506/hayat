package com.romeo.hayat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Saved record of every agent run: the goal and what each step really returned. */
object AgentHistory {

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "hayat_agent.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE runs (id INTEGER PRIMARY KEY AUTOINCREMENT, goal TEXT NOT NULL, " +
                    "result TEXT NOT NULL, created INTEGER NOT NULL)"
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

    fun add(ctx: Context, goal: String, result: String) {
        val v = ContentValues().apply {
            put("goal", goal.take(300))
            put("result", result.take(3000))
            put("created", System.currentTimeMillis())
        }
        db(ctx).insert("runs", null, v)
    }

    /** Newest first: (id, goal, result). */
    fun recent(ctx: Context, n: Int): List<Triple<Long, String, String>> {
        val out = mutableListOf<Triple<Long, String, String>>()
        db(ctx).rawQuery("SELECT id, goal, result FROM runs ORDER BY id DESC LIMIT ?", arrayOf(n.toString())).use { c ->
            while (c.moveToNext()) out.add(Triple(c.getLong(0), c.getString(1), c.getString(2)))
        }
        return out
    }
}

/**
 * Small, safe agent: the AI turns a goal into a short plan, HAYAT shows the plan, and only after the
 * user says "haan" does it run the steps. Steps can only be commands from a fixed allow-list of
 * low-risk local tools (no calls, no SMS, no emergency, no deleting, no marking money as received).
 * Every run is saved with the real result of each step. Needs Online AI mode for the planning step.
 */
object Agent {

    private const val MAX_STEPS = 6

    /** Entries ending with a space are prefixes; the others must match exactly. */
    private val allowed = listOf(
        "reminder ", "kamai add ", "baqaya ", "yaad rakho ", "open ", "youtube ",
        "project add ", "lead add ", "kamai client ",
        "kamai total", "kamai list", "reminders", "yaadein", "project list", "lead list", "timer report"
    )

    fun isAllowed(step: String): Boolean {
        val s = step.trim().lowercase()
        return allowed.any { s == it || (it.endsWith(" ") && s.startsWith(it)) }
    }

    /** Pulls the quoted strings out of the first [...] in the AI reply. Returns null if there is no list. */
    fun parsePlan(text: String): List<String>? {
        val a = text.indexOf('[')
        val b = text.lastIndexOf(']')
        if (a < 0 || b <= a) return null
        val out = mutableListOf<String>()
        Regex("\"([^\"]*)\"").findAll(text.substring(a + 1, b)).forEach { m ->
            val s = m.groupValues[1].trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    /** Builds a plan with the AI and asks the user to confirm. Call on a background thread. */
    fun plan(ctx: Context, goal: String): String {
        if (goal.isBlank()) return "Maqsad likhein, masalan: agent 30 minute ka reminder chai ka lagao aur kamai total batao"
        val prompt = "Tum HAYAT ke agent planner ho. User ka maqsad: $goal\n" +
            "Sirf neeche di gayi commands istemal karo aur jawab mein sirf ek JSON array likho jis mein har step ek string ho " +
            "(zyada se zyada $MAX_STEPS steps). Koi aur lafz mat likho.\n" +
            "Commands:\n" +
            "reminder <number> minute <text>\n" +
            "reminder <number> ghante <text>\n" +
            "kamai add <raqam> <note>   (note ka pehla lafz client ka naam)\n" +
            "baqaya <raqam> <note>\n" +
            "kamai total\n" +
            "kamai list\n" +
            "kamai client <naam>\n" +
            "project add <naam>\n" +
            "project list\n" +
            "lead add <text>\n" +
            "lead list\n" +
            "timer report\n" +
            "reminders\n" +
            "yaad rakho <text>\n" +
            "yaadein\n" +
            "open <app ka naam>\n" +
            "youtube <search>\n" +
            "Agar maqsad in commands se poora nahi ho sakta to khaali array [] do."
        val raw = Brain.askAi(ctx, listOf("user" to prompt))
        val parsed = parsePlan(raw) ?: return "AI se plan nahi mil saka: ${raw.take(200)}"
        val steps = parsed.filter { isAllowed(it) }.take(MAX_STEPS)
        val dropped = parsed.size - steps.size
        if (steps.isEmpty()) {
            return "Is maqsad ke liye mere paas surakshit tool nahi hain. Main sirf reminder, kamai/project/lead tracker, yaad, " +
                "app kholna aur YouTube search se kaam kar sakti hoon."
        }
        val app = ctx.applicationContext
        Brain.setPending { run(app, goal, steps) }
        return "Plan:\n" + steps.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n") +
            (if (dropped > 0) "\n\n($dropped step chhor diye kyunke wo surakshit tool nahi the.)" else "") +
            "\n\nChalaun? 'haan' ya 'nahi' likhein."
    }

    private fun run(ctx: Context, goal: String, steps: List<String>): String {
        val lines = mutableListOf<String>()
        for ((i, s) in steps.withIndex()) {
            val r = try {
                Brain.handleCommand(ctx, s) ?: "(is command ka koi jawab nahi aaya)"
            } catch (e: Exception) {
                "Masla: ${e.message}"
            }
            lines.add("${i + 1}. $s -> $r")
        }
        val report = lines.joinToString("\n")
        try { AgentHistory.add(ctx, goal, report) } catch (e: Exception) { /* history is best effort */ }
        return "Plan chala diya. Asal natija:\n$report"
    }
}
