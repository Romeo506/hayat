package com.romeo.hayat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * HAYAT brain.
 * 1) Fast offline commands (call, whatsapp, open app, youtube, torch, emergency, time).
 * 2) Everything else goes to an AI router: Groq -> Gemini -> OpenRouter (first one that works).
 *    Keys are entered in the app (stored on the phone only) or injected at build time from
 *    GitHub secrets. No key is ever written in source code.
 */
object Brain {

    private const val PREFS = "hayat_prefs"
    const val K_GROQ = "groq"
    const val K_GEMINI = "gemini"
    const val K_OPENROUTER = "openrouter"
    const val K_EMERGENCY = "emergency_number"

    // Model names can be changed here if a provider retires one.
    private const val GROQ_MODEL = "llama-3.1-8b-instant"
    private const val GEMINI_MODEL = "gemini-2.0-flash"
    private const val OPENROUTER_MODEL = "meta-llama/llama-3.1-8b-instruct:free"

    private const val SYSTEM_PROMPT =
        "You are HAYAT, a caring, friendly personal assistant and companion. " +
        "Reply in short, natural Roman Urdu unless the user writes in another language. " +
        "Be warm and, when it fits, ask how the user is doing."

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(ctx: Context, name: String): String = prefs(ctx).getString(name, "") ?: ""

    fun put(ctx: Context, name: String, value: String) {
        if (value.isNotBlank()) prefs(ctx).edit().putString(name, value.trim()).apply()
    }

    private fun groqKey(ctx: Context) = get(ctx, K_GROQ).ifBlank { BuildConfig.GROQ_KEY }
    private fun geminiKey(ctx: Context) = get(ctx, K_GEMINI).ifBlank { BuildConfig.GEMINI_KEY }
    private fun openRouterKey(ctx: Context) = get(ctx, K_OPENROUTER).ifBlank { BuildConfig.OPENROUTER_KEY }

    fun hasAnyKey(ctx: Context) =
        groqKey(ctx).isNotBlank() || geminiKey(ctx).isNotBlank() || openRouterKey(ctx).isNotBlank()

    // ---------- Urdu script -> Roman ----------
    private val urduMap = listOf(
        "واٹس ایپ" to "whatsapp", "واٹسایپ" to "whatsapp", "یوٹیوب" to "youtube",
        "کال" to "call", "ٹارچ" to "torch", "فلیش لائٹ" to "flashlight",
        "کھولو" to "kholo", "کھول" to "kholo", "کرو" to "karo", "کو" to "ko",
        "آن" to "on", "آف" to "off", "بند" to "off", "ٹائم" to "time",
        "مدد" to "madad", "بچاؤ" to "bachao", "ایمرجنسی" to "emergency", "میسج" to "message"
    )

    private fun normalize(s: String): String {
        var r = s
        for ((u, l) in urduMap) r = r.replace(u, l)
        return r.replace(Regex("\\s+"), " ").trim()
    }

    // ---------- Commands ----------
    /** Returns a reply if the text was a phone command, otherwise null. */
    fun handleCommand(ctx: Context, raw: String): String? {
        val t = normalize(raw)
        val l = t.lowercase()

        if (l.contains("emergency") || l.contains("madad karo") || l.contains("bachao")) {
            return emergency(ctx)
        }

        if (l.contains("torch") || l.contains("flashlight")) {
            val off = l.contains("off") || l.contains("band")
            return torch(ctx, !off)
        }

        // "<name> ko call karo" or "call <name>"
        val callName = Regex("^(.+?)\\s+ko\\s+call.*$").find(l)?.groupValues?.get(1)
            ?: if (l.startsWith("call ")) l.substring(5).replace(Regex("\\s+karo$"), "").trim() else null
        if (callName != null && callName.isNotBlank()) {
            val number = if (callName.all { it.isDigit() || it == '+' || it == ' ' })
                callName.replace(" ", "") else findNumber(ctx, callName)
            if (number == null) return "'$callName' contacts mein nahi mila (ya contacts ki permission nahi di)."
            val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            val action = if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL
            start(ctx, Intent(action, Uri.parse("tel:$number")))
            return "$callName ko call kar raha hoon."
        }

        if (l.startsWith("whatsapp ") || l.startsWith("message ")) {
            val rest = t.substringAfter(" ").trim()
            val name = rest.substringBefore(" ")
            val msg = rest.substringAfter(" ", "").trim()
            val number = if (name.all { it.isDigit() || it == '+' }) name else findNumber(ctx, name)
            if (number == null) return "'$name' contacts mein nahi mila."
            val clean = number.filter { it.isDigit() }
            start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$clean?text=" + URLEncoder.encode(msg, "UTF-8"))))
            return "WhatsApp khol raha hoon, message tayyar hai."
        }

        val openName = when {
            l.startsWith("open ") -> t.substring(5)
            l.startsWith("kholo ") -> t.substring(6)
            l.endsWith(" kholo") -> t.dropLast(6)
            l.endsWith(" open karo") -> t.dropLast(10)
            else -> null
        }?.trim()
        if (!openName.isNullOrEmpty()) {
            val pkg = findApp(ctx, openName) ?: return "'$openName' naam ki app nahi mili."
            val launch = ctx.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                start(ctx, launch)
                return "$openName khol raha hoon."
            }
        }

        if (l.startsWith("youtube ") || l.startsWith("play ")) {
            val q = t.substringAfter(" ").trim()
            if (q.isNotEmpty()) {
                start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8"))))
                return "YouTube par '$q' khol raha hoon."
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

    // ---------- Torch ----------
    private fun torch(ctx: Context, on: Boolean): String {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "Is phone mein flashlight nahi mili."
        return try {
            cm.setTorchMode(id, on)
            "Torch ${if (on) "on" else "off"} kar di."
        } catch (e: Exception) {
            "Torch nahi chal saki."
        }
    }

    // ---------- Emergency ----------
    private fun emergency(ctx: Context): String {
        val num = get(ctx, K_EMERGENCY)
        if (num.isBlank()) return "Pehle settings (gear) mein emergency number daal dein."
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED)
            return "SMS ki permission nahi hai. App settings se SMS permission on karein."
        var best: Location? = null
        try {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            for (p in lm.getProviders(true)) {
                val loc = lm.getLastKnownLocation(p) ?: continue
                val cur = best
                if (cur == null || loc.accuracy < cur.accuracy) best = loc
            }
        } catch (e: SecurityException) { /* no location permission */ }
        val where = best?.let { "https://maps.google.com/?q=${it.latitude},${it.longitude}" } ?: "location nahi mil saki"
        val msg = "EMERGENCY! Mujhe madad chahiye. Meri location: $where"
        return try {
            @Suppress("DEPRECATION")
            val sms = SmsManager.getDefault()
            sms.sendTextMessage(num, null, msg, null, null)
            "Emergency message aur location bhej di gayi hai."
        } catch (e: Exception) {
            "Emergency SMS nahi ja saka: ${e.message}"
        }
    }

    // ---------- Contacts (phonetic) ----------
    private fun phon(s: String): String =
        s.lowercase().replace("ph", "f").filter { it.isLetter() }
            .replace(Regex("[aeiouyh]"), "").replace(Regex("(.)\\1+"), "$1")

    private fun findNumber(ctx: Context, name: String): String? {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val want = name.lowercase().trim()
        val wantP = phon(want)
        var exactP: String? = null
        var contains: String? = null
        var containsP: String? = null
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val n = c.getString(0)?.lowercase() ?: continue
                val num = c.getString(1) ?: continue
                val np = phon(n)
                if (n == want) return num
                if (exactP == null && wantP.length >= 2 && np == wantP) exactP = num
                if (contains == null && n.contains(want)) contains = num
                if (containsP == null && wantP.length >= 3 && np.contains(wantP)) containsP = num
            }
        }
        return exactP ?: contains ?: containsP
    }

    private fun findApp(ctx: Context, name: String): String? {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
        val want = name.lowercase().trim()
        val wantP = phon(want)
        var partial: String? = null
        var phonetic: String? = null
        for (a in apps) {
            val label = a.loadLabel(pm).toString().lowercase()
            val pkg = a.activityInfo.packageName
            if (label == want) return pkg
            if (partial == null && (label.contains(want) || want.contains(label))) partial = pkg
            if (phonetic == null && wantP.length >= 3 && phon(label).contains(wantP)) phonetic = pkg
        }
        return partial ?: phonetic
    }

    // ---------- AI router ----------
    /** Blocking network call - run on a background thread. */
    fun askAi(ctx: Context, history: List<Pair<String, String>>): String {
        val groq = groqKey(ctx)
        val gemini = geminiKey(ctx)
        val orKey = openRouterKey(ctx)
        if (groq.isBlank() && gemini.isBlank() && orKey.isBlank())
            return "AI jawab ke liye upar settings (gear) mein koi free key (Groq/Gemini/OpenRouter) ek baar daal dein."

        val msgs = history.dropWhile { it.first != "user" }.takeLast(10)
        val failed = mutableListOf<String>()

        if (groq.isNotBlank()) {
            try { return openAiStyle("https://api.groq.com/openai/v1/chat/completions", groq, GROQ_MODEL, msgs) }
            catch (e: Exception) { failed.add("Groq: ${e.message}") }
        }
        if (gemini.isNotBlank()) {
            try { return gemini(gemini, msgs) }
            catch (e: Exception) { failed.add("Gemini: ${e.message}") }
        }
        if (orKey.isNotBlank()) {
            try { return openAiStyle("https://openrouter.ai/api/v1/chat/completions", orKey, OPENROUTER_MODEL, msgs) }
            catch (e: Exception) { failed.add("OpenRouter: ${e.message}") }
        }
        return "AI se jawab nahi aaya (${failed.joinToString("; ")}). Key ya internet check karein."
    }

    private fun post(url: String, body: JSONObject, headers: Map<String, String>): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 10000
        conn.readTimeout = 25000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: ""
        if (code !in 200..299) throw RuntimeException("HTTP $code")
        return text
    }

    private fun openAiStyle(url: String, key: String, model: String, msgs: List<Pair<String, String>>): String {
        val arr = JSONArray()
        arr.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
        msgs.forEach { (r, t) -> arr.put(JSONObject().put("role", r).put("content", t)) }
        val body = JSONObject().put("model", model).put("messages", arr).put("max_tokens", 500)
        val res = post(url, body, mapOf("Authorization" to "Bearer $key"))
        return JSONObject(res).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content").trim()
    }

    private fun gemini(key: String, msgs: List<Pair<String, String>>): String {
        val contents = JSONArray()
        msgs.forEach { (r, t) ->
            contents.put(JSONObject()
                .put("role", if (r == "assistant") "model" else "user")
                .put("parts", JSONArray().put(JSONObject().put("text", t))))
        }
        val body = JSONObject()
            .put("contents", contents)
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT))))
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_MODEL:generateContent"
        val res = post(url, body, mapOf("x-goog-api-key" to key))
        return JSONObject(res).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
    }
}
