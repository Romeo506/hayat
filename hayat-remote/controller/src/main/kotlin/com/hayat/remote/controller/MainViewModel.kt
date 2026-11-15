package com.hayat.remote.controller

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hayat.remote.core.AckStatus
import com.hayat.remote.core.crypto.Crypto
import com.hayat.remote.core.net.PairingPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ControllerStore(app)
    private val client = RemoteClient(store)

    val receivers = MutableStateFlow<List<PairedReceiver>>(emptyList())
    val connection = client.state
    val pending = MutableStateFlow<PairingPayload?>(null)
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val log = MutableStateFlow<List<String>>(emptyList())
    val discovered = MutableStateFlow<List<NsdDiscovery.Discovered>>(emptyList())

    private val discovery = NsdDiscovery(
        app,
        onFound = { onDiscovered(it) },
        onLost = { name -> discovered.update { list -> list.filter { it.name != name } } },
    )

    init {
        viewModelScope.launch(Dispatchers.IO) {
            receivers.value = runCatching { store.receivers() }.getOrDefault(emptyList())
            discovery.start()
        }
    }

    override fun onCleared() {
        discovery.stop()
        client.disconnect()
    }

    private fun addLog(line: String) {
        val stamp = LocalTime.now().withNano(0).toString()
        log.update { (it + "$stamp  $line").takeLast(100) }
    }

    private fun onDiscovered(d: NsdDiscovery.Discovered) {
        discovered.update { list -> list.filter { it.name != d.name } + d }
        val known = store.receivers().firstOrNull { it.id == d.id }
        if (known != null && (known.host != d.host || known.port != d.port)) {
            store.save(known.copy(host = d.host, port = d.port))
            receivers.value = store.receivers()
            addLog("Updated address of ${known.name} to ${d.host}:${d.port}")
        }
    }

    fun onQrText(text: String) {
        val p = PairingPayload.parse(text)
        if (p == null) message.value = "That QR code is not a HAYAT pairing code." else pending.value = p
    }

    fun cancelPending() {
        pending.value = null
    }

    fun dismissMessage() {
        message.value = null
    }

    fun pairManual(host: String, portText: String, code: String, pin: String) {
        val port = portText.trim().toIntOrNull()
        val secret = runCatching { Crypto.unb64(code.trim()) }.getOrNull()
        if (host.isBlank() || port == null || port !in 1..65535 || secret == null || secret.size != 16) {
            message.value = "Check the address, port and pairing code shown on the TV."
            return
        }
        pair(PairingPayload(null, host.trim(), port, secret, "TV box"), pin)
    }

    fun pair(payload: PairingPayload, pin: String) {
        viewModelScope.launch(Dispatchers.IO) {
            busy.value = true
            try {
                val r = client.pair(payload, pin.trim())
                pending.value = null
                receivers.value = store.receivers()
                addLog("Paired with ${r.name}")
                connectInternal(r)
            } catch (e: Exception) {
                message.value = "Pairing failed: ${RemoteClient.describe(e)}"
                addLog("Pairing failed: ${RemoteClient.describe(e)}")
            } finally {
                busy.value = false
            }
        }
    }

    fun connect(r: PairedReceiver) {
        viewModelScope.launch(Dispatchers.IO) {
            busy.value = true
            try {
                connectInternal(r)
            } finally {
                busy.value = false
            }
        }
    }

    private fun connectInternal(r: PairedReceiver) {
        try {
            client.connect(r)
            addLog("Connected to ${r.name}")
        } catch (e: Exception) {
            message.value = "Connection failed: ${RemoteClient.describe(e)}"
            addLog("Connection failed: ${RemoteClient.describe(e)}")
        }
    }

    fun disconnect() {
        viewModelScope.launch(Dispatchers.IO) {
            client.disconnect()
            addLog("Disconnected")
        }
    }

    fun forget(r: PairedReceiver) {
        viewModelScope.launch(Dispatchers.IO) {
            store.remove(r.id)
            receivers.value = store.receivers()
            addLog("Forgot ${r.name} on this phone. Also revoke this phone on the receiver.")
        }
    }

    /** Sends a command and shows the receiver's own verdict: executed, unsupported or failed. */
    fun send(cmd: String) {
        viewModelScope.launch(Dispatchers.IO) {
            busy.value = true
            try {
                val ack = client.send(cmd)
                val verdict = when (ack.status) {
                    AckStatus.EXECUTED -> "EXECUTED"
                    AckStatus.UNSUPPORTED -> "UNSUPPORTED"
                    AckStatus.FAILED -> "FAILED"
                }
                addLog("$cmd -> $verdict: ${ack.detail}")
            } catch (e: Exception) {
                addLog("$cmd -> no result: ${RemoteClient.describe(e)}")
            } finally {
                busy.value = false
            }
        }
    }
}
