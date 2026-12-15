package com.romeo.hayat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class MemoryItem(val id: Long, val text: String)

/**
 * HAYAT long-term memory: short facts the user explicitly asks HAYAT to remember.
 * Stored in a private SQLite database on the phone. Nothing is saved unless the user says so,
 * and passwords, PINs, OTPs, card numbers and API keys are refused.
 */
object MemoryStore {

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "hayat_memory.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE facts (id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, created INTEGER NOT NULL)")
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

    private val sensitive = Regex(
        "(password|passwd|\\bpin\\b|\\botp\\b|\\bcvv\\b|api[ _-]?key|secret|token|card number|\\b\\d{12,}\\b|\\bsk-|\\bgsk_|\\bAIza)",
        RegexOption.IGNORE_CASE
    )

    /** True if the text looks like a password, PIN, OTP, card number or API key. */
    fun looksSensitive(text: String): Boolean = sensitive.containsMatchIn(text)

    fun add(ctx: Context, text: String): Long {
        val v = ContentValues().apply {
            put("text", text.trim().take(300))
            put("created", System.currentTimeMillis())
        }
        return db(ctx).insert("facts", null, v)
    }

    fun all(ctx: Context): List<MemoryItem> {
        val out = mutableListOf<MemoryItem>()
        db(ctx).rawQuery("SELECT id, text FROM facts ORDER BY id", null).use { c ->
            while (c.moveToNext()) out.add(MemoryItem(c.getLong(0), c.getString(1)))
        }
        return out
    }

    fun edit(ctx: Context, id: Long, text: String): Boolean {
        val v = ContentValues().apply { put("text", text.trim().take(300)) }
        return db(ctx).update("facts", v, "id=?", arrayOf(id.toString())) > 0
    }

    fun delete(ctx: Context, id: Long): Boolean =
        db(ctx).delete("facts", "id=?", arrayOf(id.toString())) > 0

    fun deleteAll(ctx: Context): Int = db(ctx).delete("facts", null, null)

    /** Extra instructions for the AI (Online mode only): remembered facts and added skills. */
    fun promptNote(ctx: Context): String {
        val items = all(ctx).takeLast(20)
        val facts = if (items.isEmpty()) "" else
            "\nYe baatein user ne khud yaad rakhne ko kaha hai (sirf zaroorat par istemal karo):\n" +
                items.joinToString("\n") { "- " + it.text }
        return facts + Skills.promptNote(ctx)
    }
}
