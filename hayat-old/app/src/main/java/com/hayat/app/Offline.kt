package com.hayat.app

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Bina internet ke kaam: waqt, tarikh, battery, hisaab, notes, alarm, purane jawab (cache), halki phulki baat.
 * Call, app kholna, torch, awaaz, WhatsApp wagaira pehle se bina net ke chalte hain.
 */
object Offline {
    fun online(c: Context): Boolean = try {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val n = cm.activeNetwork
        val cap = if (n != null) cm.getNetworkCapabilities(n) else null
        cap != null && cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) { true }

    // ------------------------------------------------------------ cache (online mile hue jawab, offline dobara kaam aate hain)
    private fun norm(q: String) = q.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun cachePut(c: Context, q: String, a: String) {
        if (a.length < 3 || q.length < 4 || a.length > 1500) return
        try {
            val o = JSONObject(Store.getStr(c, "ans_cache", "{}"))
            o.put(norm(q), JSONObject().put("t", System.currentTimeMillis()).put("a", a))
            while (o.length() > 60) {
                var oldest: String? = null; var ot = Long.MAX_VALUE
                val ks = o.keys()
                while (ks.hasNext()) {
                    val k = ks.next(); val t = o.optJSONObject(k)?.optLong("t") ?: 0L
                    if (t < ot) { ot = t; oldest = k }
                }
                if (oldest == null) break
                o.remove(oldest)
            }
            Store.putStr(c, "ans_cache", o.toString())
        } catch (_: Exception) { }
    }

    private fun cacheGet(c: Context, q: String): String? = try {
        JSONObject(Store.getStr(c, "ans_cache", "{}")).optJSONObject(norm(q))?.optString("a")?.ifBlank { null }
    } catch (_: Exception) { null }

    // ------------------------------------------------------------ notes
    fun notes(c: Context): List<String> = Store.getStr(c, "notes_v1").split("\n").filter { it.isNotBlank() }
    private fun addNote(c: Context, n: String) {
        val l = (notes(c) + n.replace("\n", " ").take(200)).takeLast(50)
        Store.putStr(c, "notes_v1", l.joinToString("\n"))
    }

    // ------------------------------------------------------------ hisaab
    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i] == ' ') i++ }
        fun expr(): Double {
            var v = term()
            while (true) {
                ws()
                if (i < s.length && (s[i] == '+' || s[i] == '-')) { val op = s[i++]; val r = term(); v = if (op == '+') v + r else v - r } else return v
            }
        }
        fun term(): Double {
            var v = factor()
            while (true) {
                ws()
                if (i < s.length && (s[i] == '*' || s[i] == '/')) {
                    val op = s[i++]; val r = factor()
                    v = if (op == '*') v * r else { if (r == 0.0) throw ArithmeticException(); v / r }
                } else return v
            }
        }
        fun factor(): Double {
            ws()
            if (i < s.length && s[i] == '-') { i++; return -factor() }
            if (i < s.length && s[i] == '(') { i++; val v = expr(); ws(); if (i < s.length && s[i] == ')') i++; return v }
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (st == i) throw IllegalArgumentException()
            return s.substring(st, i).toDouble()
        }
    }

    private fun tryMath(t0: String): String? {
        var t = t0.lowercase()
        t = t.map { ch -> when (ch) { in '٠'..'٩' -> '0' + (ch - '٠'); in '۰'..'۹' -> '0' + (ch - '۰'); else -> ch } }.joinToString("")
        t = t.replace(Regex("\\b(plus|jama|aur|جمع)\\b"), "+").replace(Regex("\\b(minus|ghata|تفریق)\\b"), "-")
            .replace(Regex("\\b(guna|into|times|multiply|ضرب|x)\\b"), "*").replace(Regex("\\b(taqseem|divided by|divide|bata|تقسیم)\\b"), "/")
            .replace("×", "*").replace("÷", "/").replace("−", "-")
        if (!Regex("\\d").containsMatchIn(t) || !Regex("[+\\-*/]").containsMatchIn(t)) return null
        val m = Regex("[\\d.+\\-*/() ]{3,}").findAll(t).maxByOrNull { it.value.trim().length } ?: return null
        val e = m.value.trim()
        if (!Regex("\\d\\s*[+\\-*/]\\s*[\\d(-]").containsMatchIn(e)) return null
        return try {
            val v = P(e).expr()
            val txt = if (v == Math.floor(v) && Math.abs(v) < 1e12) v.toLong().toString() else String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
            "Jawab: $txt"
        } catch (_: Exception) { null }
    }

    // ------------------------------------------------------------ alarm
    private val days = listOf("Itwaar", "Peer", "Mangal", "Budh", "Jumeraat", "Jumma", "Hafta")
    private val months = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

    private fun tryAlarm(c: Context, t: String): String? {
        if (!Regex("(?i)(alarm|الارم|الارم)").containsMatchIn(t)) return null
        val m = Regex("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|baje|bje|بجے|subah|shaam|raat)?", RegexOption.IGNORE_CASE).find(t) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifBlank { "0" }.toInt()
        val tag = m.groupValues[3].lowercase()
        val ctxT = t.lowercase()
        val pm = tag == "pm" || tag == "shaam" || tag == "raat" || ctxT.contains("shaam") || ctxT.contains("raat") || ctxT.contains("sham")
        if (pm && h < 12) h += 12
        if (!pm && h == 12 && (tag == "am" || ctxT.contains("subah"))) h = 0
        if (h > 23 || min > 59) return null
        return try {
            val i = Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                .putExtra(android.provider.AlarmClock.EXTRA_HOUR, h)
                .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, min)
                .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "HAYAT")
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            c.startActivity(i)
            "Alarm ${String.format(Locale.US, "%02d:%02d", h, min)} par laga diya ⏰"
        } catch (_: Exception) { "Alarm nahi lag saka. Phone ki Clock app check karein." }
    }

    // ------------------------------------------------------------ main
    private val jokes = listOf(
        "Teacher: 'Kal school kyun nahi aaye?' Bacha: 'Sir, kal chhutti ka plan tha, aap ko bata dena bhool gaya.' 😄",
        "Dost: 'Net slow hai.' Main: 'Ye net nahi, sabr ka imtehan hai.' 😅",
        "Biwi: 'Mujhe diet par jana hai.' Shohar: 'Theek hai, main bhi saath chalta hoon… khane ke baad.' 🍛"
    )
    private val shayari = listOf(
        "Dosti woh hai jo bina kahe samajh jaye, aur bina maange saath nibha jaye. 💜",
        "Waqt ka kya hai, guzar hi jata hai; achhe log yaad reh jate hain. ✨",
        "Mushkil ke baad aasani hai, bas thoda sabr aur thodi si imaani. 🌸"
    )
    private var rot = 0

    /** Offline jawab. null = is baat ka offline jawab nahi. */
    fun answer(c: Context, raw: String): String? {
        val t = raw.trim().trimEnd('.', '!', '?', '۔', '؟')
        val l = t.lowercase()
        tryAlarm(c, t)?.let { return it }
        tryMath(t)?.let { return it }

        if (Regex("(?i)(note\\s*(karo|likho|kar\\s*lo|kar do)|نوٹ\\s*(کرو|لکھو)|yaad\\s*rakh|یاد\\s*رکھ)").containsMatchIn(l)) {
            val body = t.replace(Regex("(?i)^(hayat\\s*)?(note|نوٹ)\\s*(karo|likho|kar\\s*lo|kar do|کرو|لکھو)\\s*[:\\-]?\\s*"), "")
                .replace(Regex("(?i)\\b(ye|yeh|is ko|isko)\\s+(note|yaad)\\b.*$"), "").trim()
            if (body.length >= 2 && body.length < 200) { addNote(c, body); return "Note kar liya ✅: $body" }
        }
        if (Regex("(?i)(mere\\s+notes?|notes?\\s+(dikhao|sunao|batao|parho)|میرے\\s+نوٹ)").containsMatchIn(l)) {
            val n = notes(c)
            return if (n.isEmpty()) "Abhi koi note nahi hai." else "Aap ke notes:\n" + n.takeLast(10).mapIndexed { i, s -> "${i + 1}) $s" }.joinToString("\n")
        }
        if (Regex("(?i)(notes?\\s+(mita|delete|saaf|clear))").containsMatchIn(l)) { Store.putStr(c, "notes_v1", ""); return "Saare notes mita diye." }

        if (Regex("(?i)(kitne\\s+baje|time\\s+kya|waqt\\s+kya|abhi\\s+time|current time|وقت|کتنے\\s+بجے|ٹائم)").containsMatchIn(l)) {
            return "Abhi " + SimpleDateFormat("h:mm a", Locale.US).format(Date()) + " ho rahe hain. 🕒"
        }
        if (Regex("(?i)(aaj\\s+(kya|ki)|date\\s+kya|tarikh|taareekh|تاریخ|آج\\s+کیا\\s+دن|which day|aaj kon sa din)").containsMatchIn(l)) {
            val cal = Calendar.getInstance()
            val d = days[(cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
            return "Aaj $d hai, ${cal.get(Calendar.DAY_OF_MONTH)} ${months[cal.get(Calendar.MONTH)]} ${cal.get(Calendar.YEAR)}. 📅"
        }
        if (Regex("(?i)(battery|بیٹری|charge\\s+kitna)").containsMatchIn(l)) {
            val bm = c.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            return "Battery ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}% hai. 🔋"
        }
        if (Regex("(?i)(mera\\s+naam\\s+kya|my name)").containsMatchIn(l)) {
            val n = Memory.facts(c).firstOrNull { it.startsWith("Naam:") }
            return if (n != null) "Aap ka naam ${n.removePrefix("Naam:").trim()} hai 💜" else "Aap ne abhi tak naam nahi bataya. 'Mera naam ... hai' bol dein."
        }
        if (Regex("(?i)(mujhe\\s+kya\\s+pasand|meri\\s+pasand|what do i like)").containsMatchIn(l)) {
            val li = Memory.likes(c); val di = Memory.dislikes(c)
            if (li.isEmpty() && di.isEmpty()) return "Abhi mujhe aap ki pasand nahi pata. Bolein: 'mujhe ... pasand hai'."
            return (if (li.isNotEmpty()) "Pasand: " + li.joinToString(", ") + "\n" else "") + (if (di.isNotEmpty()) "Na-pasand: " + di.joinToString(", ") else "")
        }
        if (Regex("(?i)(joke|latifa|لطیفہ|hansao|ہنساؤ)").containsMatchIn(l)) return jokes[rot++ % jokes.size]
        if (Regex("(?i)(shayari|شاعری|shair|sher\\s+sunao)").containsMatchIn(l)) return shayari[rot++ % shayari.size]
        if (Regex("(?i)^(hayat\\s*)?(assalam|salam|salaam|hello|hi|hey|سلام|ہیلو|السلام)").containsMatchIn(l) && l.length < 40) {
            val n = Memory.facts(c).firstOrNull { it.startsWith("Naam:") }?.removePrefix("Naam:")?.trim()
            return "Wa alaikum assalam${if (n != null) " $n" else ""}! Abhi internet nahi, lekin main yahin hoon 💜"
        }
        if (Regex("(?i)(kya\\s+haal|kaise\\s+ho|kya\\s+hal|how are you|کیا\\s+حال|کیسے\\s+ہو)").containsMatchIn(l)) return "Main theek hoon, shukriya! Aap sunao? (Abhi net band hai, par baat kar sakte hain.)"
        if (Regex("(?i)(shukriya|thanks|thank you|شکریہ)").containsMatchIn(l) && l.length < 30) return "Koi baat nahi 💜"

        cacheGet(c, t)?.let { return "$it\n\n(📦 purana jawab, net nahi hai)" }
        return null
    }

    fun helpText(): String =
        "📴 Abhi internet nahi hai. Bina net ke yeh ho sakta hai:\n" +
            "• call / app kholna / torch / awaaz\n• \"alarm laga do 7 baje\"\n• \"note karo: ...\" aur \"mere notes\"\n" +
            "• waqt, tarikh, battery, hisaab (12*5)\n• latifa / shayari\n• aap ki pasand-na-pasand yaad rakhna\n" +
            "Baqi jawab ke liye net chahiye."
}
