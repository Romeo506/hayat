package com.hayat.remote.controller

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hayat.remote.core.Commands
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object Neon {
    val Cyan = Color(0xFF22E5C9)
    val Blue = Color(0xFF3D8BFF)
    val Violet = Color(0xFF9B5CFF)
    val Magenta = Color(0xFFE23CC8)
    val Orange = Color(0xFFFF8A3D)
    val Red = Color(0xFFFF3B5C)
    val Green = Color(0xFF39E58C)
    val Panel = Color(0xFF0E1424)
    val Muted = Color(0xFF8C97B2)
}

/**
 * Base of every button: spring "squish" on press, glowing border, expanding ripple from the
 * touch point, haptic tick, and optional hold-to-repeat. onFire receives the touch position
 * and the button size so multi-zone controls (D-pad, rockers) can decide what was pressed.
 */
@Composable
fun NeonSurface(
    modifier: Modifier,
    shape: Shape,
    glow: Color,
    fill: Brush,
    repeat: Boolean,
    onFire: (Offset, IntSize) -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val fire = rememberUpdatedState(onFire)
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    val ripple = remember { Animatable(0f) }
    var rippleAt by remember { mutableStateOf(Offset.Zero) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "scale",
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (pressed) 1f else 0.40f,
        animationSpec = tween(160),
        label = "glow",
    )
    Box(
        modifier = modifier
            .onSizeChanged { sizePx = it }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(fill)
            .drawWithContent {
                drawContent()
                val p = ripple.value
                if (p > 0f && p < 1f) {
                    drawCircle(
                        color = glow.copy(alpha = (1f - p) * 0.55f),
                        radius = p * maxOf(size.width, size.height),
                        center = rippleAt,
                    )
                }
            }
            .border(if (pressed) 2.5.dp else 1.5.dp, glow.copy(alpha = glowAlpha), shape)
            .pointerInput(repeat) {
                detectTapGestures(
                    onPress = { offset ->
                        pressed = true
                        rippleAt = offset
                        scope.launch {
                            ripple.snapTo(0.001f)
                            ripple.animateTo(1f, tween(520))
                        }
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        fire.value(offset, sizePx)
                        if (repeat) {
                            coroutineScope {
                                val job = launch {
                                    delay(420)
                                    while (true) {
                                        fire.value(offset, sizePx)
                                        delay(115)
                                    }
                                }
                                tryAwaitRelease()
                                job.cancel()
                            }
                        } else {
                            tryAwaitRelease()
                        }
                        pressed = false
                    },
                )
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
fun NeonButton(
    label: String,
    modifier: Modifier = Modifier,
    glow: Color = Neon.Blue,
    repeat: Boolean = false,
    shape: Shape = RoundedCornerShape(16.dp),
    fontSize: Int = 15,
    pad: Dp = 14.dp,
    onFire: () -> Unit,
) {
    NeonSurface(
        modifier = modifier,
        shape = shape,
        glow = glow,
        fill = Brush.linearGradient(listOf(glow.copy(alpha = 0.24f), Neon.Panel)),
        repeat = repeat,
        onFire = { _, _ -> onFire() },
    ) {
        Text(
            label,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = fontSize.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = pad, horizontal = 8.dp),
        )
    }
}

@Composable
fun NeonCircle(label: String, glow: Color, size: Dp, fontSize: Int = 14, pulse: Boolean = false, onFire: () -> Unit) {
    val t = rememberInfiniteTransition(label = "pulse")
    val s by t.animateFloat(
        initialValue = 1f,
        targetValue = if (pulse) 1.14f else 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "s",
    )
    NeonSurface(
        modifier = Modifier.size(size).graphicsLayer {
            scaleX = s
            scaleY = s
        },
        shape = CircleShape,
        glow = glow,
        fill = Brush.radialGradient(listOf(glow.copy(alpha = 0.30f), Neon.Panel)),
        repeat = false,
        onFire = { _, _ -> onFire() },
    ) {
        Text(label, color = Color.White, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Vertical pill: top half = up, bottom half = down. Holding repeats. */
@Composable
fun Rocker(label: String, colors: List<Color>, onUp: () -> Unit, onDown: () -> Unit) {
    NeonSurface(
        modifier = Modifier.width(70.dp).height(170.dp),
        shape = RoundedCornerShape(35.dp),
        glow = colors.first(),
        fill = Brush.verticalGradient(colors.map { it.copy(alpha = 0.80f) }),
        repeat = true,
        onFire = { off, size -> if (off.y < size.height / 2f) onUp() else onDown() },
    ) {
        Column(
            Modifier.fillMaxSize().padding(vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("+", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("−", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun Waveform(active: Boolean) {
    val t = rememberInfiniteTransition(label = "wave")
    val peaks = listOf(0.35f, 0.7f, 1f, 0.6f, 0.9f, 0.45f, 0.75f)
    Row(
        Modifier.height(40.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        peaks.forEachIndexed { i, peak ->
            val h by t.animateFloat(
                initialValue = 0.2f,
                targetValue = peak,
                animationSpec = infiniteRepeatable(tween(420 + i * 70, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "bar$i",
            )
            val amp = if (active) 1f else 0.5f
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight(h * amp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Brush.verticalGradient(listOf(Neon.Cyan, Neon.Violet))),
            )
        }
    }
}

/** Wide rounded pad with arrows and an OK centre, like a TV remote. Hold an arrow to repeat. */
@Composable
fun StadiumPad(onKey: (String) -> Unit) {
    val cb = rememberUpdatedState(onKey)
    NeonSurface(
        modifier = Modifier.fillMaxWidth().aspectRatio(2.1f),
        shape = RoundedCornerShape(50),
        glow = Neon.Orange,
        fill = Brush.radialGradient(listOf(Neon.Orange.copy(alpha = 0.22f), Neon.Panel)),
        repeat = true,
        onFire = { off, size ->
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            val dx = off.x - w / 2f
            val dy = off.y - h / 2f
            val key = when {
                sqrt(dx * dx + dy * dy) < h * 0.19f -> Commands.OK
                abs(dx) / (w / 2f) > abs(dy) / (h / 2f) -> if (dx > 0) Commands.RIGHT else Commands.LEFT
                else -> if (dy > 0) Commands.DOWN else Commands.UP
            }
            cb.value(key)
        },
    ) {
        val arrow = Neon.Orange
        Text("▲", Modifier.align(Alignment.TopCenter).padding(top = 14.dp), color = arrow, fontSize = 24.sp)
        Text("▼", Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), color = arrow, fontSize = 24.sp)
        Text("◀", Modifier.align(Alignment.CenterStart).padding(start = 30.dp), color = arrow, fontSize = 28.sp)
        Text("▶", Modifier.align(Alignment.CenterEnd).padding(end = 30.dp), color = arrow, fontSize = 28.sp)
        Box(
            Modifier
                .fillMaxHeight(0.38f)
                .aspectRatio(1f)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Neon.Orange.copy(alpha = 0.55f), Color(0xFF1A1208))))
                .border(2.dp, Neon.Orange, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("OK", color = Neon.Orange, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
    }
}

@Composable
fun QuickTile(glow: Color, modifier: Modifier, onFire: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    NeonSurface(
        modifier = modifier.height(66.dp),
        shape = RoundedCornerShape(18.dp),
        glow = glow,
        fill = Brush.linearGradient(listOf(glow.copy(alpha = 0.20f), Neon.Panel)),
        repeat = false,
        onFire = { _, _ -> onFire() },
        content = content,
    )
}

@Composable
fun LangChip(label: String, tag: String, selected: String, onPick: (String) -> Unit) {
    val on = tag == selected
    NeonButton(
        label = label,
        glow = if (on) Neon.Cyan else Neon.Muted,
        shape = RoundedCornerShape(12.dp),
        fontSize = 12,
        pad = 6.dp,
    ) { onPick(tag) }
}

@Composable
fun NeonRemoteScreen(vm: MainViewModel, onVoice: () -> Unit, onKeypad: () -> Unit) {
    val connection by vm.connection.collectAsState()
    val caps by vm.caps.collectAsState()
    val status by vm.status.collectAsState()
    val voice by vm.voiceText.collectAsState()
    val listening by vm.listening.collectAsState()
    val lang by vm.voiceLang.collectAsState()
    val connected = connection is RemoteClient.State.Connected
    val name = (connection as? RemoteClient.State.Connected)?.receiver?.name?.uppercase() ?: "NOT CONNECTED"

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (connected) Neon.Green else Neon.Red))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (connected) "Connected" else "Open the Devices tab to connect",
                        color = if (connected) Neon.Green else Neon.Red,
                        fontSize = 14.sp,
                    )
                }
            }
            NeonCircle("⏻", Neon.Red, 56.dp, fontSize = 22) { vm.fire(Commands.POWER) }
        }

        caps?.let {
            if (!it.accessibility) {
                Text(
                    "Accessibility is OFF on the TV box: Back, Home, D-pad, Touchpad and Keyboard cannot work yet. On the TV open HAYAT Receiver > Open Accessibility settings > turn it On. Volume, media, apps and voice search already work.",
                    color = Neon.Orange,
                    fontSize = 13.sp,
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("D-PAD  (mouse: Touchpad tab)", color = Neon.Muted, fontSize = 12.sp)
            NeonButton("RECENTS", glow = Neon.Blue, shape = RoundedCornerShape(10.dp), fontSize = 12, pad = 8.dp) { vm.fire(Commands.RECENTS) }
        }

        StadiumPad { vm.fire(it) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Rocker("Vo", listOf(Neon.Green, Neon.Cyan, Neon.Blue), { vm.fire(Commands.VOL_UP) }, { vm.fire(Commands.VOL_DOWN) })
            Column(
                Modifier.weight(1f).padding(horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NeonCircle("Mute", Neon.Cyan, 58.dp, fontSize = 13) { vm.fire(Commands.MUTE) }
                    Waveform(listening)
                    NeonCircle("Mic", Neon.Blue, 58.dp, fontSize = 13, pulse = listening) { onVoice() }
                }
                Text(if (listening) "Listening…" else "Voice Search", color = Neon.Blue, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LangChip("EN", "en-IN", lang) { vm.setVoiceLang(it) }
                    LangChip("اردو", "ur-PK", lang) { vm.setVoiceLang(it) }
                    LangChip("हिन्दी", "hi-IN", lang) { vm.setVoiceLang(it) }
                }
            }
            Rocker("TRK", listOf(Neon.Magenta, Neon.Violet), { vm.fire(Commands.NEXT) }, { vm.fire(Commands.PREV) })
        }

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Neon.Panel)
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            NeonButton("⏮", Modifier.weight(1f), Neon.Violet, fontSize = 18) { vm.fire(Commands.PREV) }
            NeonButton("⏪", Modifier.weight(1f), Neon.Cyan, fontSize = 18) { vm.fire(Commands.REWIND) }
            NeonButton("▶", Modifier.weight(1f), Neon.Green, fontSize = 18) { vm.fire(Commands.PLAY) }
            NeonButton("⏸", Modifier.weight(1f), Neon.Orange, fontSize = 18) { vm.fire(Commands.PAUSE) }
            NeonButton("⏩", Modifier.weight(1f), Neon.Cyan, fontSize = 18) { vm.fire(Commands.FORWARD) }
            NeonButton("⏭", Modifier.weight(1f), Neon.Violet, fontSize = 18) { vm.fire(Commands.NEXT) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("QUICK APPS", color = Neon.Muted, fontSize = 12.sp)
            Text("KEYPAD", color = Neon.Muted, fontSize = 12.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile(Neon.Red, Modifier.weight(1f), { vm.openQuick("netflix") }) {
                Text("N", color = Neon.Red, fontSize = 34.sp, fontWeight = FontWeight.Black)
            }
            QuickTile(Neon.Red, Modifier.weight(1f), { vm.openQuick("youtube") }) {
                Text("▶", color = Neon.Red, fontSize = 30.sp)
            }
            QuickTile(Neon.Blue, Modifier.weight(1f), { vm.openQuick("disney") }) {
                Text("Disney+", color = Color(0xFF8FB8FF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            QuickTile(Neon.Cyan, Modifier.weight(1f), { onKeypad() }) {
                Text("⌨", color = Neon.Cyan, fontSize = 28.sp)
            }
        }

        voice?.let { Text(it, color = Neon.Cyan, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        status?.let { Text(it, color = Neon.Red, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
    }
}

@Composable
fun KeyboardScreen(vm: MainViewModel) {
    val editing by vm.editing.collectAsState()
    val remoteText by vm.remoteText.collectAsState()
    val status by vm.status.collectAsState()
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }

    // When a TV text box gets focus (or this tab opens) the phone keyboard opens by itself.
    LaunchedEffect(editing) {
        if (editing) text = remoteText
        delay(200)
        try {
            focus.requestFocus()
        } catch (e: Exception) {
            // not laid out yet
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Phone keyboard", color = Neon.Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            if (editing) "TV text box detected. Type below: it appears on the TV as you type." else "Open a search box on the TV and this keyboard opens by itself. Or type here after clicking a text box.",
            fontSize = 13.sp,
            color = if (editing) Neon.Green else Neon.Muted,
        )
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                vm.type(it)
            },
            label = { Text("Type here") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.fire(Commands.ENTER) }),
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp).focusRequester(focus),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonButton("Clear", Modifier.weight(1f), Neon.Muted) {
                text = ""
                vm.type("")
            }
            NeonButton("OK / Select", Modifier.weight(1f), Neon.Blue) { vm.fire(Commands.OK) }
            NeonButton("Enter ⏎", Modifier.weight(1f), Neon.Green) { vm.fire(Commands.ENTER) }
        }
        Text(
            "Enter needs a rooted TV box. Without root, press OK on the search button from the Remote tab.",
            fontSize = 12.sp,
            color = Neon.Muted,
        )
        status?.let { Text(it, color = Neon.Red, fontSize = 13.sp) }
    }
}
