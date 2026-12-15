package com.hayat.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlin.math.abs

/**
 * Naam ko "awaaz ke dhaanche" mein badalta hai, taake Urdu aur Latin ek jaise ho jayen:
 * Ibrahim = ابراہیم = Abraham, Muzammil = مزمل, Sulaiman = سلیمان, Hamid Khan = حمید خان.
 */
object Phon {
    private val urdu: Map<Char, String> = hashMapOf(
        'ا' to "a", 'آ' to "a", 'أ' to "a", 'ب' to "b", 'پ' to "p", 'ت' to "t", 'ٹ' to "t", 'ث' to "s",
        'ج' to "j", 'چ' to "C", 'ح' to "h", 'خ' to "X", 'د' to "d", 'ڈ' to "d", 'ذ' to "s", 'ر' to "r",
        'ڑ' to "r", 'ز' to "s", 'ژ' to "s", 'س' to "s", 'ش' to "s", 'ص' to "s", 'ض' to "s", 'ط' to "t",
        'ظ' to "s", 'ع' to "", 'غ' to "g", 'ف' to "f", 'ق' to "k", 'ک' to "k", 'ك' to "k", 'گ' to "g",
        'ل' to "l", 'م' to "m", 'ن' to "n", 'ں' to "n", 'و' to "w", 'ہ' to "h", 'ھ' to "", 'ء' to "",
        'ی' to "y", 'ي' to "y", 'ے' to "y", 'ئ' to "y", 'ۃ' to "h", 'ه' to "h", 'ة' to "h"
    )

    /** Rishte/izzat ke lafz: naam ke saath hon to match mein zaroori nahi. */
    private val relation = setOf(
        "bhai", "bhaiya", "bhaijan", "bhaiyya", "bhi", "baji", "api", "ji", "sahab", "saab", "sahib", "sab",
        "sir", "madam", "uncle", "aunty", "chacha", "mama", "khala", "bhabhi", "dost", "mr", "mrs", "miss"
    )

    fun words(s: String): List<String> = s.split(Regex("[\\s\\-_.,]+")).filter { it.isNotBlank() }

    fun skeleton(raw: String): String {
        val lat = StringBuilder()
        for (ch in raw.lowercase()) {
            val u = urdu[ch]
            when {
                u != null -> lat.append(u)
                ch in 'a'..'z' -> lat.append(ch)
                else -> {}
            }
        }
        var s = lat.toString()
        s = s.replace("wh", "w").replace("kh", "X").replace("ch", "C").replace("sh", "s").replace("gh", "g")
            .replace("zh", "s").replace("ph", "f").replace("th", "t").replace("dh", "d").replace("bh", "b")
            .replace("jh", "j").replace("ck", "k").replace("q", "k").replace("c", "k").replace("z", "s")
        val sb = StringBuilder()
        var prev = ' '
        for (ch in s) {
            if (ch in "aeiouywAEIOUYW") continue
            val l = ch.lowercaseChar()
            if (l != prev) sb.append(l)
            prev = l
        }
        return sb.toString()
    }

    /** Poore lafzon ka dhaancha jorh kar (app ke naam jaise "واٹس ایپ بزنس" ke liye). */
    fun skelAll(s: String): String = words(s).joinToString("") { skeleton(it) }

    private fun lev1(a: String, b: String): Boolean {
        if (a == b) return true
        if (abs(a.length - b.length) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++; j++
            } else {
                edits++
                if (edits > 1) return false
                when {
                    a.length > b.length -> i++
                    a.length < b.length -> j++
                    else -> { i++; j++ }
                }
            }
        }
        edits += (a.length - i) + (b.length - j)
        return edits <= 1
    }

    private fun tokenScore(q: String, c: String): Int = when {
        q == c -> 4
        q.length >= 3 && c.length >= 3 && (c.startsWith(q) || q.startsWith(c)) -> 3
        q.length >= 3 && c.length >= 3 && (c.contains(q) || q.contains(c)) -> 2
        q.length >= 4 && c.length >= 4 && lev1(q, c) -> 2
        else -> 0
    }

    /** 0 = match nahi. Zyada = behtar match. */
    fun score(query: String, name: String): Int {
        val qWords = words(query).filter { it.lowercase() !in relation }
        val qs = qWords.map { skeleton(it) }.filter { it.isNotEmpty() }
        if (qs.isEmpty()) return 0
        val cs = words(name).map { skeleton(it) }.filter { it.isNotEmpty() }
        if (cs.isEmpty()) return 0
        var total = 0
        var required = 0
        for (q in qs) {
            val best = cs.maxOf { tokenScore(q, it) }
            if (q.length < 2) {
                total += best
                continue
            }
            if (best == 0) return 0
            total += best
            required++
        }
        if (required == 0 && total == 0) return 0
        var sc = total * 10 - (cs.size - qs.size).coerceAtLeast(0)
        val nl = name.lowercase().trim()
        if (nl == query.lowercase().trim()) sc += 1000
        else if (words(name).any { w -> qWords.any { it.lowercase() == w.lowercase() } }) sc += 100
        return sc
    }

    class Row(val name: String, val number: String, val id: Long)

    /** null = Contacts permission nahi. */
    fun readContacts(ctx: Context): List<Row>? {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val rows = ArrayList<Row>()
        val seen = HashSet<Long>()
        try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID
                ),
                null, null, null
            )?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getLong(2)
                    val num = cur.getString(1) ?: ""
                    if (num.isBlank()) continue
                    if (seen.add(id)) rows.add(Row(cur.getString(0) ?: "", num, id))
                }
            }
        } catch (_: Exception) {
        }
        return rows
    }

    fun lookup(ctx: Context, query: String): Actions.Lookup {
        val rows = readContacts(ctx) ?: return Actions.Lookup.NoPermission
        if (query.isBlank()) return Actions.Lookup.None
        val scored = rows.map { it to score(query, it.name) }.filter { it.second > 0 }.sortedByDescending { it.second }
        if (scored.isEmpty()) return Actions.Lookup.None
        val top = scored[0].second
        val best = scored.filter { it.second == top }
        if (best.size == 1) return Actions.Lookup.One(best[0].first.name, best[0].first.number)
        return Actions.Lookup.Many(best.take(5).map { it.first.name to it.first.number })
    }
}
