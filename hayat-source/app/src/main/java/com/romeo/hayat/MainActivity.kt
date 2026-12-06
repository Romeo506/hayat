package com.romeo.hayat

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val Cyan = Color(0xFF00E5FF)
private val Violet = Color(0xFF7C4DFF)
private val Pink = Color(0xFFFF6BB5)
private val Muted = Color(0xFFA9B4D6)
private val LocalGreen = Color(0xFF69F0AE)

private const val K_APP_LOCK = "app_lock"
private const val LOCK_GRACE_MS = 30_000L
private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

data class Msg(val role: String, val text: String, val image: Bitmap? = null)

private val checkIns = listOf(
    "Kya haal hai? Aaj din kaisa guzra? Kuch khaya piya?",
    "Bohat der se khamoshi hai. Sab theek hai na? Mujh se baat kar lein.",
    "Thora pani pee lein aur aankhon ko aaram dein. Neend poori ho rahi hai na?",
    "Main yahin hoon. Koi kaam ho ya bas gup shup, bata dein."
)

/** Frosted-glass look: translucent fill with a thin light border. */
private fun Modifier.glass(shape: Shape = RoundedCornerShape(20.dp), alpha: Float = 0.07f): Modifier =
    this.clip(shape).background(Color.White.copy(alpha = alpha)).border(1.dp, Color.White.copy(alpha = 0.14f), shape)

class MainActivity : FragmentActivity() {
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    // App lock: when on, the app asks for fingerprint / phone PIN on start and after 30 s in the background.
    private var unlocked by mutableStateOf(true)
    private var lastStop = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Move any keys saved as plain text by older versions into encrypted storage.
        SecureStore.migrate(applicationContext)
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.language = Locale("en", "IN")
                tts?.setPitch(1.15f)
            }
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Violet, background = Color(0xFF05060F), surface = Color(0xFF12122A))) {
                if (unlocked) {
                    HayatScreen(speak = { text ->
                        if (Brain.isLocal(applicationContext)) {
                            // Private Local Mode: only the phone's own voice, nothing is sent to ElevenLabs.
                            Voice.stop()
                            Voice.status = "Private Local Mode: sirf phone ki apni awaaz use ho rahi hai (cloud ko kuch nahi bheja)."
                            val t = text.take(1500)
                            Voice.markFallbackSpeaking(t)
                            if (ttsReady) tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "hayat")
                        } else {
                            // ElevenLabs girl/boy voice; the phone's own TTS is only a fallback.
                            Voice.speak(applicationContext, text) { t ->
                                Voice.markFallbackSpeaking(t)
                                if (ttsReady) tts?.speak(t.take(1500), TextToSpeech.QUEUE_FLUSH, null, "hayat")
                            }
                        }
                    })
                } else {
                    LockScreen(onUnlock = { authenticate() })
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (Brain.get(applicationContext, K_APP_LOCK) == "1") {
            if (lastStop == 0L || System.currentTimeMillis() - lastStop > LOCK_GRACE_MS) unlocked = false
            if (!unlocked) authenticate()
        } else {
            unlocked = true
        }
    }

    override fun onStop() {
        lastStop = System.currentTimeMillis()
        super.onStop()
    }

    private fun authenticate() {
        val can = BiometricManager.from(this).canAuthenticate(AUTHENTICATORS)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            // The phone has no screen lock / fingerprint set up, so there is nothing to check against.
            unlocked = true
            return
        }
        val prompt = BiometricPrompt(
            this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    // Stay locked; the Unlock button asks again.
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("HAYAT unlock")
            .setSubtitle("Fingerprint ya phone ka PIN / pattern")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }

    override fun onDestroy() {
        Voice.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xFF05060F)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("HAYAT", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = 6.sp)
            Spacer(Modifier.height(8.dp))
            Text("Locked hai. Fingerprint ya phone PIN se kholein.", color = Muted, fontSize = 14.sp)
            Spacer(Modifier.height(20.dp))
            Button(onClick = onUnlock) { Text("Unlock") }
        }
    }
}

@Composable
private fun SecretInput(label: String, value: String, onValueChange: (String) -> Unit) {
    Column {
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            placeholder = { Text("API key") },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Violet,
                unfocusedBorderColor = Muted.copy(alpha = 0.45f)
            )
        )
    }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier.glass(RoundedCornerShape(50), 0.09f).clickable { onClick() }.padding(horizontal = 14.dp, vertical = 8.dp)
    ) { Text(label, color = Color.White, fontSize = 13.sp) }
}

@Composable
fun HayatScreen(speak: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val messages = remember { mutableStateListOf(Msg("assistant", "Salam! Main HAYAT hoon. Boliye ya likhiye, main madad ke liye hazir hoon. 'help' likhein to saari commands dikhaungi.")) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var lastActive by remember { mutableStateOf(System.currentTimeMillis()) }
    var checkInIndex by remember { mutableStateOf(0) }
    var listening by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var happy by remember { mutableStateOf(false) }
    var happyCount by remember { mutableStateOf(0) }
    // true = Private Local Mode (nothing goes to the cloud), false = Online AI Mode.
    var localMode by remember { mutableStateOf(Brain.isLocal(ctx)) }

    // Keep the orb in sync with whether HAYAT is really speaking.
    LaunchedEffect(Unit) { while (true) { speaking = Voice.isSpeaking; delay(150) } }
    LaunchedEffect(happyCount) { if (happyCount > 0) { happy = true; delay(2500); happy = false } }

    val orbState = when {
        busy -> OrbState.THINKING
        listening -> OrbState.LISTENING
        speaking -> OrbState.SPEAKING
        happy -> OrbState.HAPPY
        else -> OrbState.IDLE
    }
    val stateLabel = when (orbState) {
        OrbState.IDLE -> "tayyar"
        OrbState.LISTENING -> "sun rahi hoon..."
        OrbState.THINKING -> "soch rahi hoon..."
        OrbState.SPEAKING -> "bol rahi hoon..."
        OrbState.HAPPY -> "khush!"
    }

    // Friend mode: if the app is open and nothing happens for 5 minutes, HAYAT checks in.
    LaunchedEffect(lastActive) {
        delay(5 * 60 * 1000L)
        if (!busy) {
            val text = checkIns[checkInIndex % checkIns.size]
            checkInIndex++
            messages.add(Msg("assistant", text))
            speak(text)
            lastActive = System.currentTimeMillis()
        }
    }

    fun send(text: String) {
        val q = text.trim()
        if (q.isEmpty() || busy) return
        lastActive = System.currentTimeMillis()
        if (Regex("shukr|thank|zabardast|wah|great|love", RegexOption.IGNORE_CASE).containsMatchIn(q)) happyCount++
        messages.add(Msg("user", q))
        input = ""
        val quick = try { Brain.handleCommand(ctx, q) } catch (e: Exception) { "Command chalane mein masla: ${e.message}" }
        if (quick != null) {
            messages.add(Msg("assistant", quick))
            speak(quick)
            return
        }
        busy = true
        scope.launch {
            val history = messages.map { it.role to it.text }
            val reply = withContext(Dispatchers.IO) {
                try { Brain.respond(ctx, history, q) } catch (e: Exception) { Reply("Masla aaya: ${e.message}") }
            }
            messages.add(Msg("assistant", reply.text, reply.image))
            if (reply.image == null) speak(reply.text) else speak("Ye lijiye, image tayyar hai.")
            busy = false
            lastActive = System.currentTimeMillis()
        }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        listening = false
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) send(spoken)
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null && !busy) {
            val question = input.ifBlank { "Is photo mein kya hai? Roman Urdu mein saaf saaf batao." }
            input = ""
            messages.add(Msg("user", "[Photo] " + question, bmp))
            busy = true
            lastActive = System.currentTimeMillis()
            scope.launch {
                val answer = withContext(Dispatchers.IO) { Brain.vision(ctx, bmp, question) }
                messages.add(Msg("assistant", answer))
                speak(answer)
                busy = false
            }
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    LaunchedEffect(Unit) {
        permLauncher.launch(arrayOf(
            Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE,
            Manifest.permission.SEND_SMS, Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS
        ))
    }
    LaunchedEffect(messages.size) { listState.animateScrollToItem(messages.lastIndex) }

    fun startMic() {
        Voice.stop()
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Boliye...")
        }
        listening = true
        try { micLauncher.launch(i) } catch (e: Exception) {
            listening = false
            messages.add(Msg("assistant", "Is phone mein voice recognition available nahi hai."))
        }
    }

    Box(Modifier.fillMaxSize()) {
        HoloBackground()

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            // Top bar
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("HAYAT", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = 5.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stateLabel, color = Cyan, fontSize = 12.sp)
                        Spacer(Modifier.width(8.dp))
                        // The active mode is always visible.
                        Box(
                            Modifier.glass(RoundedCornerShape(50), 0.10f).clickable { showSettings = true }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (localMode) "Private Local" else "Online AI",
                                color = if (localMode) LocalGreen else Pink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Box(
                    Modifier.size(42.dp).glass(CircleShape, 0.10f).clickable { showSettings = true },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Color.White) }
            }

            // Living AI Orb
            Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
                LivingOrb(orbState, Modifier.size(170.dp))
            }

            // Quick actions: fill the command so you only type the topic
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickChip("Research") { input = "research " }
                QuickChip("Image") { input = "image " }
                QuickChip("Hadith") { input = "hadith " }
                QuickChip("Stock") { input = "price " }
                QuickChip("Kamai") { input = "kamai total" }
                QuickChip("Reminder") { input = "reminder 10 minute " }
            }

            // Chat
            LazyColumn(
                Modifier.weight(1f).padding(horizontal = 12.dp),
                state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages) { m ->
                    val mine = m.role == "user"
                    val shape = RoundedCornerShape(20.dp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        val bubble = if (mine)
                            Modifier.widthIn(max = 300.dp).clip(shape)
                                .background(Brush.linearGradient(listOf(Violet, Color(0xFF00B8D4))), shape)
                        else
                            Modifier.widthIn(max = 300.dp).clip(shape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Cyan.copy(alpha = 0.35f), shape)
                        Column(bubble.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            if (m.image != null) {
                                Image(
                                    bitmap = m.image.asImageBitmap(), contentDescription = null,
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.Fit
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                            // Long-press any reply (including code) to select and copy.
                            SelectionContainer { Text(m.text, color = Color.White, fontSize = 15.sp) }
                        }
                    }
                }
            }

            // Input bar
            Row(
                Modifier.fillMaxWidth().padding(12.dp).glass(RoundedCornerShape(30.dp), 0.09f).padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { cameraLauncher.launch(null) }) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = "Camera", tint = Pink)
                }
                OutlinedTextField(
                    value = input, onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Yahan likhiye...", color = Muted) },
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        cursorColor = Cyan
                    )
                )
                IconButton(onClick = { send(input) }) { Icon(Icons.Filled.Send, contentDescription = "Send", tint = Cyan) }
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Violet, Pink)))
                        .clickable { startMic() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Mic, contentDescription = "Mic", tint = Color.White) }
            }
        }
    }

    if (showSettings) {
        var emergency by remember { mutableStateOf(Brain.get(ctx, Brain.K_EMERGENCY)) }
        var groqKey by remember { mutableStateOf(Brain.get(ctx, Brain.K_GROQ)) }
        var geminiKey by remember { mutableStateOf(Brain.get(ctx, Brain.K_GEMINI)) }
        var openRouterKey by remember { mutableStateOf(Brain.get(ctx, Brain.K_OPENROUTER)) }
        var elevenLabsKey by remember { mutableStateOf(Brain.get(ctx, "elevenlabs")) }
        var sunnahKey by remember { mutableStateOf(Brain.get(ctx, "sunnah")) }
        var marketstackKey by remember { mutableStateOf(Brain.get(ctx, "marketstack")) }
        var voice by remember { mutableStateOf(Voice.gender(ctx)) }
        var voiceStatus by remember { mutableStateOf(Voice.status) }
        var lockOn by remember { mutableStateOf(Brain.get(ctx, K_APP_LOCK) == "1") }
        var lockNote by remember { mutableStateOf("") }
        LaunchedEffect(Unit) { while (true) { voiceStatus = Voice.status; delay(300) } }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = Color(0xFF12122A),
            title = { Text("Settings", color = Color.White) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    // ---- Mode ----
                    Text("Mode", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val setMode: (Boolean) -> Unit = { local ->
                            Brain.setLocal(ctx, local)
                            localMode = local
                            if (local) Voice.stop()
                        }
                        if (!localMode) Button(onClick = { setMode(false) }) { Text("Online AI") }
                        else OutlinedButton(onClick = { setMode(false) }) { Text("Online AI") }
                        if (localMode) Button(onClick = { setMode(true) }) { Text("Private Local") }
                        else OutlinedButton(onClick = { setMode(true) }) { Text("Private Local") }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (localMode)
                            "Private Local: aap ki baat, awaaz ya photo kisi cloud service ko nahi jati. Sirf phone ki local commands (call, torch, app kholna, time, emergency, yaadein, kamai, reminders) aur phone ki apni awaaz chalti hain. AI jawab, research, image aur ElevenLabs awaaz band hain."
                        else
                            "Online AI: aap ka text chuni hui AI service (Groq, phir Gemini, phir OpenRouter) ko bheja jata hai, aur awaaz ke liye ElevenLabs ko." +
                            (if (Brain.lastProvider.isNotBlank()) " Aakhri jawab: ${Brain.lastProvider}." else ""),
                        color = Muted, fontSize = 12.sp
                    )
                    Text("Mode kabhi apne aap nahi badalta.", color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(16.dp))

                    // ---- App lock ----
                    Text("App Lock", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val setLock: (Boolean) -> Unit = { want ->
                            if (want) {
                                val can = BiometricManager.from(ctx).canAuthenticate(AUTHENTICATORS)
                                if (can == BiometricManager.BIOMETRIC_SUCCESS) {
                                    Brain.put(ctx, K_APP_LOCK, "1")
                                    lockOn = true
                                    lockNote = ""
                                } else {
                                    lockNote = "Pehle phone mein screen lock (PIN/pattern) ya fingerprint lagayein, phir dobara on karein."
                                }
                            } else {
                                Brain.put(ctx, K_APP_LOCK, "0")
                                lockOn = false
                                lockNote = ""
                            }
                        }
                        if (lockOn) Button(onClick = { setLock(true) }) { Text("On") }
                        else OutlinedButton(onClick = { setLock(true) }) { Text("On") }
                        if (!lockOn) Button(onClick = { setLock(false) }) { Text("Off") }
                        else OutlinedButton(onClick = { setLock(false) }) { Text("Off") }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "On ho to app kholne par aur 30 second se zyada background mein rehne ke baad fingerprint ya phone PIN poochi jati hai. Ye aap ki yaadein aur kamai dusron se bachata hai.",
                        color = Muted, fontSize = 12.sp
                    )
                    if (lockNote.isNotEmpty()) Text(lockNote, color = Pink, fontSize = 12.sp)
                    Spacer(Modifier.height(16.dp))

                    Text("Awaaz", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val pick: (String) -> Unit = { g ->
                            voice = g
                            Voice.setGender(ctx, g)
                            speak("Salam! Main Hayat hoon. Kya haal hai?")
                        }
                        if (voice == "female") Button(onClick = { pick("female") }) { Text("Larki") }
                        else OutlinedButton(onClick = { pick("female") }) { Text("Larki") }
                        if (voice == "male") Button(onClick = { pick("male") }) { Text("Larka") }
                        else OutlinedButton(onClick = { pick("male") }) { Text("Larka") }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(voiceStatus, color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(16.dp))
                    Text("Emergency number", color = Color.White, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = emergency, onValueChange = { emergency = it }, singleLine = true,
                        placeholder = { Text("+92...") },
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("AI provider keys (khaali chhor dein to build wali key use hoti hai)", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    SecretInput("Groq", groqKey) { groqKey = it }
                    Spacer(Modifier.height(8.dp))
                    SecretInput("Gemini", geminiKey) { geminiKey = it }
                    Spacer(Modifier.height(8.dp))
                    SecretInput("OpenRouter", openRouterKey) { openRouterKey = it }
                    Spacer(Modifier.height(8.dp))
                    SecretInput("ElevenLabs voice", elevenLabsKey) { elevenLabsKey = it }
                    Spacer(Modifier.height(8.dp))
                    SecretInput("Sunnah API", sunnahKey) { sunnahKey = it }
                    Spacer(Modifier.height(8.dp))
                    SecretInput("Marketstack", marketstackKey) { marketstackKey = it }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Privacy: contacts, location, yaadein, kamai aur reminders aap ke phone par rehte hain. " +
                        "Online AI mode mein aap ka text chuni hui AI service ko, aur awaaz ke liye ElevenLabs ko bheja jata hai. " +
                        "Private Local mode mein kuch bhi cloud ko nahi jata. HAYAT koi data apne server par save nahi karti.",
                        fontSize = 11.sp, color = Muted
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    Brain.put(ctx, Brain.K_EMERGENCY, emergency)
                    Brain.put(ctx, Brain.K_GROQ, groqKey)
                    Brain.put(ctx, Brain.K_GEMINI, geminiKey)
                    Brain.put(ctx, Brain.K_OPENROUTER, openRouterKey)
                    Brain.put(ctx, "elevenlabs", elevenLabsKey)
                    Brain.put(ctx, "sunnah", sunnahKey)
                    Brain.put(ctx, "marketstack", marketstackKey)
                    showSettings = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Cancel") } }
        )
    }
}
