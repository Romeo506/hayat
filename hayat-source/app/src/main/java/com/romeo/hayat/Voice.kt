package com.romeo.hayat

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/**
 * HAYAT voice: ElevenLabs text-to-speech with a girl / boy voice.
 * Falls back to the phone's built-in TTS if there is no key, no internet or an error.
 */
object Voice {
    const val K_GENDER = "voice_gender"          // "female" or "male"
    private const val K_ID_F = "voice_id_f"
    private const val K_ID_M = "voice_id_m"

    // Change MODEL if you want another ElevenLabs model (e.g. "eleven_v3").
    private const val MODEL = "eleven_multilingual_v2"
    // ElevenLabs premade voices (Rachel / Adam). If one is unavailable the app looks up another premade voice by gender.
    private const val DEFAULT_FEMALE = "21m00Tcm4TlvDq8ikWAM"
    private const val DEFAULT_MALE = "pNInz6obpgDQGcFmaJgB"

    private val lock = Any()
    private var player: MediaPlayer? = null
    private val generation = AtomicInteger(0)

    private class HttpException(val code: Int) : Exception("HTTP $code")

    fun gender(ctx: Context): String = Brain.get(ctx, K_GENDER).ifBlank { "female" }
    fun setGender(ctx: Context, g: String) = Brain.put(ctx, K_GENDER, g)

    private fun key(ctx: Context): String = Brain.get(ctx, "elevenlabs").ifBlank { BuildConfig.ELEVENLABS_KEY }

    fun stop() {
        synchronized(lock) {
            try { player?.stop() } catch (e: Exception) { /* ignore */ }
            try { player?.release() } catch (e: Exception) { /* ignore */ }
            player = null
        }
    }

    /** Speaks [raw]. [fallback] is called with cleaned text if ElevenLabs cannot be used. */
    fun speak(ctx: Context, raw: String, fallback: (String) -> Unit) {
        val text = clean(raw)
        if (text.isBlank()) return
        val k = key(ctx)
        if (k.isBlank()) { fallback(text); return }
        val app = ctx.applicationContext
        val mine = generation.incrementAndGet()
        stop()
        Thread {
            try {
                val file = synth(app, k, text)
                if (mine != generation.get()) { file.delete(); return@Thread }
                play(file)
            } catch (e: Exception) {
                if (mine == generation.get()) fallback(text)
            }
        }.start()
    }

    // Removes code blocks, links and markdown symbols and keeps it short (saves ElevenLabs credits).
    private fun clean(s: String): String =
        s.replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("https?://\\S+"), " ")
            .replace(Regex("[*#_`>~|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(900)

    private fun synth(ctx: Context, key: String, text: String): File {
        val female = gender(ctx) == "female"
        val idKey = if (female) K_ID_F else K_ID_M
        val voiceId = Brain.get(ctx, idKey).ifBlank { if (female) DEFAULT_FEMALE else DEFAULT_MALE }
        try {
            return request(ctx, key, voiceId, text)
        } catch (e: HttpException) {
            // Voice not usable on this account: pick another premade voice of the same gender and retry once.
            if (e.code in listOf(400, 402, 403, 404)) {
                val other = findVoice(key, if (female) "female" else "male") ?: throw e
                if (other != voiceId) {
                    Brain.put(ctx, idKey, other)
                    return request(ctx, key, other, text)
                }
            }
            throw e
        }
    }

    private fun request(ctx: Context, key: String, voiceId: String, text: String): File {
        val body = JSONObject()
            .put("text", text)
            .put("model_id", MODEL)
            .put("voice_settings", JSONObject()
                .put("stability", 0.4)
                .put("similarity_boost", 0.8)
                .put("style", 0.3)
                .put("use_speaker_boost", true))
        val conn = URL("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_64")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 10000
        conn.readTimeout = 40000
        conn.doOutput = true
        conn.setRequestProperty("xi-api-key", key)
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Accept", "audio/mpeg")
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        if (code !in 200..299) throw HttpException(code)
        val f = File(ctx.cacheDir, "hayat_voice_${System.nanoTime()}.mp3")
        conn.inputStream.use { input -> f.outputStream().use { out -> input.copyTo(out) } }
        return f
    }

    private fun findVoice(key: String, wantGender: String): String? {
        val conn = URL("https://api.elevenlabs.io/v1/voices").openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 20000
        conn.setRequestProperty("xi-api-key", key)
        if (conn.responseCode !in 200..299) return null
        val arr = JSONObject(conn.inputStream.bufferedReader().readText()).getJSONArray("voices")
        var anyMatch: String? = null
        for (i in 0 until arr.length()) {
            val v = arr.getJSONObject(i)
            val g = v.optJSONObject("labels")?.optString("gender") ?: ""
            if (g != wantGender) continue
            if (v.optString("category") == "premade") return v.getString("voice_id")
            if (anyMatch == null) anyMatch = v.getString("voice_id")
        }
        return anyMatch
    }

    private fun play(f: File) {
        synchronized(lock) {
            stop()
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(f.absolutePath)
            mp.prepare()
            mp.setOnCompletionListener {
                try { it.release() } catch (e: Exception) { /* ignore */ }
                f.delete()
                synchronized(lock) { if (player === it) player = null }
            }
            player = mp
            mp.start()
        }
    }
}
