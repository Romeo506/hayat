package com.hayat.remote.receiver

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.hayat.remote.core.ui.GlassCard
import com.hayat.remote.core.ui.HayatTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.startForegroundService(this, Intent(this, ReceiverService::class.java))
        setContent {
            HayatTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ReceiverScreen()
                }
            }
        }
    }
}

object QrUtil {
    fun bitmap(text: String, size: Int): Bitmap {
        val hints = mapOf<EncodeHintType, Any>(
            EncodeHintType.MARGIN to 2,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        )
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val w = m.width
        val h = m.height
        val px = IntArray(w * h) { i -> if (m.get(i % w, i / w)) AndroidColor.BLACK else AndroidColor.WHITE }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}

@Composable
fun ReceiverScreen() {
    val s by ReceiverRuntime.state.collectAsState()
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var a11y by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            a11y = HayatAccessibilityService.instance != null
            delay(1000)
        }
    }
    val live = s.pairUri != null && now < s.pairExpiresAt
    val qr = remember(s.pairUri) { s.pairUri?.let { QrUtil.bitmap(it, 560).asImageBitmap() } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
        contentPadding = PaddingValues(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text("HAYAT REMOTE Receiver", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text("Control this TV box from your phone", style = MaterialTheme.typography.bodySmall)
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Status", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (s.running) "Listening on ${s.ip ?: "no Wi-Fi address"}:${s.port}" else "Not running",
                    color = if (s.running) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                )
                Text("Connected phones: ${s.activeSessions}", style = MaterialTheme.typography.bodySmall)
                s.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Remote control permission", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (a11y) "Accessibility service: ON. Back, Home, D-pad, touchpad and typing are available." else "Accessibility service: OFF. Needed for Back, Home, D-pad, touchpad and typing. Volume, media and app launching work without it.",
                    color = if (a11y) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                if (!a11y) {
                    Text("Turn on HAYAT Receiver in the list that opens.", style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = {
                            try {
                                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (e: Exception) {
                                // No accessibility settings screen on this firmware; open Settings manually.
                            }
                        },
                        modifier = Modifier.padding(top = 8.dp),
                    ) { Text("Open Accessibility settings") }
                }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Pair a phone", style = MaterialTheme.typography.titleMedium)
                if (live && qr != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Image(bitmap = qr, contentDescription = "Pairing QR code", modifier = Modifier.size(260.dp))
                        Column {
                            Text("PIN", style = MaterialTheme.typography.labelLarge)
                            Text(
                                s.pin ?: "",
                                fontSize = 48.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Text("Expires in ${((s.pairExpiresAt - now) / 1000).coerceAtLeast(0)} s", style = MaterialTheme.typography.bodySmall)
                            Text("Manual pairing", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
                            Text("IP ${s.ip}   Port ${s.port}", style = MaterialTheme.typography.bodySmall)
                            Text("Code ${s.pairCode}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                } else {
                    Text(
                        "No active pairing code (expired, used, or locked after wrong PINs).",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                Button(onClick = { ReceiverRuntime.newPairingCode() }, enabled = s.running) { Text("New pairing code") }
            }
        }

        item { Text("Paired phones", style = MaterialTheme.typography.titleSmall) }
        if (s.controllers.isEmpty()) {
            item { Text("None yet.", style = MaterialTheme.typography.bodySmall) }
        }
        items(s.controllers, key = { it.id }) { c ->
            GlassCard(Modifier.fillMaxWidth()) {
                Text(c.name, style = MaterialTheme.typography.titleSmall)
                OutlinedButton(onClick = { ReceiverRuntime.revoke(c.id) }, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Revoke")
                }
            }
        }

        item { Text("Log", style = MaterialTheme.typography.titleSmall) }
        items(s.log.asReversed().take(30)) { line ->
            Text(line, style = MaterialTheme.typography.bodySmall)
        }
    }
}
