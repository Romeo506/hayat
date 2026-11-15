package com.hayat.remote.controller

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hayat.remote.core.Commands
import com.hayat.remote.core.ui.GlassCard
import com.hayat.remote.core.ui.HayatTheme
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HayatTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ControllerApp()
                }
            }
        }
    }
}

@Composable
fun ControllerApp(vm: MainViewModel = viewModel()) {
    val receivers by vm.receivers.collectAsState()
    val connection by vm.connection.collectAsState()
    val pending by vm.pending.collectAsState()
    val busy by vm.busy.collectAsState()
    val message by vm.message.collectAsState()
    val log by vm.log.collectAsState()
    val discovered by vm.discovered.collectAsState()

    val scan = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { vm.onQrText(it) }
    }

    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("48555") }
    var code by remember { mutableStateOf("") }
    var manualPin by remember { mutableStateOf("") }

    val statusText = when (val c = connection) {
        is RemoteClient.State.Disconnected -> "Not connected"
        is RemoteClient.State.Connecting -> "Connecting to ${c.name}…"
        is RemoteClient.State.Connected -> "Connected to ${c.receiver.name}"
        is RemoteClient.State.Failed -> "Disconnected: ${c.reason}"
    }
    val connected = connection is RemoteClient.State.Connected

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("HAYAT REMOTE", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text("Phase 1: secure pairing and transport", style = MaterialTheme.typography.bodySmall)
        }

        message?.let { m ->
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(m, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { vm.dismissMessage() }) { Text("Dismiss") }
                }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Connection", style = MaterialTheme.typography.titleMedium)
                Text(statusText, color = if (connected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
                if (connected) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { vm.send(Commands.PING) }, enabled = !busy) { Text("Ping") }
                        Button(onClick = { vm.send(Commands.CAPS) }, enabled = !busy) { Text("Capabilities") }
                        OutlinedButton(onClick = { vm.disconnect() }) { Text("Disconnect") }
                    }
                }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Pair a receiver", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Open HAYAT REMOTE Receiver on the TV box, then scan the QR code it shows and enter the PIN.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                Button(
                    onClick = {
                        scan.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setPrompt("Scan the pairing code on your TV")
                                .setBeepEnabled(false)
                                .setOrientationLocked(false),
                        )
                    },
                    enabled = !busy,
                ) { Text("Scan QR code") }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Pair manually", style = MaterialTheme.typography.titleMedium)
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
            item { Text("Receivers seen on this network", style = MaterialTheme.typography.titleSmall) }
            items(discovered, key = { it.name }) { d ->
                Text("${d.name}  ${d.host}:${d.port}", style = MaterialTheme.typography.bodySmall)
            }
        }

        item { Text("Paired receivers", style = MaterialTheme.typography.titleSmall) }
        if (receivers.isEmpty()) {
            item { Text("None yet.", style = MaterialTheme.typography.bodySmall) }
        }
        items(receivers, key = { it.id }) { r ->
            GlassCard(Modifier.fillMaxWidth()) {
                Text(r.name, style = MaterialTheme.typography.titleSmall)
                Text("${r.host}:${r.port}", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Button(onClick = { vm.connect(r) }, enabled = !busy) { Text("Connect") }
                    OutlinedButton(onClick = { vm.forget(r) }) { Text("Forget") }
                }
            }
        }

        item { Text("Log", style = MaterialTheme.typography.titleSmall) }
        items(log.asReversed().take(30)) { line ->
            Text(line, style = MaterialTheme.typography.bodySmall)
        }
    }

    pending?.let { p ->
        var pin by remember(p) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { vm.cancelPending() },
            title = { Text("Enter the PIN shown on the TV") },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    label = { Text("6-digit PIN") },
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.pair(p, pin) }, enabled = pin.length == 6 && !busy) { Text("Pair") }
            },
            dismissButton = { TextButton(onClick = { vm.cancelPending() }) { Text("Cancel") } },
        )
    }
}
