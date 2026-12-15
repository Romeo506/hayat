package com.hayat.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

data class Msg(val role: String, val text: String, val image: android.graphics.Bitmap? = null, val ref: Long = 0L, val prompt: String = "")
class PendingAction(val question: String, val run: () -> Unit)

/** Kai milte julte contacts hon to chunne ke liye. */
class Choice(val title: String, val options: List<Pair<String, () -> Unit>>)

/**
 * The assistant's brain. Lives as long as the app process, so it keeps working
 * when the screen is closed and the background service is running.
 */
object Brain {
    val messages = mutableStateListOf<Msg>()
    var busy by mutableStateOf(false)
    var listening by mutableStateOf(false)
    var speaking by mutableStateOf(false)
    var level by mutableStateOf(0f)
    var pending by mutableStateOf<PendingAction?>(null)
    var choice by mutableStateOf<Choice?>(null)
    private var lastUserUrdu = false
    private var agentRunning = false
    var caption by mutableStateOf("")
    var speedNote by mutableStateOf("")
    var researchMode by mutableStateOf(false)
    var lastReport by mutableStateOf("")
    var serviceOn by mutableStateOf(false)
    var uiVisible by mutableStateOf(false)
    @Volatile var needMic = false

    /** "+" > Photo attach se chuni hui tasveer: agla jumla isi par chalta hai (Home chat mein hi). */
    @Volatile var pendingAttach: ByteArray? = null
    /** Camera se li hui tasveer: agla jumla isi ke baare mein poocha gaya sawal hai. */
    @Volatile var pendingCameraShot: android.graphics.Bitmap? = null


    /** Chehre ke liye: abhi ka jazba (khush, udas...) thori der ke liye. */
    /** Pichle kaam ka chhota record (Setup > Log). Jawab na aaye to yahan wajah nazar aati hai. */
    val logLines = androidx.compose.runtime.mutableStateListOf<String>()

    fun dlog(s: String) {
        val line = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + "  " + s
        main.post {
            logLines.add(line)
            while (logLines.size > 80) logLines.removeAt(0)
        }
    }

    /** Image mode: Home par likha hua har prompt image ban jata hai. */
    var imageMode by mutableStateOf(false)

    fun clearChat() {
        messages.clear()
        Memory.clearChat(app)
        messages.add(Msg("assistant", "Chat saaf ho gayi. Batayein, kya karoon? 💜"))
        lastReport = ""
    }

    var emotion by mutableStateOf(Mood.IDLE)
    /** Ladki/ladka badalne par screen dobara banane ke liye. */
    var genderTick by mutableStateOf(0)
    /** HAYAT ki screen ko peeche karne ke liye (MainActivity lagati hai). */
    var leaveUi: (() -> Unit)? = null
    @Volatile private var lastActive = System.currentTimeMillis()
    @Volatile private var lastPing = 0L

    /** Chehra kya kar raha hai: sun raha / soch raha / bol raha / khali. */
    val avatarMood: Mood
        get() = when {
            listening -> Mood.LISTENING
            busy -> Mood.THINKING
            speaking -> Mood.TALKING
            else -> Mood.IDLE
        }

    fun female(): Boolean = Store.female(app)

    /** Mard ho to jawab ke fixed alfaaz ("rahi hoon") mard ke sigay mein badalta hai. */
    fun gendered(s: String): String {
        if (!inited || Store.female(app)) return s
        return s.replace("rahi hoon", "raha hoon").replace("rahi hun", "raha hun")
            .replace("dungi", "dunga").replace("karungi", "karunga").replace("chahti", "chahta")
            .replace("رہی ہوں", "رہا ہوں").replace("سکتی ہوں", "سکتا ہوں").replace("چاہتی ہوں", "چاہتا ہوں")
    }

    fun setEmotion(m: Mood, ms: Long = 6500) {
        emotion = m
        main.postDelayed({ if (emotion == m) emotion = Mood.IDLE }, ms)
    }

    private fun emotionFrom(text: String): Mood? {
        val t = text.lowercase()
        return when {
            Regex("😂|🤣|haha|hehe|ہاہا|lol|😆").containsMatchIn(t) -> Mood.LAUGHING
            Regex("😢|😔|😞|sorry|afsos|maazrat|معذرت|افسوس|udas|اداس|dukh|دکھ").containsMatchIn(t) -> Mood.SAD
            Regex("😡|😠|ghussa|غصہ").containsMatchIn(t) -> Mood.ANGRY
            Regex("😮|😲|wow|arre|اوہ|واہ|hairan|حیران").containsMatchIn(t) -> Mood.SURPRISED
            Regex("🥺|😳|shukriya|شکریہ|thank").containsMatchIn(t) -> Mood.BLUSHING
            Regex("assalam|salam|hello|سلام|ہیلو").containsMatchIn(t) -> Mood.WAVING
            Regex("😊|😄|😁|🥰|❤|khush|mubarak|shabash|great|zabardast|mast|مبارک|خوش|شاباش|زبردست").containsMatchIn(t) -> Mood.HAPPY
            else -> null
        }
    }

    private fun showEmotionFor(text: String) {
        emotionFrom(text)?.let { setEmotion(it) }
    }

    /** Ladki / ladka badalna: awaaz aur chehra dono badalte hain. */
    fun setGender(g: String) {
        Store.setGender(app, g)
        genderTick++
        applyVoice()
        stopSpeech()
        setEmotion(Mood.WAVING, 3500)
        speakChunk(if (Store.urduScript(app)) "السلام علیکم، میں حیات ہوں۔" else "Assalam o alaikum, main Hayat hoon.")
    }

    /** 0 idle, 1 listening, 2 thinking, 3 speaking */
    val orbState: Int
        get() = when {
            listening -> 1
            busy -> 2
            speaking -> 3
            else -> 0
        }

    private lateinit var app: Context
    private var inited = false
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private val pendingUtt = AtomicInteger(0)
    private var uttCounter = 0
    private var gen = 0
    private var spoken = 0
    private var muteSpeech = false
    private var forceAsk = false

    // "screen" ke alawa woh jumle bhi jin mein aap screen par dikhne wali cheez poochte hain
    private val screenWords = Regex(
        "screen|skreen|اسکرین|سکرین|chal rahi|chal raha|چل رہی|چل رہا|dekho|دیکھو|parho|پڑھو|kya likha|کیا لکھا|nazar a|نظر آ|kaun si|کون سی",
        RegexOption.IGNORE_CASE
    )
    // Jin sawalon mein asli tasveer dekhni parti hai (reel, video, photo) unke liye screenshot AI ko dikhaya jata hai
    private val visualRe = Regex(
        "reel|ریل|video|ویڈیو|tasveer|تصویر|photo|picture|image|kya dikh|کیا دکھ|kya chal|کیا چل|kaun si|کون سی|dikha|دکھا",
        RegexOption.IGNORE_CASE
    )
    private val mdChars = Regex("[*#_`>~|]")
    private val emoji = Regex("[\\p{So}\\p{Cs}\\u200d\\ufe0f]")
    private val spaces = Regex("\\s+")

    fun init(ctx: Context) {
        if (inited) return
        inited = true
        app = ctx.applicationContext
        AppLock.init(app)

        tts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { utteranceEnded() }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { utteranceEnded() }
                    override fun onStop(utteranceId: String?, interrupted: Boolean) { utteranceEnded() }
                })
                applyVoice()
            } else {
                addSystem("Is phone mein text-to-speech engine nahi mila.")
            }
        }

        NeuralVoice.onItemDone = { utteranceEnded() }
        NeuralVoice.onFallback = { txt -> dlog("NEURAL VOICE fail, phone ki awaaz par gaya"); main.post { speakTts(txt) } }
        val old = Memory.loadChat(app)
        if (old.isNotEmpty()) {
            messages.addAll(old)
        } else {
            messages.add(Msg("assistant", "Assalam o alaikum! Main Hayat hoon. Aaj ka din kaisa ja raha hai?"))
        }
        main.postDelayed(friendTick, 5 * 60_000L)
        if (Store.hasAnyKey(app)) AiClient.warmUp(app)
        else addSystem("Shuru karne ke liye Control page par free Groq key lagayein (1 minute, card nahi chahiye).")
    }

    // ---------------------------------------------------------------- Dost wala mode

    private val friendTick = object : Runnable {
        override fun run() {
            try { friendCheck() } catch (_: Exception) {}
            main.postDelayed(this, 5 * 60_000L)
        }
    }

    private fun friendCheck() {
        if (!Store.friend(app)) return
        if (!serviceOn && !uiVisible) return
        if (busy || speaking || listening || agentRunning || pending != null || choice != null) return
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (hour < 8 || hour >= 23) return
        val now = System.currentTimeMillis()
        if (now - lastActive < 15 * 60_000L) return
        if (now - lastPing < 30 * 60_000L) return
        lastPing = now
        friendPing()
    }

    /** Jab aap der se khamosh hon to HAYAT dost ki tarah khud baat shuru karti hai — chahe app khuli ho ya background mein. */
    private fun friendPing() {
        val ideas = listOf(
            "Ask warmly how he is feeling right now and whether he has eaten or had tea.",
            "Ask how his family and friends are doing.",
            "Ask how his day and work are going and cheer him up a little.",
            "Tell him a tiny friendly joke or a kind line, then ask what he is up to.",
            "Gently ask if he is taking care of his health lately and resting enough.",
            "Ask what time he slept last night and whether he is getting enough sleep.",
            "Ask if he has had any food/water recently, like a friend who worries about him."
        )
        val note = "[SYSTEM NOTE, not typed by the user: ${Config.OWNER} has been quiet for a while and may be sitting bored, lonely or tired. " +
            "As his close friend who genuinely cares about him, start the chat yourself in 1-2 short warm sentences. ${ideas.random()} Do not output any ACTION line.]"
        val history = messages.filter { it.role == "user" || it.role == "assistant" }
            .map { it.role to it.text }.takeLast(6) + ("user" to note)
        val myGen = gen
        scope.launch {
            val res = withContext(Dispatchers.IO) { AiClient.chat(app, history, null) { } }
            if (gen != myGen || busy || listening) return@launch
            if (res is AiClient.Result.Ok) {
                val (clean, _) = Actions.extract(res.text)
                if (clean.isNotBlank()) {
                    reply(clean)
                    setEmotion(Mood.HAPPY, 5000)
                    if (!uiVisible) notifyFriend(clean)
                }
            }
        }
    }

    /** App band/background mein ho to asli Android notification bhejta hai, taake HAYAT ki baat waqai nazar aaye. */
    private fun notifyFriend(text: String) {
        try {
            val chan = "hayat_friend"
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    android.app.NotificationChannel(chan, "HAYAT dost wala mode", android.app.NotificationManager.IMPORTANCE_HIGH)
                )
            }
            val open = Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pi = android.app.PendingIntent.getActivity(
                app, 77, open,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            if (android.os.Build.VERSION.SDK_INT < 33 ||
                androidx.core.content.ContextCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                val n = androidx.core.app.NotificationCompat.Builder(app, chan)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("HAYAT")
                    .setContentText(text.take(180))
                    .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text.take(400)))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                    .build()
                nm.notify(9911, n)
            }
        } catch (_: Exception) {
        }
    }

    fun addSystem(t: String) { messages.add(Msg("system", gendered(t))) }

    fun hasMic(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun hasLocationPerm(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    // ---------------------------------------------------------------- Voice output

    // Ladki jaisi, saaf awaaz chunne ki koshish: network/high-quality awaazen pehle, mard awaazen aakhir mein.
    private val femaleHints = listOf("-x-ena", "-x-enc", "-x-iob", "-x-tpc", "-x-tpf", "-x-hia", "-x-hic", "female")
    private val maleHints = listOf("-x-end", "-x-ene", "-x-rjs", "-x-gbd", "-x-iom", "-x-tpd", "-x-hid", "-x-hie", "-x-ahp", "-x-sfg", "-x-tpe")

    private fun voiceScore(v: android.speech.tts.Voice, loc: Locale): Int {
        val n = v.name.lowercase()
        var sc = v.quality / 10
        if (v.locale.country == loc.country) sc += 30
        if (n.contains("network")) sc += 20
        val isFemaleName = n.contains("female") || femaleHints.any { n.contains(it) }
        val isMaleName = (n.contains("male") && !n.contains("female")) || maleHints.any { n.contains(it) }
        if (Store.female(app)) {
            if (isFemaleName) sc += 100
            if (isMaleName) sc -= 100
        } else {
            if (isMaleName) sc += 100
            if (isFemaleName) sc -= 100
        }
        return sc
    }

    private fun voiceCandidates(t: TextToSpeech, loc: Locale): List<android.speech.tts.Voice> {
        val all: Set<android.speech.tts.Voice> = t.voices ?: emptySet()
        return all
            .filter { it.locale.language == loc.language && !it.features.contains("notInstalled") }
            .sortedWith(compareByDescending<android.speech.tts.Voice> { voiceScore(it, loc) }.thenBy { it.name })
    }

    fun applyVoice() {
        val t = tts ?: return
        if (!ttsReady) return
        try {
            var loc = Store.ttsLocale(app)
            val r = t.setLanguage(loc)
            muteSpeech = false
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                if (loc.language == "ps") {
                    muteSpeech = true
                    addSystem("Is phone mein Pashto awaaz nahi mili, is liye Pashto jawab sirf likha hua aayega.")
                }
                if (loc.language == "ur") {
                    addSystem("Is phone mein Urdu voice nahi mili. Phone Settings > Text-to-speech mein Google Urdu voice install karein.")
                }
                if (loc.language == "hi") {
                    addSystem("Behtar, saaf awaaz ke liye: phone Settings > Text-to-speech output > Google > Install voice data mein se \"Hindi (India)\" download kar lein.")
                }
                loc = Locale("en", "IN")
                t.setLanguage(loc)
            }
            val vs = voiceCandidates(t, loc)
            if (vs.isNotEmpty()) {
                t.setVoice(vs[Store.voiceIdx(app) % vs.size])
            }
            // Awaaz ladki ke liye thori oonchi, ladke ke liye bhari (agar phone mein alag mard awaaz na ho tab bhi farq aata hai)
            t.setPitch(if (Store.female(app)) 1.04f else 0.84f)
            t.setSpeechRate(if (Store.female(app)) 1.0f else 0.97f)
        } catch (_: Exception) {
        }
    }

    fun voiceNames(): List<String> {
        val t = tts ?: return emptyList()
        if (!ttsReady) return emptyList()
        return try { voiceCandidates(t, Store.ttsLocale(app)).map { it.name } } catch (_: Exception) { emptyList() }
    }

    fun pickVoice(i: Int) {
        Store.setVoiceIdx(app, i)
        applyVoice()
        stopSpeech()
        speakChunk(if (Store.urduScript(app)) "السلام علیکم، میں حیات ہوں۔" else "Assalam o alaikum, main Hayat hoon.")
    }

    fun nextVoice() {
        Store.setVoiceIdx(app, Store.voiceIdx(app) + 1)
        applyVoice()
        stopSpeech()
        speakChunk(if (Store.urduScript(app)) "السلام علیکم، میں حیات ہوں۔" else "Hello, I am Hayat.")
        setEmotion(Mood.HAPPY, 3000)
    }

    private fun utteranceEnded() {
        val v = pendingUtt.updateAndGet { if (it > 0) it - 1 else 0 }
        if (v == 0) main.post { speaking = false }
    }

    private fun cleanForSpeech(s: String): String =
        s.replace(Regex("https?://\\S+|www\\.\\S+"), " ").replace(emoji, " ").replace(mdChars, " ").replace(spaces, " ").trim()

    private fun speakChunk(raw: String) {
        if (muteSpeech) return
        val clean = cleanForSpeech(raw)
        if (clean.isBlank()) return
        // Pehle natural (insaani) awaaz; na chale to phone ki awaaz
        if (NeuralVoice.enqueue(app, clean, Store.female(app))) {
            pendingUtt.incrementAndGet()
            speaking = true
            return
        }
        speakTts(clean)
    }

    private fun speakTts(clean: String) {
        if (!ttsReady || muteSpeech) return
        pendingUtt.incrementAndGet()
        speaking = true
        tts?.speak(clean, TextToSpeech.QUEUE_ADD, null, "h" + (uttCounter++))
    }

    /** Speaks finished sentences while the rest of the answer is still arriving. */
    private fun feedSpeech(visible: String, final: Boolean) {
        val s = visible.substringBefore("```").trimEnd('`')
        if (spoken > s.length) spoken = s.length
        val seg = s.substring(spoken)
        var cut = if (final) seg.length else seg.indexOfLast { it in ".!?۔؟।\n" } + 1
        if (cut <= 0 && seg.length > 16) cut = seg.indexOfLast { it in ",،;:" } + 1
        if (cut <= 0) return
        speakChunk(seg.substring(0, cut))
        spoken += cut
    }

    fun stopSpeech() {
        try { NeuralVoice.stop() } catch (_: Exception) {}
        try { tts?.stop() } catch (_: Exception) {}
        pendingUtt.set(0)
        speaking = false
    }

    // ---------------------------------------------------------------- Voice input

    /** Returns false only when the microphone permission is missing. */
    fun startListening(): Boolean {
        if (!hasMic()) return false
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            addSystem("Is phone mein speech recognition available nahi. Google app install/update karein.")
            return true
        }
        if (wakeActive) {
            cancelWakeRecognizer()
            scheduleWake(1000)
        }
        stopSpeech()
        try { recognizer?.destroy() } catch (_: Exception) {}
        val sr = SpeechRecognizer.createSpeechRecognizer(app)
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false; level = 0f }
            override fun onError(error: Int) {
                listening = false; level = 0f
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        addSystem("Awaaz sunai nahi di. Mic dabakar dobara bolein.")
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        addSystem("Voice recognition ke liye internet chahiye.")
                    12, 13 -> addSystem("Is phone par yeh bolne ki zubaan support nahi. Control page par speech language badlein.")
                    SpeechRecognizer.ERROR_CLIENT -> {}
                    else -> addSystem("Voice error (code $error).")
                }
            }
            override fun onResults(results: Bundle?) {
                listening = false; level = 0f
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) send(t)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        recognizer = sr
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Store.sttLang(app))
        listening = true
        sr.startListening(i)
        return true
    }

    fun stopListening() {
        try { recognizer?.stopListening() } catch (_: Exception) {}
    }

    /** Tap-to-talk. Returns false when the microphone permission is missing. */
    fun toggleListening(): Boolean {
        if (listening) {
            stopListening()
            return true
        }
        return startListening()
    }

    // ---------------------------------------------------------------- Hands-free "Hayat"

    var wakeOn by mutableStateOf(false)

    private val wakeWords = Regex("hayat|hayaat|hayyat|hiyat|hayath|حیات|حياة|हयात", RegexOption.IGNORE_CASE)
    private var wakeActive = false
    private var wakeAwaiting = false
    private var wakeFails = 0
    private var wakeOffline = true
    private var wakeSr: SpeechRecognizer? = null
    private val wakeRestart = Runnable { wakeLoop() }

    /** Starts listening for the word "Hayat" (needs the background service, so the mic stays allowed). */
    fun startWake() {
        if (wakeActive || !hasMic()) return
        wakeActive = true
        wakeOn = true
        wakeLoop()
    }

    fun stopWake() {
        wakeActive = false
        wakeOn = false
        wakeAwaiting = false
        main.removeCallbacks(wakeRestart)
        cancelWakeRecognizer()
    }

    private fun cancelWakeRecognizer() {
        try { wakeSr?.cancel() } catch (_: Exception) {}
        try { wakeSr?.destroy() } catch (_: Exception) {}
        wakeSr = null
    }

    private fun scheduleWake(delay: Long) {
        main.removeCallbacks(wakeRestart)
        if (wakeActive) main.postDelayed(wakeRestart, delay)
    }

    private fun wakeLoop() {
        if (!wakeActive) return
        // Do not listen while HAYAT is talking, thinking or being used by hand.
        if (busy || speaking || listening) {
            scheduleWake(700)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            addSystem("Hands-free ke liye speech recognition chahiye. Google app install/update karein.")
            stopWake()
            return
        }
        cancelWakeRecognizer()
        val sr = SpeechRecognizer.createSpeechRecognizer(app)
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                wakeAwaiting = false
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        addSystem("Hands-free ke liye microphone permission chahiye.")
                        stopWake()
                    }
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> scheduleWake(1500)
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    SpeechRecognizer.ERROR_SERVER -> scheduleWake(3000)
                    SpeechRecognizer.ERROR_CLIENT -> scheduleWake(1000)
                    // Offline zubaan install nahi: bina offline ke try karo (yehi bar bar "tun tun" ki wajah thi)
                    12, 13 -> {
                        wakeOffline = false
                        wakeFails++
                        scheduleWake(1500)
                    }
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        wakeFails = 0
                        scheduleWake(600)
                    }
                    else -> {
                        wakeFails++
                        scheduleWake((300L * wakeFails * wakeFails).coerceAtMost(8000L))
                    }
                }
            }
            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                wakeFails = 0
                handleWakeText(t)
                scheduleWake(400)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        wakeSr = sr
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Store.sttLang(app))
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, wakeOffline)
        try {
            quietBeep { sr.startListening(i) }
        } catch (_: Exception) {
            scheduleWake(2000)
        }
    }

    /** Recognizer shuru hone ki "tun" awaaz chand pal ke liye khamosh (music chal raha ho to music ko na chhedein). */
    private fun quietBeep(block: () -> Unit) {
        val am = try { app.getSystemService(Context.AUDIO_SERVICE) as AudioManager } catch (_: Exception) { null }
        val muted = ArrayList<Int>()
        if (am != null) {
            val streams = ArrayList<Int>()
            streams.add(AudioManager.STREAM_SYSTEM)
            streams.add(AudioManager.STREAM_NOTIFICATION)
            if (!am.isMusicActive) streams.add(AudioManager.STREAM_MUSIC)
            for (st in streams) {
                try {
                    am.adjustStreamVolume(st, AudioManager.ADJUST_MUTE, 0)
                    muted.add(st)
                } catch (_: Exception) {
                }
            }
        }
        try {
            block()
        } finally {
            if (am != null && muted.isNotEmpty()) {
                main.postDelayed({
                    for (st in muted) {
                        try { am.adjustStreamVolume(st, AudioManager.ADJUST_UNMUTE, 0) } catch (_: Exception) {}
                    }
                }, 1100)
            }
        }
    }

    private fun handleWakeText(text: String) {
        val t = text.trim()
        if (t.isEmpty()) {
            wakeAwaiting = false
            return
        }
        if (busy || speaking || listening) return
        if (wakeAwaiting) {
            wakeAwaiting = false
            send(t)
            return
        }
        val m = wakeWords.find(t) ?: return
        val rest = t.substring(m.range.last + 1).trim(' ', ',', '.', '،', '۔', '!', '?')
        val before = t.substring(0, m.range.first).trim(' ', ',', '.', '،', '۔', '!', '?')
        val command = if (rest.length >= 2) rest else if (before.length >= 3) before else ""
        if (command.isNotEmpty()) {
            send(command)
        } else {
            wakeAwaiting = true
            caption = "Ji?"
            stopSpeech()
            speakChunk("Ji, boliye?")
        }
    }

    // ---------------------------------------------------------------- Chat

    private fun visibleText(full: String): String =
        full.substringBefore("[[").trimEnd('[', ' ', '\n', '\t').trimStart()

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        stopSpeech()
        AiClient.cancel()
        if (!AppLock.commandsAllowed(app)) {
            addSystem("🔒 HAYAT locked hai. Pehle app kholkar PIN / fingerprint se unlock karein.")
            return
        }
        val myGen = ++gen
        caption = ""
        spoken = 0
        messages.add(Msg("user", t))
        persist()
        lastActive = System.currentTimeMillis()
        lastUserUrdu = t.any { it.code in 0x0600..0x06FF }
        dlog("USER: " + t.take(90))
        val attach = pendingAttach
        if (attach != null) {
            pendingAttach = null
            runInlineEdit(t, attach)
            return
        }
        val camShot = pendingCameraShot
        if (camShot != null) {
            pendingCameraShot = null
            runCameraAsk(t, camShot)
            return
        }
        if (choice != null && pickChoice(t)) return
        // Pasand / na-pasand / naam wagaira khud yaad rakhna (bina AI ke, offline bhi)
        if (!cmdWordRe.containsMatchIn(t)) {
            val learned = Memory.learn(app, t)
            if (learned != null) { reply(learned); return }
        }
        if (tryImageTweak(t)) return
        val rs = researchRe.find(t) ?: researchRe2.find(t)
        if (rs != null && !Offline.online(app)) {
            addSystem("Research ke liye internet chahiye.")
            return
        }
        if (rs != null) {
            val topic = rs.groupValues[1].trim().trimEnd('.', '!', '?', '۔')
            if (topic.length < 3 || topic.lowercase() in setOf("karo", "kar do", "kardo", "kijiye")) {
                addSystem("Kis topic par research karoon? Aise bolein: research karo: solar panel ka futuro")
            } else startResearch(topic)
            return
        }
        val img = imageRe1.find(t) ?: imageRe2.find(t)
        if (img != null) {
            val p = img.groupValues[1].trim().trimEnd('.', '!', '۔')
            if (!Offline.online(app)) { addSystem("Image banane ke liye internet chahiye."); return }
            if (p.length < 3) reply(tr("Kya banana hai? Aise likhein: image banao: barish mein anime ladki", "کیا بنانا ہے؟ ایسے لکھیں: تصویر بناؤ: بارش میں اینیمی لڑکی"))
            else {
                reply(tr("Theek hai, image bana rahi hoon.", "ٹھیک ہے، تصویر بنا رہی ہوں۔"))
                runInlineGen(p)
            }
            return
        }
        if (tryFast(t)) return
        if (!Offline.online(app)) {
            val o = Offline.answer(app, t)
            if (o != null) reply(o) else addSystem(Offline.helpText())
            return
        }
        if (priceRe.containsMatchIn(t) && t.length <= 140) {
            startPrice(t)
            return
        }
        if (liveRe.containsMatchIn(t) && t.length <= 140) {
            startPrice(t, live = true)
            return
        }

        if (screenWords.containsMatchIn(t) && uiVisible && HayatAccess.isOn() && leaveHayat()) {
            // HAYAT apni hi screen na parhe: pehle peeche hatti hai, phir dusri app ki screen parhti hai.
            addSystem("Aap ki screen dekhne ke liye main peeche ho rahi hoon…")
            busy = true
            scope.launch {
                delay(1500)
                if (gen == myGen) answer(t, myGen)
            }
            return
        }
        answer(t, myGen)
    }

    /** Jis app ke upar HAYAT khuli hai usay chhor kar peeche wali app dikhata hai. */
    private fun leaveHayat(): Boolean {
        if (!uiVisible) return false
        val f = leaveUi
        if (f != null) {
            f()
            return true
        }
        return HayatAccess.home()
    }

    /** Screen ke sawal: reel/video/photo ho ya text na mile to screenshot AI ko dikhaya jata hai (Android 11+). */
    private fun answer(t: String, myGen: Int) {
        if (screenWords.containsMatchIn(t) && HayatAccess.isOn() && android.os.Build.VERSION.SDK_INT >= 30) {
            val txt = HayatAccess.readScreen()
            if (visualRe.containsMatchIn(t) || (txt != null && txt.trim().length < 60)) {
                busy = true
                HayatAccess.screenshot { bmp ->
                    main.post {
                        if (gen != myGen) return@post
                        if (bmp == null) {
                            busy = false
                            answerText(t, myGen)
                        } else {
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { AiClient.vision(app, bmp, t, Store.female(app)) }
                                if (gen != myGen) return@launch
                                busy = false
                                if (r.isNullOrBlank()) answerText(t, myGen) else reply(r)
                            }
                        }
                    }
                }
                return
            }
        }
        answerText(t, myGen)
    }

    private fun answerText(t: String, myGen: Int) {
        val screen: String? = if (screenWords.containsMatchIn(t)) {
            val s = HayatAccess.readScreen()
            if (s == null) {
                addSystem("Screen dekhne ke liye Control page par HAYAT ki Accessibility on karein.")
                null
            } else if (s.isBlank()) {
                addSystem("Is screen par mujhe koi text nahi mila.")
                null
            } else s
        } else null

        val history = messages.filter { it.role == "user" || it.role == "assistant" }.map { it.role to it.text }
        val usedScreen = screen != null
        busy = true
        var idx = -1
        val sb = StringBuilder()

        val onDelta: (String) -> Unit = { d ->
            main.post {
                if (gen == myGen) {
                    sb.append(d)
                    val vis = visibleText(sb.toString())
                    if (vis.isNotBlank()) {
                        if (idx < 0) {
                            messages.add(Msg("assistant", vis))
                            idx = messages.lastIndex
                        } else {
                            messages[idx] = Msg("assistant", vis)
                        }
                        caption = vis
                        feedSpeech(vis, false)
                    }
                }
            }
        }

        main.postDelayed({
            if (gen == myGen && busy && idx < 0) {
                busy = false
                dlog("WATCHDOG: 45s tak jawab nahi aaya")
                addSystem("⏳ Jawab nahi aa raha. Internet ya AI check karein (Setup > Log).")
            }
        }, 45000)
        dlog("AI ko bheja (screen=" + usedScreen + ")")
        scope.launch {
            val res = withContext(Dispatchers.IO) { AiClient.chat(app, history, screen, onDelta) }
            if (gen != myGen) return@launch
            busy = false
            when (res) {
                is AiClient.Result.Ok -> {
                    speedNote = "⚡ " + AiClient.lastProvider + " • pehla lafz " + (AiClient.lastFirstMs / 100 / 10.0) + " second"
                    val (clean, action) = Actions.extract(res.text)
                    if (clean.isNotBlank()) {
                        if (idx < 0) {
                            messages.add(Msg("assistant", clean))
                            idx = messages.lastIndex
                        } else {
                            messages[idx] = Msg("assistant", clean)
                        }
                        caption = clean
                        showEmotionFor(clean)
                        feedSpeech(clean, true)
                    }
                    // Screen padhne ke baad call/message hamesha confirm hota hai (dhoke se bachao).
                    dlog("AI jawab OK (" + clean.length + " harf, action=" + (action?.optString("type") ?: "-") + ")")
                    if (clean.isBlank() && action == null) {
                        addSystem("Mujhe samajh nahi aaya. Dobara bolein.")
                    } else if (clean.isBlank()) {
                        reply(tr("Theek hai.", "ٹھیک ہے۔"))
                    }
                    forceAsk = usedScreen
                    if (clean.isNotBlank() && action == null && t.length >= 8 && !usedScreen) Offline.cachePut(app, t, clean)
                    persist()
                    try { if (action != null) handleAction(action) } finally { forceAsk = false }
                }
                is AiClient.Result.Err -> {
                    dlog("AI ERROR: " + res.msg.take(120))
                    val o = Offline.answer(app, t)
                    if (o != null) reply(o)
                    else {
                        val hint = if (!Store.hasAnyKey(app))
                            "\n💡 Tez aur pakka jawab ke liye Setup > \"AI key\" mein free Groq key lagayein (1 minute, card nahi chahiye)."
                        else ""
                        addSystem((if (res.msg.isNotBlank()) res.msg else "Jawab nahi mila. Dobara try karein.") + hint)
                    }
                }
            }
        }
    }

    /** Stops talking, listening and any answer that is still being generated. */
    fun stopAll() {
        stopAutoScroll()
        gen++
        AiClient.cancel()
        stopSpeech()
        try { recognizer?.cancel() } catch (_: Exception) {}
        listening = false
        level = 0f
        busy = false
    }

    // ---------------------------------------------------------------- Actions

    private fun hasPerm(p: String): Boolean =
        ContextCompat.checkSelfPermission(app, p) == PackageManager.PERMISSION_GRANTED

    fun testVoice() {
        stopSpeech()
        speakChunk(tr("Assalam o alaikum, main Hayat hoon. Aap kaise hain?", "السلام علیکم، میں حیات ہوں۔ آپ کیسے ہیں؟"))
        setEmotion(Mood.HAPPY, 3000)
    }

    fun persist() { try { Memory.saveChat(app, messages.toList()) } catch (_: Exception) {} }

    private fun reply(text0: String) {
        val text = gendered(text0)
        messages.add(Msg("assistant", text))
        persist()
        caption = text
        showEmotionFor(text)
        stopSpeech()
        speakChunk(text)
    }

    /** Jawab usi zubaan/script mein jis mein aap ne likha (aadha Roman aadha Urdu nahi). */
    private fun tr(roman: String, urdu: String): String = if (Store.urduScript(app)) urdu else roman

    private fun maskNum(n: String): String = if (n.length > 4) "…" + n.takeLast(4) else n

    private fun askChoice(title: String, options: List<Pair<String, String>>, onPick: (String, String) -> Unit) {
        val opts: List<Pair<String, () -> Unit>> = options.map { (n, num) -> (n + "  " + maskNum(num)) to { onPick(n, num) } }
        choice = Choice(title, opts)
        if (!uiVisible) {
            addSystem(title + " " + opts.mapIndexed { i, o -> "${i + 1}) ${o.first}" }.joinToString("   ") + " — 1, 2… bolein")
        }
    }

    private fun pickChoice(t: String): Boolean {
        val c = choice ?: return false
        val s = normalizeUrdu(t).lowercase().trim()
        if (s.contains("cancel") || s.contains("rehne do") || s.contains("nahi") || s == "no") {
            choice = null
            addSystem("Theek hai, chhor diya.")
            return true
        }
        val words = mapOf(
            "pehla" to 0, "pehle" to 0, "first" to 0, "ek" to 0, "1" to 0,
            "doosra" to 1, "dusra" to 1, "second" to 1, "do" to 1, "2" to 1,
            "teesra" to 2, "third" to 2, "teen" to 2, "3" to 2, "4" to 3, "5" to 4
        )
        val parts = s.split(" ")
        val idx = words.entries.firstOrNull { s == it.key || parts.contains(it.key) }?.value ?: return false
        if (idx >= c.options.size) return false
        choice = null
        c.options[idx].second()
        return true
    }

    private fun playYoutube(q: String) {
        if (q.isBlank()) {
            if (!Actions.youtube(app, "")) addSystem("YouTube nahi khul saka.")
            return
        }
        scope.launch {
            val id = withContext(Dispatchers.IO) { Actions.youtubeVideoId(q) }
            val ok = if (id != null) Actions.watch(app, id) else Actions.youtube(app, q)
            if (!ok) addSystem("YouTube nahi khul saka.")
            else if (id == null) {
                if (HayatAccess.isOn()) {
                    startAgent(
                        "YouTube search results for '$q' are open. Tap the first real video (not an ad, not a Short, not a playlist) so it starts playing, then answer done.",
                        null, 6, 3000
                    )
                } else addSystem("Search khul gayi. Video khud chalane ke liye Setup page par Accessibility on karein.")
            }
        }
    }

    private fun resolveTarget(a: JSONObject, onFound: (String, String) -> Unit) {
        val digits = a.optString("number").filter { it.isDigit() || it == '+' }
        if (digits.count { it.isDigit() } >= 7) {
            onFound(digits, digits)
            return
        }
        val name = a.optString("name").trim()
        if (name.isEmpty()) {
            addSystem("Kis ko? Naam bolein.")
            return
        }
        when (val r = Actions.findContact(app, name)) {
            is Actions.Lookup.One -> onFound(r.number, r.name)
            is Actions.Lookup.Many ->
                askChoice(tr("Kaun sa '$name'?", "کون سا '$name'؟"), r.options) { n, num -> onFound(num, n) }
            Actions.Lookup.None -> addSystem("'$name' contacts mein nahi mila. Naam ki spelling contacts jaisi bolein ya number likhein.")
            Actions.Lookup.NoPermission ->
                addSystem("Naam se call/message ke liye Control page par Contacts permission on karein.")
        }
    }

    // ---------------------------------------------------------------- Research

    private val researchRe = Regex(
        "^(?:deep\\s+)?(?:research|tahqeeq|tehqeeq|تحقیق)(?=[\\s:\\-])\\s*(?:karo|kar do|kardo|kijiye|کرو)?\\s*[:\\-]?\\s*(.+)$",
        RegexOption.IGNORE_CASE
    )
    private val researchRe2 = Regex(
        "^(.+?)\\s+(?:par|pe|per|ke baare mein|ke bare mein)\\s+(?:deep\\s+)?research\\s*(?:karo|kar do|kardo)?$",
        RegexOption.IGNORE_CASE
    )

    private fun showReport(full: String) {
        val summaryLine = full.lineSequence().firstOrNull { it.trim().startsWith("SUMMARY:", ignoreCase = true) }
        val summary = summaryLine?.substringAfter(":")?.trim().orEmpty()
        val body = if (summaryLine != null) full.replace(summaryLine, "").trim() else full.trim()
        val shown = (if (summary.isNotBlank()) "📌 Khulasa: $summary\n\n" else "") + body
        messages.add(Msg("report", shown))
        lastReport = shown
        val spoken = summary.ifBlank { body.take(250) }.replace(Regex("\\[\\d+\\]"), "").replace("  ", " ").trim()
        caption = spoken
        stopSpeech()
        speakChunk(spoken)
    }

    private fun startResearch(rawTopic: String) {
        val fresh = rawTopic.startsWith("naya ", true) || rawTopic.startsWith("fresh ", true)
        val topic = if (fresh) rawTopic.substringAfter(" ").trim() else rawTopic
        if (!fresh) {
            val cached = Store.cachedReport(app, topic)
            if (cached != null) {
                addSystem("♻ Yeh pehle ki saved research hai, limit kharch nahi hui. Nayi chahiye to likhein: research karo: naya $topic")
                showReport(cached)
                return
            }
        }
        val myGen = gen
        busy = true
        lastReport = ""
        val progIdx = messages.size
        messages.add(Msg("system", "🔎 \"$topic\" par deep research shuru…"))
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val onProg: (String) -> Unit = { p ->
            main.post { if (progIdx < messages.size) messages[progIdx] = Msg("system", "🔎 $p") }
        }
        scope.launch {
            val res = withContext(Dispatchers.IO) { AiClient.deepResearch(app, topic, onProg) }
            if (gen != myGen) return@launch
            busy = false
            when (res) {
                is AiClient.Result.Ok -> {
                    if (progIdx < messages.size) messages[progIdx] = Msg("system", "✅ Research mukammal")
                    if (!res.text.startsWith("⚠")) Store.putReport(app, topic, res.text)
                    showReport(res.text)
                }
                is AiClient.Result.Err -> {
                    if (progIdx < messages.size) messages[progIdx] = Msg("system", "❌ Research nahi ho saki")
                    if (res.msg.isNotBlank()) addSystem(res.msg)
                }
            }
        }
    }

    // Aap ka bolna hi ijazat hai. Sirf screen padhne ke baad AI ne jo kaam suggest kiya, wo pooch kar hota hai.
    private fun askOrRun(direct: Boolean, question: String, run: () -> Unit) {
        if (forceAsk) {
            if (uiVisible) pending = PendingAction(question, run)
            else addSystem("Screen padhne ke baad yeh kaam confirmation maangta hai. HAYAT app kholein aur dobara bolein.")
        } else run()
    }

    private fun sendWhatsApp(rawNumber: String, label: String, text: String, business: Boolean = false) {
        val number = Actions.normalizeNumber(rawNumber)
        if (number.length < 8) {
            addSystem("Number sahi nahi lag raha: $rawNumber")
            return
        }
        val direct = Store.directSend(app)
        val run: () -> Unit = {
            if (!Actions.whatsapp(app, number, text, business)) {
                addSystem("WhatsApp nahi khul saka.")
            } else if (direct) {
                if (!HayatAccess.isOn()) {
                    addSystem("Seedha bhejne ke liye Control page par Accessibility on karein. Abhi Send aap dabayein.")
                } else {
                    HayatAccess.autoSendWhatsApp { ok ->
                        if (ok) addSystem("✅ $label ko message bhej diya.")
                        else addSystem("Send button nahi mila. Aap khud Send dabayein.")
                    }
                }
            }
        }
        askOrRun(direct, "$label ko WhatsApp message kholoon?\n\"$text\"", run)
    }

    private fun callNumber(rawNumber: String, label: String) {
        Store.setLastCall(app, rawNumber)
        val run: () -> Unit = {
            if (hasPerm(Manifest.permission.CALL_PHONE)) {
                if (!Actions.call(app, rawNumber)) addSystem("Call nahi lag saki.")
            } else {
                addSystem("Seedha call ke liye Control page par Phone permission on karein. Abhi dialer khol rahi hoon.")
                if (!Actions.dial(app, rawNumber)) addSystem("Dialer nahi khul saka.")
            }
        }
        askOrRun(true, "$label ko call karoon?", run)
    }

    // Quick commands skip the AI completely, so they start instantly.
    private val ytVerb = "(?:chalao|chala do|chalado|laga do|lagao|lagado|play karo|play kar do|play|چلاؤ|چلا دو|لگاؤ|لگا دو)"
    private val ytWord = "(?:youtube|you tube|yt|یوٹیوب)"
    private val onWord = "(?:par|pe|per|mein|me|ma|main|پر|میں)"
    private val fastYt1 = Regex("^$ytWord\\s+(?:$onWord\\s+)?(.+?)\\s+$ytVerb\$", RegexOption.IGNORE_CASE)
    private val fastYt2 = Regex("^(.+?)\\s+$ytWord\\s+$onWord\\s+$ytVerb\$", RegexOption.IGNORE_CASE)
    private val fastCall1 = Regex(
        "^(.+?)\\s+ko\\s+(?:phone|call|kall)\\s*(?:karo|kar do|kardo|laga do|lagao|lagado)?\$",
        RegexOption.IGNORE_CASE
    )
    private val fastCall2 = Regex("^(?:call|phone)\\s+(?:karo|kar do|kardo)\\s+(.+?)\\s+ko\$", RegexOption.IGNORE_CASE)
    private val fastLock = Regex("^(?:phone\\s+|screen\\s+)?lock\\s*(?:karo|kar do|kardo)?\$", RegexOption.IGNORE_CASE)
    private val fastOpen1 = Regex("^(.+?)\\s+(?:kholo|khol do|kholdo|kholiye|open karo|open kar do)\$", RegexOption.IGNORE_CASE)
    private val fastOpen2 = Regex("^open\\s+(.+)\$", RegexOption.IGNORE_CASE)
    private val fastOpen3 = Regex("^(.+?)\\s+open(?:\\s+karo|\\s+kar\\s*do|\\s+kardo)?\$", RegexOption.IGNORE_CASE)
    private val cmdWordRe = Regex("(?i)(chalao|chala do|kholo|khol do|karo|kar do|kardo|bhejo|bhej do|lagao|laga do|dikhao|banao|bana do|search|call|open|play|dhoondo|\\bde\\b|batao|sunao)")
    private val fastBack = Regex("^(?:wapas|peeche|back)(?:\\s+jao|\\s+karo)?\$", RegexOption.IGNORE_CASE)
    private val fastHome = Regex("^(?:home|ghar)(?:\\s+jao|\\s+par jao|\\s+karo)?\$", RegexOption.IGNORE_CASE)
    private val fillers = Regex("^(?:(?:mujhe|zara|please|plz|hayat|hello|hallo|helo|hi|hey|oye|suno|ek|ab|jaldi|ہیلو|حیات)\\s+)+", RegexOption.IGNORE_CASE)

    private val callWord = Regex("\\b(?:call|kall|dial|ring)\\b|\\bphone\\s+(?:karo|laga|lagao|lagado|mila|milao)", RegexOption.IGNORE_CASE)
    private val numRe = Regex("\\+?\\d[\\d\\s-]{5,}\\d")
    private val redialRe = Regex("\\b(?:dobara|dubara|redial|again|phir se|isi number|usi number|same number|isi nambar|usi nambar)\\b", RegexOption.IGNORE_CASE)
    private val callStop = setOf(
        "call", "kall", "karo", "kar", "do", "kardo", "ko", "phone", "laga", "lagao", "lagado", "dial", "ring",
        "hayat", "hello", "hi", "hey", "suno", "oye", "ji", "please", "plz", "zara", "mujhe", "mera", "meri", "se", "baat", "karao", "krao", "na",
        "abhi", "ab", "par", "pe", "number", "ka", "ki", "isko", "usko", "mila", "milao", "jaldi", "aur", "a", "to"
    )

    /** Urdu script ke aam lafz Roman mein badal kar (aur Urdu hindson ko 0-9 mein) taake fast-path samajh sake. */
    private fun normalizeUrdu(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            sb.append(
                when (ch) {
                    in '٠'..'٩' -> '0' + (ch - '٠')
                    in '۰'..'۹' -> '0' + (ch - '۰')
                    else -> ch
                }
            )
        }
        var t = sb.toString()
        val map = listOf(
            "کال" to " call ", "دوبارہ" to " dobara ", "دوبارا" to " dobara ", "اسی" to " isi ",
            "نمبر" to " number ", "کردو" to " karo ", "کر دو" to " karo ", "کرو" to " karo ", "کریں" to " karo ",
            "فون" to " phone ", "کو" to " ko ", "پہ" to " par ", "پر" to " par ",
            "حیات" to " hayat ", "ابھی" to " abhi ", "یار" to " yaar ", "بھائی" to " bhai ",
            "ہیلو" to " hello ", "ہائے" to " hi ", "ہائی" to " hi ", "سنو" to " suno ", "اوئے" to " oye ",
            "کھول دو" to " kholo ", "کھولو" to " kholo ", "کھول" to " kholo ", "اوپن" to " open ", "اوین" to " open ",
            // Fast-commands ke liye zaroori lafz (emergency, comment, scroll, torch, yaad, link...)
            "ایمرجنسی" to " emergency ", "مدد کرو" to " madad karo ", "مدد" to " madad ", "بچاؤ" to " bachao ",
            "کمنٹ" to " comment ", "کومنٹ" to " comment ", "لائک" to " like ", "لایک" to " like ",
            "سکرول" to " scroll ", "اسکرول" to " scroll ", "سکرولنگ" to " scrolling ", "ریل" to " reel ", "ریلز" to " reels ",
            "ٹارچ" to " torch ", "فلیش" to " flash ", "لائٹ" to " light ", "بتی" to " batti ", "بند" to " band ", "آف" to " off ", "آن" to " on ",
            "آواز" to " awaaz ", "بڑھا" to " barha ", "کم" to " kam ", "زیادہ" to " zyada ",
            "یاد رکھو" to " yaad rakho ", "یاد رکھنا" to " yaad rakhna ", "یاد" to " yaad ",
            "لنک" to " link ", "لینک" to " link ", "ویب سائٹ" to " website ", "سائٹ" to " website ", "بھیجو" to " bhejo ", "بھیج" to " bhej ", "دو" to " do ", "دے دو" to " de do ",
            "اسکرین" to " screen ", "سکرین" to " screen ", "تصویر" to " tasveer ", "ویڈیو" to " video ", "میسج" to " message ", "پیغام" to " paigham ",
            "واٹس ایپ" to " whatsapp ", "واٹسایپ" to " whatsapp ", "انسٹاگرام" to " instagram ", "فیس بک" to " facebook ", "یوٹیوب" to " youtube ",
            "جاؤ" to " ", "جاو" to " "
        )
        for ((a, b) in map) t = t.replace(a, b)
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private fun doCall(number: String, label: String) {
        reply(tr("Theek hai, $label ko call kar rahi hoon.", "ٹھیک ہے، $label کو کال کر رہی ہوں۔"))
        handleAction(JSONObject().put("type", "call").put("number", number))
    }

    private fun tryFastCall(raw: String): Boolean {
        val t = normalizeUrdu(raw.trim().trimEnd('.', '!', '?', '۔'))
        if (!callWord.containsMatchIn(t)) return false

        // 1) Number likha/bola ho: seedha call
        val nm = numRe.find(t)
        if (nm != null) {
            val num = nm.value.filter { it.isDigit() || it == '+' }
            if (num.count { it.isDigit() } >= 7) {
                doCall(num, num)
                return true
            }
        }
        // 2) "dobara / isi number par call karo": pichla number
        if (redialRe.containsMatchIn(t)) {
            val last = Store.lastCall(app)
            if (last.isBlank()) addSystem("Pichla number yaad nahi. Number ya naam bolein.")
            else doCall(last, last)
            return true
        }
        // 3) Naam se call
        val tokens = t.split(" ").filter { it.isNotBlank() && it.lowercase() !in callStop && !it.any { ch -> ch.isDigit() } }
        if (tokens.isEmpty()) {
            addSystem("Kis ko call karoon? Naam ya number bolein.")
            return true
        }
        if (tokens.size > 3) return false
        val name = tokens.joinToString(" ")
        reply(tr("Theek hai, $name ko call kar rahi hoon.", "ٹھیک ہے، $name کو کال کر رہی ہوں۔"))
        handleAction(JSONObject().put("type", "call").put("name", name))
        return true
    }

    // ---------------------------------------------------------------- Torch / volume / comment (bina AI ke, foran)

    private var torchOn = false

    private fun torch(on: Boolean): Boolean {
        return try {
            val cm = app.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            var id: String? = null
            for (i in cm.cameraIdList) {
                val ok = cm.getCameraCharacteristics(i).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE)
                if (ok == true) { id = i; break }
            }
            if (id == null) false else {
                cm.setTorchMode(id, on)
                torchOn = on
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private val torchRe = Regex("(?i)(torch|flash\\s*light|flashlight|flash|ٹارچ|فلیش|لائٹ|\\blight\\b|batti|بتی)")
    private val offRe = Regex("(?i)(\\boff\\b|band|bund|بند|آف|بجھا|bujha)")
    private val volRe = Regex("(?i)(volume|awaaz|awaz|آواز|والیوم)")
    private val upRe = Regex("(?i)(barha|zyada|ziyada|\\bup\\b|tez|بڑھا|زیادہ|اوپر|تیز)")
    private val downRe = Regex("(?i)(\\bkam\\b|\\bdown\\b|halki|کم|نیچے|ہلکی)")

    private fun tryFastDevice(raw: String): Boolean {
        val t = raw.trim()
        if (t.length > 60) return false
        if (torchRe.containsMatchIn(t) && !screenWords.containsMatchIn(t)) {
            val on = !offRe.containsMatchIn(t)
            if (torch(on)) reply(tr("Theek hai, torch ${if (on) "on" else "off"} kar rahi hoon.", "ٹھیک ہے، ٹارچ ${if (on) "آن" else "آف"} کر رہی ہوں۔"))
            else reply(tr("Is phone mein torch nahi chal saki.", "اس فون میں ٹارچ نہیں چل سکی۔"))
            return true
        }
        if (volRe.containsMatchIn(t) && (upRe.containsMatchIn(t) || downRe.containsMatchIn(t))) {
            val up = upRe.containsMatchIn(t) && !downRe.containsMatchIn(t)
            try {
                val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                repeat(3) {
                    am.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                }
                reply(tr("Theek hai, awaaz ${if (up) "barha" else "kam kar"} rahi hoon.", "ٹھیک ہے، آواز ${if (up) "بڑھا" else "کم کر"} رہی ہوں۔"))
            } catch (_: Exception) {
                addSystem("Awaaz badalne mein masla aaya.")
            }
            return true
        }
        return false
    }

    private val cWord = "(?:comment|commet|cmnt|کمنٹ|کومنٹ)"
    private val doWord = "(?:karo|kro|kar\\s*do|kardo|krdo|kar|کرو|کر\\s*دو|کردو|کریں|کر)"
    private val commentRe = Regex("(?i)$cWord\\s*(?:section|سیکشن)?\\s*(?:mein|me|main|میں)?\\s*(?:$cWord)?\\s*$doWord\\s+(.+)$", RegexOption.DOT_MATCHES_ALL)
    private val likeWordRe = Regex("(?i)(\\blike\\b|لائک|لایک)")
    private val likeOnlyRe = Regex("(?i)^(?:is\\s*ko\\s*|us\\s*ko\\s*|اس\\s*کو\\s*|اس\\s*پوسٹ\\s*کو\\s*|اس\\s*ویڈیو\\s*کو\\s*)?(?:like|لائک|لایک)\\s*(?:bhi\\s*|بھی\\s*)?$doWord$")

    private fun tryFastSocial(raw: String): Boolean {
        val t = raw.trim().trimEnd('.', '!', '?', '۔')
        val cm = commentRe.find(t)
        if (cm != null) {
            var text = cm.groupValues[1].trim().trim('"', '“', '”', '\'', '.', '۔')
            val tail = Regex("(?i)\\s*(?:aur|اور|and)\\s+(?:is\\s*ko\\s*|اس\\s*کو\\s*)?(?:like|لائک|لایک).*$").find(text)
            if (tail != null) text = text.substring(0, tail.range.first).trim()
            val like = tail != null || likeWordRe.containsMatchIn(t.substring(0, cm.range.first))
            if (text.isNotEmpty() && text.length <= 200) {
                startSocial(text, like, appFromText(t))
                return true
            }
        }
        if (t.length <= 40 && likeOnlyRe.containsMatchIn(t)) {
            startSocial(null, true)
            return true
        }
        return false
    }

    private fun startSocial(comment: String?, like: Boolean, appName: String? = null) {
        if (!HayatAccess.isOn()) {
            addSystem("Comment / like ke liye Setup page par HAYAT ki Accessibility on karein.")
            return
        }
        reply(tr("Theek hai, abhi kar rahi hoon.", "ٹھیک ہے، ابھی کر رہی ہوں۔"))
        val g = StringBuilder("You are inside a social app (Facebook, Instagram, YouTube, TikTok...) on the post or video that is currently open or most visible. ")
        if (like) g.append("First tap the Like button (thumbs-up or heart) once. ")
        if (comment != null) {
            g.append("Then open the comments (tap the Comment button/icon, or the 'Write a comment' / 'Add a comment' field), click the text input, type exactly this comment: \"")
                .append(comment).append("\" and then tap the Post/Send/arrow button. ")
        }
        g.append("Answer done when finished.")
        val goal = g.toString()
        val wait = if (appName != null && Actions.openApp(app, appName)) 3800L else if (leaveHayat()) 2000L else 600L
        // Pehle seedha (bina AI ke) button dhoond kar dabate hain. Na mile to AI wala screen-control chalta hai.
        scope.launch {
            delay(wait)
            dlog("SOCIAL seedha raasta: like=$like comment=${comment != null}")
            var ok = true
            if (like) {
                HayatAccess.clickLabel(listOf("like", "لائک", "لایک", "heart"))
                delay(900)
            }
            if (comment != null) {
                ok = HayatAccess.clickLabel(listOf("comment", "comments", "add a comment", "write a comment", "کمنٹ"))
                if (ok) {
                    delay(1500)
                    ok = HayatAccess.agentType(comment, null)
                }
                if (ok) {
                    delay(800)
                    ok = HayatAccess.clickLabel(listOf("post", "send", "post comment", "بھیجیں", "پوسٹ"))
                }
            }
            if (ok) {
                dlog("SOCIAL ho gaya")
                reply(tr("Ho gaya.", "ہو گیا۔"))
            } else {
                dlog("SOCIAL seedha raasta nahi chala, AI se koshish")
                startAgent(goal, null, 16, 500)
            }
        }
    }

    // ---------------------------------------------------------------- Scroll / Reels (bina AI ke, foran)

    @Volatile private var autoScrolling = false
    private var autoJob: kotlinx.coroutines.Job? = null

    private val scrollRe = Regex("(?i)(scrol|skrol|سکرول|سکلور|سکرل|اسکرول|اسکلور|سکرو|agli reel|next reel|اگلی ریل|اگلی ویڈیو|agli video)")
    private val stopScrollRe = Regex("(?i)^(?:hayat\\s*|حیات\\s*)?(?:ruk\\s*jao|ruko|ruk|stop|bas|bas\\s*karo|band\\s*karo|بس|بس\\s*کرو|رک\\s*جاؤ|رکو|رک|بند\\s*کرو)\\s*(?:yar|yaar|یار)?$")
    private val reelRe = Regex("(?i)(reel|reels|ریل|ریلز|shorts|شارٹ|tiktok|ٹک\\s*ٹاک|auto|lagatar|لگاتار|barabar|بار\\s*بار|instagram|insta|انسٹاگرام|facebook|فیس\\s*بک|youtube|یوٹیوب)")
    private val upWordRe = Regex("(?i)(\\bup\\b|upar|اوپر|pichl|پچھل|wapas|واپس|previous)")

    private fun appFromText(t: String): String? = when {
        Regex("(?i)instagram|insta|انسٹاگرام").containsMatchIn(t) -> "instagram"
        Regex("(?i)facebook|فیس\\s*بک").containsMatchIn(t) -> "facebook"
        Regex("(?i)youtube|یوٹیوب").containsMatchIn(t) -> "youtube"
        else -> null
    }

    private fun stopAutoScroll() {
        autoScrolling = false
        autoJob?.cancel()
        autoJob = null
    }

    private fun tryFastScroll(raw: String): Boolean {
        val t = raw.trim().trimEnd('.', '!', '?', '۔')
        if (autoScrolling && stopScrollRe.matches(t)) {
            stopAutoScroll()
            reply(tr("Theek hai, ruk gayi.", "ٹھیک ہے، رک گئی۔"))
            return true
        }
        if (t.length > 90 || !scrollRe.containsMatchIn(t)) return false
        if (!HayatAccess.isOn()) {
            addSystem("Scroll ke liye Setup page par HAYAT ki Accessibility on karein.")
            return true
        }
        val back = upWordRe.containsMatchIn(t)
        val continuous = reelRe.containsMatchIn(t) && !back
        val sec = Regex("(\\d{1,2})\\s*(?:sec|second|سیکنڈ)", RegexOption.IGNORE_CASE)
            .find(t)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(2, 60) ?: 8
        val appName = appFromText(t)
        var wait = 300L
        if (appName != null) {
            if (Actions.openApp(app, appName)) wait = 3000L
        } else if (leaveHayat()) wait = 1800L
        if (continuous) startAutoScroll(sec, wait)
        else {
            reply(tr("Theek hai.", "ٹھیک ہے۔"))
            scope.launch {
                delay(wait)
                HayatAccess.swipe(!back)
            }
        }
        return true
    }

    private fun startAutoScroll(sec: Int, firstDelay: Long) {
        stopAutoScroll()
        autoScrolling = true
        reply(
            tr(
                "Theek hai, har $sec second baad agli reel laga rahi hoon. Rokne ke liye \"ruk jao\" bolein ya logo dabayein.",
                "ٹھیک ہے، ہر $sec سیکنڈ بعد اگلی ریل لگا رہی ہوں۔ روکنے کے لیے \"رک جاؤ\" بولیں یا لوگو دبائیں۔"
            )
        )
        autoJob = scope.launch {
            delay(firstDelay + 2500)
            var n = 0
            while (autoScrolling && n < 500) {
                val pm = app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
                if (!pm.isInteractive) break
                HayatAccess.swipe(true)
                n++
                delay(sec * 1000L)
            }
            autoScrolling = false
        }
    }

    // ---------------------------------------------------------------- WhatsApp call (apni WhatsApp ki call, normal call nahi)

    private val waWordRe = Regex("(?i)(whatsapp|whats\\s*app|watsapp|watsap|whatsap|واٹس\\s*ایپ|واٹسایپ|وٹس\\s*ایپ|واٹس\\s*اپ|وٹسایپ|واٹسپ|وٹساپ)")
    private val waStop: Set<String> = callStop + setOf(
        "yaar", "yar", "bhai", "bhi", "video", "voice", "کر", "کرو", "ایپ", "اپ", "ہے", "jao", "جاؤ", "aur", "اور",
        "me", "mein", "main", "میں", "wali", "wala", "se"
    )

    private fun tryFastWaCall(raw: String): Boolean {
        val n = normalizeUrdu(raw.trim().trimEnd('.', '!', '?', '۔'))
        if (!waWordRe.containsMatchIn(n) || !callWord.containsMatchIn(n)) return false
        val video = Regex("(?i)(video|ویڈیو)").containsMatchIn(n)
        val rest = waWordRe.replace(n, " ")
        var number = ""
        val nm = numRe.find(rest)
        if (nm != null) {
            val d = nm.value.filter { it.isDigit() || it == '+' }
            if (d.count { it.isDigit() } >= 7) number = d
        }
        val name = if (number.isNotEmpty()) number else
            rest.split(" ").filter { it.isNotBlank() && it.lowercase() !in waStop && !it.any { ch -> ch.isDigit() } }
                .joinToString(" ").trim()
        if (name.isEmpty()) {
            addSystem("Kis ko WhatsApp par call karoon? Naam ya number bolein.")
            return true
        }
        if (name.split(" ").size > 4) return false
        reply(tr("Theek hai, $name ko WhatsApp par ${if (video) "video " else ""}call kar rahi hoon.",
            "ٹھیک ہے، $name کو واٹس ایپ پر کال کر رہی ہوں۔"))
        handleAction(JSONObject().put("type", "wa_call").put("name", name).put("number", number).put("video", video))
        return true
    }

    // ---------------------------------------------------------------- Rate / qeemat (professional report)

    private val imageRe1 = Regex(
        "^(?:hayat\\s*|حیات\\s*)?(?:ek\\s*)?(?:image|tasveer|photo|pic|picture|تصویر|فوٹو|امیج)\\s*(?:bana|banao|bana\\s*do|banado|generate|create|بناؤ|بنا\\s*دو|بنائیں)\\s*[:\\-]?\\s*(.*)$",
        RegexOption.IGNORE_CASE
    )
    private val imageRe2 = Regex(
        "^(.+?)\\s+(?:ki|ka|کی|کا)\\s+(?:image|tasveer|photo|pic|picture|تصویر)\\s+(?:bana|banao|bana\\s*do|banado|بناؤ|بنا\\s*دو)$",
        RegexOption.IGNORE_CASE
    )
    private val liveRe = Regex(
        "(?i)(\\bnews\\b|khabar|khabrein|خبر|weather|mausam|موسم|\\bscore\\b|petrol|dollar|ڈالر|پٹرول|bitcoin|latest|taaza|تازہ)"
    )

    // ---------------------------------------------------------------- Yaad rakhna (bina AI ke, foran, muft)

    private val rememberRe = Regex(
        "(?i)^(?:hayat\\s*[,:]?\\s*|حیات\\s*[،:]?\\s*)?(?:yaad\\s*rakho|yaad\\s*rakhna|ياد\\s*رکھو|یاد\\s*رکھنا|remember)\\s*(?:ke|کہ|that)?\\s*(.+)$"
    )
    private val recallRe = Regex(
        "(?i)^(?:mujhe|mera|hayat|میرے|مجھے|حیات)?\\s*(?:bare\\s*mein\\s*)?(?:kya\\s*yaad|tumhe\\s*kya\\s*yaad|کیا\\s*یاد|what\\s*do\\s*you\\s*remember)"
    )

    private fun tryFastRemember(raw: String): Boolean {
        val t = raw.trim().trimEnd('.', '!', '?', '۔')
        if (recallRe.containsMatchIn(t) && t.length <= 60) {
            val mem = Store.memories(app) + Memory.likes(app) + Memory.dislikes(app) + Memory.facts(app)
            if (mem.isEmpty()) {
                reply(tr("Abhi tak aap ne mujhe kuch yaad rakhne ko nahi kaha.", "ابھی تک آپ نے مجھے کچھ یاد رکھنے کو نہیں کہا۔"))
            } else {
                val lines = mem.takeLast(12).joinToString("\n") { "• $it" }
                reply(tr("Yeh yaad hai:\n$lines", "یہ یاد ہے:\n$lines"))
            }
            return true
        }
        val m = rememberRe.find(t) ?: return false
        val note = m.groupValues[1].trim().trim('"', '\u201c', '\u201d', '\'').ifBlank { return false }
        if (note.length > 200) return false
        Store.addMemory(app, note)
        dlog("REMEMBER (seedha): " + note.take(60))
        reply(tr("Theek hai, yaad rakh liya: \"$note\"", "ٹھیک ہے، یاد رکھ لیا: \"$note\""))
        return true
    }

    // ---------------------------------------------------------------- Emergency (bina AI ke, foran, sabse pehle)

    private val emergencyRe = Regex(
        "(?i)^(?:hayat\\s*[,:]?\\s*|حیات\\s*[،:]?\\s*)?(?:emergency|ایمرجنسی|\\bsos\\b|ایس\\s*او\\s*ایس|madad\\s*karo|مدد\\s*کرو|bachao|بچاؤ)\\s*(?:yaar|yar|please|پلیز)?\\s*$"
    )

    @Suppress("MissingPermission")
    private fun lastLocation(): android.location.Location? {
        if (!hasLocationPerm()) return null
        return try {
            val lm = app.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
            lm.getProviders(true)
                .mapNotNull { lm.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
        } catch (_: Exception) {
            null
        }
    }

    private fun tryFastEmergency(raw: String): Boolean {
        val t = raw.trim().trimEnd('.', '!', '?', '۔')
        if (!emergencyRe.matches(t)) return false
        val num = Store.emergencyContact(app)
        if (num.isBlank()) {
            addSystem("🆘 Emergency number abhi set nahi hai. Setup > Emergency mein apne bharosemand ka number save karein.")
            return true
        }
        dlog("EMERGENCY trigger")
        val loc = lastLocation()
        val mapsLine = if (loc != null)
            "Meri location: https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
        else "(Location abhi nahi mili — phone ki location on karein)"
        val msg = "🆘 EMERGENCY! Mujhe abhi madad chahiye. $mapsLine"
        val digits = Actions.normalizeNumber(num)
        val smsOk = Actions.sendSms(app, digits, msg)
        Actions.whatsapp(app, digits, msg)
        reply(
            if (smsOk)
                tr("Emergency paigham $num ko SMS aur WhatsApp se bhej diya, location ke sath.",
                    "ایمرجنسی پیغام $num کو SMS اور WhatsApp سے بھیج دیا، لوکیشن کے ساتھ۔")
            else
                tr("WhatsApp khol diya hai $num ke liye — Send dabayein. SMS nahi bheja ja saka, Setup > Emergency mein SMS permission on karein.",
                    "WhatsApp کھول دیا ہے $num کے لیے — Send دبائیں۔ SMS نہیں بھیجا جا سکا، Setup > Emergency میں SMS permission آن کریں۔")
        )
        return true
    }

    // ---------------------------------------------------------------- Link dhoondna (bina AI ke, asli link)

    private val linkRe = Regex(
        "(?i)(\\blink\\b|لنک|لینک|website|ویب\\s*سائٹ|سائٹ|url|apk|ایپک|download\\s+kar|ڈاؤن\\s*لوڈ)"
    )
    private val wantRe = Regex(
        "(?i)(de\\b|دے|دو\\b|دیں|bhej|بھیج|chahiye|چاہیے|mango|مانگو|batao|بتاؤ|do\\b)"
    )

    private fun tryFastLink(raw: String): Boolean {
        val t = raw.trim().trimEnd('.', '!', '?', '۔')
        if (t.length > 240 || !linkRe.containsMatchIn(t)) return false
        val endsLink = Regex("(?i)(link|لنک|لینک|url|website|ویب\\s*سائٹ)\\s*(?:de|do|dein|دو|دیں|دے)?\\s*$").containsMatchIn(t)
        if (!wantRe.containsMatchIn(t) && !endsLink) return false
        if (!Offline.online(app)) { addSystem("Link dhoondne ke liye internet chahiye."); return true }
        var q = normalizeUrdu(t)
            .replace(Regex("(?i)\\b(hayat|yaar|yar|bhai|ji|mujhe|mujha|hume|hamein|ka|ke|ki|ko|link|لنک|لینک|website|ویب\\s*سائٹ|سائٹ|de\\s*do|دے\\s*دو|do\\b|دو\\b|bhej\\s*do|بھیج\\s*دو|chahiye|چاہیے|batao|بتاؤ|url)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim()
        // Lambi wazahat ("jis mein ... dekhi jati hain") hata kar sirf naam rakho
        q = q.split(Regex("(?i)\\s(?:jis|jo|jisme|jismein|جس|جو|جسمیں)\\s"))[0].trim().trimEnd('.', '،')
            .replace(Regex("(?i)\\s(?:ka|ki|ke|کا|کی|کے)$"), "").trim()
        if (Regex("(?i)(\\bapp\\b|ایپ|اپ|apk)").containsMatchIn(t)) q += " app download official"
        if (q.length < 2) {
            addSystem("Kis cheez ka link chahiye? Naam bolein.")
            return true
        }
        dlog("LINK dhoond rahi: " + q)
        busy = true
        scope.launch {
            val res = withContext(Dispatchers.IO) { AiClient.webLinks(q, 3) }
            busy = false
            if (res.isEmpty()) {
                dlog("LINK nahi mila")
                reply(tr("Mujhe '$q' ka koi link nahi mila. Thora alag naam se try karein.",
                    "مجھے '$q' کا کوئی لنک نہیں ملا۔ تھوڑا مختلف نام سے کوشش کریں۔"))
            } else {
                dlog("LINK mil gaya: " + res.size)
                val lines = res.joinToString("\n") { (title, url) -> "• $title\n$url" }
                val shown = gendered(tr("Yeh raha:\n$lines", "یہ رہا:\n$lines"))
                messages.add(Msg("assistant", shown))
                persist()
                caption = shown
                stopSpeech()
                speakChunk(tr("Yeh raha, link neeche likha hai, dabane se khul jayega.", "یہ رہا، لنک نیچے لکھا ہے، دبانے سے کھل جائے گا۔"))
            }
        }
        return true
    }

    private val priceRe = Regex(
        "(?i)(\\brate\\b|\\bprice\\b|qeemat|qimat|keemat|kimat|kitne\\s+ka|kitni\\s+ki|kitna\\s+hai|bhav\\b|bhao\\b|ریٹ|قیمت|کتنے\\s+کا|کتنی\\s+کی|بھاؤ|کتنا\\s+ہے)"
    )

    private fun startPrice(q: String, live: Boolean = false) {
        val myGen = gen
        busy = true
        lastReport = ""
        val progIdx = messages.size
        messages.add(Msg("system", if (live) "🌐 Taaza maloomat dhoond rahi hoon…" else "💰 Rate dhoond rahi hoon…"))
        dlog((if (live) "LIVE info: " else "PRICE report: ") + q.take(80))
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                if (live) AiClient.research(app, "Latest verified information, with dates, about: $q") else AiClient.priceResearch(app, q)
            }
            if (gen != myGen) return@launch
            busy = false
            when (res) {
                is AiClient.Result.Ok -> {
                    if (progIdx < messages.size) messages[progIdx] = Msg("system", if (live) "✅ Maloomat tayar" else "✅ Rate report tayar")
                    showReport(res.text)
                }
                is AiClient.Result.Err -> {
                    if (progIdx < messages.size) messages[progIdx] = Msg("system", "❌ Rate nahi mil saka")
                    addSystem(if (res.msg.isNotBlank()) res.msg else "Rate nahi mil saka. Dobara try karein.")
                }
            }
        }
    }

    /** "+" se lagayi hui photo ko Home chat mein hi edit kar ke tasveer wala bubble dikhata hai. */
    private fun runInlineEdit(instruction: String, refBytes: ByteArray) {
        val myGen = gen
        busy = true
        val idx = messages.size
        messages.add(Msg("system", "🖌 Photo par kaam ho raha hai…"))
        dlog("INLINE photo edit: " + instruction.take(60))
        scope.launch {
            val out = withContext(Dispatchers.IO) {
                ImageGen.generate(app, instruction.ifBlank { "enhance this photo, high quality" }, "9:16", refBytes) { s ->
                    main.post { if (idx < messages.size) messages[idx] = Msg("system", "🖌 " + s) }
                }
            }
            if (gen != myGen) return@launch
            busy = false
            if (out.bytes != null) {
                val small = try {
                    val o = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
                    android.graphics.BitmapFactory.decodeByteArray(out.bytes, 0, out.bytes.size, o)
                } catch (_: Exception) { null }
                ImageGen.saveToGallery(app, out.bytes, out.mime)
                if (idx < messages.size) messages[idx] = Msg("assistant", "✅ Ho gayi, gallery (Pictures/HAYAT) mein save ho gayi.", small)
                else messages.add(Msg("assistant", "✅ Ho gayi, gallery mein save ho gayi.", small))
            } else {
                if (idx < messages.size) messages[idx] = Msg("system", "❌ " + out.msg.ifBlank { "Photo edit nahi ho saki." })
            }
        }
    }

    // ---------------------------------------------------------------- Home chat mein hi image banana

    /** Banayi hui images (poori quality) save / share / edit ke liye. Sirf aakhri 4. */
    val genImages = LinkedHashMap<Long, Pair<ByteArray, String>>()
    var lastGenPrompt = ""
    @Volatile private var imgBusy = false

    private fun decodeSmall(b: ByteArray, maxSide: Int): android.graphics.Bitmap? = try {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / sample > maxSide) sample *= 2
        android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (_: Throwable) { null }

    /** Prompt se image: size / quality / style wohi jo chat ke neeche chips mein chuni hon. */
    fun runInlineGen(prompt: String) {
        if (imgBusy) { addSystem("Pehli image abhi ban rahi hai, thora sa intezar."); return }
        val st = ImageGen.Studio
        val asp = st.aspect
        val q = st.quality
        val full = prompt + (st.styleText().let { if (it.isNotEmpty()) ", $it" else "" })
        lastGenPrompt = prompt
        imgBusy = true
        busy = true
        val idx = messages.size
        messages.add(Msg("system", "🎨 Image ban rahi hai… (kabhi 1-2 minute lagte hain)"))
        dlog("INLINE image: " + prompt.take(60) + " [" + asp + ", " + q + "]")
        scope.launch {
            val out0 = withContext(Dispatchers.IO) {
                ImageGen.generate(app, full, asp, null) { s -> main.post { if (idx < messages.size && messages[idx].role == "system") messages[idx] = Msg("system", "🎨 $s") } }
            }
            var out = out0
            val b0 = out0.bytes
            if (b0 != null && q != "auto") {
                main.post { if (idx < messages.size && messages[idx].role == "system") messages[idx] = Msg("system", "🎨 Bara (" + (if (q == "4k") "4K" else "Full HD") + ") kar rahi hoon…") }
                val up = withContext(Dispatchers.IO) { ImageGen.upscale(b0, if (q == "4k") 3840 else 1920) }
                out = ImageGen.Out(up, "image/jpeg", out0.msg, out0.via)
            }
            imgBusy = false
            busy = false
            val bytes = out.bytes
            if (bytes != null) {
                val id = System.nanoTime()
                genImages[id] = bytes to out.mime
                while (genImages.size > 4) genImages.remove(genImages.keys.first())
                val small = withContext(Dispatchers.IO) {
                    ImageGen.saveToGallery(app, bytes, out.mime)
                    decodeSmall(bytes, 1100)
                }
                val m = Msg("assistant", "✅ Tayar (" + out.via + ") • gallery (Pictures/HAYAT) mein save", small, id, prompt)
                if (idx < messages.size && messages[idx].role == "system") messages[idx] = m else messages.add(m)
                setEmotion(Mood.HAPPY, 3000)
            } else {
                val m = Msg("system", "❌ " + out.msg.ifBlank { "Image nahi ban saki. Dobara try karein." })
                if (idx < messages.size && messages[idx].role == "system") messages[idx] = m else messages.add(m)
            }
        }
    }

    /** Chips se: size / quality badal kar usi prompt se dobara. */
    fun regen(aspect: String? = null, quality: String? = null, style: String? = null) {
        val st = ImageGen.Studio
        if (aspect != null) st.aspect = aspect
        if (quality != null) st.quality = quality
        if (style != null) st.style = if (st.style == style) "" else style
        if (lastGenPrompt.isBlank()) { addSystem("Pehle image banwayein: image banao: ..."); return }
        runInlineGen(lastGenPrompt)
    }

    /** Banayi hui image ko hi edit karna: agla jumla (kya badalna hai) us par chalta hai. */
    fun editGenerated(id: Long) {
        val e = genImages[id] ?: run { addSystem("Yeh image ab edit ke liye mojood nahi, nayi banwayein."); return }
        pendingAttach = ImageGen.shrink(e.first, 1280)
        addSystem("🖌 Image edit ke liye tayar — ab likhein kya badalna hai (jaise: \"background beach kar do\").")
    }

    private val tweakWordRe = Regex("(?i)(4k|full\\s*hd|\\bhd\\b|normal|square|khara|chora|portrait|landscape|wide|dobara|dubara|phir\\s*se|ek\\s*aur|another|anime|realistic|3d|cinematic|logo|poster|pixel|style|ٹی\\s*کے|اسکوائر|دوبارہ)")
    private val tweakCtxRe = Regex("(?i)(isko|is\\s*ko|image|photo|tasveer|size|quality|bana\\s*do|banao|karo|kar\\s*do|کرو|بناؤ|اسے)")

    /** "isko 4k karo", "square kar do", "dobara banao", "anime style mein" — pichli image par. */
    private fun tryImageTweak(t: String): Boolean {
        if (lastGenPrompt.isBlank() || t.length > 50) return false
        if (!tweakWordRe.containsMatchIn(t) || !tweakCtxRe.containsMatchIn(t)) return false
        val l = t.lowercase()
        val st = ImageGen.Studio
        var changed = false
        when {
            l.contains("4k") -> { st.quality = "4k"; changed = true }
            Regex("full\\s*hd|\\bhd\\b").containsMatchIn(l) -> { st.quality = "fhd"; changed = true }
            l.contains("normal") -> { st.quality = "auto"; changed = true }
        }
        when {
            l.contains("square") || l.contains("اسکوائر") -> { st.aspect = "1:1"; changed = true }
            l.contains("khara") || l.contains("portrait") -> { st.aspect = "9:16"; changed = true }
            l.contains("chora") || l.contains("landscape") || l.contains("wide") -> { st.aspect = "16:9"; changed = true }
        }
        for ((k, v) in listOf("anime" to "Anime", "realistic" to "Realistic", "3d" to "3D", "cinematic" to "Cinematic", "logo" to "Logo", "poster" to "Poster", "pixel" to "Pixel")) {
            if (l.contains(k)) { st.style = v; changed = true }
        }
        val again = Regex("dobara|dubara|phir\\s*se|ek\\s*aur|another|دوبارہ").containsMatchIn(l)
        if (!changed && !again) return false
        if (!Offline.online(app)) { addSystem("Image ke liye internet chahiye."); return true }
        reply(tr("Theek hai, abhi dobara bana rahi hoon.", "ٹھیک ہے، ابھی دوبارہ بنا رہی ہوں۔"))
        runInlineGen(lastGenPrompt)
        return true
    }

    /** Camera se li hui tasveer par sawal ka jawab deta hai, tasveer chat mein dikha kar. */
    private fun runCameraAsk(question: String, bmp: android.graphics.Bitmap) {
        val myGen = gen
        busy = true
        val idx = messages.size
        val small = try {
            val sc = 480f / maxOf(bmp.width, bmp.height)
            if (sc < 1f) android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * sc).toInt(), (bmp.height * sc).toInt(), true) else bmp
        } catch (_: Exception) { bmp }
        messages.add(Msg("assistant", "👀 Dekh rahi hoon…", small))
        dlog("CAMERA ask: " + question.take(60))
        scope.launch {
            val q = question.ifBlank { "Yeh kya hai? Bataiye." }
            val ans = withContext(Dispatchers.IO) { AiClient.vision(app, bmp, q, Store.female(app), camera = true) }
            if (gen != myGen) return@launch
            busy = false
            val text = ans ?: tr("Abhi dekh nahi paa rahi, dobara koshish karein.", "ابھی دیکھ نہیں پا رہی، دوبارہ کوشش کریں۔")
            if (idx < messages.size) messages[idx] = Msg("assistant", text, small) else messages.add(Msg("assistant", text, small))
            showEmotionFor(text)
            stopSpeech()
            speakChunk(text)
        }
    }

    private fun tryFast(raw: String): Boolean {
        val r = tryFastInner(raw)
        if (r) dlog("seedha kaam (bina AI) chala")
        return r
    }

    private fun tryFastInner(raw0: String): Boolean {
        // Urdu script mein aayi awaaz ko bhi Roman commands jaisa samajhne ke liye, sab se pehle
        val raw = normalizeUrdu(raw0)
        if (tryFastEmergency(raw)) return true
        if (tryFastRemember(raw)) return true
        if (tryFastLink(raw)) return true
        if (tryFastWaCall(raw)) return true
        if (tryFastScroll(raw)) return true
        if (tryFastCall(raw)) return true
        if (tryFastDevice(raw)) return true
        if (tryFastSocial(raw)) return true
        val t = raw.trim().trimEnd('.', '!', '?', '۔').replace(fillers, "").trim()
        val yt = fastYt1.find(t) ?: fastYt2.find(t)
        if (yt != null) {
            val q = yt.groupValues[1].trim()
            if (q.isNotEmpty()) {
                reply(tr("Theek hai, abhi chala rahi hoon.", "ٹھیک ہے، ابھی چلا رہی ہوں۔"))
                handleAction(JSONObject().put("type", "youtube").put("query", q))
                return true
            }
        }
        val c = fastCall1.find(t) ?: fastCall2.find(t)
        if (c != null) {
            val name = c.groupValues[1].trim()
            if (name.isNotEmpty() && name.split(" ").size <= 4) {
                reply(tr("Theek hai, $name ko call kar rahi hoon.", "ٹھیک ہے، $name کو کال کر رہی ہوں۔"))
                handleAction(JSONObject().put("type", "call").put("name", name))
                return true
            }
        }
        val tn = normalizeUrdu(t.replace("جاؤ", " ").replace("جاو", " "))
            .replace(Regex("(?i)\\b(?:hayat|yaar|yar|bhai|ji|par|pe|hello|hallo|helo|hi|hey|suno|oye|please|plz)\\b"), " ").replace(Regex("\\s+"), " ").trim()
        val op = fastOpen1.find(tn) ?: fastOpen2.find(tn) ?: fastOpen3.find(tn)
        if (op != null) {
            val name = op.groupValues[1].trim().split(" ").distinct().joinToString(" ")
            if (name.isNotEmpty() && name.split(" ").size <= 3) {
                reply(tr("Theek hai, $name khol rahi hoon.", "ٹھیک ہے، $name کھول رہی ہوں۔"))
                handleAction(JSONObject().put("type", "open_app").put("name", name))
                return true
            }
        }
        if (fastBack.matches(t)) {
            handleAction(JSONObject().put("type", "back"))
            return true
        }
        if (fastHome.matches(t)) {
            handleAction(JSONObject().put("type", "home"))
            return true
        }
        if (fastLock.matches(t)) {
            reply(tr("Theek hai, phone lock kar rahi hoon.", "ٹھیک ہے، فون لاک کر رہی ہوں۔"))
            handleAction(JSONObject().put("type", "lock"))
            return true
        }
        return false
    }

    // ---------------------------------------------------------------- Screen control (agent)

    /**
     * Screen ko numbered list ki shakal mein parh kar AI se agla qadam poochti hai aur tap / type / scroll karti hai.
     * Aap logo ya bubble dabayein to ruk jati hai.
     */
    private fun startAgent(goal: String, openName: String?, maxSteps: Int, firstDelay: Long) {
        if (!HayatAccess.isOn()) {
            addSystem("Dusri apps chalane ke liye Setup page par HAYAT ki Accessibility on karein.")
            return
        }
        if (agentRunning) {
            addSystem("Pehla kaam abhi chal raha hai. Rokne ke liye logo dabayein.")
            return
        }
        agentRunning = true
        val myGen = gen
        busy = true
        val progIdx = messages.size
        messages.add(Msg("system", "🤖 Kaam shuru…"))
        val userLang = if (Store.urduScript(app)) "Urdu (Urdu script)" else "Roman Urdu"
        scope.launch {
            try {
                if (openName != null) {
                    Actions.openApp(app, openName)
                    delay(firstDelay)
                } else delay(firstDelay)
                val log = ArrayList<String>()
                var lastScreen = ""
                var finished = false
                for (step in 1..maxSteps) {
                    if (gen != myGen) break
                    val snap = HayatAccess.agentSnapshot()
                    if (snap == null) {
                        delay(900)
                        continue
                    }
                    val note = if (snap.text == lastScreen) "(screen did not change after the last action)\n" else ""
                    lastScreen = snap.text
                    val res = withContext(Dispatchers.IO) {
                        AiClient.agentStep(app, goal, snap.pkg, note + snap.text, log.takeLast(6).joinToString("\n"), userLang)
                    }
                    if (gen != myGen) break
                    if (res is AiClient.Result.Err) {
                        addSystem(res.msg.ifBlank { "AI se jawab nahi mila." })
                        finished = true
                        break
                    }
                    val raw = (res as AiClient.Result.Ok).text
                    val m = Regex("\\{[\\s\\S]*\\}").find(raw)
                    val j = try { JSONObject(m?.value ?: "") } catch (_: Exception) { null }
                    if (j == null) {
                        log.add("step $step: invalid answer")
                        continue
                    }
                    val act = j.optString("do")
                    when (act) {
                        "click" -> {
                            val ok = HayatAccess.agentClick(j.optInt("id", -1))
                            log.add("step $step: click #${j.optInt("id", -1)} " + if (ok) "ok" else "failed")
                        }
                        "type" -> {
                            val ok = HayatAccess.agentType(j.optString("text"), if (j.has("id")) j.optInt("id") else null)
                            log.add("step $step: type " + if (ok) "ok" else "failed (click the input field first)")
                        }
                        "scroll" -> {
                            HayatAccess.agentScroll(j.optString("dir") != "up")
                            log.add("step $step: scroll ${j.optString("dir")}")
                        }
                        "back" -> { HayatAccess.back(); log.add("step $step: back") }
                        "home" -> { HayatAccess.home(); log.add("step $step: home") }
                        "wait" -> log.add("step $step: wait")
                        "done" -> {
                            if (progIdx < messages.size) messages[progIdx] = Msg("system", "✅ Kaam mukammal")
                            val say = j.optString("say").ifBlank { tr("Ho gaya.", "ہو گیا۔") }
                            reply(say)
                            finished = true
                        }
                        "fail" -> {
                            if (progIdx < messages.size) messages[progIdx] = Msg("system", "❌ Kaam nahi ho saka")
                            val say = j.optString("say").ifBlank { tr("Yeh kaam nahi ho saka.", "یہ کام نہیں ہو سکا۔") }
                            reply(say)
                            finished = true
                        }
                        else -> log.add("step $step: unknown action")
                    }
                    if (finished) break
                    if (progIdx < messages.size) messages[progIdx] = Msg("system", "🤖 Qadam $step/$maxSteps: $act")
                    delay(900)
                }
                if (!finished && gen == myGen) {
                    if (progIdx < messages.size) messages[progIdx] = Msg("system", "⏹ Kaam adhoora ruk gaya")
                    addSystem("Kaam poora nahi ho saka. Dobara koshish karein ya aur saaf batayein.")
                    reply(tr("Yeh kaam poora nahi ho saka, dobara bolein.", "یہ کام پورا نہیں ہو سکا، دوبارہ بولیں۔"))
                }
            } finally {
                agentRunning = false
                if (gen == myGen) busy = false
            }
        }
    }

    private fun confirmOrRun(question: String, run: () -> Unit) {
        if (uiVisible) pending = PendingAction(question, run) else run()
    }

    private fun handleAction(a: JSONObject) {
        val type = a.optString("type")
        val needsLaunch = type == "youtube" || type == "open_app" || type == "whatsapp" || type == "call" || type == "wa_call" ||
            type == "web_search" || type == "agent" || type == "share_screenshot" || type == "share_number"
        if (needsLaunch && !uiVisible && !Settings.canDrawOverlays(app)) {
            addSystem("Background se app kholne ke liye Control page par 'Display over other apps' permission on karein.")
            return
        }
        when (type) {
            "youtube" -> playYoutube(a.optString("query"))
            "open_app" -> {
                val n = a.optString("name")
                if (!Actions.openApp(app, n)) addSystem("App nahi mila: $n")
            }
            "whatsapp" -> {
                val text = a.optString("text")
                val biz = a.optBoolean("business")
                if (text.isBlank()) addSystem("Message mein kya likhoon? Bata dein.")
                else resolveTarget(a) { number, label -> sendWhatsApp(number, label, text, biz) }
            }
            "share_number" -> {
                val about = a.optString("about").trim()
                val to = a.optString("to").trim()
                val biz = a.optBoolean("business")
                if (about.isEmpty() || to.isEmpty()) {
                    addSystem("Kis ka number kis ko bhejna hai? Dono naam bolein.")
                } else {
                    resolveTarget(JSONObject().put("name", about)) { aNum, aName ->
                        resolveTarget(JSONObject().put("name", to)) { tNum, tName ->
                            sendWhatsApp(tNum, tName, aName + ": +" + Actions.normalizeNumber(aNum), biz)
                        }
                    }
                }
            }
            "web_search" -> {
                val q = a.optString("query")
                if (q.isBlank() || !Actions.webSearch(app, q, a.optBoolean("images"))) addSystem("Search nahi khul saki.")
            }
            "agent" -> {
                val goal = a.optString("goal")
                val an = a.optString("app").ifBlank { null }
                if (goal.isBlank()) addSystem("Kaam samajh nahi aaya. Dobara batayein.")
                else startAgent(goal, an, 14, if (an == null && leaveHayat()) 2000L else 2500L)
            }
            "flashlight" -> {
                if (!torch(a.optBoolean("on", true))) addSystem("Is phone mein torch nahi chal saki.")
            }
            "share_screenshot" -> {
                val to = a.optString("to").trim()
                val perm = if (android.os.Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
                else Manifest.permission.READ_EXTERNAL_STORAGE
                val uri = if (hasPerm(perm)) Actions.latestScreenshot(app) else null
                if (!hasPerm(perm)) addSystem("Screenshot bhejne ke liye Setup page par Photos permission on karein.")
                else if (uri == null) addSystem("Koi screenshot nahi mila.")
                else if (to.isEmpty()) addSystem("Kis ko bhejna hai? Naam bolein.")
                else if (!Actions.shareImageToWhatsApp(app, uri, a.optBoolean("business"))) addSystem("WhatsApp nahi khul saka.")
                else if (!HayatAccess.isOn()) addSystem("Contact chun kar Send aap dabayein (Accessibility on ho to main kar dungi).")
                else startAgent(
                    "WhatsApp is showing the share screen for an image. Find the contact named '$to' (use the search icon and type the name if needed, names may be written in Urdu or English), tap that contact, then tap the Send button. Answer done after it is sent.",
                    null, 12, 2500
                )
            }
            "call" -> resolveTarget(a) { number, label -> callNumber(number, label) }
            "wa_call" -> {
                val video = a.optBoolean("video")
                resolveTarget(a) { number, label ->
                    Store.setLastCall(app, number)
                    dlog("WA call: " + label)
                    when (Actions.whatsappCall(app, number, video)) {
                        0 -> {}
                        1 -> addSystem("WhatsApp call ke liye Setup page par Contacts permission on karein.")
                        else -> {
                            // Contacts mein WhatsApp ki call wali row nahi mili: chat khol kar call ka icon dabate hain
                            if (Actions.openWhatsAppChat(app, Actions.normalizeNumber(number))) {
                                startAgent(
                                    "In this open WhatsApp chat tap the " + (if (video) "video call" else "voice call") +
                                        " icon (top bar). If a confirmation appears tap Call. Answer done when the call screen appears.",
                                    null, 8, 3500
                                )
                            } else addSystem("WhatsApp nahi khul saka.")
                        }
                    }
                }
            }
            "lock" -> {
                if (!HayatAccess.isOn()) addSystem("Phone lock karne ke liye Control page par Accessibility on karein.")
                else if (!HayatAccess.lock()) addSystem("Is phone par lock nahi ho saka (Android 9 ya naya chahiye).")
            }
            "back" -> if (!HayatAccess.back()) addSystem("Back ke liye Accessibility on karein (Control page).")
            "home" -> if (!HayatAccess.home()) addSystem("Home ke liye Accessibility on karein (Control page).")
            "remember" -> {
                val note = a.optString("note")
                if (note.isNotBlank()) {
                    pending = PendingAction("Yeh yaad rakhoon?\n\"$note\"") { Store.addMemory(app, note) }
                    if (!uiVisible) {
                        if (Settings.canDrawOverlays(app)) {
                            try {
                                app.startActivity(
                                    Intent(app, MainActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                )
                            } catch (_: Exception) {}
                        } else {
                            addSystem("Yaad rakhne ke liye HAYAT app kholein aur 'Haan' dabayein.")
                        }
                    }
                }
            }
        }
    }
}
