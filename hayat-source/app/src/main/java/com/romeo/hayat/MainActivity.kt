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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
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

private const val K_APP_LOCK = "app_lock"
private const val K_THEME = "theme"
private const val LOCK_GRACE_MS = 30_000L
private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

data class Msg(val role: String, val text: String, val image: Bitmap? = null)

/** App-wide UI state: dark or light theme (saved in preferences). */
object UiState {
    var dark by mutableStateOf(true)
}

private val checkIns = listOf(
    "Kya haal hai? Aaj din kaisa guzra? Kuch khaya piya?",
    "Bohat der se khamoshi hai. Sab theek hai na? Mujh se baat kar lein.",
    "Thora pani pee lein aur aankhon ko aaram dein. Neend poori ho rahi hai na?",
    "Main yahin hoon. Koi kaam ho ya bas gup shup, bata dein."
)

/** HAYAT colour system: warm gold on charcoal (dark) and on ivory (light). */
private fun hayatColors(dark: Boolean) = if (dark) {
    darkColorScheme(
        primary = Color(0xFFC9A96E), onPrimary = Color(0xFF1A1405),
        secondary = Color(0xFF7FB7A4), onSecondary = Color(0xFF07140F),
        background = Color(0xFF0E0E10), onBackground = Color(0xFFF2F0EA),
        surface = Color(0xFF17171A), onSurface = Color(0xFFF2F0EA),
        surfaceVariant = Color(0xFF222226), onSurfaceVariant = Color(0xFF9A968D),
        outline = Color(0xFF34343A)
    )
} else {
    lightColorScheme(
        primary = Color(0xFF8A6B2E), onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF2F7A63), onSecondary = Color(0xFFFFFFFF),
        background = Color(0xFFF6F3EE), onBackground = Color(0xFF1A1A1A),
        surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1A1A1A),
        surfaceVariant = Color(0xFFEDE8DF), onSurfaceVariant = Color(0xFF6F6B63),
        outline = Color(0xFFD8D2C6)
    )
}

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
        UiState.dark = Brain.get(applicationContext, K_THEME) != "light"
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.language = Locale("en", "IN")
                tts?.setPitch(1.15f)
            }
        }
        setContent {
            MaterialTheme(colorScheme = hayatColors(UiState.dark)) {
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
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(c.background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("HAYAT", color = c.onBackground, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 30.sp, letterSpacing = 8.sp)
            Spacer(Modifier.height(10.dp))
            Text("Locked hai. Fingerprint ya phone PIN se kholein.", color = c.onSurfaceVariant, fontSize = 14.sp)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock) { Text("Unlock") }
        }
    }
}

@Composable
private fun SecretInput(label: String, value: String, onValueChange: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column {
        Text(label, color = c.onSurface, fontWeight = FontWeight.Medium)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            placeholder = { Text("API key") },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = c.onSurface,
                unfocusedTextColor = c.onSurface,
                focusedBorderColor = c.primary,
                unfocusedBorderColor = c.outline
            )
        )
    }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.clip(shape).border(1.dp, c.outline, shape).clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) { Text(label, color = c.onSurface, fontSize = 13.sp) }
}

@Composable
fun HayatScreen(speak: (String) -> Unit) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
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
    // true = Private Local Mode (nothing goes to the cloud), false = Online AI Mode.
    var localMode by remember { mutableStateOf(Brain.isLocal(ctx)) }

    // Keep the status line in sync with whether HAYAT is really speaking.
    LaunchedEffect(Unit) { while (true) { speaking = Voice.isSpeaking; delay(150) } }

    val stateLabel = when {
        busy -> "soch rahi hoon..."
        listening -> "sun rahi hoon..."
        speaking -> "bol rahi hoon..."
        else -> "tayyar"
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

    val badgeColor = if (localMode) c.secondary else c.primary

    Box(Modifier.fillMaxSize().background(c.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            // Header
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("HAYAT", color = c.onBackground, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = 6.sp)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stateLabel, color = c.onSurfaceVariant, fontSize = 12.sp)
                        Spacer(Modifier.width(10.dp))
                        // The active mode is always visible.
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).border(1.dp, badgeColor, RoundedCornerShape(50))
                                .clickable { showSettings = true }.padding(horizontal = 9.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (localMode) "Private Local" else "Online AI",
                                color = badgeColor, fontSize = 11.sp, fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("v" + BuildConfig.VERSION_NAME, color = c.onSurfaceVariant, fontSize = 11.sp)
                    }
                }
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = c.onSurfaceVariant)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.outline))

            // Quick actions: fill the command so you only type the topic
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickChip("Help") { input = "help" }
                QuickChip("Kamai") { input = "kamai total" }
                QuickChip("Reminder") { input = "reminder 10 minute " }
                QuickChip("Timer") { input = "timer start " }
                QuickChip("Agent") { input = "agent " }
                QuickChip("Research") { input = "research " }
                QuickChip("Image") { input = "image " }
                QuickChip("Hadith") { input = "hadith " }
                QuickChip("Stock") { input = "price " }
            }

            // Chat
            LazyColumn(
                Modifier.weight(1f).padding(horizontal = 14.dp),
                state = listState, verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages) { m ->
                    val mine = m.role == "user"
                    val shape = RoundedCornerShape(18.dp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        val bubble = if (mine)
                            Modifier.widthIn(max = 320.dp).clip(shape)
                                .background(c.primary.copy(alpha = 0.16f))
                                .border(1.dp, c.primary.copy(alpha = 0.45f), shape)
                        else
                            Modifier.widthIn(max = 320.dp).clip(shape)
                                .background(c.surface)
                                .border(1.dp, c.outline, shape)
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
                            SelectionContainer { Text(m.text, color = c.onSurface, fontSize = 15.sp, lineHeight = 21.sp) }
                        }
                    }
                }
            }

            // Input bar
            val barShape = RoundedCornerShape(28.dp)
            Row(
                Modifier.fillMaxWidth().padding(12.dp).clip(barShape).background(c.surface)
                    .border(1.dp, c.outline, barShape).padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { cameraLauncher.launch(null) }) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = "Camera", tint = c.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = input, onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Yahan likhiye...", color = c.onSurfaceVariant) },
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = c.onSurface, unfocusedTextColor = c.onSurface,
                        focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        cursorColor = c.primary
                    )
                )
                IconButton(onClick = { send(input) }) { Icon(Icons.Filled.Send, contentDescription = "Send", tint = c.primary) }
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(c.primary).clickable { startMic() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Mic, contentDescription = "Mic", tint = c.onPrimary) }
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
            containerColor = c.surface,
            title = { Text("Settings", color = c.onSurface, fontFamily = FontFamily.Serif) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    // ---- Mode ----
                    Text("Mode", color = c.onSurface, fontWeight = FontWeight.Bold)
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
                            "Private Local: aap ki baat, awaaz ya photo kisi cloud service ko nahi jati. Sirf phone ki local commands (call, torch, app kholna, time, emergency, yaadein, kamai, reminders, files) aur phone ki apni awaaz chalti hain. AI jawab, research, image, agent aur ElevenLabs awaaz band hain."
                        else
                            "Online AI: aap ka text chuni hui AI service (Groq, phir Gemini, phir OpenRouter) ko bheja jata hai, aur awaaz ke liye ElevenLabs ko." +
                            (if (Brain.lastProvider.isNotBlank()) " Aakhri jawab: ${Brain.lastProvider}." else ""),
                        color = c.onSurfaceVariant, fontSize = 12.sp
                    )
                    Text("Mode kabhi apne aap nahi badalta.", color = c.onSurfaceVariant, fontSize = 12.sp)
                    Spacer(Modifier.height(16.dp))

                    // ---- Theme ----
                    Text("Theme", color = c.onSurface, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val setTheme: (Boolean) -> Unit = { dark ->
                            UiState.dark = dark
                            Brain.put(ctx, K_THEME, if (dark) "dark" else "light")
                        }
                        if (UiState.dark) Button(onClick = { setTheme(true) }) { Text("Dark") }
                        else OutlinedButton(onClick = { setTheme(true) }) { Text("Dark") }
                        if (!UiState.dark) Button(onClick = { setTheme(false) }) { Text("Light") }
                        else OutlinedButton(onClick = { setTheme(false) }) { Text("Light") }
                    }
                    Spacer(Modifier.height(16.dp))

                    // ---- App lock ----
                    Text("App Lock", color = c.onSurface, fontWeight = FontWeight.Bold)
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
                        color = c.onSurfaceVariant, fontSize = 12.sp
                    )
                    if (lockNote.isNotEmpty()) Text(lockNote, color = c.primary, fontSize = 12.sp)
                    Spacer(Modifier.height(16.dp))

                    Text("Awaaz", color = c.onSurface, fontWeight = FontWeight.Bold)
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
                    Text(voiceStatus, color = c.onSurfaceVariant, fontSize = 12.sp)
                    Spacer(Modifier.height(16.dp))
                    Text("Emergency number", color = c.onSurface, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = emergency, onValueChange = { emergency = it }, singleLine = true,
                        placeholder = { Text("+92...") },
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = c.onSurface, unfocusedTextColor = c.onSurface)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("AI provider keys (khaali chhor dein to build wali key use hoti hai)", color = c.onSurface, fontWeight = FontWeight.Bold)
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
                        "Privacy: contacts, location, yaadein, kamai, reminders aur files aap ke phone par rehte hain. " +
                        "Online AI mode mein aap ka text chuni hui AI service ko, aur awaaz ke liye ElevenLabs ko bheja jata hai. " +
                        "Private Local mode mein kuch bhi cloud ko nahi jata. HAYAT koi data apne server par save nahi karti.",
                        fontSize = 11.sp, color = c.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("HAYAT v" + BuildConfig.VERSION_NAME, fontSize = 11.sp, color = c.onSurfaceVariant)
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
