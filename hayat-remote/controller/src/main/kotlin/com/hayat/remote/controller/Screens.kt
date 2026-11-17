package com.hayat.remote.controller

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hayat.remote.core.Commands
import com.hayat.remote.core.ui.GlassCard
import kotlin.math.abs

// ---------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------

@Composable
fun StatusChip(connection: RemoteClient.State, modifier: Modifier = Modifier) {
    val label: String
    val color: Color
    when (connection) {
        is RemoteClient.State.Connected -> {
            label = connection.receiver.name
            color = Neon.Green
        }
        is RemoteClient.State.Connecting -> {
            label = "Connecting…"
            color = Neon.Violet
        }
        is RemoteClient.State.Failed -> {
            label = "Disconnected"
            color = Neon.Red
        }
        is RemoteClient.State.Disconnected -> {
            label = "Not connected"
            color = Neon.Red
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
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Animated glass button used on the secondary tabs. */
@Composable
fun HoldButton(label: String, modifier: Modifier = Modifier, repeat: Boolean = false, onFire: () -> Unit) {
    NeonButton(label, modifier, Neon.Blue, repeat, onFire = onFire)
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

    DisposableEffect(Unit) {
        vm.setMouse(true)
        onDispose { vm.setMouse(false) }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Touchpad / Mouse", color = Neon.Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "Drag to move the cursor on the TV. Tap = click. Touch, hold, release = long press. Two fingers up/down = scroll.",
            fontSize = 13.sp,
            color = Neon.Muted,
        )
        if (caps?.accessibility == false) {
            Text("Accessibility is OFF on the TV box, so the cursor will not appear.", color = Neon.Orange, fontSize = 13.sp)
        }
        val padShape = RoundedCornerShape(28.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(padShape)
                .background(Brush.linearGradient(listOf(Neon.Blue.copy(alpha = 0.20f), Neon.Violet.copy(alpha = 0.12f))))
                .border(2.dp, Brush.linearGradient(listOf(Neon.Blue, Neon.Violet)), padShape)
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
            Text("TOUCHPAD", color = Color.White.copy(alpha = 0.22f), fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Speed", color = Color.White, fontSize = 14.sp)
            Slider(
                value = sens,
                onValueChange = { vm.setSensitivity(it) },
                valueRange = 1f..5f,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonButton("Click", Modifier.weight(1f), Neon.Cyan) { vm.fire(Commands.CLICK) }
            NeonButton("◀ Back", Modifier.weight(1f), Neon.Orange) { vm.fire(Commands.BACK) }
            NeonButton("⌂ Home", Modifier.weight(1f), Neon.Violet) { vm.fire(Commands.HOME) }
        }
        status?.let { Text(it, color = Neon.Red, fontSize = 13.sp) }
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
    val connected = connection is RemoteClient.State.Connected

    LaunchedEffect(connected) {
        if (connected && apps.isEmpty()) vm.loadApps()
    }

    val shown = apps.filter { it.name.contains(query.trim(), ignoreCase = true) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("TV apps", color = Neon.Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                NeonButton("Refresh", glow = Neon.Blue, shape = RoundedCornerShape(12.dp), fontSize = 13, pad = 8.dp) { vm.loadApps() }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search apps") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!connected) Text("Connect to a TV box first (Devices tab).", color = Neon.Red, fontSize = 13.sp)
            if (connected && apps.isEmpty()) Text("Loading apps from the TV box…", fontSize = 13.sp, color = Neon.Muted)
            status?.let { Text(it, color = Neon.Red, fontSize = 13.sp) }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(96.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(shown, key = { it.pkg }) { a ->
                NeonSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    glow = Neon.Violet,
                    fill = Brush.linearGradient(listOf(Neon.Violet.copy(alpha = 0.20f), Neon.Panel)),
                    repeat = false,
                    onFire = { _, _ -> vm.launchApp(a.pkg) },
                ) {
                    Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Neon.Blue, Neon.Violet))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(a.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        }
                        Text(
                            a.name,
                            color = Color.White,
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
                Text("TV boxes", color = Neon.Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                StatusChip(connection)
            }
        }

        items(receivers, key = { it.id }) { r ->
            val active = r.id == activeId
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    r.name + if (active) "  ● connected" else "",
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) Neon.Green else Color.White,
                )
                Text("${r.host}:${r.port}", fontSize = 12.sp, color = Neon.Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    if (active) {
                        NeonButton("Disconnect", glow = Neon.Orange, fontSize = 13, pad = 8.dp) { vm.disconnect() }
                    } else {
                        NeonButton("Connect", glow = Neon.Green, fontSize = 13, pad = 8.dp) { if (!busy) vm.connect(r) }
                    }
                    NeonButton("Forget", glow = Neon.Red, fontSize = 13, pad = 8.dp) { vm.forget(r) }
                }
            }
        }
        if (receivers.isEmpty()) {
            item { Text("No TV box paired yet. Pair one below.", color = Neon.Muted) }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Add a TV box", fontWeight = FontWeight.SemiBold, color = Color.White)
                Text(
                    "Open HAYAT Receiver on the TV box, then scan its QR code and enter the PIN.",
                    fontSize = 12.sp,
                    color = Neon.Muted,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                Button(onClick = onScan, enabled = !busy) { Text("Scan QR code") }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Pair manually", fontWeight = FontWeight.SemiBold, color = Color.White)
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
            item { Text("Receivers seen on this Wi-Fi", fontWeight = FontWeight.SemiBold, color = Color.White) }
            items(discovered, key = { it.name }) { d ->
                Text("${d.name}  ${d.host}:${d.port}", fontSize = 12.sp, color = Neon.Muted)
            }
        }

        item { Text("Log", fontWeight = FontWeight.SemiBold, color = Color.White) }
        items(log.asReversed().take(30)) { line ->
            Text(line, fontSize = 12.sp, color = Neon.Muted)
        }
    }
}
