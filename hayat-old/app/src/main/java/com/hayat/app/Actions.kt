package com.hayat.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.net.HttpURLConnection
import java.net.URL
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import android.content.ContentUris
import android.provider.MediaStore

/** Phone actions, all done with normal Android intents. Nothing is sent or called automatically. */
object Actions {
    private val tag = Regex("\\[\\[ACTION\\s*(\\{.*?\\})\\s*\\]\\]", RegexOption.DOT_MATCHES_ALL)

    /** Splits the AI reply into (text to show, optional action JSON). */
    fun extract(text: String): Pair<String, JSONObject?> {
        val m = tag.find(text) ?: return text.trim() to null
        val obj = try { JSONObject(m.groupValues[1]) } catch (e: Exception) { null }
        val mine = if (obj != null) NewActions.tryRun(text, obj) else null
        if (mine != null) return (text.replace(tag, "").trim() + "\n\n" + mine).trim() to null
        return text.replace(tag, "").trim() to obj
    }

    private fun start(ctx: Context, i: Intent): Boolean = try {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        true
    } catch (e: Exception) {
        false
    }

    fun openUrl(ctx: Context, url: String): Boolean =
        start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    fun email(ctx: Context, to: String, subject: String): Boolean =
        start(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$to?subject=" + Uri.encode(subject))))

    /** Opens YouTube (app if installed) at the search results. You then tap the video. */
    fun youtube(ctx: Context, q: String): Boolean {
        val uri = if (q.isBlank()) Uri.parse("https://www.youtube.com")
        else Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q))
        return start(ctx, Intent(Intent.ACTION_VIEW, uri))
    }

    private val appAliases: List<Pair<List<String>, String>> = listOf(
        listOf("whatsapp business", "wa business", "whatsapp bussiness", "whatsapp w4b") to "com.whatsapp.w4b",
        listOf("whatsapp", "whats app", "wa") to "com.whatsapp",
        listOf("facebook", "fb", "face book", "fes buk", "fes book") to "com.facebook.katana",
        listOf("instagram", "insta", "ig") to "com.instagram.android",
        listOf("youtube", "you tube", "yt") to "com.google.android.youtube",
        listOf("chrome", "krom", "browser") to "com.android.chrome",
        listOf("tiktok", "tik tok") to "com.zhiliaoapp.musically",
        listOf("snapchat", "snap chat") to "com.snapchat.android",
        listOf("telegram") to "org.telegram.messenger",
        listOf("messenger") to "com.facebook.orca",
        listOf("twitter") to "com.twitter.android",
        listOf("gmail", "g mail") to "com.google.android.gm",
        listOf("maps", "google maps") to "com.google.android.apps.maps",
        listOf("play store", "playstore") to "com.android.vending",
        listOf("chatgpt", "chat gpt", "openai", "open ai") to "com.openai.chatgpt",
        listOf("gemini", "google gemini", "jemini") to "com.google.android.apps.bard",
        listOf("spotify") to "com.spotify.music",
        listOf("pinterest") to "com.pinterest",
        listOf("linkedin", "linked in") to "com.linkedin.android",
        listOf("tinder") to "com.tinder",
        listOf("netflix") to "com.netflix.mediaclient",
        listOf("amazon") to "in.amazon.mShop.android.shopping",
        listOf("daraz") to "pk.com.daraz.android",
        listOf("easypaisa", "easy paisa") to "pk.com.telenor.phoenix",
        listOf("jazzcash", "jazz cash") to "com.techlogix.mobilinkcustomer"
    )

    private fun launch(ctx: Context, pkg: String): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return start(ctx, i)
    }

    fun openApp(ctx: Context, name: String): Boolean {
        val n = name.trim().lowercase()
        if (n.isEmpty()) return false
        val sk = Phon.skelAll(n)

        // 1) Mashhoor apps: naam ya awaaz (Urdu/Latin) se
        val isBusiness = n.contains("business") || n.contains("bussiness") || sk.endsWith("bsns")
        for ((names, pkg) in appAliases) {
            val hit = names.any { it == n || Phon.skelAll(it) == sk }
            if (hit) {
                if (launch(ctx, pkg)) return true
                if (pkg == "com.whatsapp" && launch(ctx, "com.whatsapp.w4b")) return true
            }
        }
        if (isBusiness && (sk.startsWith("tsp") || n.contains("whats")) && launch(ctx, "com.whatsapp.w4b")) return true

        // 2) Phone mein maujood apps ke naam se
        val pm = ctx.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val labeled = apps.map { it to it.loadLabel(pm).toString() }
        val hit = labeled.firstOrNull { it.second.lowercase() == n }
            ?: labeled.firstOrNull { it.second.lowercase().contains(n) }
            ?: labeled.firstOrNull { sk.length >= 3 && Phon.skelAll(it.second) == sk }
            ?: labeled.firstOrNull { sk.length >= 4 && Phon.skelAll(it.second).contains(sk) }
            ?: return false
        return launch(ctx, hit.first.activityInfo.packageName)
    }

    /** Google search browser mein (images = true ho to tasveeron ki). */
    fun webSearch(ctx: Context, q: String, images: Boolean): Boolean {
        val url = "https://www.google.com/search?q=" + Uri.encode(q) + if (images) "&tbm=isch" else ""
        return start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    /** WhatsApp ki kaun si app: Business ya normal (jo phone mein ho / jo aap ne chuni). */
    fun waPackages(ctx: Context, forceBusiness: Boolean = false): List<String> {
        val pm = ctx.packageManager
        fun has(p: String) = pm.getLaunchIntentForPackage(p) != null
        val normal = has("com.whatsapp")
        val biz = has("com.whatsapp.w4b")
        val preferBiz = biz && !normal   // Business tabhi jab normal WhatsApp na ho
        val order = if (preferBiz) listOf("com.whatsapp.w4b", "com.whatsapp") else listOf("com.whatsapp", "com.whatsapp.w4b")
        return order.filter { has(it) }
    }

    /** Sab se naya screenshot (Photos permission chahiye). */
    fun latestScreenshot(ctx: Context): Uri? {
        return try {
            val proj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
            ctx.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, null, null,
                MediaStore.Images.Media.DATE_ADDED + " DESC"
            )?.use { cur ->
                var n = 0
                while (cur.moveToNext() && n < 80) {
                    n++
                    val nm = (cur.getString(1) ?: "").lowercase()
                    if (nm.contains("screenshot") || nm.contains("screen_shot") || nm.contains("scrnshot")) {
                        return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cur.getLong(0))
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Tasveer WhatsApp ke share screen par kholta hai (phir contact chunna aur Send dabana baqi hai). */
    fun shareImageToWhatsApp(ctx: Context, uri: Uri, business: Boolean): Boolean {
        for (pkg in waPackages(ctx, business)) {
            val i = Intent(Intent.ACTION_SEND).setType("image/*")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .setPackage(pkg)
            if (start(ctx, i)) return true
        }
        return false
    }

    /** Opens the WhatsApp chat with the message typed in. You still press Send yourself. */
    /** SMS seedha, foran bhejta hai (tap ki zaroorat nahi) — internet na ho tab bhi kaam karta hai. */
    fun sendSms(ctx: Context, digits: String, text: String): Boolean {
        return try {
            if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.SEND_SMS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return false
            val sm = ctx.getSystemService(android.telephony.SmsManager::class.java)
                ?: android.telephony.SmsManager.getDefault()
            val parts = sm.divideMessage(text)
            sm.sendMultipartTextMessage(digits, null, parts, null, null)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun whatsapp(ctx: Context, digits: String, text: String, business: Boolean = false): Boolean {
        val uri = Uri.parse("https://wa.me/$digits" + if (text.isNotBlank()) "?text=" + Uri.encode(text) else "")
        for (pkg in waPackages(ctx, business)) {
            if (start(ctx, Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))) return true
        }
        return start(ctx, Intent(Intent.ACTION_VIEW, uri))
    }

    /** Places the call directly (needs the Phone permission). */
    fun call(ctx: Context, number: String): Boolean =
        start(ctx, Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)))

    /** Opens one specific YouTube video; the YouTube app starts playing it. */
    fun watch(ctx: Context, id: String): Boolean {
        val uri = Uri.parse("https://www.youtube.com/watch?v=$id")
        return start(ctx, Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.youtube")) ||
            start(ctx, Intent(Intent.ACTION_VIEW, uri))
    }

    /** Finds the first video for a search (no API key). Blocking: call from a background thread. */
    fun youtubeVideoId(q: String): String? = try {
        val url = URL("https://www.youtube.com/results?search_query=" + Uri.encode(q) + "&sp=EgIQAQ%3D%3D")
        val c = url.openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
        )
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        c.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI")
        val html = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        c.disconnect()
        (Regex("\"videoRenderer\":\\{\"videoId\":\"([A-Za-z0-9_-]{11})\"").find(html)
            ?: Regex("\"videoId\":\"([A-Za-z0-9_-]{11})\"").find(html))?.groupValues?.get(1)
    } catch (e: Exception) {
        null
    }

    // ---------------------------------------------------------------- Contacts

    sealed class Lookup {
        data class One(val name: String, val number: String) : Lookup()
        data class Many(val options: List<Pair<String, String>>) : Lookup()
        object None : Lookup()
        object NoPermission : Lookup()
    }

    fun findContact(ctx: Context, query: String): Lookup = Phon.lookup(ctx, query)

    /** Turns 0300..., +92300..., 300... into 92300... for WhatsApp. */
    fun normalizeNumber(raw: String): String {
        val d = raw.filter { it.isDigit() || it == '+' }
        if (d.startsWith("+")) return d.drop(1).filter { it.isDigit() }
        val n = d.filter { it.isDigit() }
        return when {
            n.startsWith("00") -> n.drop(2)
            n.startsWith("0") -> Config.COUNTRY + n.drop(1)
            n.length == 10 && n.startsWith("3") -> Config.COUNTRY + n
            else -> n
        }
    }

    /**
     * WhatsApp ki apni call (voice / video). Contacts ki WhatsApp wali row se seedha call shuru hoti hai.
     * 0 = shuru ho gayi, 1 = Contacts permission nahi, 2 = is number par WhatsApp call row nahi mili, 3 = launch nahi hua.
     */
    fun whatsappCall(ctx: Context, number: String, video: Boolean): Int {
        if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_CONTACTS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return 1
        val tail = normalizeNumber(number).takeLast(9)
        if (tail.length < 7) return 2
        val kinds = listOf(
            "com.whatsapp" to (if (video) "vnd.android.cursor.item/vnd.com.whatsapp.video.call" else "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"),
            "com.whatsapp.w4b" to (if (video) "vnd.android.cursor.item/vnd.com.whatsapp.w4b.video.call" else "vnd.android.cursor.item/vnd.com.whatsapp.w4b.voip.call")
        )
        for ((pkg, mime) in kinds) {
            try {
                ctx.contentResolver.query(
                    android.provider.ContactsContract.Data.CONTENT_URI,
                    arrayOf(
                        android.provider.ContactsContract.Data._ID,
                        android.provider.ContactsContract.Data.DATA1,
                        android.provider.ContactsContract.Data.DATA3
                    ),
                    android.provider.ContactsContract.Data.MIMETYPE + "=?", arrayOf(mime), null
                )?.use { cur ->
                    while (cur.moveToNext()) {
                        val d1 = cur.getString(1) ?: ""
                        val d3 = (cur.getString(2) ?: "").filter { it.isDigit() }
                        if (d1.contains(tail) || d3.contains(tail)) {
                            val i = Intent(Intent.ACTION_VIEW)
                                .setDataAndType(Uri.parse("content://com.android.contacts/data/" + cur.getLong(0)), mime)
                                .setPackage(pkg)
                            return if (start(ctx, i)) 0 else 3
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return 2
    }

    /** Number ki WhatsApp chat kholta hai (bina message likhe). */
    fun openWhatsAppChat(ctx: Context, digits: String): Boolean {
        val pkgs = waPackages(ctx)
        for (p in pkgs) {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")).setPackage(p)
            if (start(ctx, i)) return true
        }
        return start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")))
    }

    /** Opens the dialer with the number filled in. You still press the call button yourself. */
    fun dial(ctx: Context, number: String): Boolean =
        start(ctx, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
}
