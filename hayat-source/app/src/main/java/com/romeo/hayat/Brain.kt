package com.romeo.hayat

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.MediaStore
import android.telephony.SmsManager
import android.util.Base64
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A reply shown in the chat: text and, optionally, an image. */
data class Reply(val text: String, val image: Bitmap? = null)

/**
 * HAYAT brain.
 * 1) handleCommand: instant local commands (phone, memory, earnings, reminders, notifications) - no network.
 * 2) respond: network features (agent planning, hadith, stock price, deep research, image creation) and the AI router.
 * API keys are stored encrypted by [KeyVault] (Android Keystore); built-in keys come from GitHub secrets.
 *
 * Two modes: Online AI (default) and Private Local. In Private Local mode nothing is sent to any cloud
 * service; only local commands work. The mode never switches by itself.
 *
 * Risky actions (a direct phone call, running an agent plan) ask for confirmation first: "haan" or "nahi".
 */
object Brain {

    private const val PREFS = "hayat_prefs"
    const val K_GROQ = "groq"
    const val K_GEMINI = "gemini"
    const val K_OPENROUTER = "openrouter"
    const val K_EMERGENCY = "emergency_number"
    const val K_MODE = "ai_mode" // "online" or "local"

    // Model names can be changed here if a provider retires one.
    // Dec 2026: Groq retired llama-3.1-8b-instant (Aug 16), Gemini retired 2.0 flash (Jun 1).
    private const val GROQ_MODEL = "openai/gpt-oss-20b"
    private const val GEMINI_MODEL = "gemini-3.5-flash-lite"
    private const val OPENROUTER_MODEL = "openai/gpt-oss-20b:free"

    private const val SYSTEM_PROMPT =
        "You are HAYAT, a caring, friendly personal assistant and companion. " +
        "Reply in short, natural Roman Urdu unless the user writes in another language. " +
        "Be warm and, when it fits, ask how the user is doing."

    private const val LOCAL_MSG =
        "Private Local Mode on hai, is liye AI, internet aur image wali features band hain aur aap ki baat kisi cloud ko nahi bheji ja rahi. " +
        "Phone ki local commands chal rahi hain: call, torch, app kholna, time, emergency, yaad rakhna, kamai tracker, reminders. " +
        "Online AI chahiye to Settings mein 'Online AI' chunein."

    /** Name of the AI service that answered last (shown in Settings). */
    @Volatile var lastProvider: String = ""

    /** Remembered facts added to the AI prompt (Online mode only). Refreshed on every online request. */
    @Volatile private var memoryNote: String = ""

    /** An action waiting for the user's "haan" / "nahi". */
    @Volatile private var pending: (() -> String)? = null

    /** Used by the agent: the next "haan" runs [action], "nahi" cancels it. */
    fun setPending(action: () -> String) {
        pending = action
    }

    private fun sp(): String = SYSTEM_PROMPT + memoryNote

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Names whose values are secrets: stored encrypted in KeyVault, never as plain text. */
    private val apiKeyNames = setOf(K_GROQ, K_GEMINI, K_OPENROUTER, "elevenlabs", "sunnah", "marketstack")

    fun get(ctx: Context, name: String): String =
        if (name in apiKeyNames) KeyVault.read(ctx, name)
        else prefs(ctx).getString(name, "") ?: ""

    fun put(ctx: Context, name: String, value: String) {
        if (name in apiKeyNames) {
            try { KeyVault.save(ctx, name, value) } catch (e: Exception) { /* keystore unavailable: key not saved */ }
        } else {
            prefs(ctx).edit().putString(name, value.trim()).apply()
        }
    }

    /** One-time move of keys saved as plain text by older versions into the encrypted KeyVault. */
    fun migrateLegacyKeys(ctx: Context) {
        val p = prefs(ctx)
        val editor = p.edit()
        var changed = false
        for (n in apiKeyNames) {
            val old = p.getString(n, "") ?: ""
            if (old.isBlank()) continue
            try {
                if (KeyVault.readStored(ctx, n).isBlank()) KeyVault.save(ctx, n, old)
                editor.remove(n)
                changed = true
            } catch (e: Exception) { /* keep the old value if encryption failed */ }
        }
        if (changed) editor.apply()
    }

    // ---------- Mode: Online AI / Private Local ----------
    fun isLocal(ctx: Context): Boolean = prefs(ctx).getString(K_MODE, "online") == "local"

    fun setLocal(ctx: Context, local: Boolean) {
        prefs(ctx).edit().putString(K_MODE, if (local) "local" else "online").apply()
    }

    private fun groqKey(ctx: Context) = get(ctx, K_GROQ)
    private fun geminiKey(ctx: Context) = get(ctx, K_GEMINI)
    private fun openRouterKey(ctx: Context) = get(ctx, K_OPENROUTER)

    fun hasAnyKey(ctx: Context) =
        groqKey(ctx).isNotBlank() || geminiKey(ctx).isNotBlank() || openRouterKey(ctx).isNotBlank()

    // ---------- Urdu script -> Roman ----------
    private val urduMap = listOf(
        "یاد رکھو" to "yaad rakho", "بھول جاؤ" to "bhool jao",
        "واٹس ایپ" to "whatsapp", "واٹسایپ" to "whatsapp", "یوٹیوب" to "youtube",
        "کال" to "call", "ٹارچ" to "torch", "فلیش لائٹ" to "flashlight",
        "کھولو" to "kholo", "کھول" to "kholo", "کرو" to "karo", "کو" to "ko",
        "آن" to "on", "آف" to "off", "بند" to "off", "ٹائم" to "time",
        "مدد" to "madad", "بچاؤ" to "bachao", "ایمرجنسی" to "emergency", "میسج" to "message",
        "حدیث" to "hadith", "تحقیق" to "research", "تصویر" to "image",
        "ہاں" to "haan", "نہیں" to "nahi"
    )

    private fun normalize(s: String): String {
        var r = s
        for ((u, l) in urduMap) r = r.replace(u, l)
        return r.replace(Regex("\\s+"), " ").trim()
    }

    // ---------- Confirmation for risky actions ----------
    /**
     * If an action is waiting for confirmation, any new message settles it:
     * "haan" runs it, "nahi" cancels it, anything else forgets it and is handled normally.
     */
    private fun checkPending(l: String): String? {
        val p = pending ?: return null
        pending = null
        return when (l) {
            "haan", "han", "ha", "yes", "ok", "kar do", "haan karo" -> p()
            "nahi", "na", "no", "cancel" -> "Theek hai, cancel kar diya."
            else -> null
        }
    }

    // ---------- Memory commands (local, private) ----------
    /**
     * yaad rakho <text> | yaadein | bhool jao <number> | sab bhool jao | yaad badlo <number> <new text>
     * Returns null if the text is not a memory command.
     */
    private fun memoryCommand(ctx: Context, t: String, l: String): String? {
        val refuse = "Password, PIN, OTP, card number ya API key main yaad nahi rakhti, ye mehfooz nahi. Koi aur baat batayein."
        try {
            if (l.startsWith("yaad rakho ")) {
                val text = t.substring(11).trim()
                if (text.isEmpty()) return "Kya yaad rakhna hai? Masalan: yaad rakho meri behan ka naam Ayesha hai"
                if (MemoryStore.looksSensitive(text)) return refuse
                val id = MemoryStore.add(ctx, text)
                return "Yaad kar liya (#$id): $text"
            }
            if (l == "yaadein" || l == "meri yaadein" || l == "memory" || l == "what do you remember") {
                val items = MemoryStore.all(ctx)
                if (items.isEmpty()) return "Abhi kuch yaad nahi rakha. Likhein: yaad rakho ..."
                return "Meri yaadein:\n" + items.joinToString("\n") { "#${it.id} ${it.text}" } +
                    "\n\nMitane ke liye: bhool jao 3  |  sab bhool jao\nBadalne ke liye: yaad badlo 3 naya text"
            }
            if (l == "sab bhool jao" || l == "forget all") {
                val n = MemoryStore.deleteAll(ctx)
                return "$n yaadein mita di."
            }
            if (l.startsWith("bhool jao ") || l.startsWith("forget ")) {
                val id = t.substringAfterLast(" ").removePrefix("#").toLongOrNull()
                    ?: return "Kaun si yaad mitani hai? Number batayein, masalan: bhool jao 3"
                return if (MemoryStore.delete(ctx, id)) "Yaad #$id mita di." else "Yaad #$id nahi mili."
            }
            if (l.startsWith("yaad badlo ")) {
                val rest = t.substring(11).trim()
                val id = rest.substringBefore(" ").removePrefix("#").toLongOrNull()
                    ?: return "Masalan: yaad badlo 3 naya text"
                val text = rest.substringAfter(" ", "").trim()
                if (text.isEmpty()) return "Naya text bhi likhein, masalan: yaad badlo 3 naya text"
                if (MemoryStore.looksSensitive(text)) return refuse
                return if (MemoryStore.edit(ctx, id, text)) "Yaad #$id badal di: $text" else "Yaad #$id nahi mili."
            }
        } catch (e: Exception) {
            return "Yaad ka masla: ${e.message}"
        }
        return null
    }

    // ---------- Local commands (no network) ----------
    /** Returns a reply if the text was a local command, otherwise null. */
    fun handleCommand(ctx: Context, raw: String): String? {
        val t = normalize(raw)
        val l = t.lowercase()

        checkPending(l)?.let { return it }
        memoryCommand(ctx, t, l)?.let { return it }
        Extras.handle(ctx, t, l)?.let { return it }

        if (l.contains("emergency") || l.contains("madad karo") || l.contains("bachao")) {
            return emergency(ctx)
        }

        if (l.contains("torch") || l.contains("flashlight")) {
            val off = l.contains("off") || l.contains("band")
            return torch(ctx, !off)
        }

        val callName = Regex("^(.+?)\\s+ko\\s+call.*$").find(l)?.groupValues?.get(1)
            ?: if (l.startsWith("call ")) l.substring(5).replace(Regex("\\s+karo$"), "").trim() else null
        if (callName != null && callName.isNotBlank()) {
            val number = if (callName.all { it.isDigit() || it == '+' || it == ' ' })
                callName.replace(" ", "") else findNumber(ctx, callName)
            if (number == null) return "'$callName' contacts mein nahi mila (ya contacts ki permission nahi di)."
            val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                // A direct call needs the user's confirmation first.
                val app = ctx.applicationContext
                pending = {
                    start(app, Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")))
                    "$callName ko call kar raha hoon."
                }
                return "$callName ($number) ko call karun? 'haan' ya 'nahi' likhein."
            }
            start(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
            return "$callName ka number dialer mein khol diya, call button aap dabayein."
        }

        if (l.startsWith("whatsapp ") || l.startsWith("message ")) {
            val rest = t.substringAfter(" ").trim()
            val name = rest.substringBefore(" ")
            val msg = rest.substringAfter(" ", "").trim()
            val number = if (name.all { it.isDigit() || it == '+' }) name else findNumber(ctx, name)
            if (number == null) return "'$name' contacts mein nahi mila."
            val clean = number.filter { it.isDigit() }
            start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$clean?text=" + URLEncoder.encode(msg, "UTF-8"))))
            return "WhatsApp khol raha hoon, message tayyar hai. Send aap khud dabayein."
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

    // ---------- Contacts / apps (phonetic) ----------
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

    // ---------- Network features (call on a background thread) ----------
    fun respond(ctx: Context, history: List<Pair<String, String>>, raw: String): Reply {
        // Private Local Mode: nothing leaves the phone.
        if (isLocal(ctx)) return Reply(LOCAL_MSG)
        memoryNote = try { MemoryStore.promptNote(ctx) } catch (e: Exception) { "" }
        val t = normalize(raw)
        val l = t.lowercase()
        fun arg() = t.substringAfter(" ").trim()
        return when {
            l.startsWith("agent ") -> Reply(Agent.plan(ctx, arg()))
            l.startsWith("hadith ") || l.startsWith("sunnah ") -> Reply(sunnah(ctx, arg()))
            l.startsWith("price ") || l.startsWith("stock ") -> Reply(stockPrice(ctx, arg()))
            l.startsWith("deep research ") -> Reply(research(ctx, t.substringAfter("deep research ").trim()))
            l.startsWith("research ") -> Reply(research(ctx, arg()))
            l.startsWith("image ") || l.startsWith("draw ") || l.startsWith("tasveer ") -> createImage(ctx, arg())
            else -> Reply(askAi(ctx, history))
        }
    }

    private fun sunnah(ctx: Context, query: String): String {
        val key = get(ctx, "sunnah")
        if (key.isBlank()) return "Sunnah API key set nahi hai (Settings mein 'Sunnah API' mein daal dein)."
        if (query.isBlank()) return "Kya search karna hai? Masalan: hadith namaz ki fazilat"
        return try {
            val res = post("https://sunnah.amanahagent.cloud/api/v1/search", JSONObject().put("q", query),
                mapOf("X-API-Key" to key))
            val trimmed = res.take(6000)
            if (hasAnyKey(ctx)) {
                askAi(ctx, listOf("user" to ("Ye hadith search ke results hain. Roman Urdu mein mukhtasar bayan karo, " +
                    "hadith ka hawala (kitab/number) zaroor likho aur kuch apni taraf se mat badhao:\n" + trimmed)))
            } else trimmed.take(1500)
        } catch (e: Exception) {
            "Hadith search nahi chala: ${e.message}"
        }
    }

    private fun stockPrice(ctx: Context, symbolRaw: String): String {
        val key = get(ctx, "marketstack")
        if (key.isBlank()) return "Marketstack key set nahi hai (Settings mein 'Marketstack' mein daal dein)."
        val symbol = symbolRaw.trim().uppercase().filter { it.isLetterOrDigit() || it == '.' }
        if (symbol.isEmpty()) return "Symbol batayein, masalan: price AAPL"
        return try {
            var text = get("https://api.marketstack.com/v1/eod/latest?access_key=$key&symbols=$symbol")
            if (text.contains("https_access_restricted")) {
                text = get("http://api.marketstack.com/v1/eod/latest?access_key=$key&symbols=$symbol")
            }
            val j = JSONObject(text)
            if (j.has("error")) return "Marketstack error: ${j.getJSONObject("error").optString("message")}"
            val arr = j.getJSONArray("data")
            if (arr.length() == 0) return "$symbol ka data nahi mila."
            val d = arr.getJSONObject(0)
            "${d.optString("symbol")}: close ${d.optString("close")} (open ${d.optString("open")}, " +
                "high ${d.optString("high")}, low ${d.optString("low")}) - ${d.optString("date").take(10)}"
        } catch (e: Exception) {
            "Price nahi mil saki: ${e.message}"
        }
    }

    /** Deep research: Gemini with live Google Search grounding (needs a Gemini key). */
    private fun research(ctx: Context, topic: String): String {
        val key = geminiKey(ctx)
        if (key.isBlank()) return "Deep research ke liye Gemini key chahiye (Settings mein 'Gemini' mein daal dein)."
        if (topic.isBlank()) return "Topic batayein, masalan: research solar panels price in Pakistan"
        return try {
            val prompt = "Is topic par internet se taza maloomat le kar tafseeli report likho: mukhtasar khulasa, " +
                "main points, aur akhir mein sources. Roman Urdu mein likho. Sirf wohi likho jo sources se milta hai.\nTopic: $topic"
            val r = geminiRaw(key, textContents(prompt), grounded = true, timeout = 70000)
            lastProvider = "Gemini (research)"
            r
        } catch (e: Exception) {
            "Research nahi ho saki: ${e.message}"
        }
    }

    /** Free image creation (Pollinations, no key). Saved to the gallery on Android 10+. */
    private fun createImage(ctx: Context, prompt: String): Reply {
        if (prompt.isBlank()) return Reply("Kya banana hai? Masalan: image sunset over mountains")
        return try {
            val url = "https://image.pollinations.ai/prompt/" +
                URLEncoder.encode(prompt, "UTF-8").replace("+", "%20") + "?width=768&height=768&nologo=true"
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 90000
            val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
                ?: return Reply("Image nahi ban saki, dobara try karein.")
            val saved = saveToGallery(ctx, bmp)
            lastProvider = "Pollinations (image)"
            Reply(if (saved) "Ye lijiye, gallery mein bhi save ho gayi." else "Ye lijiye.", bmp)
        } catch (e: Exception) {
            Reply("Image nahi ban saki: ${e.message}")
        }
    }

    private fun saveToGallery(ctx: Context, bmp: Bitmap): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "HAYAT_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/HAYAT")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        } catch (e: Exception) { false }
    }

    /** Camera vision: sends the photo to Gemini (needs a Gemini key). Blocked in Private Local Mode. */
    fun vision(ctx: Context, bmp: Bitmap, question: String): String {
        if (isLocal(ctx)) return LOCAL_MSG
        val key = geminiKey(ctx)
        if (key.isBlank()) return "Camera se dekhne ke liye Gemini key chahiye (Settings mein 'Gemini' mein daal dein)."
        return try {
            val scale = 1024f / maxOf(bmp.width, bmp.height)
            val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
            val out = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 80, out)
            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            val parts = JSONArray()
                .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
                .put(JSONObject().put("text", question))
            val contents = JSONArray().put(JSONObject().put("role", "user").put("parts", parts))
            val r = geminiRaw(key, contents, timeout = 45000)
            lastProvider = "Gemini (vision)"
            r
        } catch (e: Exception) {
            "Photo samajh nahi aayi: ${e.message}"
        }
    }

    // ---------- AI router ----------
    fun askAi(ctx: Context, history: List<Pair<String, String>>): String {
        if (isLocal(ctx)) return LOCAL_MSG
        val groq = groqKey(ctx)
        val gemini = geminiKey(ctx)
        val orKey = openRouterKey(ctx)
        if (groq.isBlank() && gemini.isBlank() && orKey.isBlank())
            return "AI jawab ke liye upar settings (gear) mein koi free key (Groq/Gemini/OpenRouter) ek baar daal dein."

        val msgs = history.dropWhile { it.first != "user" }.takeLast(10)
        val failed = mutableListOf<String>()

        if (groq.isNotBlank()) {
            try {
                val r = openAiStyle("https://api.groq.com/openai/v1/chat/completions", groq, GROQ_MODEL, msgs)
                lastProvider = "Groq"
                return r
            } catch (e: Exception) { failed.add("Groq: ${e.message}") }
        }
        if (gemini.isNotBlank()) {
            try {
                val r = geminiRaw(gemini, chatContents(msgs))
                lastProvider = "Gemini"
                return r
            } catch (e: Exception) { failed.add("Gemini: ${e.message}") }
        }
        if (orKey.isNotBlank()) {
            try {
                val r = openAiStyle("https://openrouter.ai/api/v1/chat/completions", orKey, OPENROUTER_MODEL, msgs)
                lastProvider = "OpenRouter"
                return r
            } catch (e: Exception) { failed.add("OpenRouter: ${e.message}") }
        }
        return "AI se jawab nahi aaya (${failed.joinToString("; ")}). Key ya internet check karein."
    }

    private fun post(url: String, body: JSONObject, headers: Map<String, String>, timeout: Int = 25000): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 10000
        conn.readTimeout = timeout
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: ""
        if (code !in 200..299) throw RuntimeException("HTTP $code " + text.replace(Regex("\\s+"), " ").take(100))
        return text
    }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 25000
        val code = conn.responseCode
        return (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: ""
    }

    private fun openAiStyle(url: String, key: String, model: String, msgs: List<Pair<String, String>>): String {
        val arr = JSONArray()
        arr.put(JSONObject().put("role", "system").put("content", sp()))
        msgs.forEach { (r, t) -> arr.put(JSONObject().put("role", r).put("content", t)) }
        // gpt-oss models think first; keep that short so the answer fits in max_tokens.
        val body = JSONObject().put("model", model).put("messages", arr).put("max_tokens", 1500)
        if (model.startsWith("openai/gpt-oss")) {
            if (url.contains("groq")) body.put("reasoning_effort", "low")
            else body.put("reasoning", JSONObject().put("effort", "low"))
        }
        val res = post(url, body, mapOf("Authorization" to "Bearer $key"))
        val text = JSONObject(res).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").optString("content", "").trim()
        if (text.isEmpty() || text == "null") throw RuntimeException("khali jawab")
        return text
    }

    private fun chatContents(msgs: List<Pair<String, String>>): JSONArray {
        val contents = JSONArray()
        msgs.forEach { (r, t) ->
            contents.put(JSONObject()
                .put("role", if (r == "assistant") "model" else "user")
                .put("parts", JSONArray().put(JSONObject().put("text", t))))
        }
        return contents
    }

    private fun textContents(prompt: String): JSONArray = chatContents(listOf("user" to prompt))

    private fun geminiRaw(key: String, contents: JSONArray, grounded: Boolean = false, timeout: Int = 25000): String {
        val body = JSONObject()
            .put("contents", contents)
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sp()))))
        if (grounded) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_MODEL:generateContent"
        val res = post(url, body, mapOf("x-goog-api-key" to key), timeout)
        val parts = JSONObject(res).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        return sb.toString().trim()
    }
}
