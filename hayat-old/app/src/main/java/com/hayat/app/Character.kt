package com.hayat.app

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.VideoView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * HAYAT ka chehra. Do tareeqe:
 *  1) REALISTIC PACK: aap apni asli (realistic / 8K) tasveeren ya chhoti video clips chunte hain
 *     (Setup > Character). File ke naam mein mood likha ho: happy, talking, listening, thinking,
 *     surprised, sad, angry, blushing, laughing, waving, idle. App unhein khud pehchan kar sahi waqt par chalati hai.
 *  2) Agar pack nahi lagaya to neeche wala built-in animated character (blink, saans, hont, haath) chalta hai.
 */
enum class Mood(val key: String, val words: List<String>) {
    IDLE("idle", listOf("idle", "base", "normal", "neutral", "default")),
    HAPPY("happy", listOf("happy", "smile", "khush", "joy")),
    TALKING("talking", listOf("talk", "speak", "bol")),
    LISTENING("listening", listOf("listen")),
    THINKING("thinking", listOf("think", "soch")),
    SURPRISED("surprised", listOf("surpris", "shock", "wow")),
    SAD("sad", listOf("sad", "udas", "cry")),
    ANGRY("angry", listOf("angry", "ghussa", "mad")),
    BLUSHING("blushing", listOf("blush", "shy", "sharm")),
    LAUGHING("laughing", listOf("laugh", "hans", "lol")),
    WAVING("waving", listOf("wav", "hello", "bye", "greet"));

    companion object {
        fun fromName(name: String): Mood {
            val n = name.lowercase()
            for (m in values()) {
                if (m == IDLE) continue
                if (m.words.any { n.contains(it) }) return m
            }
            return IDLE
        }
    }
}

object CharacterPack {
    /** Pack badalne par UI ko dobara banane ke liye. */
    var version by mutableIntStateOf(0)

    private val videoExt = setOf("mp4", "webm", "3gp", "mkv", "m4v")
    private val imageExt = setOf("png", "jpg", "jpeg", "webp")
    private val cache = LinkedHashMap<String, ImageBitmap>()

    fun dir(c: Context, female: Boolean): File =
        File(c.filesDir, "characters/" + if (female) "female" else "male")

    private fun userFiles(c: Context, female: Boolean): List<File> =
        (dir(c, female).listFiles() ?: emptyArray()).filter { it.isFile }.sortedBy { it.name }

    private fun defaultDir(c: Context, female: Boolean): File =
        File(c.filesDir, "characters_default/" + if (female) "female" else "male")

    /** Aap ki apni files ho to wohi, warna app ke saath aayi hui (aap ki di hui) tasveeren. */
    private fun all(c: Context, female: Boolean): List<File> {
        val u = userFiles(c, female)
        if (u.isNotEmpty()) return u
        return (defaultDir(c, female).listFiles() ?: emptyArray()).filter { it.isFile }.sortedBy { it.name }
    }

    /** App ke andar rakhi hui tasveeren (assets) ko ek baar copy karta hai. Background thread se bulayein. */
    fun ensureDefaults(c: Context) {
        try {
            val marker = File(c.filesDir, "characters_default/.v5")
            if (marker.exists()) return
            File(c.filesDir, "characters_default").deleteRecursively()
            for (g in listOf("female", "male")) {
                val d = File(c.filesDir, "characters_default/$g")
                d.mkdirs()
                val names = c.assets.list("characters/$g") ?: emptyArray()
                for (n in names) {
                    c.assets.open("characters/$g/$n").use { ins -> File(d, n).outputStream().use { o -> ins.copyTo(o) } }
                }
            }
            marker.parentFile?.mkdirs()
            marker.writeText("ok")
        } catch (_: Exception) {
        }
    }

    /** Aap ki apni (import / generate ki hui) tasveeron mein idle na ho to maujooda idle copy kar deta hai. */
    fun ensureUserIdle(c: Context, female: Boolean) {
        try {
            val u = userFiles(c, female)
            if (u.any { it.name.startsWith(Mood.IDLE.key + "_") }) return
            val ref = pick(c, female, Mood.IDLE).firstOrNull() ?: return
            val d = dir(c, female)
            d.mkdirs()
            ref.copyTo(File(d, Mood.IDLE.key + "_base." + ref.extension), overwrite = true)
        } catch (_: Exception) {
        }
    }

    /** Sirf yeh ek tasveer is character ki idle ban jati hai (baqi apni files hat jati hain). */
    fun setIdle(c: Context, female: Boolean, bytes: ByteArray, mime: String): Boolean {
        return try {
            userFiles(c, female).forEach { try { it.delete() } catch (_: Exception) {} }
            synchronized(cache) { cache.clear() }
            val ext = if (mime.contains("png")) "png" else if (mime.contains("webp")) "webp" else "jpg"
            val d = dir(c, female)
            d.mkdirs()
            File(d, Mood.IDLE.key + "_main_" + System.currentTimeMillis() + "." + ext).writeBytes(bytes)
            version++
            true
        } catch (_: Exception) {
            false
        }
    }

    fun referenceFile(c: Context, female: Boolean): File? = pick(c, female, Mood.IDLE).firstOrNull()

    fun addBytes(c: Context, female: Boolean, mood: Mood, bytes: ByteArray, mime: String): Boolean {
        return try {
            ensureUserIdle(c, female)
            val ext = if (mime.contains("png")) "png" else if (mime.contains("webp")) "webp" else "jpg"
            val d = dir(c, female)
            d.mkdirs()
            File(d, mood.key + "_g" + System.currentTimeMillis() + "." + ext).writeBytes(bytes)
            version++
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isVideo(f: File): Boolean = f.extension.lowercase() in videoExt

    fun count(c: Context, female: Boolean): Int = userFiles(c, female).size

    /** Pehle jo mood maanga, phir doosre options, phir idle, phir koi bhi file. */
    fun pick(c: Context, female: Boolean, vararg moods: Mood): List<File> {
        val files = all(c, female)
        if (files.isEmpty()) return emptyList()
        for (m in moods) {
            val l = files.filter { it.name.startsWith(m.key + "_") }
            if (l.isNotEmpty()) return l
        }
        val idle = files.filter { it.name.startsWith(Mood.IDLE.key + "_") }
        return if (idle.isNotEmpty()) idle else listOf(files.first())
    }

    /** Chuni hui file app ke andar copy karta hai. Naam se mood pehchanta hai. */
    fun import(c: Context, female: Boolean, uri: Uri, displayName: String): Boolean {
        return try {
            val ext = displayName.substringAfterLast('.', "").lowercase()
            if (ext == "zip") {
                val n = c.contentResolver.openInputStream(uri)?.use { importZip(c, female, it) } ?: 0
                return n > 0
            }
            c.contentResolver.openInputStream(uri)?.use { ins -> importStream(c, female, ins, displayName) } ?: false
        } catch (_: Exception) {
            false
        }
    }

    /** Ek ZIP mein saari tasveeren/videos: andar ke file ke naam se mood pehchana jata hai. */
    fun importZip(c: Context, female: Boolean, ins: java.io.InputStream): Int {
        var n = 0
        try {
            val d = dir(c, female)
            d.mkdirs()
            java.util.zip.ZipInputStream(ins).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    if (!e.isDirectory) {
                        val base = e.name.substringAfterLast('/').substringAfterLast('\\')
                        val ext = base.substringAfterLast('.', "").lowercase()
                        if (!base.startsWith(".") && (ext in videoExt || ext in imageExt)) {
                            val mood = Mood.fromName(base)
                            val safe = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
                            File(d, mood.key + "_" + safe).outputStream().use { o -> z.copyTo(o) }
                            n++
                        }
                    }
                    z.closeEntry()
                    e = z.nextEntry
                }
            }
        } catch (_: Exception) {
        }
        return n
    }

    /** Internet link (https) se ZIP ya tasveer/video utaar kar lagata hai. Background thread se bulayein. */
    fun importUrl(c: Context, female: Boolean, url: String): Int {
        return try {
            if (!url.startsWith("https://")) return 0
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 60000
            conn.instanceFollowRedirects = true
            val name = url.substringBefore('?').substringAfterLast('/').ifBlank { "idle.png" }
            val ext = name.substringAfterLast('.', "").lowercase()
            val n = if (ext == "zip") {
                conn.inputStream.use { importZip(c, female, it) }
            } else {
                val tmp = File(c.cacheDir, "dl_" + System.currentTimeMillis())
                conn.inputStream.use { ins -> tmp.outputStream().use { o -> ins.copyTo(o) } }
                val ok = tmp.inputStream().use { importStream(c, female, it, name) }
                tmp.delete()
                if (ok) 1 else 0
            }
            conn.disconnect()
            n
        } catch (_: Exception) {
            0
        }
    }

    private fun importStream(c: Context, female: Boolean, ins: java.io.InputStream, displayName: String): Boolean {
        return try {
            val ext = displayName.substringAfterLast('.', "").lowercase()
            if (ext !in videoExt && ext !in imageExt) return false
            val mood = Mood.fromName(displayName)
            val safe = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val d = dir(c, female)
            d.mkdirs()
            File(d, mood.key + "_" + safe).outputStream().use { o -> ins.copyTo(o) }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clear(c: Context, female: Boolean) {
        userFiles(c, female).forEach { try { it.delete() } catch (_: Exception) {} }
        synchronized(cache) { cache.clear() }
        version++
    }

    /** Badi tasveer (8K tak) ko phone ki screen ke hisab se chhota kar ke (sirf yaad ke liye) load karta hai. */
    fun bitmap(path: String): ImageBitmap? {
        synchronized(cache) { cache[path]?.let { return it } }
        return try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, o)
            var sample = 1
            val big = max(o.outWidth, o.outHeight)
            while (big / sample > 3000) sample *= 2
            val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
            val b = BitmapFactory.decodeFile(path, o2) ?: return null
            val ib = b.asImageBitmap()
            synchronized(cache) {
                cache[path] = ib
                while (cache.size > 4) {
                    val k = cache.keys.first()
                    cache.remove(k)
                }
            }
            ib
        } catch (_: Throwable) {
            null
        }
    }
}

@Composable
private fun rememberClock(): androidx.compose.runtime.State<Float> {
    val t = remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { t.value = (it - start) / 1_000_000_000f }
        }
    }
    return t
}

/**
 * mood = kya ho raha hai (sun rahi / soch rahi / bol rahi / khali),
 * emotion = jazba (khush, udas, hairan...). level = awaaz ka zor (0..1).
 */
@Composable
fun HayatAvatar(female: Boolean, mood: Mood, emotion: Mood, level: Float, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val ver = CharacterPack.version
    val clock = rememberClock()
    val files = remember(female, mood, emotion, ver) {
        val want: Mood = when {
            mood == Mood.LISTENING || mood == Mood.THINKING -> mood
            mood == Mood.TALKING -> Mood.TALKING
            emotion != Mood.IDLE -> emotion
            else -> Mood.IDLE
        }
        if (mood == Mood.TALKING) CharacterPack.pick(ctx, female, Mood.TALKING, emotion, Mood.IDLE)
        else CharacterPack.pick(ctx, female, want, Mood.IDLE)
    }

    if (files.isEmpty()) {
        // Koi tasveer nahi: sirf naram roshni (cartoon chehra hata diya gaya)
        Box(modifier.background(Brush.verticalGradient(listOf(Color(0xFF1B0B45), Color(0xFF0B0820)))))
        return
    }

    val tintTarget = when (emotion) {
        Mood.SAD -> Color(0x223B82F6)
        Mood.ANGRY -> Color(0x22EF4444)
        Mood.HAPPY, Mood.LAUGHING -> Color(0x22FBBF24)
        Mood.BLUSHING -> Color(0x22F472B6)
        Mood.SURPRISED -> Color(0x22A78BFA)
        else -> Color.Transparent
    }
    val tint by animateColorAsState(tintTarget, tween(500), label = "emotionTint")

    Box(modifier) {
        val first = files.first()
        if (CharacterPack.isVideo(first)) {
            VideoLoop(first.absolutePath)
        } else {
            val talking = mood == Mood.TALKING
            val idx = if (files.size <= 1) 0 else if (talking) {
                ((floor(clock.value * 8f).toInt() * 7 + 3) % files.size + files.size) % files.size
            } else {
                floor(clock.value / 4f).toInt() % files.size
            }
            val path = files[idx].absolutePath
            val bmp by produceState<ImageBitmap?>(null, path) {
                value = withContext(Dispatchers.IO) { CharacterPack.bitmap(path) }
            }
            val fade = if (talking && files.size > 1) 100 else 350
            Crossfade(targetState = bmp, animationSpec = tween(fade), modifier = Modifier.fillMaxSize()) { b ->
                if (b != null) {
                    Image(
                        bitmap = b,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            val tt = clock.value
                            // Zinda lagne ke liye halki saans, jhoom aur bolte waqt halki harkat
                            val s = 1.04f + 0.012f * sin(tt * 1.6f) + level * 0.02f
                            scaleX = s
                            scaleY = s
                            rotationZ = 0.7f * sin(tt * 0.9f)
                            translationY = 5f * sin(tt * 1.3f) + (if (talking) 2.5f * sin(tt * 9f) else 0f)
                            translationX = 4f * sin(tt * 0.7f)
                        }
                    )
                }
            }
        }
        Box(Modifier.fillMaxSize().background(tint))
    }
}

@Composable
private fun VideoLoop(path: String) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c -> HayatVideoView(c) },
        update = { v -> v.play(path) }
    )
}

/** Video ko poori screen par (center-crop) bina awaaz ke baar baar chalata hai. */
class HayatVideoView(c: Context) : android.view.TextureView(c), android.view.TextureView.SurfaceTextureListener {
    private var mp: android.media.MediaPlayer? = null
    private var path: String? = null
    private var vw = 0
    private var vh = 0

    init {
        surfaceTextureListener = this
        isOpaque = false
    }

    fun play(p: String) {
        if (p == path) return
        path = p
        begin()
    }

    private fun begin() {
        val st = surfaceTexture ?: return
        val p = path ?: return
        try {
            mp?.release()
            val m = android.media.MediaPlayer()
            mp = m
            m.setSurface(android.view.Surface(st))
            m.setDataSource(p)
            m.isLooping = true
            m.setVolume(0f, 0f)
            m.setOnVideoSizeChangedListener { _, w, h ->
                vw = w
                vh = h
                post { fit() }
            }
            m.setOnPreparedListener { it.start() }
            m.setOnErrorListener { _, _, _ -> true }
            m.prepareAsync()
        } catch (_: Exception) {
        }
    }

    private fun fit() {
        if (vw <= 0 || vh <= 0 || width <= 0 || height <= 0) return
        val s = max(width / vw.toFloat(), height / vh.toFloat())
        val m = android.graphics.Matrix()
        m.setScale(vw * s / width, vh * s / height, width / 2f, height / 2f)
        setTransform(m)
    }

    override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
        begin()
    }

    override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
        fit()
    }

    override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
        try { mp?.release() } catch (_: Exception) {}
        mp = null
        return true
    }

    override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {}
}

/** Image generator (jaise aap ki AI tool) ke liye tayar prompts. Copy kar ke chalayein, har mood ki tasveer ka naam wahi rakhein. */
object CharacterPrompts {
    private val moods = listOf(
        "idle" to "calm soft smile, relaxed, looking at the camera",
        "happy" to "big warm happy smile, bright eyes",
        "talking" to "mouth slightly open as if speaking, friendly expression (make 2 versions: talking_1 mouth half open, talking_2 mouth more open)",
        "listening" to "head slightly tilted, attentive, gentle expression, one hand near ear",
        "thinking" to "hand on chin, eyes looking up and to the side, thoughtful",
        "surprised" to "wide eyes, small open mouth, eyebrows raised",
        "sad" to "sad eyes, small frown, a tear",
        "angry" to "angry eyebrows, tight mouth, cute annoyed look",
        "blushing" to "shy blushing cheeks, looking away, small smile, hands near face",
        "laughing" to "laughing with eyes closed, open smiling mouth",
        "waving" to "waving one hand at the camera, friendly smile"
    )

    fun text(female: Boolean): String {
        val who = if (female)
            "a beautiful young anime woman, long straight black hair with bangs, warm brown eyes, light pastel blouse"
        else
            "a handsome young anime man, spiky white hair, bright glowing blue eyes, black high-collar outfit"
        val sb = StringBuilder()
        sb.append("PEHLE EK BASE TASVEER banayein, phir har mood ke liye usi tasveer ko reference bana kar (same face, same hair, same kapre, same background) yeh prompts chalayein.\n")
        sb.append("Size: portrait 9:16, 4K ya Full HD. File ka naam mood jaisa rakhein (happy.png, sad.png ...). Sab files ek ZIP mein bana kar Setup > Character se chunein.\n\n")
        sb.append("BASE STYLE: ").append(who).append(", upper body, soft purple-blue neon night room background, cinematic lighting, ultra detailed anime illustration, sharp face, 4K, portrait 9:16, no text, no watermark.\n\n")
        for ((m, d) in moods) {
            sb.append(m).append(": same character as the reference image, ").append(d).append(", same style and background.\n")
        }
        return sb.toString()
    }
}


/** Aap ki photo se sab expressions (hath aur chehre ke reaction) Gemini ki image model se banata hai. */
object ExpressionMaker {
    private val plan = listOf(
        Mood.HAPPY to "a warm, joyful smile with bright happy eyes",
        Mood.TALKING to "mouth slightly open as if speaking in a friendly way",
        Mood.TALKING to "mouth open a little wider, speaking expressively, one hand making a small explaining gesture",
        Mood.LISTENING to "head tilted slightly, attentive, gentle closed-mouth smile, one hand lightly touching the ear",
        Mood.THINKING to "one hand resting on the chin, eyes looking up and to the side, thoughtful",
        Mood.SURPRISED to "wide eyes, small open mouth, raised eyebrows, one hand near the face",
        Mood.SAD to "sad eyes, a small frown, a single tear on the cheek",
        Mood.ANGRY to "angry furrowed eyebrows, tight mouth, a cute annoyed pout, arms crossed",
        Mood.BLUSHING to "shy blush on the cheeks, looking away, a small smile, one hand near the cheek",
        Mood.LAUGHING to "laughing happily with eyes closed and an open smiling mouth",
        Mood.WAVING to "waving one hand toward the camera with a friendly smile"
    )

    fun start(c: Context, female: Boolean) {
        val st = ImageGen.Studio
        if (st.busy) return
        val refFile = CharacterPack.referenceFile(c, female)
        if (refFile == null) {
            st.status = "❌ Pehle character ki ek tasveer chahiye."
            return
        }
        st.busy = true
        st.progress = ""
        st.status = "Expressions ban rahi hain… (har ek 10-40 second, kul " + plan.size + ")"
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread {
            var ok = 0
            var fails = 0
            var lastErr = ""
            try {
                val ref = ImageGen.shrink(refFile.readBytes(), 1280)
                CharacterPack.ensureUserIdle(c, female)
                for ((i, p) in plan.withIndex()) {
                    val (mood, desc) = p
                    main.post { st.progress = "${i + 1}/${plan.size}: ${mood.key}" }
                    val prompt = "Edit the reference image. Keep EXACTLY the same character: same face, hairstyle, hair colour, eye colour, outfit and accessories, " +
                        "the same art style, lighting, background and camera framing, as a full portrait. Change ONLY the expression and pose to: " + desc +
                        ". No text, no watermark, high quality."
                    val out = ImageGen.generate(c, prompt, "9:16", ref)
                    if (out.bytes != null && CharacterPack.addBytes(c, female, mood, out.bytes, out.mime)) {
                        ok++
                        fails = 0
                    } else {
                        fails++
                        lastErr = out.msg
                        if (fails >= 2) break
                    }
                }
            } catch (_: Throwable) {
                lastErr = "Kuch masla aaya."
            }
            main.post {
                st.busy = false
                st.progress = ""
                st.status = if (ok > 0) "✅ $ok expressions lag gayin" + (if (ok < plan.size) " (baaki nahi ban sakin: $lastErr)" else "")
                else "❌ Expressions nahi ban sakin. $lastErr"
            }
        }.start()
    }
}
