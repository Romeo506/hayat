package com.hayat.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * HAYAT aap ki pasand / na-pasand / zaroori baatein khud yaad rakhti hai (bina AI ke, seedha phone mein).
 * "mujhe biryani pasand hai", "mujhe jhoot pasand nahi", "mera naam Ali hai", "main Lahore mein rehta hoon"
 * jaise jumlon se. Sab kuch phone mein encrypted rehta hai. Setup > Yaadein mein dekh / mita sakte hain.
 */
object Memory {
    private const val KEY = "profile_v1"
    private const val MAX = 40

    private fun load(c: Context): JSONObject = try {
        JSONObject(Store.getStr(c, KEY, "{}"))
    } catch (_: Exception) { JSONObject() }

    private fun list(o: JSONObject, k: String): MutableList<String> {
        val a = o.optJSONArray(k) ?: JSONArray()
        return MutableList(a.length()) { a.optString(it) }.filter { it.isNotBlank() }.toMutableList()
    }

    fun likes(c: Context) = list(load(c), "likes")
    fun dislikes(c: Context) = list(load(c), "dislikes")
    fun facts(c: Context) = list(load(c), "facts")

    private fun add(c: Context, kind: String, item: String): Boolean {
        val it0 = item.trim().trim('.', ',', '!', '؟', '۔', '"').take(80)
        if (it0.length < 2) return false
        val o = load(c)
        val l = list(o, kind)
        if (l.any { x -> x.equals(it0, ignoreCase = true) }) return false
        l.add(it0)
        while (l.size > MAX) l.removeAt(0)
        o.put(kind, JSONArray(l))
        Store.putStr(c, KEY, o.toString())
        return true
    }

    fun remove(c: Context, kind: String, item: String) {
        val o = load(c)
        val l = list(o, kind).filter { it != item }
        o.put(kind, JSONArray(l))
        Store.putStr(c, KEY, o.toString())
    }

    fun clear(c: Context) { Store.putStr(c, KEY, "{}") }

    fun addManual(c: Context, kind: String, item: String) = add(c, kind, item)

    // ---- Seekhna
    private val neg = "(?:nahi|nahin|nhi|nai|نہیں|نہی)"
    private val me = "(?:mujhe|mujha|mujhy|mjhe|mujh\\s*ko|mjhy|مجھے)"
    private val likeV = "(?:pasand|pasnd|psand|پسند|achh?a|acha|accha|اچھا|اچھی|pyara|pyari|پیارا|پیاری|favourite|favorite)"

    private val rxDisA = Regex("(?i)$me\\s+(.{2,60}?)\\s+$neg\\s+(?:$likeV|lagta|lagti|لگتا|لگتی)")
    private val rxDisB = Regex("(?i)$me\\s+(.{2,60}?)\\s+(?:pasand|پسند)\\s+$neg")
    private val rxDisC = Regex("(?i)$me\\s+(.{2,60}?)\\s+(?:se\\s+nafrat|se\\s+chid|bura\\s+lagta|bura\\s+lagti|بُرا|برا\\s+لگتا|سے\\s+نفرت)")
    private val rxDisD = Regex("(?i)\\bi\\s+(?:hate|dislike|don't like|do not like)\\s+(.{2,60})")
    private val rxLikeA = Regex("(?i)$me\\s+(.{2,60}?)\\s+(?:bohat\\s+|bahut\\s+|boht\\s+|zyada\\s+|بہت\\s+)?$likeV(?:\\s+(?:hai|hain|he|ہے|ہیں|aati|aata))?\\s*$")
    private val rxLikeB = Regex("(?i)\\bi\\s+(?:like|love|prefer)\\s+(.{2,60})")
    private val rxLikeC = Regex("(?i)(?:meri|mera|mere)\\s+(?:favou?rite|pasandida|پسندیدہ)\\s+(.{2,30}?)\\s+(.{2,40}?)\\s+(?:hai|he|hain|ہے)")
    private val rxStop = Regex("(?i)(?:aisa|ye|yeh|ایسا|یہ)\\s+(?:mat|na)\\s+(?:bolo|kaho|karo|bola\\s*karo|بولو|کہو|کرو)(?:\\s+(.{2,50}))?")
    private val rxName = Regex("(?i)(?:mera\\s+naam|my\\s+name\\s+is|mera\\s+nam|میرا\\s+نام)\\s+(.{2,25}?)\\s*(?:hai|he|ہے)?$")
    private val rxCity = Regex("(?i)\\bmain\\s+(.{2,25}?)\\s+(?:mein|me|main)\\s+reh(?:ta|ti)\\s+(?:hoon|hun|hu)")
    private val rxAge = Regex("(?i)(?:meri\\s+umar|meri\\s+age|my\\s+age\\s+is)\\s+(\\d{1,2})")

    /** Jumle se kuch seekha to chhota tasdeeqi jumla wapas deta hai, warna null. */
    fun learn(c: Context, raw: String): String? {
        val t = raw.trim().trimEnd('.', '!', '?', '۔', '؟')
        if (t.length < 6 || t.length > 160) return null
        rxName.find(t)?.let { if (add(c, "facts", "Naam: " + it.groupValues[1])) return "Theek hai, ${it.groupValues[1]} — yaad kar liya 💜" }
        rxAge.find(t)?.let { if (add(c, "facts", "Umar: " + it.groupValues[1])) return "Yaad kar liya." }
        rxCity.find(t)?.let { if (add(c, "facts", "Rehta hai: " + it.groupValues[1])) return "Achha, ${it.groupValues[1]} — yaad rakhungi." }
        for (r in listOf(rxDisA, rxDisB, rxDisC, rxDisD)) {
            val m = r.find(t) ?: continue
            val x = m.groupValues[1]
            if (add(c, "dislikes", x)) return "Samajh gayi, $x aap ko pasand nahi. Yaad rakhungi."
            return null
        }
        rxStop.find(t)?.let {
            val x = it.groupValues[1].ifBlank { "pichli baat" }
            if (add(c, "dislikes", "Mujhe '$x' nahi bolna chahiye")) return "Theek hai, aage se dhyan rakhungi."
        }
        rxLikeC.find(t)?.let {
            if (add(c, "likes", it.groupValues[1] + ": " + it.groupValues[2])) return "Yaad kar liya: ${it.groupValues[1]} — ${it.groupValues[2]}."
        }
        for (r in listOf(rxLikeA, rxLikeB)) {
            val m = r.find(t) ?: continue
            val x = m.groupValues[1]
            if (add(c, "likes", x)) return "Achha, $x aap ko pasand hai. Yaad kar liya."
            return null
        }
        return null
    }

    /** AI ke system prompt ke liye. */
    fun promptText(c: Context): String {
        val sb = StringBuilder()
        val f = facts(c); val l = likes(c); val d = dislikes(c)
        if (f.isNotEmpty()) sb.append("\nAbout him: ").append(f.joinToString("; "))
        if (l.isNotEmpty()) sb.append("\nHe likes: ").append(l.joinToString(", "))
        if (d.isNotEmpty()) sb.append("\nHe dislikes / do NOT do or mention: ").append(d.joinToString(", "))
        if (sb.isNotEmpty()) sb.append("\nUse this naturally, never list it back unless asked.")
        return sb.toString()
    }

    // ---- Chat history (phone mein, taake app band hone ke baad bhi wapas mile)
    fun saveChat(c: Context, msgs: List<Msg>) {
        try {
            val a = JSONArray()
            msgs.filter { (it.role == "user" || it.role == "assistant") && it.image == null && it.text.isNotBlank() }
                .takeLast(60).forEach { a.put(JSONObject().put("r", it.role).put("t", it.text.take(2500))) }
            Store.putStr(c, "chat_v1", a.toString())
        } catch (_: Exception) { }
    }

    fun loadChat(c: Context): List<Msg> = try {
        val a = JSONArray(Store.getStr(c, "chat_v1", "[]"))
        List(a.length()) { Msg(a.getJSONObject(it).optString("r"), a.getJSONObject(it).optString("t")) }
            .filter { it.text.isNotBlank() }
    } catch (_: Exception) { emptyList() }

    fun clearChat(c: Context) { Store.putStr(c, "chat_v1", "[]") }
}
