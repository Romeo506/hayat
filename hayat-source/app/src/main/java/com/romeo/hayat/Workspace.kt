package com.romeo.hayat

import android.content.Context
import android.content.Intent
import java.io.File

/**
 * File workspace: real text files kept in the app's private storage (nothing is shared or uploaded).
 * Names may only use letters, digits, dot, dash and underscore, so no file can escape the folder.
 */
object Workspace {

    private const val MAX_BYTES = 200_000
    private val namePattern = Regex("^[A-Za-z0-9._-]+\$")

    /** Returns the cleaned file name, or null if it is not allowed. A missing extension becomes .txt. */
    fun safeName(raw: String): String? {
        val n = raw.trim()
        if (n.isEmpty() || n.length > 60) return null
        if (n.startsWith(".") || n.contains("..")) return null
        if (!namePattern.matches(n)) return null
        return if (n.contains('.')) n else "$n.txt"
    }

    private fun dir(ctx: Context): File = File(ctx.filesDir, "workspace").also { it.mkdirs() }

    private fun fileOf(ctx: Context, name: String): File = File(dir(ctx), name)

    /** Returns a reply if the text is a file command, otherwise null. */
    fun handle(ctx: Context, t: String, l: String): String? {
        if (!(l == "file" || l == "files" || l.startsWith("file "))) return null
        try {
            if (l == "files" || l == "file list") {
                val files = dir(ctx).listFiles()?.sortedBy { it.name } ?: emptyList()
                if (files.isEmpty()) return "Workspace khaali hai. Likhein: file create notes.txt mera pehla note"
                return "Workspace ki files:\n" + files.joinToString("\n") { "- ${it.name} (${it.length()} bytes)" }
            }

            if (l.startsWith("file create ") || l.startsWith("file add ")) {
                val append = l.startsWith("file add ")
                val rest = t.substring(if (append) 9 else 12).trim()
                val name = safeName(rest.substringBefore(" "))
                    ?: return "File ka naam sirf harf, number, . - _ ho sakta hai. Masalan: file create notes.txt mera note"
                val text = rest.substringAfter(" ", "")
                if (text.isBlank()) return "File mein kya likhna hai? Masalan: file create $name yahan text"
                val f = fileOf(ctx, name)
                if (!append && f.exists()) return "$name pehle se maujood hai. Usme likhne ke liye: file add $name text"
                if (f.length() + text.length > MAX_BYTES) return "File bohat bari ho jayegi (hadd 200 KB)."
                if (append) f.appendText("\n" + text) else f.writeText(text)
                return if (append) "$name mein likh diya." else "$name ban gayi (${f.length()} bytes)."
            }

            if (l.startsWith("file read ")) {
                val name = safeName(t.substring(10)) ?: return "File ka naam likhein, masalan: file read notes.txt"
                val f = fileOf(ctx, name)
                if (!f.exists()) return "$name nahi mili. Dekhne ke liye: file list"
                return f.readText().take(3000)
            }

            if (l.startsWith("file share ")) {
                val name = safeName(t.substring(11)) ?: return "File ka naam likhein, masalan: file share notes.txt"
                val f = fileOf(ctx, name)
                if (!f.exists()) return "$name nahi mili."
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, name)
                    putExtra(Intent.EXTRA_TEXT, f.readText().take(100_000))
                }
                ctx.startActivity(Intent.createChooser(send, "Share $name").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return "$name ka text share karne ke liye khol diya."
            }

            if (l.startsWith("file delete ")) {
                val name = safeName(t.substring(12)) ?: return "File ka naam likhein, masalan: file delete notes.txt"
                val f = fileOf(ctx, name)
                if (!f.exists()) return "$name nahi mili."
                Brain.setPending {
                    if (f.delete()) "$name mita di." else "$name nahi mit saki."
                }
                return "$name hamesha ke liye mita dun? 'haan' ya 'nahi' likhein."
            }
        } catch (e: Exception) {
            return "File ka masla: ${e.message}"
        }
        return "File commands: file create notes.txt text | file add notes.txt text | file read notes.txt | file list | file share notes.txt | file delete notes.txt"
    }
}
