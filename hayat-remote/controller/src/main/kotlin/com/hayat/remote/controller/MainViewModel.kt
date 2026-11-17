package com.hayat.remote.controller

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hayat.remote.core.Ack
import com.hayat.remote.core.AckStatus
import com.hayat.remote.core.Commands
import com.hayat.remote.core.VoiceAction
import com.hayat.remote.core.VoiceParser
import com.hayat.remote.core.crypto.Crypto
import com.hayat.remote.core.net.PairingPayload
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime
import java.util.concurrent.Executors

data class Caps(val accessibility: Boolean, val rootShell: String, val volume: String)

data class AppEntry(val name: String, val pkg: String)

/** Set by the activity so background polling stops while the app is not on screen. */
object Foreground {
    @Volatile
    var on = false
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ControllerStore(app)
    private val client = RemoteClient(store)

    /** One thread for all network work, so commands keep their order. */
    private val sender = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    val receivers = MutableStateFlow<List<PairedReceiver>>(emptyList())
    val connection = client.state
    val pending = MutableStateFlow<PairingPayload?>(null)
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val status = MutableStateFlow<String?>(null)
    val log = MutableStateFlow<List<String>>(emptyList())
    val discovered = MutableStateFlow<List<NsdDiscovery.Discovered>>(emptyList())
    val caps = MutableStateFlow<Caps?>(null)
    val apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val voiceText = MutableStateFlow<String?>(null)
    val listening = MutableStateFlow(false)
    val voiceLang = MutableStateFlow("en-IN")
    val sensitivity = MutableStateFlow(2.5f)

    /** True while a text field has focus on the TV; the UI then opens the phone keyboard. */
    val editing = MutableStateFlow(false)
    val remoteText = MutableStateFlow("")

    private val accLock = Any()
    private var accX = 0f
    private var accY = 0f
    private var accScroll = 0f
    private var lastScrollAt = 0L
    private var typeJob: Job? = null

    private val discovery = NsdDiscovery(
        app,
        onFound = { onDiscovered(it) },
        onLost = { name -> discovered.update { list -> list.filter { it.name != name } } },
    )

    init {
        viewModelScope.launch(sender) {
            val list = runCatching { store.receivers() }.getOrDefault(emptyList())
            receivers.value = list
            discovery.start()
            val last = runCatching { store.lastId() }.getOrNull()
            val target = list.firstOrNull { it.id == last }
            if (target != null) connectInternal(target)
        }
        // Cursor moves are batched every 25 ms and sent without waiting for a reply.
        viewModelScope.launch(sender) {
            while (isActive) {
                delay(25)
                var x = 0f
                var y = 0f
                var s = 0f
                synchronized(accLock) {
                    x = accX
                    y = accY
                    s = accScroll
                    accX = 0f
                    accY = 0f
                }
                if (connection.value is RemoteClient.State.Connected) {
                    if (x != 0f || y != 0f) {
                        client.sendNoAck(Commands.MOUSE_MOVE, JSONObject().put("dx", x.toDouble()).put("dy", y.toDouble()))
                    }
                    val now = System.currentTimeMillis()
                    if (kotlin.math.abs(s) >= 40f && now - lastScrollAt > 280) {
                        synchronized(accLock) { accScroll = 0f }
                        lastScrollAt = now
                        client.sendNoAck(Commands.SCROLL, JSONObject().put("dy", s.toDouble()))
                    }
                }
            }
        }
        // Ask the TV every 800 ms whether a text field is focused, so the keyboard can open itself.
        viewModelScope.launch(sender) {
            while (isActive) {
                delay(800)
                if (Foreground.on && connection.value is RemoteClient.State.Connected) {
                    try {
                        val ack = client.send(Commands.STATE)
                        if (ack.status == AckStatus.EXECUTED) {
                            val o = JSONObject(ack.detail)
                            val now = o.optBoolean("editing", false)
                            if (now && !editing.value) remoteText.value = o.optString("text", "")
                            editing.value = now
                            val a11y = o.optBoolean("a11y", false)
                            val old = caps.value
                            if (old != null && old.accessibility != a11y) caps.value = old.copy(accessibility = a11y)
                        }
                    } catch (e: Exception) {
                        // the connection state flow already reports the failure
                    }
                } else if (editing.value) {
                    editing.value = false
                }
            }
        }
    }

    override fun onCleared() {
        discovery.stop()
        client.disconnect()
        sender.close()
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

    // ---- pairing and devices ------------------------------------------------------------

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
        viewModelScope.launch(sender) {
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
        viewModelScope.launch(sender) {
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
            store.setLastId(r.id)
            caps.value = null
            apps.value = emptyList()
            status.value = null
            editing.value = false
            addLog("Connected to ${r.name}")
            refreshCapsNow()
            loadAppsNow()
        } catch (e: Exception) {
            message.value = "Connection failed: ${RemoteClient.describe(e)}"
            addLog("Connection failed: ${RemoteClient.describe(e)}")
        }
    }

    fun disconnect() {
        viewModelScope.launch(sender) {
            client.disconnect()
            caps.value = null
            editing.value = false
            addLog("Disconnected")
        }
    }

    fun forget(r: PairedReceiver) {
        viewModelScope.launch(sender) {
            store.remove(r.id)
            receivers.value = store.receivers()
            addLog("Forgot ${r.name} on this phone. Also revoke this phone on the TV box.")
        }
    }

    // ---- sending commands ---------------------------------------------------------------

    /** Sends a command and records the receiver's own verdict. Runs on the sender thread. */
    private fun sendNow(cmd: String, args: JSONObject = JSONObject()): Ack? {
        return try {
            val ack = client.send(cmd, args)
            status.value = if (ack.status == AckStatus.EXECUTED) null else "$cmd: ${ack.detail}"
            ack
        } catch (e: Exception) {
            status.value = "$cmd: ${RemoteClient.describe(e)}"
            null
        }
    }

    fun fire(cmd: String) {
        viewModelScope.launch(sender) { sendNow(cmd) }
    }

    fun fire(cmd: String, args: JSONObject) {
        viewModelScope.launch(sender) { sendNow(cmd, args) }
    }

    private fun refreshCapsNow() {
        val ack = sendNow(Commands.CAPS) ?: return
        if (ack.status != AckStatus.EXECUTED) return
        runCatching {
            val o = JSONObject(ack.detail)
            caps.value = Caps(o.optBoolean("accessibility", false), o.optString("rootShell", "unknown"), o.optString("volume", ""))
        }
    }

    fun refreshCaps() {
        viewModelScope.launch(sender) { refreshCapsNow() }
    }

    fun loadApps() {
        viewModelScope.launch(sender) { loadAppsNow() }
    }

    private fun loadAppsNow() {
        val ack = sendNow(Commands.APPS) ?: return
        if (ack.status != AckStatus.EXECUTED) return
        runCatching {
            val arr = JSONArray(ack.detail)
            apps.value = (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                AppEntry(o.getString("n"), o.getString("p"))
            }
        }
    }

    fun launchApp(pkg: String) {
        fire(Commands.LAUNCH, JSONObject().put("pkg", pkg))
    }

    /** Quick-app tile: opens the first installed app whose name contains one of the keys. */
    fun openQuick(vararg keys: String) {
        viewModelScope.launch(sender) {
            if (apps.value.isEmpty()) loadAppsNow()
            val hit = apps.value.firstOrNull { a -> keys.any { k -> norm(a.name).contains(k) } }
            if (hit == null) {
                status.value = "${keys.first()} is not installed on this TV box"
            } else {
                sendNow(Commands.LAUNCH, JSONObject().put("pkg", hit.pkg))
            }
        }
    }

    // ---- keyboard -----------------------------------------------------------------------

    fun type(text: String) {
        typeJob?.cancel()
        typeJob = viewModelScope.launch {
            delay(250)
            withContext(sender) { sendNow(Commands.TEXT, JSONObject().put("text", text)) }
        }
    }

    // ---- touchpad / mouse ---------------------------------------------------------------

    fun setSensitivity(v: Float) {
        sensitivity.value = v
    }

    fun setMouse(on: Boolean) {
        viewModelScope.launch(sender) { sendNow(Commands.MOUSE_MODE, JSONObject().put("on", on)) }
    }

    fun mouseMove(dx: Float, dy: Float) {
        synchronized(accLock) {
            accX += dx
            accY += dy
        }
    }

    fun scroll(dy: Float) {
        synchronized(accLock) { accScroll += dy }
    }

    // ---- voice --------------------------------------------------------------------------

    fun setListening(on: Boolean) {
        listening.value = on
    }

    fun setVoiceLang(tag: String) {
        voiceLang.value = tag
    }

    fun setVoiceNote(text: String) {
        voiceText.value = text
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private fun findApp(query: String): AppEntry? {
        val q = norm(query)
        if (q.isEmpty()) return null
        var best: AppEntry? = null
        var bestScore = 0
        var bestLen = Int.MAX_VALUE
        for (a in apps.value) {
            val n = norm(a.name)
            val score = when {
                n == q -> 4
                n.startsWith(q) -> 3
                n.length >= 3 && q.startsWith(n) -> 2
                n.contains(q) -> 1
                else -> 0
            }
            if (score > bestScore || (score == bestScore && score > 0 && n.length < bestLen)) {
                best = a
                bestScore = score
                bestLen = n.length
            }
        }
        return best
    }

    private fun searchNow(heard: String, query: String, target: String) {
        val where = if (target == "web") "Google" else "YouTube"
        voiceText.value = "Heard \"$heard\" -> searching $where for \"$query\""
        val ack = sendNow(Commands.SEARCH, JSONObject().put("q", query).put("target", target))
        if (ack != null && ack.status == AckStatus.EXECUTED) {
            voiceText.value = "Heard \"$heard\" -> $where search opened on the TV. Choose a result there."
        }
    }

    fun onVoice(candidates: List<String>) {
        viewModelScope.launch(sender) {
            val heard = candidates.firstOrNull()
            if (heard == null) {
                voiceText.value = "Nothing heard"
                return@launch
            }
            val action = candidates.map { VoiceParser.parse(it) }.firstOrNull { it !is VoiceAction.Unknown }
                ?: VoiceAction.Unknown
            when (action) {
                is VoiceAction.Cmd -> {
                    voiceText.value = "Heard \"$heard\" -> ${action.cmd}" + if (action.repeat > 1) " x${action.repeat}" else ""
                    for (i in 1..action.repeat) {
                        sendNow(action.cmd)
                        if (i < action.repeat) delay(150)
                    }
                }
                is VoiceAction.OpenApp -> {
                    if (apps.value.isEmpty()) loadAppsNow()
                    val hit = findApp(action.query)
                    if (hit == null) {
                        searchNow(heard, action.query, "youtube")
                    } else {
                        voiceText.value = "Heard \"$heard\" -> opening ${hit.name}"
                        sendNow(Commands.LAUNCH, JSONObject().put("pkg", hit.pkg))
                    }
                }
                is VoiceAction.Type -> {
                    voiceText.value = "Heard \"$heard\" -> typing \"${action.text}\""
                    sendNow(Commands.TEXT, JSONObject().put("text", action.text))
                }
                is VoiceAction.Search -> searchNow(heard, action.query, action.target)
                is VoiceAction.Unknown -> searchNow(heard, heard, "youtube")
            }
        }
    }
}
