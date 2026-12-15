package com.hayat.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Image banana / photo edit karna. Gemini ki image model (aap ki key se), warna free keyless tool. */
object ImageGen {
    class Out(val bytes: ByteArray?, val mime: String = "image/jpeg", val msg: String = "", val via: String = "")

    private val ui = Handler(Looper.getMainLooper())

    // ------------------------------------------------------------ Network

    private fun httpJson(url: String, key: String, body: String?, timeoutMs: Int = 120000): Pair<Int, String> {
        val cn = URL(url).openConnection() as HttpURLConnection
        cn.connectTimeout = 20000
        cn.readTimeout = timeoutMs
        cn.setRequestProperty("x-goog-api-key", key)
        if (body != null) {
            cn.requestMethod = "POST"
            cn.doOutput = true
            cn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            cn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = cn.responseCode
        val txt = (if (code in 200..299) cn.inputStream else cn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        cn.disconnect()
        return code to txt
    }

    /** Is key par maujood image-banane wali Gemini models (flash-image pehle). */
    private fun geminiImageModels(key: String): List<String> {
        return try {
            val (code, txt) = httpJson("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200", key, null, 20000)
            if (code !in 200..299) return emptyList()
            val arr = JSONObject(txt).optJSONArray("models") ?: return emptyList()
            val out = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                val name = m.optString("name").removePrefix("models/")
                val methods = m.optJSONArray("supportedGenerationMethods")
                var ok = false
                if (methods != null) {
                    for (k in 0 until methods.length()) {
                        if (methods.getString(k) == "generateContent") {
                            ok = true
                        }
                    }
                }
                if (ok && name.contains("image") && !name.contains("imagen") && !name.contains("preview-tts")) out.add(name)
            }
            // sasti/tez (flash) pehle, phir baqi
            out.sortedWith(compareBy({ if (it.contains("flash")) 0 else 1 }, { it }))
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun geminiImage(key: String, model: String, prompt: String, aspect: String, ref: ByteArray?, refMime: String, withCfg: Boolean): Pair<Int, String> {
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        if (ref != null) {
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject().put("mime_type", refMime).put("data", android.util.Base64.encodeToString(ref, android.util.Base64.NO_WRAP))
                )
            )
        }
        val gc = JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))
        if (withCfg && ref == null) gc.put("imageConfig", JSONObject().put("aspectRatio", aspect))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", gc)
        return httpJson("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent", key, body.toString())
    }

    private fun extractImage(json: String): Pair<ByteArray, String>? {
        return try {
            val cands = JSONObject(json).optJSONArray("candidates") ?: return null
            val parts = cands.getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                val inl = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data") ?: continue
                val data = inl.optString("data")
                if (data.isNotBlank()) {
                    val mime = inl.optString("mimeType", inl.optString("mime_type", "image/png"))
                    return android.util.Base64.decode(data, android.util.Base64.DEFAULT) to mime
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun pollinations(prompt: String, aspect: String): Out {
        val (w, h) = when (aspect) {
            "1:1" -> 1536 to 1536
            "16:9" -> 1920 to 1080
            else -> 1080 to 1920
        }
        return try {
            val boosted = "$prompt, masterpiece, best quality, highly detailed, sharp focus"
            val u = "https://image.pollinations.ai/prompt/" + URLEncoder.encode(boosted, "UTF-8") +
                "?width=$w&height=$h&model=flux&nologo=true&seed=" + (System.currentTimeMillis() % 100000)
            val cn = URL(u).openConnection() as HttpURLConnection
            cn.connectTimeout = 20000
            cn.readTimeout = 150000
            val code = cn.responseCode
            if (code !in 200..299) return Out(null, msg = "Free image tool ne jawab nahi diya ($code).")
            val bytes = cn.inputStream.use { it.readBytes() }
            cn.disconnect()
            if (bytes.size < 2000) Out(null, msg = "Free image tool se tasveer nahi mili.") else Out(bytes, "image/jpeg", via = "Free image tool")
        } catch (e: java.net.UnknownHostException) {
            Out(null, msg = "Internet nahi hai.")
        } catch (e: Exception) {
            Out(null, msg = "Image banane mein masla aaya, dobara try karein.")
        }
    }

    // ------------------------------------------------------------ AI Horde (muft, bina key; line mein lagna parta hai)

    private fun hordeCall(method: String, url: String, body: String?): Pair<Int, String> {
        val cn = URL(url).openConnection() as HttpURLConnection
        cn.requestMethod = method
        cn.connectTimeout = 20000
        cn.readTimeout = 60000
        cn.setRequestProperty("apikey", "0000000000")
        cn.setRequestProperty("Client-Agent", "HAYAT:2.5:hayat-app")
        if (body != null) {
            cn.doOutput = true
            cn.setRequestProperty("Content-Type", "application/json")
            cn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = cn.responseCode
        val txt = (if (code in 200..299) cn.inputStream else cn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        cn.disconnect()
        return code to txt
    }

    private fun horde(prompt: String, aspect: String, ref: ByteArray?, onStatus: (String) -> Unit): Out {
        val wh = when (aspect) {
            "1:1" -> 1024 to 1024
            "16:9" -> 1152 to 640
            else -> 640 to 1152
        }
        val models = listOf("Flux.1-Schnell fp8 (Compact)", "AlbedoBase XL (SDXL)", "Deliberate")
        var lastMsg = "Free image server abhi masroof hai."
        for (m in models) {
            try {
                val flux = m.startsWith("Flux")
                val params = JSONObject()
                    .put("sampler_name", if (flux) "k_euler" else "k_euler_a")
                    .put("cfg_scale", if (flux) 1 else 7)
                    .put("width", wh.first).put("height", wh.second)
                    .put("steps", if (flux) 6 else 25).put("n", 1)
                if (ref != null) params.put("denoising_strength", 0.55)
                val req = JSONObject()
                    .put("prompt", prompt).put("params", params)
                    .put("nsfw", false).put("censor_nsfw", true)
                    .put("models", JSONArray().put(m)).put("r2", true).put("slow_workers", true)
                if (ref != null) {
                    req.put("source_image", android.util.Base64.encodeToString(ref, android.util.Base64.NO_WRAP))
                    req.put("source_processing", "img2img")
                }
                onStatus("Free server ko bheja ($m)…")
                val (code, txt) = hordeCall("POST", "https://aihorde.net/api/v2/generate/async", req.toString())
                if (code !in 200..299) {
                    lastMsg = try { JSONObject(txt).optString("message").take(120) } catch (_: Exception) { "Free server error $code" }
                    continue
                }
                val id = JSONObject(txt).optString("id")
                if (id.isBlank()) continue
                var waited = 0
                while (waited < 150) {
                    Thread.sleep(3000)
                    waited += 3
                    val (c2, t2) = hordeCall("GET", "https://aihorde.net/api/v2/generate/check/$id", null)
                    if (c2 !in 200..299) break
                    val j = JSONObject(t2)
                    if (j.optBoolean("faulted")) break
                    if (j.optBoolean("done")) {
                        val (c3, t3) = hordeCall("GET", "https://aihorde.net/api/v2/generate/status/$id", null)
                        if (c3 in 200..299) {
                            val gens = JSONObject(t3).optJSONArray("generations")
                            val img = gens?.optJSONObject(0)?.optString("img") ?: ""
                            if (img.startsWith("http")) {
                                val cn = URL(img).openConnection() as HttpURLConnection
                                cn.connectTimeout = 20000
                                cn.readTimeout = 60000
                                val bytes = cn.inputStream.use { it.readBytes() }
                                cn.disconnect()
                                if (bytes.size > 2000) return Out(bytes, "image/webp", via = "Free image server")
                            }
                        }
                        break
                    }
                    val q = j.optInt("queue_position", 0)
                    val w = j.optInt("wait_time", 0)
                    onStatus((if (q > 0) "Line mein number $q • " else "") + "andaza $w second…")
                }
                try { hordeCall("DELETE", "https://aihorde.net/api/v2/generate/status/$id", null) } catch (_: Exception) {}
            } catch (_: java.net.UnknownHostException) {
                return Out(null, msg = "Internet nahi hai.")
            } catch (_: Exception) {
            }
        }
        return Out(null, msg = lastMsg)
    }

    /** webp wagera ko JPEG banata hai taake gallery / projects mein har jagah khule. */
    private fun normalize(o: Out): Out {
        if (o.bytes == null || o.mime.contains("jpeg") || o.mime.contains("png")) return o
        return try {
            val b = BitmapFactory.decodeByteArray(o.bytes, 0, o.bytes.size) ?: return o
            val bos = ByteArrayOutputStream()
            b.compress(Bitmap.CompressFormat.JPEG, 95, bos)
            Out(bos.toByteArray(), "image/jpeg", o.msg, o.via)
        } catch (_: Throwable) {
            o
        }
    }

    /** Tasveer ko Full HD / 4K tak bara karta hai (smooth scale + halka sharp). Asli nayi detail nahi banti. */
    fun upscale(bytes: ByteArray, longSide: Int): ByteArray {
        return try {
            val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
            val cur = maxOf(b.width, b.height)
            if (cur >= longSide) return bytes
            val sc = longSide.toFloat() / cur
            val big = Bitmap.createScaledBitmap(b, (b.width * sc).toInt(), (b.height * sc).toInt(), true)
            val w = big.width
            val h = big.height
            val px = IntArray(w * h)
            big.getPixels(px, 0, w, 0, 0, w, h)
            val out = px.copyOf()
            val shifts = intArrayOf(16, 8, 0)
            for (y in 1 until h - 1) {
                for (x in 1 until w - 1) {
                    val i = y * w + x
                    val c = px[i]
                    val u = px[i - w]
                    val d = px[i + w]
                    val l = px[i - 1]
                    val r = px[i + 1]
                    var res = c and (0xFF shl 24)
                    for (sh in shifts) {
                        val v = 3f * ((c shr sh) and 0xFF) - 0.5f * (((u shr sh) and 0xFF) + ((d shr sh) and 0xFF) + ((l shr sh) and 0xFF) + ((r shr sh) and 0xFF)) +
                            0f
                        val vi = v.toInt().coerceIn(0, 255)
                        res = res or (vi shl sh)
                    }
                    out[i] = res
                }
            }
            val nb = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
            val bos = ByteArrayOutputStream()
            nb.compress(Bitmap.CompressFormat.JPEG, 95, bos)
            bos.toByteArray()
        } catch (_: Throwable) {
            bytes
        }
    }

    /**
     * prompt se nayi image (ref == null) ya diye hue photo ka edit (ref != null).
     * aspect: "9:16", "1:1", "16:9". Background thread se bulayein.
     */
    fun generate(
        c: Context, prompt: String, aspect: String, ref: ByteArray?, refMime: String = "image/jpeg",
        onStatus: (String) -> Unit = {}
    ): Out {
        val key = Store.apiKey(c).trim()
        var lastMsg = ""
        if (key.isNotBlank()) {
            // Pehle current known image model try karo: har image par model-list call karna
            // slow tha. Sirf fail hone par model discovery fallback chalega.
            val preferred = listOf("gemini-2.5-flash-image", "gemini-2.0-flash-preview-image-generation")
            val tried = LinkedHashSet<String>()
            fun tryModels(models: List<String>): Out? {
                for (m in models) {
                    if (!tried.add(m)) continue
                    try {
                        var r = geminiImage(key, m, prompt, aspect, ref, refMime, true)
                        if (r.first == 400 && ref == null) r = geminiImage(key, m, prompt, aspect, ref, refMime, false)
                        if (r.first in 200..299) {
                            val img = extractImage(r.second)
                            if (img != null) return Out(img.first, img.second, via = m)
                            lastMsg = "AI ne image ke bajaye text diya; doosra image model try kar rahi hoon."
                        } else {
                            lastMsg = try {
                                JSONObject(r.second).getJSONObject("error").getString("message").take(140)
                            } catch (_: Exception) { "Gemini image error ${r.first}" }
                            if (r.first == 429) lastMsg = "Gemini image ki limit poori hai; free image server try kar rahi hoon."
                        }
                    } catch (_: Exception) { lastMsg = "Gemini se rabta nahi hua." }
                }
                return null
            }
            tryModels(preferred)?.let { return it }
            // Discovery sirf tab, jab preferred models fail hon. Max 2 extra attempts.
            tryModels(geminiImageModels(key).filter { it.contains("flash-image") || it.contains("image") }.take(2))?.let { return it }
        }
        // Bina key ke muft raaste: pehle tez wala (sirf nayi image), phir queue wala server (edit bhi karta hai)
        if (ref == null) {
            onStatus("Free image tool se bana rahi hoon…")
            val p = pollinations(prompt, aspect)
            if (p.bytes != null) return normalize(p)
            lastMsg = p.msg
        }
        val h = horde(prompt, aspect, ref, onStatus)
        if (h.bytes != null) return normalize(h)
        return Out(null, msg = h.msg.ifBlank { lastMsg })
    }

    // ------------------------------------------------------------ Gallery / share

    fun saveToGallery(c: Context, bytes: ByteArray, mime: String): Uri? {
        return try {
            val ext = if (mime.contains("png")) "png" else if (mime.contains("webp")) "webp" else "jpg"
            val name = "HAYAT_" + System.currentTimeMillis() + "." + ext
            if (Build.VERSION.SDK_INT >= 29) {
                val cv = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/HAYAT")
                }
                val uri = c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return null
                c.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                uri
            } else {
                val dir = File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), "HAYAT")
                dir.mkdirs()
                val f = File(dir, name)
                f.writeBytes(bytes)
                android.media.MediaScannerConnection.scanFile(c, arrayOf(f.absolutePath), null, null)
                Uri.fromFile(f)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun share(c: Context, uri: Uri) {
        try {
            val i = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            c.startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    /** Bari tasveer ko chhota (max side) kar ke JPEG bytes (edit ke liye bhejne se pehle). */
    fun shrink(bytes: ByteArray, maxSide: Int = 1280): ByteArray {
        return try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            var s = 1
            while (maxOf(o.outWidth, o.outHeight) / s > maxSide * 2) s *= 2
            val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s }) ?: return bytes
            val sc = maxSide.toFloat() / maxOf(b.width, b.height)
            val b2 = if (sc < 1f) Bitmap.createScaledBitmap(b, (b.width * sc).toInt(), (b.height * sc).toInt(), true) else b
            val bos = ByteArrayOutputStream()
            b2.compress(Bitmap.CompressFormat.JPEG, 90, bos)
            bos.toByteArray()
        } catch (_: Throwable) {
            bytes
        }
    }

    // ------------------------------------------------------------ Studio ki halat (UI aur Brain dono istemal karte hain)

    object Studio {
        var busy by mutableStateOf(false)
        var status by mutableStateOf("")
        var resultBytes by mutableStateOf<ByteArray?>(null)
        var resultMime by mutableStateOf("image/jpeg")
        var refBytes by mutableStateOf<ByteArray?>(null)
        var prompt by mutableStateOf("")
        var aspect by mutableStateOf("9:16")
        var savedUri by mutableStateOf<Uri?>(null)
        var progress by mutableStateOf("")
        var editMode by mutableStateOf(false)
        var style by mutableStateOf("")
        var quality by mutableStateOf("auto")

        fun styleText(): String = when (style) {
            "Anime" -> "anime illustration, detailed, vibrant colors, clean sharp lines"
            "Realistic" -> "photorealistic, ultra detailed, natural lighting, sharp focus, 85mm photo"
            "3D" -> "3D render, Pixar style, soft studio lighting, highly detailed"
            "Cinematic" -> "cinematic still, dramatic lighting, film grain, shallow depth of field"
            "Logo" -> "minimal vector logo, flat design, clean shapes, plain white background"
            "Poster" -> "stylish poster design, bold composition, high contrast, professional"
            "Pixel" -> "pixel art, retro game style, crisp pixels"
            else -> ""
        }

        fun run(c: Context, p: String, asp: String, edit: Boolean) {
            if (busy) return
            val text = p.trim()
            if (text.isEmpty()) {
                status = "Pehle likhein ke kya banana hai."
                return
            }
            val ref = if (edit) refBytes else null
            if (edit && ref == null) {
                status = "Pehle photo chunein."
                return
            }
            busy = true
            savedUri = null
            status = if (edit) "Photo edit ho rahi hai… (kabhi 1-2 minute lagte hain)" else "Image ban rahi hai… (kabhi 1-2 minute lagte hain)"
            val full = if (!edit && styleText().isNotEmpty()) text + ", " + styleText() else text
            Thread {
                val out0 = generate(c, full, asp, ref, onStatus = { s -> ui.post { progress = s } })
                var out = out0
                if (out0.bytes != null && quality != "auto") {
                    ui.post { progress = "Bara kar rahi hoon…" }
                    val up = upscale(out0.bytes, if (quality == "4k") 3840 else 1920)
                    out = Out(up, "image/jpeg", out0.msg, out0.via)
                }
                ui.post {
                    busy = false
                    progress = ""
                    if (out.bytes != null) {
                        resultBytes = out.bytes
                        resultMime = out.mime
                        status = "✅ Tayar (" + out.via + ")"
                    } else {
                        status = "❌ " + out.msg
                    }
                }
            }.start()
        }
    }
}
