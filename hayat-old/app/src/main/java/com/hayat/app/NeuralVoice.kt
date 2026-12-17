package com.hayat.app

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Zyada insaani (natural) awaaz. Pehle Gemini ki awaaz (agar aap ki Gemini key ho), phir muft Pollinations
 * ki awaaz. Dono na chalein / net na ho to phone ki apni awaaz (Brain mein) khud chalti hai.
 * Jumle ek ek kar ke pehle se download hote hain taake beech mein ruk ruk kar na bole.
 */
object NeuralVoice {
    private class Item(val text: String, val gen: Int, val fut: Future<File?>)

    private val queue = LinkedBlockingQueue<Item>()
    private val pool = Executors.newFixedThreadPool(3)
    @Volatile private var gen = 0
    @Volatile private var player: MediaPlayer? = null
    @Volatile private var latch: CountDownLatch? = null
    @Volatile private var worker: Thread? = null
    @Volatile private var failStreak = 0
    @Volatile private var blockedUntil = 0L
    @Volatile private var geminiModelOk: String? = null
    @Volatile private var geminiBlockedUntil = 0L

    /** Ek jumla poora hone (ya fail hone) par. */
    @Volatile var onItemDone: (() -> Unit)? = null
    /** Natural awaaz na chali to yeh jumla phone ki awaaz mein bolo. */
    @Volatile var onFallback: ((String) -> Unit)? = null

    private val geminiModels = listOf("gemini-2.5-flash-preview-tts", "gemini-2.5-flash-tts", "gemini-2.5-pro-preview-tts")

    fun available(c: Context): Boolean =
        Store.naturalVoice(c) && System.currentTimeMillis() >= blockedUntil && Offline.online(c)

    /** true = natural awaaz ne jumla le liya. false = Brain phone ki awaaz se bole. */
    fun enqueue(c: Context, text: String, female: Boolean): Boolean {
        if (!available(c)) return false
        val app = c.applicationContext
        val g = gen
        val t = text.take(450)
        val fut = pool.submit(Callable<File?> { fetch(app, t, female) })
        queue.put(Item(t, g, fut))
        ensureWorker(app)
        return true
    }

    fun stop() {
        gen++
        val old = ArrayList<Item>()
        queue.drainTo(old)
        old.forEach { try { it.fut.cancel(true) } catch (_: Exception) {} }
        try { player?.stop() } catch (_: Exception) {}
        latch?.countDown()
    }

    private fun ensureWorker(c: Context) {
        if (worker?.isAlive == true) return
        synchronized(this) {
            if (worker?.isAlive == true) return
            val th = Thread {
                while (true) {
                    val it0 = try { queue.poll(60, TimeUnit.SECONDS) } catch (_: InterruptedException) { null } ?: break
                    if (it0.gen != gen) continue
                    var ok = false
                    try {
                        val f = try { it0.fut.get(8, TimeUnit.SECONDS) } catch (_: Exception) { null }
                        if (it0.gen != gen) { f?.delete(); continue }
                        if (f != null && f.exists()) {
                            ok = play(f, it0.gen)
                            f.delete()
                        }
                    } catch (_: Exception) { ok = false }
                    if (ok) failStreak = 0
                    else if (it0.gen == gen) {
                        failStreak++
                        if (failStreak >= 2) blockedUntil = System.currentTimeMillis() + 3 * 60_000L
                        // Is jumle aur jo abhi queue mein hain, sab phone ki awaaz mein
                        val rest = ArrayList<Item>()
                        queue.drainTo(rest)
                        rest.forEach { try { it.fut.cancel(true) } catch (_: Exception) {} }
                        onFallback?.invoke(it0.text)
                        rest.filter { it.gen == gen }.forEach { onFallback?.invoke(it.text); onItemDone?.invoke() }
                    }
                    onItemDone?.invoke()
                }
                worker = null
            }
            th.isDaemon = true
            worker = th
            th.start()
        }
    }

    private fun play(f: File, g: Int): Boolean {
        val l = CountDownLatch(1)
        latch = l
        var ok = true
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            mp.setDataSource(f.absolutePath)
            mp.setOnCompletionListener { l.countDown() }
            mp.setOnErrorListener { _, _, _ -> ok = false; l.countDown(); true }
            mp.prepare()
            if (g != gen) return true
            mp.start()
            l.await(90, TimeUnit.SECONDS)
        } catch (_: Exception) {
            ok = false
        } finally {
            try { mp.release() } catch (_: Exception) {}
            if (player === mp) player = null
        }
        return ok
    }

    // ------------------------------------------------------------ download
    @Volatile private var seBlockedUntil = 0L

    private fun fetch(c: Context, text: String, female: Boolean): File? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        val dir = File(c.cacheDir, "voice").also { it.mkdirs() }
        val key = Store.apiKey(c).trim()
        if (key.isNotBlank() && System.currentTimeMillis() >= geminiBlockedUntil) {
            val f = geminiTts(key, clean, female, dir)
            if (f != null) return f
        }
        // Hindi/Urdu jaisi zubaan ke liye ek aur muft, achi awaaz (ladki ke liye khaas taur par)
        if (false && female && System.currentTimeMillis() >= seBlockedUntil) {
            val f = streamElementsTts(clean, dir)
            if (f != null) return f
            seBlockedUntil = System.currentTimeMillis() + 2 * 60_000L
        }
        return pollinationsTts(clean, female, dir)
    }

    /** StreamElements (muft, bina key, barso se chal raha hai) — Hindi "Aditi" awaaz, Urdu ke bohat qareeb. */
    private fun streamElementsTts(text: String, dir: File): File? {
        return try {
            val url = "https://api.streamelements.com/kappa/v2/speech?voice=Aditi&text=" +
                URLEncoder.encode(text, "UTF-8").replace("+", "%20")
            val cn = URL(url).openConnection() as HttpURLConnection
            cn.connectTimeout = 8000
            cn.readTimeout = 15000
            cn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
            if (cn.responseCode !in 200..299) { cn.disconnect(); return null }
            val out = ByteArrayOutputStream()
            cn.inputStream.use { it.copyTo(out) }
            cn.disconnect()
            val b = out.toByteArray()
            if (b.size < 800) return null
            File.createTempFile("se", ".mp3", dir).also { it.writeBytes(b) }
        } catch (_: Exception) {
            null
        }
    }

    private fun http(url: String, body: String?, timeout: Int): ByteArray? = try {
        val cn = URL(url).openConnection() as HttpURLConnection
        cn.connectTimeout = 8000
        cn.readTimeout = timeout
        if (body != null) {
            cn.requestMethod = "POST"
            cn.doOutput = true
            cn.setRequestProperty("Content-Type", "application/json")
            cn.outputStream.use { it.write(body.toByteArray()) }
        }
        if (cn.responseCode !in 200..299) { cn.disconnect(); null }
        else {
            val out = ByteArrayOutputStream()
            cn.inputStream.use { it.copyTo(out) }
            cn.disconnect()
            out.toByteArray()
        }
    } catch (_: Exception) { null }

    private fun pollinationsTts(text: String, female: Boolean, dir: File): File? {
        val voice = if (female) "nova" else "onyx"
        val url = "https://text.pollinations.ai/" + URLEncoder.encode(text, "UTF-8").replace("+", "%20") +
            "?model=openai-audio&voice=" + voice
        val b = http(url, null, 15000) ?: return null
        // Jawab audio hona chahiye (mp3 "ID3" ya 0xFF frame), warna error ka text hai
        val isAudio = b.size > 2000 && ((b[0] == 0xFF.toByte() && (b[1].toInt() and 0xE0) == 0xE0) ||
            (b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte()))
        if (!isAudio) return null
        return File.createTempFile("pv", ".mp3", dir).also { it.writeBytes(b) }
    }

    private fun geminiTts(key: String, text: String, female: Boolean, dir: File): File? {
        val voice = if (female) "Leda" else "Puck"
        val prompt = (if (female) "Speak like a young, bubbly Pakistani girl influencer chatting with her followers: energetic, expressive, a smile in the voice, natural Urdu-Hindi conversational rhythm, lively pace, soft laughs where natural. Say: " else "Say this in a warm, natural, friendly voice like a close friend speaking Urdu/Hindi conversationally: ") + text
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject()
                    .put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)))))
            .toString()
        val order = (listOfNotNull(geminiModelOk) + geminiModels).distinct().take(2)
        for (m in order) {
            val r = http("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent?key=$key", body, 15000) ?: continue
            try {
                val data = JSONObject(String(r)).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                    .getJSONObject("inlineData").getString("data")
                val pcm = Base64.decode(data, Base64.DEFAULT)
                geminiModelOk = m
                return File.createTempFile("pv", ".wav", dir).also { it.writeBytes(wav(pcm, 24000)) }
            } catch (_: Exception) { }
        }
        geminiBlockedUntil = System.currentTimeMillis() + 5 * 60_000L   // limit / model nahi: kuch der Pollinations
        return null
    }

    private fun wav(pcm: ByteArray, rate: Int): ByteArray {
        val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVE".toByteArray()).put("fmt ".toByteArray())
        h.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        h.put("data".toByteArray()).putInt(pcm.size)
        return h.array() + pcm
    }
}
