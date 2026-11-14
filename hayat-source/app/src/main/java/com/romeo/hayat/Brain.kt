package com.romeo.hayat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * HAYAT brain.
 * 1) Fast offline commands (call, open app, youtube, whatsapp, time).
 * 2) Anything else goes to an AI model. The API key is entered ONCE by the user
 *    inside the app (stored on the phone only) - never put a key in source code.
 */
object Brain {

    private const val PREFS = "hayat_prefs"
    private const val KEY_API = "api_key"

    fun saveKey(ctx: Context, key: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_API, key.trim()).apply()
    }

    fun hasKey(ctx: Context): Boolean = getKey(ctx).isNotBlank()

    private fun getKey(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_API, "") ?: ""

    /** Returns a reply if the text was a phone command, otherwise null. */
    fun handleCommand(ctx: Context, raw: String): String? {
        val t = raw.trim()
        val l = t.lowercase()

        if (l.startsWith("youtube ") || l.startsWith("play ")) {
            val q = t.substringAfter(" ").trim()
            if (q.isNotEmpty()) {
                start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8"))))
                return "YouTube par '$q' khol raha hoon."
            }
        }

        if (l.startsWith("call ")) {
            val name = t.substring(5).trim()
            val number = if (name.any { it.isDigit() } && name.all { it.isDigit() || it == '+' || it == ' ' })
                name.replace(" ", "") else findNumber(ctx, name)
            if (number == null) return "'$name' contacts mein nahi mila (ya contacts ki permission nahi di)."
            val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            val action = if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL
            start(ctx, Intent(action, Uri.parse("tel:$number")))
            return "$name ko call kar raha hoon."
        }

        if (l.startsWith("whatsapp ") || l.startsWith("message ")) {
            val rest = t.substringAfter(" ").trim()
            val name = rest.substringBefore(" ")
            val msg = rest.substringAfter(" ", "").trim()
            val number = if (name.all { it.isDigit() || it == '+' }) name else findNumber(ctx, name)
            if (number == null) return "'$name' contacts mein nahi mila."
            val clean = number.filter { it.isDigit() }
            val uri = Uri.parse("https://wa.me/$clean?text=" + URLEncoder.encode(msg, "UTF-8"))
            start(ctx, Intent(Intent.ACTION_VIEW, uri))
            return "WhatsApp khol raha hoon, message tayyar hai."
        }

        if (l.startsWith("open ") || l.startsWith("kholo ")) {
            val name = t.substringAfter(" ").trim()
            val pkg = findApp(ctx, name) ?: return "'$name' naam ki app nahi mili."
            val launch = ctx.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                start(ctx, launch)
                return "$name khol raha hoon."
            }
        }

        if (l == "time" || l.contains("kitne baje") || l.contains("what time")) {
            val now = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault()).format(java.util.Date())
            return "Abhi $now ho rahe hain."
        }
        return null
    }

    private fun start(ctx: Context, i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    private fun findNumber(ctx: Context, name: String): String? {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val want = name.lowercase()
        var best: String? = null
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val n = c.getString(0)?.lowercase() ?: continue
                if (n == want) return c.getString(1)
                if (best == null && n.contains(want)) best = c.getString(1)
            }
        }
        return best
    }

    private fun findApp(ctx: Context, name: String): String? {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
        val want = name.lowercase().trim()
        var partial: String? = null
        for (a in apps) {
            val label = a.loadLabel(pm).toString().lowercase()
            if (label == want) return a.activityInfo.packageName
            if (partial == null && (label.contains(want) || want.contains(label))) partial = a.activityInfo.packageName
        }
        return partial
    }

    /** Blocking network call - run on a background thread. */
    fun askAi(ctx: Context, history: List<Pair<String, String>>): String {
        val key = getKey(ctx)
        if (key.isBlank()) return "AI jawab ke liye upar settings (gear) mein apni free Groq key ek baar daal dein."
        return try {
            val msgs = JSONArray()
            msgs.put(JSONObject().put("role", "system").put("content",
                "You are HAYAT, a caring, friendly personal assistant. Reply in short, natural Roman Urdu unless the user writes in another language."))
            history.takeLast(10).forEach { (role, text) ->
                msgs.put(JSONObject().put("role", role).put("content", text))
            }
            val body = JSONObject().put("model", "llama-3.1-8b-instant").put("messages", msgs).put("max_tokens", 400)
            val conn = URL("https://api.groq.com/openai/v1/chat/completions").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 10000
            conn.readTimeout = 20000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $key")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream).bufferedReader().readText()
            if (code !in 200..299) return "AI error ($code). Key check karein ya thori der baad try karein."
            JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
        } catch (e: Exception) {
            "Internet ya AI mein masla aaya: ${e.message}"
        }
    }
}
