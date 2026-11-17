package com.hayat.remote.controller

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hayat.remote.core.Commands
import com.hayat.remote.core.ui.GlassCard
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------

@Composable
fun StatusChip(connection: RemoteClient.State, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val label: String
    val color: Color
    when (connection) {
        is RemoteClient.State.Connected -> {
            label = connection.receiver.name
            color = c.tertiary
        }
        is RemoteClient.State.Connecting -> {
            label = "Connecting…"
            color = c.secondary
        }
        is RemoteClient.State.Failed -> {
            label = "Disconnected"
            color = c.error
        }
        is RemoteClient.State.Disconnected -> {
            label = "Not connected"
            color = c.error
        }
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, color = c.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Glass button. With repeat = true, holding it keeps firing (volume, D-pad). */
@Composable
fun HoldButton(label: String, modifier: Modifier = Modifier, repeat: Boolean = false, onFire: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val c = MaterialTheme.colorScheme
    val fire = rememberUpdatedState(onFire)
    var pressed by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        c.primary.copy(alpha = if (pressed) 0.55f else 0.22f),
                        c.secondary.copy(alpha = if (pressed) 0.55f else 0.14f),
                    ),
                ),
            )
            .border(1.dp, c.primary.copy(alpha = 0.5f), shape)
            .pointerInput(repeat) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        fire.value()
                        if (repeat) {
                            coroutineScope {
                                val job = launch {
                                    delay(400)
                                    while (true) {
                                        fire.value()
                                        delay(110)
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
            }
            .padding(vertical = 14.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = c.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = TextAlign.Center)
    }
}

/** Big circular D-pad: tap a direction or the OK centre; hold a direction to repeat. */
@Composable
fun DPad(modifier: Modifier = Modifier, onKey: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val cb = rememberUpdatedState(onKey)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(c.primary.copy(alpha = 0.30f), c.secondary.copy(alpha = 0.12f), c.surface)))
            .border(2.dp, Brush.sweepGradient(listOf(c.primary, c.secondary, c.tertiary, c.primary)), CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { offset ->
                        val w = size.width.toFloat()
                        val mid = w / 2f
                        val dx = offset.x - mid
                        val dy = offset.y - mid
                        val dist = sqrt(dx * dx + dy * dy)
                        val key = when {
                            dist < w * 0.18f -> Commands.OK
                            abs(dx) > abs(dy) -> if (dx > 0) Commands.RIGHT else Commands.LEFT
                            else -> if (dy > 0) Commands.DOWN else Commands.UP
                        }
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        cb.value(key)
                        if (key != Commands.OK) {
                            coroutineScope {
                                val job = launch {
                                    delay(450)
                                    while (true) {
                                        cb.value(key)
                                        delay(130)
                                    }
                                }
                                tryAwaitRelease()
                                job.cancel()
                            }
                        } else {
                            tryAwaitRelease()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text("▲", Modifier.align(Alignment.TopCenter).padding(top = 22.dp), fontSize = 28.sp, color = c.primary)
        Text("▼", Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp), fontSize = 28.sp, color = c.primary)
        Text("◀", Modifier.align(Alignment.CenterStart).padding(start = 22.dp), fontSize = 28.sp, color = c.primary)
        Text("▶", Modifier.align(Alignment.CenterEnd).padding(end = 22.dp), fontSize = 28.sp, color = c.primary)
        Box(
            Modifier
                .fillMaxSize(0.36f)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(c.primary, c.secondary))),
            contentAlignment = Alignment.Center,
        ) {
            Text("OK", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        }
    }
}

// ---------------------------------------------------------------------------------------
// Remote tab
// ---------------------------------------------------------------------------------------

@Composable
fun RemoteScreen(vm: MainViewModel, onVoice: () -> Unit) {
    val connection by vm.connection.collectAsState()
    val caps by vm.caps.collectAsState()
    val status by vm.status.collectAsState()
    val voice by vm.voiceText.collectAsState()
    val connected = connection is RemoteClient.State.Connected
    val c = MaterialTheme.colorScheme

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("HAYAT REMOTE", style = MaterialTheme.typography.titleLarge, color = c.primary, fontWeight = FontWeight.Bold)
            StatusChip(connection)
        }

        if (!connected) {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Not connected to a TV box. Open the Devices tab to pair or connect.", color = c.onSurface)
            }
        }
        caps?.let {
            if (!it.accessibility) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(
                        "Accessibility is OFF on the TV box, so Back, Home, D-pad, Touchpad and Keyboard cannot work yet. On the TV open HAYAT Receiver and tap \"Open Accessibility settings\". Volume, media and apps work already.",
                        color = c.error,
                        fontSize = 13.sp,
                    )
                    OutlinedButton(onClick = { vm.refreshCaps() }, modifier = Modifier.padding(top = 8.dp)) { Text("Check again") }
                }
            }
        }

        DPad(Modifier.fillMaxWidth(0.82f)) { vm.fire(it) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HoldButton("◀ Back", Modifier.weight(1f)) { vm.fire(Commands.BACK) }
            HoldButton("⌂ Home", Modifier.weight(1f)) { vm.fire(Commands.HOME) }
            HoldButton("☰ Menu", Modifier.weight(1f)) { vm.fire(Commands.MENU) }
            HoldButton("❐ Apps", Modifier.weight(1f)) { vm.fire(Commands.RECENTS) }
        }

        GlassCard(Modifier.fillMaxWidth()) {
            Text("Volume", fontWeight = FontWeight.SemiBold, color = c.onSurface)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HoldButton("🔉  −", Modifier.weight(1f), repeat = true) { vm.fire(Commands.VOL_DOWN) }
                HoldButton("🔇 Mute", Modifier.weight(1f)) { vm.fire(Commands.MUTE) }
                HoldButton("🔊  +", Modifier.weight(1f), repeat = true) { vm.fire(Commands.VOL_UP) }
            }
        }

        GlassCard(Modifier.fillMaxWidth()) {
            Text("Media", fontWeight = FontWeight.SemiBold, color = c.onSurface)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoldButton("⏮", Modifier.weight(1f)) { vm.fire(Commands.PREV) }
                HoldButton("⏪", Modifier.weight(1f)) { vm.fire(Commands.REWIND) }
                HoldButton("⏯", Modifier.weight(1.3f)) { vm.fire(Commands.PLAY_PAUSE) }
                HoldButton("⏩", Modifier.weight(1f)) { vm.fire(Commands.FORWARD) }
                HoldButton("⏭", Modifier.weight(1f)) { vm.fire(Commands.NEXT) }
            }
            HoldButton("⏹ Stop", Modifier.fillMaxWidth().padding(top = 8.dp)) { vm.fire(Commands.STOP) }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.horizontalGradient(listOf(c.primary, c.secondary)))
                .clickable { onVoice() }
                .padding(vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("🎤  Voice command", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        Text(
            "Try: “volume up 3”, “mute”, “go home”, “open YouTube”, “type hello”",
            fontSize = 12.sp,
            color = c.onSurface.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
        )
        voice?.let { Text(it, color = c.tertiary, fontSize = 14.sp, textAlign = TextAlign.Center) }
        status?.let { Text(it, color = c.error, fontSize = 13.sp, textAlign = TextAlign.Center) }
    }
}

// ---------------------------------------------------------------------------------------
// Touchpad / mouse tab
// ---------------------------------------------------------------------------------------

@Composable
fun TouchpadScreen(vm: MainViewModel) {
    val sens by vm.sensitivity.collectAsState()
    val status by vm.status.collectAsState()
    val caps by vm.caps.collectAsState()
    val sensState = rememberUpdatedState(sens)
    val c = MaterialTheme.colorScheme

    DisposableEffect(Unit) {
        vm.setMouse(true)
        onDispose { vm.setMouse(false) }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Touchpad / Mouse", style = MaterialTheme.typography.titleLarge, color = c.primary, fontWeight = FontWeight.Bold)
        Text(
            "Drag to move the cursor on the TV. Tap = click. Touch, hold, release = long press. Two fingers up/down = scroll.",
            fontSize = 13.sp,
            color = c.onSurface.copy(alpha = 0.8f),
        )
        if (caps?.accessibility == false) {
            Text("Accessibility is OFF on the TV box, so the cursor will not appear.", color = c.error, fontSize = 13.sp)
        }
        val padShape = RoundedCornerShape(28.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(padShape)
                .background(Brush.linearGradient(listOf(c.primary.copy(alpha = 0.18f), c.secondary.copy(alpha = 0.10f))))
                .border(2.dp, Brush.linearGradient(listOf(c.primary, c.secondary)), padShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startTime = down.uptimeMillis
                        var lastTime = startTime
                        var moved = 0f
                        var scrolled = false
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                scrolled = true
                                val dy = pressed.map { it.positionChange().y }.average().toFloat()
                                if (dy != 0f) vm.scroll(dy)
                            } else if (pressed.size == 1 && !scrolled) {
                                val d = pressed[0].positionChange()
                                moved += abs(d.x) + abs(d.y)
                                if (d.x != 0f || d.y != 0f) vm.mouseMove(d.x * sensState.value, d.y * sensState.value)
                            }
                            event.changes.forEach { it.consume() }
                            lastTime = event.changes.maxOf { it.uptimeMillis }
                        } while (event.changes.any { it.pressed })
                        if (!scrolled && moved < 24f) {
                            if (lastTime - startTime > 550) vm.fire(Commands.LONG_CLICK) else vm.fire(Commands.CLICK)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("TOUCHPAD", color = c.onSurface.copy(alpha = 0.25f), fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Speed", color = c.onSurface, fontSize = 14.sp)
            Slider(
                value = sens,
                onValueChange = { vm.setSensitivity(it) },
                valueRange = 1f..5f,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HoldButton("Click", Modifier.weight(1f)) { vm.fire(Commands.CLICK) }
            HoldButton("◀ Back", Modifier.weight(1f)) { vm.fire(Commands.BACK) }
            HoldButton("⌂ Home", Modifier.weight(1f)) { vm.fire(Commands.HOME) }
        }
        status?.let { Text(it, color = c.error, fontSize = 13.sp) }
    }
}

// ---------------------------------------------------------------------------------------
// TV apps tab
// ---------------------------------------------------------------------------------------

@Composable
fun AppsScreen(vm: MainViewModel) {
    val apps by vm.apps.collectAsState()
    val connection by vm.connection.collectAsState()
    val status by vm.status.collectAsState()
    var query by remember { mutableStateOf("") }
    val c = MaterialTheme.colorScheme
    val connected = connection is RemoteClient.State.Connected

    LaunchedEffect(connected) {
        if (connected && apps.isEmpty()) vm.loadApps()
    }

    val shown = apps.filter { it.name.contains(query.trim(), ignoreCase = true) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("TV apps", style = MaterialTheme.typography.titleLarge, color = c.primary, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { vm.loadApps() }, enabled = connected) { Text("Refresh") }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search apps") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!connected) Text("Connect to a TV box first (Devices tab).", color = c.error, fontSize = 13.sp)
            if (connected && apps.isEmpty()) Text("Loading apps from the TV box…", fontSize = 13.sp, color = c.onSurface.copy(alpha = 0.7f))
            status?.let { Text(it, color = c.error, fontSize = 13.sp) }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(96.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(shown, key = { it.pkg }) { a ->
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(listOf(c.primary.copy(alpha = 0.16f), c.secondary.copy(alpha = 0.10f))))
                        .clickable { vm.launchApp(a.pkg) }
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(52.dp).clip(CircleShape).background(Brush.linearGradient(listOf(c.primary, c.secondary))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(a.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    }
                    Text(
                        a.name,
                        color = c.onSurface,
                        fontSize = 12.sp,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------
// Keyboard tab
// ---------------------------------------------------------------------------------------

@Composable
fun KeyboardScreen(vm: MainViewModel) {
    var text by remember { mutableStateOf("") }
    val status by vm.status.collectAsState()
    val c = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Phone keyboard", style = MaterialTheme.typography.titleLarge, color = c.primary, fontWeight = FontWeight.Bold)
        Text(
            "On the TV, open a search box and click it so the cursor blinks inside. Then type here: the text appears on the TV as you type.",
            fontSize = 13.sp,
            color = c.onSurface.copy(alpha = 0.8f),
        )
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                vm.type(it)
            },
            label = { Text("Type here") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HoldButton("Clear", Modifier.weight(1f)) {
                text = ""
                vm.type("")
            }
            HoldButton("OK / Select", Modifier.weight(1f)) { vm.fire(Commands.OK) }
            HoldButton("Enter ⏎", Modifier.weight(1f)) { vm.fire(Commands.ENTER) }
        }
        Text(
            "Enter needs a rooted TV box. Without root, press OK on the search button using the Remote or Touchpad tab.",
            fontSize = 12.sp,
            color = c.onSurface.copy(alpha = 0.6f),
        )
        status?.let { Text(it, color = c.error, fontSize = 13.sp) }
    }
}

// ---------------------------------------------------------------------------------------
// Devices tab (several TV boxes)
// ---------------------------------------------------------------------------------------

@Composable
fun DevicesScreen(vm: MainViewModel, onScan: () -> Unit) {
    val receivers by vm.receivers.collectAsState()
    val connection by vm.connection.collectAsState()
    val busy by vm.busy.collectAsState()
    val discovered by vm.discovered.collectAsState()
    val log by vm.log.collectAsState()
    val c = MaterialTheme.colorScheme

    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("48555") }
    var code by remember { mutableStateOf("") }
    var manualPin by remember { mutableStateOf("") }

    val activeId = (connection as? RemoteClient.State.Connected)?.receiver?.id

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("TV boxes", style = MaterialTheme.typography.titleLarge, color = c.primary, fontWeight = FontWeight.Bold)
                StatusChip(connection)
            }
        }

        items(receivers, key = { it.id }) { r ->
            val active = r.id == activeId
            GlassCard(Modifier.fillMaxWidth()) {
                Text(r.name + if (active) "  ● connected" else "", fontWeight = FontWeight.SemiBold, color = if (active) c.tertiary else c.onSurface)
                Text("${r.host}:${r.port}", fontSize = 12.sp, color = c.onSurface.copy(alpha = 0.7f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    if (active) {
                        OutlinedButton(onClick = { vm.disconnect() }) { Text("Disconnect") }
                    } else {
                        Button(onClick = { vm.connect(r) }, enabled = !busy) { Text("Connect") }
                    }
                    OutlinedButton(onClick = { vm.forget(r) }) { Text("Forget") }
                }
            }
        }
        if (receivers.isEmpty()) {
            item { Text("No TV box paired yet. Pair one below.", color = c.onSurface.copy(alpha = 0.8f)) }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Add a TV box", fontWeight = FontWeight.SemiBold, color = c.onSurface)
                Text(
                    "Open HAYAT Receiver on the TV box, then scan its QR code and enter the PIN.",
                    fontSize = 12.sp,
                    color = c.onSurface.copy(alpha = 0.7f),
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                Button(onClick = onScan, enabled = !busy) { Text("Scan QR code") }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Pair manually", fontWeight = FontWeight.SemiBold, color = c.onSurface)
                OutlinedTextField(host, { host = it }, label = { Text("IP address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    port, { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(code, { code = it }, label = { Text("Pairing code (shown on TV)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    manualPin, { manualPin = it.filter(Char::isDigit).take(6) }, label = { Text("6-digit PIN") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { vm.pairManual(host, port, code, manualPin) },
                    enabled = !busy && manualPin.length == 6,
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text("Pair") }
            }
        }

        if (discovered.isNotEmpty()) {
            item { Text("Receivers seen on this Wi-Fi", fontWeight = FontWeight.SemiBold, color = c.onSurface) }
            items(discovered, key = { it.name }) { d ->
                Text("${d.name}  ${d.host}:${d.port}", fontSize = 12.sp, color = c.onSurface.copy(alpha = 0.8f))
            }
        }

        item { Text("Log", fontWeight = FontWeight.SemiBold, color = c.onSurface) }
        items(log.asReversed().take(30)) { line ->
            Text(line, fontSize = 12.sp, color = c.onSurface.copy(alpha = 0.8f))
        }
    }
}
