package com.romeo.hayat

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val Bg = Color(0xFF0B0B14)
private val Card = Color(0xFF1A1A2E)
private val Accent = Color(0xFFB36BFF)
private val Accent2 = Color(0xFFFF6BB5)

data class Msg(val role: String, val text: String, val image: Bitmap? = null)

private val checkIns = listOf(
    "Kya haal hai? Aaj din kaisa guzra? Kuch khaya piya?",
    "Bohat der se khamoshi hai. Sab theek hai na? Mujh se baat kar lein.",
    "Thora pani pee lein aur aankhon ko aaram dein. Neend poori ho rahi hai na?",
    "Main yahin hoon. Koi kaam ho ya bas gup shup, bata dein."
)

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.language = Locale("en", "IN")
                tts?.setPitch(1.15f)
            }
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Card)) {
                HayatScreen(speak = { text ->
                    // ElevenLabs girl/boy voice; built-in TTS only as a fallback.
                    Voice.speak(applicationContext, text) { t ->
                        if (ttsReady) tts?.speak(t.take(1500), TextToSpeech.QUEUE_FLUSH, null, "hayat")
                    }
                })
            }
        }
    }

    override fun onDestroy() {
        Voice.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
fun HayatScreen(speak: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val messages = remember { mutableStateListOf(Msg("assistant", "Salam! Main HAYAT hoon. Boliye ya likhiye, main madad ke liye hazir hoon.")) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var lastActive by remember { mutableStateOf(System.currentTimeMillis()) }
    var checkInIndex by remember { mutableStateOf(0) }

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
            Manifest.permission.SEND_SMS, Manifest.permission.ACCESS_FINE_LOCATION
        ))
    }
    LaunchedEffect(messages.size) { listState.animateScrollToItem(messages.size) }

    fun startMic() {
        Voice.stop()
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Boliye...")
        }
        try { micLauncher.launch(i) } catch (e: Exception) {
            messages.add(Msg("assistant", "Is phone mein voice recognition available nahi hai."))
        }
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Accent, Accent2))),
                contentAlignment = Alignment.Center
            ) { Text("H", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("HAYAT", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(if (busy) "soch rahi hoon..." else "online", color = Color(0xFF9A9AB5), fontSize = 12.sp)
            }
            IconButton(onClick = { showSettings = true }) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Color.White)
            }
        }

        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages) { m ->
                val mine = m.role == "user"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Column(
                        Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp))
                            .background(if (mine) Accent else Card).padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        if (m.image != null) {
                            Image(
                                bitmap = m.image.asImageBitmap(), contentDescription = null,
                                modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Fit
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        // SelectionContainer: long-press any reply (including code) to select and copy.
                        SelectionContainer { Text(m.text, color = Color.White, fontSize = 15.sp) }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { cameraLauncher.launch(null) }) {
                Icon(Icons.Filled.CameraAlt, contentDescription = "Camera", tint = Accent2)
            }
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Yahan likhiye...") },
                shape = RoundedCornerShape(24.dp),
                maxLines = 4
            )
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = { send(input) }) { Icon(Icons.Filled.Send, contentDescription = "Send", tint = Accent) }
            FilledIconButton(onClick = { startMic() }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Accent2)) {
                Icon(Icons.Filled.Mic, contentDescription = "Mic", tint = Color.White)
            }
        }
    }

    if (showSettings) {
        var groq by remember { mutableStateOf("") }
        var gemini by remember { mutableStateOf("") }
        var openrouter by remember { mutableStateOf("") }
        var emergency by remember { mutableStateOf(Brain.get(ctx, Brain.K_EMERGENCY)) }
        var voice by remember { mutableStateOf(Voice.gender(ctx)) }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Settings") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Awaaz chunein (ElevenLabs)", fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val pick: (String) -> Unit = { g ->
                            voice = g
                            Voice.setGender(ctx, g)
                            speak("Salam! Main Hayat hoon. Aap ki voice assistant.")
                        }
                        if (voice == "female") Button(onClick = { pick("female") }) { Text("Larki") }
                        else OutlinedButton(onClick = { pick("female") }) { Text("Larki") }
                        if (voice == "male") Button(onClick = { pick("male") }) { Text("Larka") }
                        else OutlinedButton(onClick = { pick("male") }) { Text("Larka") }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("AI keys (kam az kam ek). Sirf aapke phone mein save hoti hain. Khali chhoda to purani key rahegi.", fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = groq, onValueChange = { groq = it }, singleLine = true, label = { Text("Groq key") })
                    OutlinedTextField(value = gemini, onValueChange = { gemini = it }, singleLine = true, label = { Text("Gemini key") })
                    OutlinedTextField(value = openrouter, onValueChange = { openrouter = it }, singleLine = true, label = { Text("OpenRouter key") })
                    if (Brain.hasAnyKey(ctx)) Text("Key available hai.", fontSize = 12.sp, color = Color(0xFF7CFFB2))
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = emergency, onValueChange = { emergency = it }, singleLine = true,
                        label = { Text("Emergency number") }, placeholder = { Text("+92...") }
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Privacy: keys, contacts aur location sirf aapke phone par rehti hain. " +
                        "Aapka likha hua text jawab ke liye chuni hui service (Groq/Gemini/OpenRouter), awaaz ke liye ElevenLabs, " +
                        "aur hadith/stock/image commands par unki websites ko bheja jata hai. " +
                        "HAYAT koi data apne server par save nahi karti.",
                        fontSize = 11.sp, color = Color(0xFF9A9AB5)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    Brain.put(ctx, Brain.K_GROQ, groq)
                    Brain.put(ctx, Brain.K_GEMINI, gemini)
                    Brain.put(ctx, Brain.K_OPENROUTER, openrouter)
                    Brain.put(ctx, Brain.K_EMERGENCY, emergency)
                    showSettings = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Cancel") } }
        )
    }
}
