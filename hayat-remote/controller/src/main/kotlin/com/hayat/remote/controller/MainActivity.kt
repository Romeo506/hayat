package com.hayat.remote.controller

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hayat.remote.core.ui.HayatTheme
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HayatTheme {
                ControllerApp()
            }
        }
    }
}

private val tabs = listOf("🎮" to "Remote", "🖱" to "Touchpad", "📺" to "Apps", "⌨" to "Keyboard", "📡" to "Devices")

@Composable
fun ControllerApp(vm: MainViewModel = viewModel()) {
    var tab by remember { mutableStateOf(0) }
    val pending by vm.pending.collectAsState()
    val busy by vm.busy.collectAsState()
    val message by vm.message.collectAsState()

    val scan = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { vm.onQrText(it) }
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val list = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        if (result.resultCode == Activity.RESULT_OK && !list.isNullOrEmpty()) vm.onVoice(list)
    }
    val startVoice = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a command, e.g. volume up, or open YouTube")
        try {
            speech.launch(intent)
        } catch (e: ActivityNotFoundException) {
            vm.message.value = "This phone has no speech recognizer app (Google app / Google Speech Services)."
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(t.first, fontSize = 20.sp) },
                        label = { Text(t.second, fontSize = 11.sp) },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> RemoteScreen(vm, startVoice)
                1 -> TouchpadScreen(vm)
                2 -> AppsScreen(vm)
                3 -> KeyboardScreen(vm)
                else -> DevicesScreen(vm) {
                    scan.launch(
                        ScanOptions()
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setPrompt("Scan the pairing code on your TV")
                            .setBeepEnabled(false)
                            .setOrientationLocked(false),
                    )
                }
            }
        }
    }

    message?.let { m ->
        AlertDialog(
            onDismissRequest = { vm.dismissMessage() },
            text = { Text(m) },
            confirmButton = { TextButton(onClick = { vm.dismissMessage() }) { Text("OK") } },
        )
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
