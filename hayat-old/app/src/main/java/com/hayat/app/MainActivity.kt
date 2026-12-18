package com.hayat.app

import android.Manifest
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.text.BasicTextField
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import android.provider.OpenableColumns
import android.widget.Toast
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.material3.SwitchDefaults

private val Bg: Color get() = HTheme.p.bg
private val Bg2: Color get() = HTheme.p.bg2
private val Panel: Color get() = HTheme.p.panel
private val Purple: Color get() = HTheme.p.primary
private val Cyan: Color get() = HTheme.p.accent
private val Muted: Color get() = HTheme.p.muted

class MainActivity : ComponentActivity() {

    private var resumeTick by mutableIntStateOf(0)
    private var afterMic: (() -> Unit)? = null
    private var coldStart = true
    private var skipLock = false

    private val credLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            if (r.resultCode == RESULT_OK) AppLock.markUnlocked()
        }

    fun applyScreenGuard() {
        try {
            if (Store.blockShots(this)) window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
            else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        } catch (_: Exception) { }
    }

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            val f = afterMic
            afterMic = null
            if (ok) f?.invoke() else Brain.addSystem("Voice ke liye microphone permission chahiye.")
        }

    private fun importPack(female: Boolean, uris: List<Uri>) {
        if (uris.isEmpty()) return
        Thread {
            var ok = 0
            for (u in uris) {
                var name = ""
                try {
                    contentResolver.query(u, null, null, null, null)?.use { cur ->
                        val i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (i >= 0 && cur.moveToFirst()) name = cur.getString(i) ?: ""
                    }
                } catch (_: Exception) {}
                if (name.isBlank()) name = u.lastPathSegment?.substringAfterLast('/') ?: "idle.png"
                if (CharacterPack.import(this, female, u, name)) ok++
            }
            runOnUiThread {
                CharacterPack.version++
                Toast.makeText(this, "$ok file lag gayi", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun downloadPack(female: Boolean, url: String) {
        Toast.makeText(this, "Download ho raha hai…", Toast.LENGTH_SHORT).show()
        Thread {
            val n = CharacterPack.importUrl(this, female, url.trim())
            runOnUiThread {
                CharacterPack.version++
                Toast.makeText(
                    this, if (n > 0) "$n file lag gayi" else "Download nahi hua (https link chahiye)", Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    private fun copyPrompts(female: Boolean) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("prompts", CharacterPrompts.text(female)))
        Toast.makeText(this, "Prompts copy ho gaye. Apni image tool mein paste karein.", Toast.LENGTH_LONG).show()
    }

    private val packTypes = arrayOf("image/*", "video/*", "application/zip", "application/x-zip-compressed", "application/octet-stream")

    private val pickAttach = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            Thread {
                val bytes = try { contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: Exception) { null }
                if (bytes != null) {
                    val small = ImageGen.shrink(bytes, 1280)
                    Brain.pendingAttach = small
                    runOnUiThread {
                        Brain.addSystem("📎 Photo lag gayi — ab yahin likhein kya banana/badalna hai (jaise: \"isko anime bana do\").")
                    }
                } else {
                    runOnUiThread { Toast.makeText(this@MainActivity, "Photo nahi padhi ja saki", Toast.LENGTH_SHORT).show() }
                }
            }.start()
        }
    }

    private fun decodePreview(b: ByteArray): ImageBitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / sample > 1600) sample *= 2
        BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    } catch (_: Throwable) {
        null
    }

    private val pickFemale =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> importPack(true, uris) }
    private val pickMale =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> importPack(false, uris) }

    private val extraPerms =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ -> resumeTick++ }

    private fun has(p: String): Boolean =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            HayatService.start(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Brain.init(this)
        HTheme.load(this)
        applyScreenGuard()
        Brain.leaveUi = { moveTaskToBack(true) }
        Thread {
            CharacterPack.ensureDefaults(this)
            runOnUiThread { CharacterPack.version++ }
        }.start()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Cyan, secondary = Purple, background = Bg,
                    surface = Panel, onSurface = Color.White, onBackground = Color.White
                )
            ) { Root() }
        }
    }

    override fun onStart() {
        super.onStart()
        Brain.uiVisible = true
        if (skipLock) skipLock = false else AppLock.onAppStart(this, coldStart)
        coldStart = false
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
        if (Brain.needMic) {
            Brain.needMic = false
            if (!Brain.hasMic()) ensureMic { }
        }
    }

    override fun onStop() {
        Brain.uiVisible = false
        AppLock.onAppStop()
        super.onStop()
    }

    override fun onDestroy() {
        Brain.leaveUi = null
        super.onDestroy()
    }

    // ------------------------------------------------------------ helpers

    private fun ensureMic(then: () -> Unit) {
        if (Brain.hasMic()) then() else {
            afterMic = then
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun onMic() {
        if (Brain.listening) Brain.stopListening() else ensureMic { Brain.startListening() }
    }

    private var callActive by mutableStateOf(false)

    private fun startBackground() {
        ensureMic {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                HayatService.start(this)
            }
        }
    }

    private fun openSettings(intent: Intent) {
        try { startActivity(intent) } catch (_: Exception) { Brain.addSystem("Settings nahi khul saki.") }
    }

    private fun copyReport() {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("HAYAT research", Brain.lastReport))
            Brain.addSystem("Report copy ho gayi ✓")
        } catch (_: Exception) {
            Brain.addSystem("Copy nahi ho saka.")
        }
    }

    private fun shareReport() {
        try {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Brain.lastReport)
            startActivity(Intent.createChooser(i, "Report bhejein"))
        } catch (_: Exception) {
            Brain.addSystem("Share nahi ho saka.")
        }
    }

    // ------------------------------------------------------------ UI

    @Composable
    private fun Root() {
        var tab by remember { mutableStateOf(0) }
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = Bg,
                bottomBar = { FloatingNav(tab) { tab = it } }
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                    when (tab) {
                        0 -> ChatPage()
                        1 -> ControlPage()
                        else -> ContactPage()
                    }
                }
            }
            if (AppLock.locked) LockScreen()
        }

        Brain.choice?.let { c ->
            AlertDialog(
                onDismissRequest = { Brain.choice = null },
                title = { Text(c.title) },
                text = {
                    Column {
                        c.options.forEach { (label, run) ->
                            TextButton(
                                onClick = { Brain.choice = null; run() },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(label) }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { Brain.choice = null }) { Text("Cancel") } }
            )
        }

        Brain.pending?.let { p ->
            AlertDialog(
                onDismissRequest = { Brain.pending = null },
                title = { Text("Confirm karein") },
                text = { Text(p.question) },
                confirmButton = { TextButton(onClick = { Brain.pending = null; p.run() }) { Text("Haan") } },
                dismissButton = { TextButton(onClick = { Brain.pending = null }) { Text("Nahi") } }
            )
        }
    }

    // ---------------- Naya logo: "H" + dil ki dharkan (pulse)

    private fun DrawScope.drawHMark(c: Offset, s: Float, color: Color, stroke: Float) {
        val w = s * 0.62f
        drawLine(color, Offset(c.x - w, c.y - s), Offset(c.x - w, c.y + s), stroke, StrokeCap.Round)
        drawLine(color, Offset(c.x + w, c.y - s), Offset(c.x + w, c.y + s), stroke, StrokeCap.Round)
        val p = Path().apply {
            moveTo(c.x - w, c.y)
            lineTo(c.x - w * 0.45f, c.y)
            lineTo(c.x - w * 0.18f, c.y - s * 0.55f)
            lineTo(c.x + w * 0.18f, c.y + s * 0.55f)
            lineTo(c.x + w * 0.45f, c.y)
            lineTo(c.x + w, c.y)
        }
        drawPath(p, color, style = Stroke(width = stroke * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    @Composable
    private fun LogoMark(size: Dp) {
        Canvas(Modifier.size(size)) {
            val c = center
            val r = this.size.minDimension / 2f
            drawCircle(
                Brush.linearGradient(listOf(Purple, Cyan), Offset(0f, 0f), Offset(this.size.width, this.size.height)),
                r, c
            )
            drawHMark(c, r * 0.46f, Color.White, r * 0.13f)
        }
    }

    @Composable
    private fun Orb(state: Int, lvl: Float, size: Dp) {
        val inf = rememberInfiniteTransition(label = "logo")
        val dur = if (state == 0) 2400 else 900
        val pulse by inf.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(dur, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "pulse"
        )
        val spin by inf.animateFloat(
            0f, 360f,
            infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "spin"
        )
        Canvas(Modifier.size(size)) {
            val c = center
            val r = this.size.minDimension / 2f
            val body = r * 0.6f * (1f + lvl * 0.12f)
            for (k in 0..1) {
                val ph = (pulse + k * 0.5f) % 1f
                drawCircle(
                    Cyan.copy(alpha = (1f - ph) * (if (state == 0) 0.2f else 0.45f)),
                    body * (1f + ph * 0.7f), c, style = Stroke(width = 3f)
                )
            }
            drawCircle(Brush.radialGradient(listOf(Cyan.copy(alpha = 0.28f), Color.Transparent), c, r), r, c)
            drawCircle(
                Brush.linearGradient(
                    listOf(Purple, Cyan),
                    Offset(c.x - body, c.y - body), Offset(c.x + body, c.y + body)
                ),
                body, c
            )
            drawHMark(c, body * 0.48f, Color.White, body * 0.12f)
            if (state != 0) {
                rotate(spin, c) {
                    drawArc(
                        Color.White.copy(alpha = 0.9f), 0f, 70f, false,
                        topLeft = Offset(c.x - body * 1.12f, c.y - body * 1.12f),
                        size = Size(body * 2.24f, body * 2.24f),
                        style = Stroke(width = 4f, cap = StrokeCap.Round)
                    )
                }
            }
        }
    }

    @Composable
    private fun FloatingNav(tab: Int, onTab: (Int) -> Unit) {
        val items = listOf(Triple(0, "💬", "Home"), Triple(1, "⚙️", "Setup"), Triple(2, "📞", "Rabta"))
        val pill = RoundedCornerShape(30.dp)
        Box(Modifier.fillMaxWidth().background(Bg).padding(horizontal = 22.dp, vertical = 10.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(pill).background(Panel)
                    .border(1.dp, Cyan.copy(alpha = 0.2f), pill).padding(6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                items.forEach { (i, icon, label) ->
                    val sel = tab == i
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
                            .background(
                                if (sel) Brush.linearGradient(listOf(Purple, Cyan.copy(alpha = 0.85f)))
                                else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                            )
                            .clickable { onTab(i) }.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(icon, fontSize = 18.sp)
                        if (sel) {
                            Spacer(Modifier.width(6.dp))
                            Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }

    // ---------------- Page 1: Chat

    @Composable
    private fun ChatPage() {
        @Suppress("UNUSED_VARIABLE") val gt = Brain.genderTick
        @Suppress("UNUSED_VARIABLE") val pv = CharacterPack.version
        val ctx = this@MainActivity
        val female = Store.female(ctx)
        val listState = rememberLazyListState()
        var input by remember { mutableStateOf("") }
        var immersive by remember { mutableStateOf(false) }
        var showCamera by remember { mutableStateOf(false) }
        val msgs = Brain.messages
        val lastLen = msgs.lastOrNull()?.text?.length ?: 0
        LaunchedEffect(msgs.size, lastLen) {
            if (msgs.isNotEmpty()) listState.scrollToItem(msgs.lastIndex)
        }
        val st = Brain.orbState
        val status = when (st) {
            1 -> Brain.gendered("Sun rahi hoon…")
            2 -> Brain.gendered("Soch rahi hoon…")
            3 -> Brain.gendered("Bol rahi hoon… (rokne ke liye logo dabayein)")
            else -> "Tayar hoon"
        }
        val hasChat = msgs.any { it.role == "user" }
        val online = remember(msgs.size, resumeTick) { Offline.online(ctx) }
        val doSend: (String) -> Unit = { text ->
            val t = text.trim()
            if (t.isNotEmpty()) {
                if (Brain.researchMode) {
                    Brain.researchMode = false
                    Brain.send("research karo: $t")
                } else if (Brain.imageMode && Brain.pendingAttach == null) {
                    Brain.send("image banao: $t")
                } else Brain.send(t)
            }
        }

        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bg, Bg2)))) {
            // 1) Poori screen par chehra (dabane se sirf chehra / chat badalta hai)
            HayatAvatar(
                female, Brain.avatarMood, Brain.emotion, Brain.level,
                Modifier.fillMaxSize().clickable { immersive = !immersive }
            )
            // 2) Upar aur neeche halka parda taake likha hua saaf parha jaye
            Box(
                Modifier.fillMaxWidth().height(120.dp)
                    .background(Brush.verticalGradient(listOf(Bg.copy(alpha = 0.8f), Color.Transparent)))
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.4f to Color.Transparent,
                        0.72f to Bg.copy(alpha = 0.8f),
                        1f to Bg.copy(alpha = 0.95f)
                    )
                )
            )

            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(46.dp).clickable { Brain.stopAll() }, contentAlignment = Alignment.Center) {
                        Orb(st, Brain.level, 46.dp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("HAYAT", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                        Text(
                            if (hasChat && Brain.speedNote.isNotBlank() && st == 0) Brain.speedNote else status,
                            color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp
                        )
                    }
                    if (!online) {
                        Text(
                            "📴 Offline", color = Color(0xFFFBBF24), fontSize = 11.sp,
                            modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFFBBF24).copy(alpha = 0.15f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (Brain.serviceOn) {
                        Text(
                            if (Brain.wakeOn) Brain.gendered("● \"Hayat\" sun rahi hoon") else "● Background ON",
                            color = Color(0xFF4ADE80), fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF4ADE80).copy(alpha = 0.15f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.size(38.dp).clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Purple, Cyan)))
                            .clickable { callActive = true; ensureMic { Brain.startListening() } },
                        contentAlignment = Alignment.Center
                    ) { Text("📞", fontSize = 16.sp) }
                }
                Spacer(Modifier.weight(1f))

                if (immersive) {
                    if (Brain.caption.isNotBlank()) {
                        Text(
                            Brain.caption.take(220), color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp)
                        )
                    }
                } else if (!hasChat) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(Brain.gendered("Main Hayat hoon. Bolein ya likhein 💜"), color = Color.White, fontSize = 15.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            QuickCard("💬", "Chat", "Hal chal", Modifier.weight(1f)) { doSend("Assalam o alaikum, kya haal hai?") }
                            QuickCard("🎤", "Voice", "Bol kar", Modifier.weight(1f)) { onMic() }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            QuickCard("▶️", "YouTube", "Gana chalao", Modifier.weight(1f)) { doSend("YouTube kholo") }
                            QuickCard("🎨", "Image", "Photo banao", Modifier.weight(1f)) { Brain.imageMode = true }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            QuickCard("📷", "Camera", "Dikha kar poochein", Modifier.weight(1f)) {
                                if (has(Manifest.permission.CAMERA)) showCamera = true
                                else extraPerms.launch(arrayOf(Manifest.permission.CAMERA))
                            }
                            Box(Modifier.weight(1f))
                        }
                    }
                } else {
                    LazyColumn(
                        Modifier.weight(0.9f).fillMaxWidth().padding(horizontal = 12.dp),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)
                    ) { items(msgs) { Bubble(it) } }
                }

                if (Brain.lastReport.isNotBlank()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Chip("📋 Copy") { copyReport() }
                        Chip("📤 Share") { shareReport() }
                        Chip("✕ Band") { Brain.lastReport = "" }
                    }
                }

                if (Brain.imageMode) {
                    val st = ImageGen.Studio
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(18.dp))
                            .background(Panel.copy(alpha = 0.9f)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("🎨 Image mode", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text("✕", color = Muted, fontSize = 18.sp, modifier = Modifier.clickable { Brain.imageMode = false }.padding(horizontal = 8.dp))
                        }
                        Text("Neeche prompt likhein, image yahin chat mein ban jayegi.", color = Muted, fontSize = 12.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("9:16" to "Khara", "1:1" to "Square", "16:9" to "Chora").forEach { (a, n) ->
                                Chip(if (st.aspect == a) "✓ $n" else n) { st.aspect = a }
                            }
                            listOf("auto" to "Normal", "fhd" to "Full HD", "4k" to "4K").forEach { (q, n) ->
                                Chip(if (st.quality == q) "✓ $n" else n) { st.quality = q }
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Anime", "Realistic", "3D", "Cinematic", "Logo", "Poster", "Pixel").forEach { n ->
                                Chip(if (st.style == n) "✓ $n" else n) { st.style = if (st.style == n) "" else n }
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val dock = RoundedCornerShape(28.dp)
                    Row(
                        Modifier.weight(1f).clip(dock).background(Panel.copy(alpha = 0.88f))
                            .border(1.dp, Cyan.copy(alpha = 0.3f), dock)
                            .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val on = Brain.researchMode
                        var plus by remember { mutableStateOf(false) }
                        Box {
                            Box(
                                Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))
                                    .clickable { plus = true },
                                contentAlignment = Alignment.Center
                            ) { Text("+", color = Color.White, fontSize = 24.sp) }
                            DropdownMenu(expanded = plus, onDismissRequest = { plus = false }) {
                                DropdownMenuItem(
                                    text = { Text(if (Brain.imageMode) "🎨  Image mode ✓" else "🎨  Image banao (yahin Home par)") },
                                    onClick = { plus = false; Brain.imageMode = !Brain.imageMode }
                                )
                                DropdownMenuItem(
                                    text = { Text("🖌  Photo edit (photo chunein)") },
                                    onClick = { plus = false; skipLock = true; pickAttach.launch("image/*") }
                                )
                                DropdownMenuItem(
                                    text = { Text("📷  Camera se dikhao") },
                                    onClick = {
                                        plus = false
                                        if (has(Manifest.permission.CAMERA)) showCamera = true
                                        else extraPerms.launch(arrayOf(Manifest.permission.CAMERA))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (on) "🔎  Deep research ✓" else "🔎  Deep research") },
                                    onClick = { plus = false; Brain.researchMode = !Brain.researchMode }
                                )
                                DropdownMenuItem(
                                    text = { Text("🧹  Chat saaf karo") },
                                    onClick = { plus = false; Brain.clearChat() }
                                )
                                DropdownMenuItem(text = { Text("💻  Code Studio") }, onClick = { plus = false; Entry.open("code") })
                                DropdownMenuItem(text = { Text("🧩  Skills") }, onClick = { plus = false; Entry.open("skills") })
                                DropdownMenuItem(text = { Text("🔗  Connections") }, onClick = { plus = false; Entry.open("connections") })
                                DropdownMenuItem(text = { Text("📋  Tasks (agents)") }, onClick = { plus = false; Entry.open("tasks") })
                                DropdownMenuItem(text = { Text("🔎  Research Studio") }, onClick = { plus = false; Entry.open("research") })
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier.size(38.dp).clip(CircleShape)
                                .background(if (Brain.imageMode) Purple.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f))
                                .clickable { Brain.imageMode = !Brain.imageMode },
                            contentAlignment = Alignment.Center
                        ) { Text("🎨", fontSize = 18.sp) }
                        if (on) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "🔎 Deep ✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(RoundedCornerShape(18.dp))
                                    .background(Brush.linearGradient(listOf(Purple, Cyan)))
                                    .clickable { Brain.researchMode = false }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        BasicTextField(
                            value = input, onValueChange = { input = it },
                            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                            textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                            cursorBrush = SolidColor(Cyan),
                            maxLines = 4,
                            decorationBox = { inner ->
                                Box {
                                    if (input.isEmpty()) {
                                        Text(
                                            if (on) "Topic likhein, gehri research hogi…" else if (Brain.imageMode) "Kya banana hai? (jaise: barish mein anime ladki)" else "Hayat se baat karein…",
                                            color = Muted, fontSize = 16.sp
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    MicButton(Brain.listening, Brain.level, input.isNotBlank()) {
                        if (input.isNotBlank()) { doSend(input); input = "" } else onMic()
                    }
                }
            }

            if (callActive) {
                CallScreen(female) { callActive = false }
            }
            if (showCamera) {
                CameraView(
                    onCaptured = { bmp ->
                        showCamera = false
                        Brain.pendingCameraShot = bmp
                        Brain.addSystem("📷 Tasveer le li — ab poochein yeh kya hai ya kya karna hai isme.")
                    },
                    onClose = { showCamera = false }
                )
            }
        }
    }

    /** Full-screen "Live Call": poora chehra, neeche mute / end-call / keyboard. Khud-ba-khud sunti rehti hai jawab ke baad. */
    @Composable
    private fun CallScreen(female: Boolean, onEnd: () -> Unit) {
        var muted by remember { mutableStateOf(false) }
        val st = Brain.orbState
        LaunchedEffect(muted, st, callActive) {
            if (!callActive) return@LaunchedEffect
            if (!muted && st == 0) {
                kotlinx.coroutines.delay(550)
                if (callActive && !muted && Brain.orbState == 0) ensureMic { Brain.startListening() }
            }
        }
        DisposableEffect(Unit) {
            onDispose { Brain.stopAll() }
        }
        val label = when (st) {
            1 -> Brain.gendered("Sun rahi hoon…")
            2 -> Brain.gendered("Soch rahi hoon…")
            3 -> Brain.gendered("Bol rahi hoon…")
            else -> if (muted) "Mic band hai" else "Tayar hoon"
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HayatAvatar(female, Brain.avatarMood, Brain.emotion, Brain.level, Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxWidth().height(90.dp)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))
                )
            )
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("HAYAT", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                        Text(label, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                if (Brain.caption.isNotBlank()) {
                    Text(
                        Brain.caption.take(240), color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp, vertical = 10.dp)
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 36.dp, top = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape)
                            .background(if (muted) Color.White else Color.White.copy(alpha = 0.16f))
                            .clickable { muted = !muted; if (muted && Brain.listening) Brain.stopListening() },
                        contentAlignment = Alignment.Center
                    ) { Text(if (muted) "🔇" else "🎙", fontSize = 22.sp) }
                    Spacer(Modifier.width(26.dp))
                    Box(
                        Modifier.size(72.dp).clip(CircleShape).background(Color(0xFFE11D48))
                            .clickable { onEnd() },
                        contentAlignment = Alignment.Center
                    ) { Text("📞", fontSize = 26.sp, modifier = Modifier.graphicsLayer { rotationZ = 135f }) }
                    Spacer(Modifier.width(26.dp))
                    Box(
                        Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))
                            .clickable { onEnd() },
                        contentAlignment = Alignment.Center
                    ) { Text("⌨️", fontSize = 20.sp) }
                }
            }
        }
    }

    /** Gemini Live jaisa: ghoomta rangeen gola, saans leta hua; sunte waqt lehrate hue bars; likhne par send ka teer. */
    @Composable
    private fun MicButton(listening: Boolean, level: Float, hasText: Boolean, onClick: () -> Unit) {
        val inf = rememberInfiniteTransition(label = "mic")
        val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "spin")
        val pulse by inf.animateFloat(
            0f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse"
        )
        val wave by inf.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "wave")
        Box(Modifier.size(64.dp).clip(CircleShape).clickable { onClick() }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val c = center
                val glow = if (listening) 0.35f + 0.4f * pulse else 0.16f + 0.18f * pulse
                drawCircle(Color(0xFFEFBC46).copy(alpha = glow), r)
                rotate(spin, c) {
                    drawCircle(
                        Brush.sweepGradient(
                            listOf(Color(0xFFEFBC46), Color(0xFF7E8F92), Color(0xFFA3A3B1), Color(0xFFEFBC46)), c
                        ),
                        r * (0.80f + 0.05f * pulse), c
                    )
                }
                drawCircle(Color(0xFF232228).copy(alpha = 0.55f), r * 0.64f, c)
                val u = r
                val white = Color.White
                if (hasText) {
                    val p = Path()
                    p.moveTo(c.x - 0.30f * u, c.y - 0.34f * u)
                    p.lineTo(c.x + 0.38f * u, c.y)
                    p.lineTo(c.x - 0.30f * u, c.y + 0.34f * u)
                    p.lineTo(c.x - 0.14f * u, c.y)
                    p.close()
                    drawPath(p, white)
                } else if (listening) {
                    for (i in 0..4) {
                        val a = kotlin.math.abs(kotlin.math.sin(wave + i * 0.95f))
                        val hgt = u * (0.16f + 0.5f * a * (0.45f + (level * 1.6f).coerceAtMost(0.9f)))
                        drawRoundRect(
                            white, Offset(c.x - 0.42f * u + i * 0.21f * u - 0.045f * u, c.y - hgt / 2f), Size(0.09f * u, hgt),
                            androidx.compose.ui.geometry.CornerRadius(0.045f * u, 0.045f * u)
                        )
                    }
                } else {
                    drawRoundRect(
                        white, Offset(c.x - 0.13f * u, c.y - 0.40f * u), Size(0.26f * u, 0.46f * u),
                        androidx.compose.ui.geometry.CornerRadius(0.13f * u, 0.13f * u)
                    )
                    drawArc(
                        white, 0f, 180f, false, Offset(c.x - 0.25f * u, c.y - 0.26f * u), Size(0.50f * u, 0.46f * u),
                        style = Stroke(0.06f * u, cap = StrokeCap.Round)
                    )
                    drawLine(white, Offset(c.x, c.y + 0.20f * u), Offset(c.x, c.y + 0.36f * u), 0.06f * u, StrokeCap.Round)
                    drawLine(white, Offset(c.x - 0.14f * u, c.y + 0.36f * u), Offset(c.x + 0.14f * u, c.y + 0.36f * u), 0.06f * u, StrokeCap.Round)
                }
            }
        }
    }

    @Composable
    private fun QuickCard(emoji: String, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
        val shape = RoundedCornerShape(18.dp)
        Row(
            modifier.clip(shape).background(Color.White.copy(alpha = 0.1f))
                .border(1.dp, Cyan.copy(alpha = 0.3f), shape)
                .clickable { onClick() }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(emoji, fontSize = 22.sp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(sub, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
            }
        }
    }

    private fun parseReport(text: String): List<Pair<Int, String>> {
        // 0 khali, 1 khulasa, 2 nukta, 3 heading, 4 aam, 5 source
        val out = ArrayList<Pair<Int, String>>()
        var inSources = false
        for (raw in text.lines()) {
            val l = raw.trim()
            when {
                l.isEmpty() -> out.add(0 to "")
                l.startsWith("📌") -> out.add(1 to l)
                inSources -> out.add(5 to l)
                l.startsWith("- ") || l.startsWith("• ") -> out.add(2 to l.drop(2).trim())
                l.length in 3..42 && l.any { it.isLetter() } && l == l.uppercase() -> {
                    inSources = l == "SOURCES"
                    out.add(3 to l)
                }
                else -> out.add(4 to l)
            }
        }
        return out
    }

    @Composable
    private fun ReportCard(text: String) {
        val shape = RoundedCornerShape(20.dp)
        val rows = remember(text) { parseReport(text) }
        Column(
            Modifier.fillMaxWidth().clip(shape).background(Panel.copy(alpha = 0.92f))
                .border(1.dp, Cyan.copy(alpha = 0.35f), shape).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            for ((kind, t) in rows) {
                when (kind) {
                    0 -> Spacer(Modifier.height(2.dp))
                    1 -> Text(
                        t, color = Color(0xFFFDE68A), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFFDE68A).copy(alpha = 0.10f)).padding(12.dp)
                    )
                    2 -> {
                        val ci = t.lastIndexOf(": ")
                        val priceLine = ci > 0 && t.substring(ci).contains("Rs", ignoreCase = true)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                            Text("◆", color = Cyan, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp, end = 8.dp))
                            if (priceLine) {
                                Column(Modifier.weight(1f)) {
                                    Text(t.substring(0, ci), color = Color.White, fontSize = 14.5.sp, lineHeight = 20.sp)
                                    Text(
                                        t.substring(ci + 2), color = Color(0xFF4ADE80), fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                Text(t, color = Color.White.copy(alpha = 0.92f), fontSize = 14.5.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    3 -> Column(Modifier.padding(top = 6.dp)) {
                        Text(t, color = Cyan, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Cyan.copy(alpha = 0.25f)))
                    }
                    5 -> Text(t, color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
                    else -> Text(t, color = Color.White.copy(alpha = 0.92f), fontSize = 14.5.sp, lineHeight = 21.sp)
                }
            }
        }
    }

    // ---------------- Studio: image banana / photo edit / character expressions

    /** Text jis mein http/https/www links dabane se khulte hain. */
    @Composable
    private fun LinkText(text: String, color: Color, size: TextUnit, modifier: Modifier) {
        val urlRe = remember { Regex("(https?://[^\\s<>\"')\\]]+|www\\.[^\\s<>\"')\\]]+)") }
        val annotated = remember(text) {
            buildAnnotatedString {
                var last = 0
                for (mm in urlRe.findAll(text)) {
                    append(text.substring(last, mm.range.first))
                    val raw = mm.value.trimEnd('.', ',', ';', ')', '!', '?', '،', '۔', ':')
                    pushStringAnnotation("URL", raw)
                    withStyle(SpanStyle(color = Color(0xFF9DABA9), textDecoration = TextDecoration.Underline)) { append(raw) }
                    pop()
                    append(mm.value.substring(raw.length))
                    last = mm.range.last + 1
                }
                append(text.substring(last))
            }
        }
        ClickableText(
            annotated, modifier = modifier,
            style = TextStyle(color = color, fontSize = size, lineHeight = size * 1.35f)
        ) { off ->
            annotated.getStringAnnotations("URL", off, off).firstOrNull()?.let {
                var u = it.item
                if (!u.startsWith("http")) u = "https://$u"
                if (!Actions.openUrl(this@MainActivity, u)) Toast.makeText(this@MainActivity, "Link nahi khul saka", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ---------------- Lock screen (PIN + phone ka fingerprint / pattern)

    @Composable
    private fun LockScreen() {
        val ctx = this@MainActivity
        var pin by remember { mutableStateOf("") }
        var err by remember { mutableStateOf("") }
        var now by remember { mutableStateOf(System.currentTimeMillis()) }
        LaunchedEffect(AppLock.waitUntil) {
            while (System.currentTimeMillis() < AppLock.waitUntil) {
                now = System.currentTimeMillis()
                kotlinx.coroutines.delay(500)
            }
            now = System.currentTimeMillis()
        }
        val waitSec = ((AppLock.waitUntil - now) / 1000).coerceAtLeast(0)
        fun press(d: String) {
            if (waitSec > 0 || pin.length >= 8) return
            pin += d
            err = ""
        }
        fun submit() {
            if (pin.length < 4) { err = "Kam az kam 4 hindse"; return }
            if (AppLock.check(ctx, pin)) { pin = "" } else {
                pin = ""
                err = if (AppLock.waitUntil > System.currentTimeMillis()) "Bohat ghalat koshishein. Intezar karein." else "Ghalat PIN"
            }
        }
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bg, Bg2))).clickable(enabled = false) { },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                LogoMark(64.dp)
                Text("HAYAT locked hai 🔒", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (waitSec > 0) "$waitSec second baad dobara koshish karein" else if (err.isNotEmpty()) err else "PIN likhein",
                    color = if (err.isNotEmpty() || waitSec > 0) Color(0xFFFB7185) else Muted, fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(18.dp)) {
                    repeat(pin.length.coerceAtLeast(4)) { i ->
                        Box(
                            Modifier.size(14.dp).clip(CircleShape)
                                .background(if (i < pin.length) Cyan else Color.White.copy(alpha = 0.18f))
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "✓")).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { k ->
                            Box(
                                Modifier.size(68.dp).clip(CircleShape)
                                    .background(if (k == "✓") Purple else Panel)
                                    .clickable {
                                        when (k) {
                                            "⌫" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                            "✓" -> submit()
                                            else -> press(k)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) { Text(k, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Medium) }
                        }
                    }
                }
                val ci = remember { AppLock.credentialIntent(ctx) }
                if (ci != null) {
                    Text(
                        "👆 Phone ke fingerprint / lock se kholein", color = Cyan, fontSize = 14.sp,
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable { skipLock = true; credLauncher.launch(AppLock.credentialIntent(ctx)!!) }
                            .padding(12.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun SetPinDialog(onDone: (Boolean) -> Unit) {
        val ctx = this@MainActivity
        var a by remember { mutableStateOf("") }
        var b by remember { mutableStateOf("") }
        var err by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { onDone(false) },
            title = { Text("Naya PIN (4 se 8 hindse)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = a, onValueChange = { a = it.filter { c -> c.isDigit() }.take(8) }, singleLine = true,
                        label = { Text("PIN") }, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                    OutlinedTextField(
                        value = b, onValueChange = { b = it.filter { c -> c.isDigit() }.take(8) }, singleLine = true,
                        label = { Text("PIN dobara") }, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                    if (err.isNotEmpty()) Text(err, color = Color(0xFFFB7185), fontSize = 12.sp)
                    Text("PIN bhool gaye to app dobara install karni paregi (data mit jayega). Isliye yaad rakhein.", fontSize = 11.sp, color = Muted)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (a.length < 4) err = "Kam az kam 4 hindse"
                    else if (a != b) err = "Dono PIN alag hain"
                    else { AppLock.setPin(ctx, a); Store.setLockOn(ctx, true); onDone(true) }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { onDone(false) }) { Text("Cancel") } }
        )
    }

    @Composable
    private fun Chip(label: String, onClick: () -> Unit) {
        val shape = RoundedCornerShape(14.dp)
        val sel = label.startsWith("✓")
        Text(
            label, color = Color.White, fontSize = 13.sp,
            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.clip(shape)
                .background(if (sel) Purple.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.07f))
                .border(1.dp, if (sel) Cyan.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.14f), shape)
                .clickable { onClick() }
                .padding(horizontal = 13.dp, vertical = 8.dp)
        )
    }

    @Composable
    private fun Bubble(m: Msg) {
        val user = m.role == "user"
        if (m.role == "report") {
            ReportCard(m.text)
            return
        }
        if (m.image != null) {
            val shape = RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                LogoMark(28.dp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.widthIn(max = 260.dp)) {
                    Image(
                        bitmap = m.image.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().clip(shape).border(1.dp, Cyan.copy(alpha = 0.3f), shape)
                    )
                    if (m.text.isNotBlank()) Text(m.text, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    if (m.ref != 0L) {
                        val ctx = this@MainActivity
                        val st = ImageGen.Studio
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Chip("📤 Share") {
                                val e = Brain.genImages[m.ref]
                                val u = if (e != null) ImageGen.saveToGallery(ctx, e.first, e.second) else null
                                if (u != null) ImageGen.share(ctx, u) else Toast.makeText(ctx, "Share nahi ho saka", Toast.LENGTH_SHORT).show()
                            }
                            Chip("🖌 Edit") { Brain.editGenerated(m.ref) }
                            Chip("🔁 Dobara") { Brain.regen() }
                        }
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("9:16" to "Khara", "1:1" to "Square", "16:9" to "Chora").forEach { (a, n) ->
                                Chip(if (st.aspect == a) "✓ $n" else n) { Brain.regen(aspect = a) }
                            }
                            listOf("fhd" to "Full HD", "4k" to "4K").forEach { (q, n) ->
                                Chip(if (st.quality == q) "✓ $n" else n) { Brain.regen(quality = q) }
                            }
                        }
                    }
                }
            }
            return
        }
        if (m.role == "system") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    m.text, color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
            return
        }
        if (user) {
            val shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 22.dp)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Text(
                    m.text, color = Color.White, fontSize = 16.sp,
                    modifier = Modifier.widthIn(max = 300.dp).clip(shape)
                        .background(Brush.linearGradient(listOf(Purple, Purple.copy(alpha = 0.7f))))
                        .padding(horizontal = 15.dp, vertical = 11.dp)
                )
            }
        } else {
            val shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                LogoMark(28.dp)
                Spacer(Modifier.width(8.dp))
                Column(
                    Modifier.widthIn(max = 310.dp).clip(shape)
                        .background(Panel.copy(alpha = 0.78f))
                        .border(1.dp, Cyan.copy(alpha = 0.3f), shape)
                        .padding(horizontal = 15.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MessageBody(m.text)
                }
            }
        }
    }

    /** Jawab mein ```code``` ho to usay alag, monospace box mein "📋 Copy" button ke saath dikhata hai. */
    @Composable
    private fun MessageBody(text: String) {
        val ctx = this@MainActivity
        val parts = remember(text) { Regex("```(?:[a-zA-Z0-9_+-]*\\n)?([\\s\\S]*?)```").split(text) }
        val codes = remember(text) { Regex("```(?:[a-zA-Z0-9_+-]*\\n)?([\\s\\S]*?)```").findAll(text).map { it.groupValues[1].trim('\n') }.toList() }
        if (codes.isEmpty()) {
            LinkText(text, Color.White, 16.sp, Modifier)
            return
        }
        for (i in parts.indices) {
            if (parts[i].isNotBlank()) LinkText(parts[i].trim(), Color.White, 16.sp, Modifier)
            if (i < codes.size) {
                val code = codes[i]
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.55f)).padding(10.dp)
                ) {
                    Text(
                        code, color = Color(0xFFD9DCDE), fontSize = 13.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "📋 Copy", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("code", code))
                            Toast.makeText(ctx, "Code copy ho gaya", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }

    // ---------------- Page 2: Control

    @Composable
    private fun Card2(content: @Composable ColumnScope.() -> Unit) {
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier.fillMaxWidth().clip(shape)
                .background(Panel)
                .border(1.dp, Color.White.copy(alpha = 0.07f), shape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }

    @Composable
    private fun PageHeader(title: String, sub: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoMark(40.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(sub, color = Muted, fontSize = 12.sp)
            }
        }
    }

    @Composable
    private fun CardTitle(emoji: String, title: String, sub: String = "") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Purple.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) { Text(emoji, fontSize = 17.sp) }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                if (sub.isNotEmpty()) Text(sub, color = Muted, fontSize = 12.sp)
            }
        }
    }

    @Composable
    private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                if (sub.isNotEmpty()) Text(sub, color = Muted, fontSize = 12.sp)
            }
            Switch(
                checked = checked, onCheckedChange = onChange,
                colors = SwitchDefaults.colors(checkedTrackColor = Purple, checkedThumbColor = Color.White)
            )
        }
    }

    @Composable
    private fun SecurityCard() {
        val ctx = this@MainActivity
        var lockOn by remember { mutableStateOf(AppLock.enabled(ctx)) }
        var shots by remember { mutableStateOf(Store.blockShots(ctx)) }
        var pinDialog by remember { mutableStateOf(false) }
        Card2 {
            CardTitle("🔐", "Security", "Aap ki app sirf aap ke paas")
            SwitchRow("App Lock (PIN)", "Khulte hi aur wapas aane par PIN / fingerprint maangegi", lockOn) { v ->
                if (v) {
                    if (AppLock.hasPin(ctx)) { Store.setLockOn(ctx, true); lockOn = true } else pinDialog = true
                } else { AppLock.clearPin(ctx); lockOn = false }
            }
            if (lockOn) {
                OutlinedButton(onClick = { pinDialog = true }) { Text("PIN badlein") }
            }
            SwitchRow("Screenshot / recent apps se chhupao", "On ho to HAYAT ki screen ka screenshot nahi ban sakta", shots) { v ->
                shots = v; Store.setBlockShots(ctx, v); applyScreenGuard()
            }
            Text(
                "• Keys, chat aur yaadein phone mein encrypted hain; backup / cloud mein nahi jati.\n" +
                    "• Lock on ho to background awaaz se call / WhatsApp tab hi hota hai jab aap ne pichle 30 minute mein unlock kiya ho.\n" +
                    "• Galat PIN par intezar barhta jata hai.\n" +
                    "• Apni APK kisi ko na dein aur Accessibility sirf HAYAT ki rakhein.",
                fontSize = 12.sp, color = Muted
            )
        }
        if (pinDialog) SetPinDialog { ok -> pinDialog = false; if (ok) lockOn = true }
    }

    @Composable
    private fun EmergencyCard() {
        val ctx = this@MainActivity
        var num by remember { mutableStateOf(Store.emergencyContact(ctx)) }
        var saved by remember { mutableStateOf(num.isNotBlank()) }
        Card2 {
            CardTitle("🆘", "Emergency", "Bas \"emergency\" bolte hi madad ka paigham chala jaye")
            Text(
                "Jab bhi aap sirf \"emergency\" ya \"madad karo\" bolenge, HAYAT foran (bina AI ke) is number par " +
                    "WhatsApp aur SMS se aap ki location ke saath paigham bhej degi.",
                fontSize = 12.sp, color = Muted
            )
            OutlinedTextField(
                value = num, onValueChange = { num = it; saved = false },
                label = { Text("Apne bharosemand ka number (code sath, jaise 923001234567)") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            BigBtn(if (saved) "✅ Save hai" else "💾 Save karein") {
                Store.setEmergencyContact(ctx, num); saved = true
            }
            PermRow("Location (jagah bhejne ke liye)", Brain.hasLocationPerm()) {
                extraPerms.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            PermRow("SMS (internet na ho tab bhi paigham jaye)", has(Manifest.permission.SEND_SMS)) {
                extraPerms.launch(arrayOf(Manifest.permission.SEND_SMS))
            }
        }
    }

    @Composable
    private fun MemoryCard() {
        val ctx = this@MainActivity
        var likes by remember { mutableStateOf(Memory.likes(ctx)) }
        var dislikes by remember { mutableStateOf(Memory.dislikes(ctx)) }
        var facts by remember { mutableStateOf(Memory.facts(ctx)) }
        var old by remember { mutableStateOf(Store.memories(ctx)) }
        var input by remember { mutableStateOf("") }
        fun refresh() { likes = Memory.likes(ctx); dislikes = Memory.dislikes(ctx); facts = Memory.facts(ctx) }
        @Composable
        fun group(title: String, kind: String, items: List<String>) {
            if (items.isEmpty()) return
            Text(title, color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            items.forEach { it0 ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("• $it0", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("✕", color = Muted, fontSize = 16.sp, modifier = Modifier.clickable { Memory.remove(ctx, kind, it0); refresh() }.padding(8.dp))
                }
            }
        }
        Card2 {
            CardTitle("🧠", "Yaadein", "Jo aap ne bataya, HAYAT yaad rakhti hai")
            Text(
                "Bas aise bol dein: \"mujhe biryani pasand hai\", \"mujhe shor pasand nahi\", \"mera naam Ali hai\". Khud yaad ho jata hai.",
                fontSize = 12.sp, color = Muted
            )
            group("👍 Pasand", "likes", likes)
            group("👎 Na-pasand", "dislikes", dislikes)
            group("📝 Aap ke baare mein", "facts", facts)
            if (old.isNotEmpty()) {
                Text("🗂 Pehle se yaad", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                old.forEach { Text("• $it", fontSize = 12.sp, color = Muted) }
            }
            if (likes.isEmpty() && dislikes.isEmpty() && facts.isEmpty() && old.isEmpty()) {
                Text("Abhi kuch yaad nahi.", fontSize = 12.sp, color = Muted)
            }
            OutlinedTextField(
                value = input, onValueChange = { input = it }, singleLine = true,
                label = { Text("Khud likh kar add karein (jaise: chai, shor)") }, modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("👍 Pasand") { if (input.isNotBlank()) { Memory.addManual(ctx, "likes", input); input = ""; refresh() } }
                Chip("👎 Na-pasand") { if (input.isNotBlank()) { Memory.addManual(ctx, "dislikes", input); input = ""; refresh() } }
                Chip("🗑 Sab bhool jao") { Memory.clear(ctx); Store.clearMemories(ctx); old = emptyList(); refresh() }
            }
        }
    }

    @Composable
    private fun BigBtn(label: String, onClick: () -> Unit) {
        val shape = RoundedCornerShape(14.dp)
        Box(
            Modifier.fillMaxWidth().height(50.dp).clip(shape)
                .background(Brush.horizontalGradient(listOf(Purple, Purple.copy(alpha = 0.78f))))
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) { Text(label, fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.SemiBold) }
    }

    @Composable
    private fun PermRow(label: String, ok: Boolean, onFix: () -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (ok) "✅" else "❌", fontSize = 16.sp)
            Spacer(Modifier.width(8.dp))
            Text(label, Modifier.weight(1f), fontSize = 13.sp)
            if (!ok) {
                Spacer(Modifier.width(8.dp))
                Button(onClick = onFix, contentPadding = ButtonDefaults.TextButtonContentPadding) { Text("On karein") }
            }
        }
    }

    @Composable
    private fun ControlPage() {
        @Suppress("UNUSED_VARIABLE") val tick = resumeTick // permission status resume par dobara check ho
        val ctx = this@MainActivity
        var groqIn by remember { mutableStateOf("") }
        var gemIn by remember { mutableStateOf("") }
        var orIn by remember { mutableStateOf("") }
        var orModel by remember { mutableStateOf(Store.openRouterModel(ctx)) }
        var cerIn by remember { mutableStateOf("") }
        var hasCer by remember { mutableStateOf(Store.cerebrasKey(ctx).isNotBlank()) }
        var groqModelIn by remember { mutableStateOf(Store.groqModel(ctx)) }
        var testNote by remember { mutableStateOf("") }
        var testing by remember { mutableStateOf(false) }
        var showVoices by remember { mutableStateOf(false) }
        var pickedVoice by remember { mutableStateOf(Store.voiceIdx(ctx)) }
        var hasGroq by remember { mutableStateOf(Store.groqKey(ctx).isNotBlank()) }
        var hasGem by remember { mutableStateOf(Store.apiKey(ctx).isNotBlank()) }
        var hasOr by remember { mutableStateOf(Store.openRouterKey(ctx).isNotBlank()) }
        var model by remember { mutableStateOf(Store.model(ctx)) }
        var wake by remember { mutableStateOf(Store.wake(ctx)) }
        var direct by remember { mutableStateOf(Store.directSend(ctx)) }
        var gender by remember { mutableStateOf(Store.gender(ctx)) }
        var friend by remember { mutableStateOf(Store.friend(ctx)) }
        var urlIn by remember { mutableStateOf("") }
        var showAdv by remember { mutableStateOf(true) }
        var showLog by remember { mutableStateOf(false) }
        @Suppress("UNUSED_VARIABLE") val packVer = CharacterPack.version
        var urdu by remember { mutableStateOf(Store.urduScript(ctx)) }
        var lang by remember { mutableStateOf(Store.sttLangRaw(ctx)) }
        var voiceNo by remember { mutableStateOf(Store.voiceIdx(ctx) + 1) }
        var mems by remember { mutableStateOf(Store.memories(ctx)) }
        var savedNote by remember { mutableStateOf("") }
        val langs = listOf("auto", "ur-PK", "ps-AF", "en-US", "en-IN", "hi-IN", "ar-SA", "bn-BD")
        val langNames = mapOf(
            "auto" to "Phone ki bhasha (auto)", "ur-PK" to "Urdu", "ps-AF" to "Pashto (پښتو)",
            "en-US" to "English (US)", "en-IN" to "English (India)", "hi-IN" to "Hindi",
            "ar-SA" to "Arabic", "bn-BD" to "Bengali"
        )
        val pm = ctx.getSystemService(POWER_SERVICE) as PowerManager

        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bg, Bg2)))
                .verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PageHeader("Setup", "HAYAT ko apne andaaz mein chalayein")
            SecurityCard()
            EmergencyCard()
            MemoryCard()
            Card2 {
                CardTitle("🗣", "Natural awaaz", "Zyada insaani awaaz (net chahiye)")
                var nat by remember { mutableStateOf(Store.naturalVoice(ctx)) }
                SwitchRow("Natural awaaz", "Net na ho ya na chale to phone ki awaaz khud chalti hai", nat) { v -> nat = v; Store.setNaturalVoice(ctx, v) }
                Text(
                    "Behtar Urdu talaffuz ke liye neeche \"Urdu script\" wala switch on karein. Gemini key lagi ho to awaaz aur bhi behtar hoti hai.",
                    fontSize = 12.sp, color = Muted
                )
                BigBtn("🔊 Awaaz sun kar dekhein") { Brain.testVoice() }
            }
            Card2 {
                CardTitle("📴", "Offline mode", "Net na ho tab bhi madad")
                Text(
                    "Bina internet ke: call, app kholna, torch, awaaz, \"alarm laga do 7 baje\", \"note karo: ...\", \"mere notes\", waqt / tarikh / battery, hisaab (12*5), latifa, shayari, aur aap ki pasand-na-pasand. " +
                        "Online mile hue purane jawab bhi dobara offline mil jate hain. Upar \"📴 Offline\" nishan dikhta hai.",
                    fontSize = 12.sp, color = Muted
                )
            }

            Card2 {
                Text("Character: ladki ya ladka", fontWeight = FontWeight.Bold)
                Text(
                    "Chunte hi awaaz, bolne ka andaaz (rahi/raha) aur Chat par chehra badal jata hai.",
                    fontSize = 12.sp, color = Muted
                )
                BigBtn(if (gender == "f") "✓ Ladki (Female)" else "Ladki (Female)") {
                    gender = "f"; Brain.setGender("f")
                    voiceNo = Store.voiceIdx(ctx) + 1; pickedVoice = Store.voiceIdx(ctx)
                }
                BigBtn(if (gender == "m") "✓ Ladka (Male)" else "Ladka (Male)") {
                    gender = "m"; Brain.setGender("m")
                    voiceNo = Store.voiceIdx(ctx) + 1; pickedVoice = Store.voiceIdx(ctx)
                }
                Text(
                    "Asli (realistic / 8K) chehra lagane ke liye apni tasveeren ya chhoti video clips chunein. " +
                        "File ke naam mein mood likha ho: happy, talking, listening, thinking, surprised, sad, angry, blushing, laughing, waving, idle. " +
                        "Misal: happy.png, talking_1.png, talking_2.png ya talking.mp4. Ek mood ki kai files ho sakti hain. " +
                        "Saari files ek ZIP mein bana kar ek hi baar mein bhi chun sakte hain. 4K / Full HD sab chalta hai. " +
                        "Kuch na lagayein to built-in animated chehra chalta hai.",
                    fontSize = 12.sp, color = Muted
                )
                Text(
                    "Ladki ki files: ${CharacterPack.count(ctx, true)}   |   Ladke ki files: ${CharacterPack.count(ctx, false)}",
                    fontSize = 13.sp
                )
                BigBtn("📁 Ladki: tasveer / video / ZIP chunein") { pickFemale.launch(packTypes) }
                BigBtn("📁 Ladka: tasveer / video / ZIP chunein") { pickMale.launch(packTypes) }
                OutlinedTextField(
                    value = urlIn, onValueChange = { urlIn = it },
                    label = { Text("Ya link (https) ZIP / tasveer ka") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { downloadPack(true, urlIn) }) { Text("⬇ Ladki ke liye") }
                    OutlinedButton(onClick = { downloadPack(false, urlIn) }) { Text("⬇ Ladke ke liye") }
                }
                Text(
                    "Image tool ke liye tayar prompts (11 mood, 4K / Full HD):",
                    fontSize = 12.sp, color = Muted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { copyPrompts(true) }) { Text("📋 Ladki prompts") }
                    OutlinedButton(onClick = { copyPrompts(false) }) { Text("📋 Ladke prompts") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { CharacterPack.clear(ctx, true) }) { Text("Ladki ki files hatayein") }
                    OutlinedButton(onClick = { CharacterPack.clear(ctx, false) }) { Text("Ladke ki files hatayein") }
                }
            }

            Card2 {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Dost wala mode", fontWeight = FontWeight.Bold)
                        Text(
                            "Jab aap kaafi der khamosh hon to HAYAT khud hal chal poochti hai, mood theek karti hai " +
                                "(raat 11 se subah 9 tak nahi). Background ON ho ya app khuli ho.",
                            fontSize = 12.sp, color = Muted
                        )
                    }
                    Switch(checked = friend, onCheckedChange = { friend = it; Store.setFriend(ctx, it) })
                }
            }

            Card2 {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Background mein chalao", fontWeight = FontWeight.Bold)
                        Text(
                            "Chalu karne par notification mein 🎤 Bolo, 👁 Screen aur ⏹ Stop buttons aate hain. " +
                                "Jab tak aap Stop na dabayein HAYAT chalti rahegi.",
                            fontSize = 12.sp, color = Muted
                        )
                    }
                    Switch(
                        checked = Brain.serviceOn,
                        onCheckedChange = { if (it) startBackground() else HayatService.stop(ctx) }
                    )
                }
            }

            Card2 {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Hands-free: \"Hayat\" bol kar jagao", fontWeight = FontWeight.Bold)
                        Text(
                            "Background chalu ho to bas \"Hayat, YouTube kholo\" ya sirf \"Hayat\" bolein. " +
                                "Internet chahiye aur battery thori zyada lagti hai.",
                            fontSize = 12.sp, color = Muted
                        )
                    }
                    Switch(
                        checked = wake,
                        onCheckedChange = {
                            wake = it
                            Store.setWake(ctx, it)
                            if (Brain.serviceOn) { if (it) Brain.startWake() else Brain.stopWake() }
                        }
                    )
                }
            }

            Card2 {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Seedha bhejo / call karo", fontWeight = FontWeight.Bold)
                        Text(
                            "On ho to WhatsApp message khud send hota hai aur call khud lagti hai, poochay bagair. " +
                                "Off karein to pehle confirm poochti hai.",
                            fontSize = 12.sp, color = Muted
                        )
                    }
                    Switch(checked = direct, onCheckedChange = { direct = it; Store.setDirectSend(ctx, it) })
                }
            }

            Card2 {
                Text("Permissions", fontWeight = FontWeight.Bold)
                PermRow("Microphone (bolne ke liye)", Brain.hasMic()) { ensureMic { } }
                PermRow(
                    "Display over other apps (floating 🎤 button + background se apps kholna)",
                    Settings.canDrawOverlays(ctx)
                ) {
                    openSettings(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    )
                }
                PermRow("Contacts (naam se call/message ke liye)", has(Manifest.permission.READ_CONTACTS)) {
                    extraPerms.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                }
                PermRow("Phone calls (seedha call lagane ke liye)", has(Manifest.permission.CALL_PHONE)) {
                    extraPerms.launch(arrayOf(Manifest.permission.CALL_PHONE))
                }
                PermRow("Accessibility (screen dekhna, phone lock, WhatsApp Send khud dabana)", HayatAccess.isOn()) {
                    openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                Text(
                    "Accessibility mein 'HAYAT Screen' chunein. Agar 'restricted' likha aaye: Phone Settings > Apps > HAYAT > ⋮ (teen nuqte) > Allow restricted settings.",
                    fontSize = 11.sp, color = Muted
                )
                val photoPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
                else Manifest.permission.READ_EXTERNAL_STORAGE
                PermRow("Photos (screenshot WhatsApp par bhejne ke liye)", has(photoPerm)) {
                    extraPerms.launch(arrayOf(photoPerm))
                }
                PermRow(
                    "Battery 'Unrestricted' (warna phone background app band kar deta hai)",
                    pm.isIgnoringBatteryOptimizations(packageName)
                ) {
                    openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }

            Card2 {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🪲 Log (kaam ka record)", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Chhupayein" else "Dekhein") }
                }
                if (showLog) {
                    Text(
                        "Jawab na aaye to yahan wajah likhi hoti hai. Screenshot bhej dein.",
                        fontSize = 12.sp, color = Muted
                    )
                    val lines = Brain.logLines.toList().takeLast(30)
                    Text(
                        if (lines.isEmpty()) "(abhi khali)" else lines.joinToString("\n"),
                        fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f)
                    )
                    OutlinedButton(onClick = {
                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("HAYAT log", Brain.logLines.joinToString("\n")))
                        Toast.makeText(ctx, "Log copy ho gaya", Toast.LENGTH_SHORT).show()
                    }) { Text("📋 Log copy karein") }
                }
            }

            Card2 {
                Text("AI keys (jawab, tasveer aur natural awaaz)", fontWeight = FontWeight.Bold)
                val active = listOfNotNull(
                    if (hasGroq) "Groq" else null,
                    if (hasCer) "Cerebras" else null,
                    if (hasGem) "Gemini" else null,
                    if (hasOr) "OpenRouter" else null
                )
                Text(
                    if (active.isEmpty()) "⚠️ Free AI par limit ki wajah se jawab late ho sakta hai. Groq key save karein; Gemini key image aur natural voice ke liye bhi use hoti hai."
                    else "✅ Chal rahe hain: " + active.joinToString(" → ") + "\n(ek ki limit poori ho to agla khud chalta hai)",
                    fontSize = 13.sp
                )

                TextButton(onClick = { showAdv = !showAdv }) {
                    Text(if (showAdv) "▲ Advanced band karein" else "🔧 Advanced: apni AI keys (zaroori nahi)")
                }
                if (showAdv) {
                Button(
                    onClick = {
                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        val txt = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString() ?: ""
                        val who = Store.saveDetectedKey(ctx, txt)
                        if (who == null) {
                            savedNote = "Clipboard mein koi pehchani hui key nahi mili. Pehle key copy karein."
                        } else {
                            hasGroq = Store.groqKey(ctx).isNotBlank()
                            hasGem = Store.apiKey(ctx).isNotBlank()
                            hasOr = Store.openRouterKey(ctx).isNotBlank()
                            hasCer = Store.cerebrasKey(ctx).isNotBlank()
                            AiClient.resetCooldown()
                            savedNote = "$who ki key lag gayi ✓"
                            testNote = "Test ho raha hai… (5-10 second)"
                            testing = true
                            Thread {
                                val res = try { AiClient.test(ctx) } catch (e: Exception) { "Test nahi ho saka: " + e.javaClass.simpleName }
                                testNote = res
                                testing = false
                            }.start()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("📋 Key copy kar li? Yahan dabayein (khud lag jayegi)") }
                Text(
                    "Asaan tareeqa: neeche Groq button se key banayein, key copy karein, wapas aa kar yeh button dabayein. Bas.",
                    fontSize = 11.sp, color = Muted
                )

                Text("1) Groq — sab se tez, free, card nahi chahiye (pehle yeh lagayein)", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { Actions.openUrl(ctx, Config.GROQ_KEY_URL) }) {
                    Text("🆓 Groq key banayein (1 minute)")
                }
                Text(
                    "Sign up → Create API Key → copy → neeche paste → Save. Key sirf aapke phone mein rehti hai.",
                    fontSize = 11.sp, color = Muted
                )
                OutlinedTextField(
                    value = groqIn, onValueChange = { groqIn = it },
                    label = { Text(if (hasGroq) "Groq API key (saved ✓)" else "Groq API key") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = groqModelIn, onValueChange = { groqModelIn = it },
                    label = { Text("Groq model") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Extra limit (zaroori nahi): Cerebras — free mein roz 1 million tokens tak (kuch accounts ko card maang sakta hai)", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { Actions.openUrl(ctx, Config.CEREBRAS_KEY_URL) }) {
                    Text("🆓 Cerebras key banayein")
                }
                OutlinedTextField(
                    value = cerIn, onValueChange = { cerIn = it },
                    label = { Text(if (hasCer) "Cerebras API key (saved ✓)" else "Cerebras API key") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("2) Gemini — AI jawab + tasveer + natural awaaz", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { Actions.openUrl(ctx, Config.KEY_URL) }) {
                    Text("🆓 Gemini key (Google AI Studio)")
                }
                OutlinedTextField(
                    value = gemIn, onValueChange = { gemIn = it },
                    label = { Text(if (hasGem) "Gemini API key (saved ✓)" else "Gemini API key") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model, onValueChange = { model = it },
                    label = { Text("Gemini model") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("3) Backup: OpenRouter", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { Actions.openUrl(ctx, Config.OPENROUTER_KEY_URL) }) {
                    Text("🆓 OpenRouter key banayein")
                }
                OutlinedTextField(
                    value = orIn, onValueChange = { orIn = it },
                    label = { Text(if (hasOr) "OpenRouter API key (saved ✓)" else "OpenRouter API key") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = orModel, onValueChange = { orModel = it },
                    label = { Text("OpenRouter model (khali = OpenRouter band)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Jawab Urdu script mein (band = Roman Urdu, jaise aap likhte hain)", Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = urdu, onCheckedChange = { urdu = it })
                }
                OutlinedButton(onClick = {
                    lang = langs[(langs.indexOf(lang) + 1) % langs.size]
                }) { Text("Bolne ki zubaan: " + (langNames[lang] ?: lang)) }
                OutlinedButton(onClick = { showVoices = true }) {
                    Text("🎙 Awaaz chunein (list se)")
                }
                Button(
                    onClick = {
                        if (groqIn.isNotBlank()) {
                            Store.setGroqKey(ctx, groqIn.trim()); hasGroq = true; groqIn = ""
                        }
                        if (gemIn.isNotBlank()) {
                            Store.setApiKey(ctx, gemIn.trim()); hasGem = true; gemIn = ""
                        }
                        if (orIn.isNotBlank()) {
                            Store.setOpenRouterKey(ctx, orIn.trim()); hasOr = true; orIn = ""
                        }
                        if (cerIn.isNotBlank()) {
                            Store.setCerebrasKey(ctx, cerIn.trim()); hasCer = true; cerIn = ""
                        }
                        if (model.isNotBlank()) Store.setModel(ctx, model.trim())
                        Store.setOpenRouterModel(ctx, orModel.trim())
                        if (groqModelIn.isNotBlank()) Store.setGroqModel(ctx, groqModelIn.trim())
                        AiClient.resetCooldown()
                        Store.setUrduScript(ctx, urdu)
                        Store.setSttLang(ctx, lang)
                        Brain.applyVoice()
                        AiClient.warmUp(ctx)
                        savedNote = "Save ho gaya ✓"
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save") }
                if (savedNote.isNotEmpty()) Text(savedNote, fontSize = 12.sp, color = Color(0xFF4ADE80))
                OutlinedButton(
                    onClick = {
                        if (!testing) {
                            testing = true
                            testNote = "Test ho raha hai… (5-10 second)"
                            Thread {
                                val res = try { AiClient.test(ctx) } catch (e: Exception) { "Test nahi ho saka: " + e.javaClass.simpleName }
                                testNote = res
                                testing = false
                            }.start()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("🧪 Keys ka test (kaun chal raha hai?)") }
                if (testNote.isNotEmpty()) Text(testNote, fontSize = 13.sp)
                if (hasGroq || hasGem || hasOr || hasCer) {
                    TextButton(onClick = {
                        Store.setGroqKey(ctx, ""); Store.setApiKey(ctx, ""); Store.setOpenRouterKey(ctx, ""); Store.setCerebrasKey(ctx, "")
                        hasGroq = false; hasGem = false; hasOr = false; hasCer = false
                        savedNote = "Saari save ki hui keys hata di."
                    }) { Text("Saari keys hatao") }
                }
            }

            if (showVoices) {
                val names = remember { Brain.voiceNames() }
                AlertDialog(
                    onDismissRequest = { showVoices = false },
                    confirmButton = { TextButton(onClick = { showVoices = false }) { Text("Theek hai") } },
                    title = { Text("Awaaz chunein") },
                    text = {
                        if (names.isEmpty()) {
                            Text("Is zubaan ki koi awaaz install nahi. Text-to-speech settings se Google voice data install karein.")
                        } else {
                            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                                itemsIndexed(names) { i, n ->
                                    TextButton(
                                        onClick = { pickedVoice = i; Brain.pickVoice(i) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            (if (i == pickedVoice % names.size) "✓ " else "") +
                                                "${i + 1}. " + (if (n.contains("network")) "🌐 " else "📱 ") + n,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                )
            }

            Card2 {
                CardTitle("🎨", "Theme (rang)", "Apna pasandida rang chunein")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HTheme.palettes.forEachIndexed { i, pal ->
                        Chip(if (HTheme.idx == i) "✓ " + pal.name else pal.name) { HTheme.set(ctx, i) }
                    }
                }
            }

            Card2 {
                Text("Hayat ki awaaz", fontWeight = FontWeight.Bold)
                Text(
                    "Zyada insaani, ladki jaisi awaaz ke liye: Phone Settings → Text-to-speech → Google → Settings → Install voice data, wahan apni zubaan ki high-quality awaaz download karein. Phir neeche 'Awaaz badlo' dabate jayein jab tak pasand na aaye.",
                    fontSize = 12.sp, color = Muted
                )
                OutlinedButton(onClick = { openSettings(Intent("com.android.settings.TTS_SETTINGS")) }) {
                    Text("🔊 Text-to-speech settings kholein")
                }
            }

            Card2 {
                CardTitle("🎭", "Character ki expressions", "Zaroori nahi")
                Text(
                    "Yeh sirf HAYAT ke apne chehre ke liye hai (aap ki banayi hui images se alag). Isme Gemini key chahiye (neeche Advanced). Key na ho to chehra video / tasveer se hi chalta hai.",
                    fontSize = 12.sp, color = Muted
                )
                val st = ImageGen.Studio
                BigBtn(if (st.busy) "⏳ Chal raha hai…" else "✨ Ladki ki expressions banao") { ExpressionMaker.start(ctx, true) }
                BigBtn(if (st.busy) "⏳ Chal raha hai…" else "✨ Ladke ki expressions banao") { ExpressionMaker.start(ctx, false) }
                if (st.status.isNotEmpty()) Text(st.status, fontSize = 12.sp, color = Muted)
                if (st.progress.isNotEmpty()) Text(st.progress, fontSize = 12.sp, color = Cyan)
            }
        }
    }

    // ---------------- Page 3: Contact

    @Composable
    private fun ContactRow(emoji: String, title: String, sub: String, onClick: () -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        Row(
            Modifier.fillMaxWidth().clip(shape).background(Panel)
                .border(1.dp, Color.White.copy(alpha = 0.07f), shape)
                .clickable { onClick() }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Purple.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) { Text(emoji, fontSize = 20.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(sub, color = Muted, fontSize = 12.sp)
            }
            Text("›", color = Muted, fontSize = 22.sp)
        }
    }

    @Composable
    private fun ContactPage() {
        val ctx = this@MainActivity
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bg, Bg2)))
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PageHeader("Rabta", "Madad, sawal ya suggestion")
            Card2 {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(54.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Purple, Cyan))),
                        contentAlignment = Alignment.Center
                    ) { Text(Config.OWNER.take(1).uppercase(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(Config.OWNER, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("HAYAT ka developer", color = Muted, fontSize = 12.sp)
                    }
                }
                Text("Koi masla ho, koi cheez na chal rahi ho ya nayi cheez chahiye to seedha rabta karein.", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
            }
            ContactRow("💬", "WhatsApp", "Sab se tez jawab") {
                Actions.whatsapp(ctx, Config.WHATSAPP, "Assalam o alaikum, HAYAT app (v${Config.VERSION}) ke baare mein: ")
            }
            ContactRow("📞", "Call", Config.PHONE) { Actions.dial(ctx, Config.PHONE) }
            ContactRow("✉️", "Email", Config.EMAIL) { Actions.email(ctx, Config.EMAIL, "HAYAT app v${Config.VERSION}") }
            if (Config.PRIVACY_URL.isNotBlank()) {
                ContactRow("🔒", "Privacy Policy", "Online dekhein") { Actions.openUrl(ctx, Config.PRIVACY_URL) }
            }
            Card2 {
                CardTitle("💡", "Masla likhte waqt", "Jaldi hal ke liye")
                Text("Phone ka model, Android version aur kya hua — saath mein screenshot. Setup > Log mein wajah likhi hoti hai.", fontSize = 12.sp, color = Muted)
            }
            Card2 {
                CardTitle("🛡", "Privacy", "Aap ka data aap ke paas")
                Text(
                    "• Chat, yaadein aur keys sirf aap ke phone mein (encrypted). Humara koi server nahi.\n" +
                        "• Jo likhte / bolte hain wo sirf jawab ke liye chuni hui AI / awaaz service ko jata hai.\n" +
                        "• Accessibility tab hi screen padhti hai jab aap screen ke baare mein poochte hain ya control ka hukm dete hain.\n" +
                        "• Na data bechte hain, na ads hain.",
                    fontSize = 12.sp, color = Muted
                )
            }
            Text("HAYAT v${Config.VERSION}", color = Muted, fontSize = 11.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
    }
}
