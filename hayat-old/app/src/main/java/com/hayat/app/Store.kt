package com.hayat.app

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.Locale

/** Everything saved on the phone (API key, settings, approved memories) is encrypted when possible. */
object Store {
    // Models badalte rehte hain (purane band ho jate hain), isliye yeh sirf shuruaati default hain.
    const val DEFAULT_GEMINI = "gemini-3.5-flash-lite"
    const val DEFAULT_GROQ = "openai/gpt-oss-20b"

    @Volatile private var p: SharedPreferences? = null

    @Synchronized
    private fun prefs(c: Context): SharedPreferences {
        p?.let { return it }
        val app = c.applicationContext
        val sp = try {
            val mk = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                app, "hayat_secure", mk,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            // Some phones have a broken keystore; fall back so the app still works.
            app.getSharedPreferences("hayat_plain", Context.MODE_PRIVATE)
        }
        p = sp
        return sp
    }

    /** Gemini key (sirf wahi jo user ne khud dali). Koi key app ke andar chhupi nahi hoti. */
    fun apiKey(c: Context): String =
        (prefs(c).getString("api_key", "") ?: "").ifBlank { BuildConfig.GEMINI_KEY }
    fun setApiKey(c: Context, v: String) { prefs(c).edit().putString("api_key", v).apply() }

    fun groqKey(c: Context): String =
        (prefs(c).getString("groq_key", "") ?: "").ifBlank { BuildConfig.GROQ_KEY }

    /** Copy ki hui key ko pehchan kar sahi jagah save karta hai. Service ka naam wapas deta hai (ya null). */
    fun saveDetectedKey(c: Context, raw: String): String? {
        val k = raw.trim().trim('"', '\'', ' ', '\n', '\r')
        return when {
            k.startsWith("gsk_") -> { setGroqKey(c, k); "Groq" }
            k.startsWith("AIza") -> { setApiKey(c, k); "Gemini" }
            k.startsWith("sk-or-") -> { setOpenRouterKey(c, k); "OpenRouter" }
            k.startsWith("csk-") -> { setCerebrasKey(c, k); "Cerebras" }
            else -> null
        }
    }
    fun setGroqKey(c: Context, v: String) { prefs(c).edit().putString("groq_key", v).apply() }

    fun openRouterKey(c: Context): String = prefs(c).getString("or_key", "") ?: ""
    fun setOpenRouterKey(c: Context, v: String) { prefs(c).edit().putString("or_key", v).apply() }

    /** OpenRouter ka model user khud likhta hai. Khali ho to OpenRouter istemal nahi hota. */
    fun openRouterModel(c: Context): String {
        val saved = (prefs(c).getString("or_model", "") ?: "").trim()
        // "openrouter/free" kabhi kabhi safety-filter model chun leta tha, isliye band.
        return if (saved == "openrouter/free" || saved.startsWith("meta-llama/llama-3.3-70b-instruct")) "" else saved
    }
    fun setOpenRouterModel(c: Context, v: String) { prefs(c).edit().putString("or_model", v).apply() }

    fun waBusiness(c: Context): Boolean = prefs(c).getBoolean("wa_business", false)
    fun setWaBusiness(c: Context, v: Boolean) { prefs(c).edit().putBoolean("wa_business", v).apply() }

    fun lastCall(c: Context): String = prefs(c).getString("last_call", "") ?: ""
    fun setLastCall(c: Context, v: String) { prefs(c).edit().putString("last_call", v).apply() }

    /** Khali = auto (app Groq se abhi ki live model list le kar khud chunti hai). */
    fun groqModel(c: Context): String {
        val saved = (prefs(c).getString("groq_model", "") ?: "").trim()
        // Groq ne yeh purane model band kar diye.
        return if (saved.startsWith("llama-3.1-8b") || saved.startsWith("llama-3.3-70b") || saved == DEFAULT_GROQ) "" else saved
    }
    fun setGroqModel(c: Context, v: String) { prefs(c).edit().putString("groq_model", v).apply() }

    fun cerebrasKey(c: Context): String = prefs(c).getString("cer_key", "") ?: ""
    fun setCerebrasKey(c: Context, v: String) { prefs(c).edit().putString("cer_key", v).apply() }
    fun cerebrasModel(c: Context): String {
        val saved = (prefs(c).getString("cer_model", "") ?: "").trim()
        return saved.ifBlank { "gpt-oss-120b" }
    }
    fun setCerebrasModel(c: Context, v: String) { prefs(c).edit().putString("cer_model", v).apply() }

    fun hasAnyKey(c: Context): Boolean =
        apiKey(c).isNotBlank() || groqKey(c).isNotBlank() || openRouterKey(c).isNotBlank() || cerebrasKey(c).isNotBlank()

    /** Research ka cache: wahi topic dobara pooche to limit kharch kiye bina foran dikha deta hai (7 din). */
    fun cachedReport(c: Context, topic: String): String? {
        return try {
            val o = org.json.JSONObject(prefs(c).getString("research_cache", "{}") ?: "{}")
            val e = o.optJSONObject(topic.trim().lowercase()) ?: return null
            if (System.currentTimeMillis() - e.optLong("t") > 7L * 24 * 3600 * 1000) null
            else e.optString("r").ifBlank { null }
        } catch (_: Exception) { null }
    }

    fun putReport(c: Context, topic: String, report: String) {
        try {
            val o = org.json.JSONObject(prefs(c).getString("research_cache", "{}") ?: "{}")
            o.put(topic.trim().lowercase(), org.json.JSONObject().put("t", System.currentTimeMillis()).put("r", report))
            while (o.length() > 15) {
                var oldestKey: String? = null
                var oldestT = Long.MAX_VALUE
                val ks = o.keys()
                while (ks.hasNext()) {
                    val k = ks.next()
                    val t = o.optJSONObject(k)?.optLong("t") ?: 0L
                    if (t < oldestT) { oldestT = t; oldestKey = k }
                }
                if (oldestKey == null) break
                o.remove(oldestKey)
            }
            prefs(c).edit().putString("research_cache", o.toString()).apply()
        } catch (_: Exception) {
        }
    }

    fun model(c: Context): String {
        val saved = (prefs(c).getString("model", "") ?: "").trim()
        return if (saved.isBlank() || saved == "gemini-2.5-flash-lite" ||
            saved.startsWith("claude-", ignoreCase = true) ||
            saved.startsWith("anthropic-", ignoreCase = true)) {
            DEFAULT_GEMINI
        } else saved
    }
    fun setModel(c: Context, v: String) { prefs(c).edit().putString("model", v).apply() }

    fun wake(c: Context): Boolean = prefs(c).getBoolean("wake", true)
    fun setWake(c: Context, v: Boolean) { prefs(c).edit().putBoolean("wake", v).apply() }

    /** true = WhatsApp message is sent and calls are placed without asking again. */
    fun directSend(c: Context): Boolean = prefs(c).getBoolean("direct_send", true)
    fun setDirectSend(c: Context, v: Boolean) { prefs(c).edit().putBoolean("direct_send", v).apply() }

    fun urduScript(c: Context): Boolean = prefs(c).getBoolean("urdu_script", false)
    fun setUrduScript(c: Context, v: Boolean) { prefs(c).edit().putBoolean("urdu_script", v).apply() }

    /** "auto" = phone ki apni bhasha (sab mulkon ke liye). */
    /**
     * Default "en-IN" rakha hai kyunke yeh Roman Urdu/Hindi ko aksar Roman script mein hi likhta hai
     * (jaisa aap type karte hain), jabke "ur-PK" hamesha Urdu script mein likhta hai jo fast-commands
     * se match nahi hoti. Setup mein badla ja sakta hai.
     */
    fun sttLangRaw(c: Context): String = prefs(c).getString("stt_lang", "en-IN") ?: "en-IN"
    fun sttLang(c: Context): String {
        val v = sttLangRaw(c)
        return if (v == "auto") Locale.getDefault().toLanguageTag() else v
    }
    fun setSttLang(c: Context, v: String) { prefs(c).edit().putString("stt_lang", v).apply() }

    /**
     * Bolne wali awaaz ki zubaan. Roman Urdu text ko agar English wali awaaz parhe to lafz toot-foot kar
     * ajeeb lagte hain — isliye Hindi (India) wali awaaz istemal hoti hai, jo Urdu ke bohat qareeb bolti hai
     * aur zyada tar phones mein pehle se mojood hoti hai. Urdu script on ho to seedha Urdu awaaz.
     */
    fun ttsLocale(c: Context): Locale {
        val tag = sttLang(c)
        if (tag.startsWith("ps", ignoreCase = true)) return Locale("ps", "AF")
        if (urduScript(c)) return Locale("ur", "PK")
        return if (tag.startsWith("ur", ignoreCase = true)) Locale("hi", "IN") else Locale.forLanguageTag(tag)
    }

    fun themeIdx(c: Context): Int = prefs(c).getInt("theme_idx", 0)
    fun setThemeIdx(c: Context, v: Int) { prefs(c).edit().putInt("theme_idx", v).apply() }

    /** "f" = ladki (female), "m" = ladka (male). Awaaz, jawab ki zubaan aur character isi se badalte hain. */
    fun gender(c: Context): String = prefs(c).getString("gender", "f") ?: "f"
    fun setGender(c: Context, v: String) { prefs(c).edit().putString("gender", v).apply() }
    fun female(c: Context): Boolean = gender(c) != "m"

    /** Dost wala mode: HAYAT khud hal chal poochti hai. */
    fun friend(c: Context): Boolean = prefs(c).getBoolean("friend", true)
    fun setFriend(c: Context, v: Boolean) { prefs(c).edit().putBoolean("friend", v).apply() }

    private fun voiceKey(c: Context): String = if (female(c)) "voice_idx" else "voice_idx_m"
    fun voiceIdx(c: Context): Int = prefs(c).getInt(voiceKey(c), 0)
    fun setVoiceIdx(c: Context, v: Int) { prefs(c).edit().putInt(voiceKey(c), v).apply() }

    fun memories(c: Context): List<String> =
        (prefs(c).getString("memories", "") ?: "").split("\n").filter { it.isNotBlank() }

    fun addMemory(c: Context, note: String) {
        val l = memories(c) + note.replace("\n", " ").take(200)
        prefs(c).edit().putString("memories", l.takeLast(30).joinToString("\n")).apply()
    }

    fun clearMemories(c: Context) { prefs(c).edit().remove("memories").apply() }

    fun removeMemoryAt(c: Context, index: Int) {
        val l = memories(c).toMutableList()
        if (index in l.indices) {
            l.removeAt(index)
            prefs(c).edit().putString("memories", l.joinToString("\n")).apply()
        }
    }

    fun emergencyContact(c: Context): String = prefs(c).getString("emergency_contact", "") ?: ""
    fun setEmergencyContact(c: Context, v: String) { prefs(c).edit().putString("emergency_contact", v.trim()).apply() }

    // ---- Generic helpers (naye features ke liye)
    fun getStr(c: Context, k: String, d: String = ""): String = prefs(c).getString(k, d) ?: d
    fun putStr(c: Context, k: String, v: String) { prefs(c).edit().putString(k, v).apply() }
    fun getBool(c: Context, k: String, d: Boolean): Boolean = prefs(c).getBoolean(k, d)
    fun putBool(c: Context, k: String, v: Boolean) { prefs(c).edit().putBoolean(k, v).apply() }
    fun getLong(c: Context, k: String, d: Long = 0L): Long = prefs(c).getLong(k, d)
    fun putLong(c: Context, k: String, v: Long) { prefs(c).edit().putLong(k, v).apply() }

    /** Natural (online) awaaz: band ho to sirf phone ki apni awaaz chalti hai. */
    fun naturalVoice(c: Context): Boolean = getBool(c, "natural_voice", true)
    fun setNaturalVoice(c: Context, v: Boolean) = putBool(c, "natural_voice", v)

    /** App Lock */
    fun lockOn(c: Context): Boolean = getBool(c, "lock_on", false)
    fun setLockOn(c: Context, v: Boolean) = putBool(c, "lock_on", v)
    fun blockShots(c: Context): Boolean = getBool(c, "block_shots", false)
    fun setBlockShots(c: Context, v: Boolean) = putBool(c, "block_shots", v)
}
