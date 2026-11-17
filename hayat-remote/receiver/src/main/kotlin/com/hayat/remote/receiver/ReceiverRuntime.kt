package com.hayat.remote.receiver

import android.content.Context
import android.os.Build
import com.hayat.remote.core.Protocol
import com.hayat.remote.core.crypto.Crypto
import com.hayat.remote.core.net.Handshake
import com.hayat.remote.core.net.NetUtil
import com.hayat.remote.core.net.PairingPayload
import com.hayat.remote.core.net.PairingWindow
import com.hayat.remote.core.net.ServerAuthority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime

data class ReceiverUiState(
    val running: Boolean = false,
    val deviceName: String = "",
    val ip: String? = null,
    val port: Int = 0,
    val pairUri: String? = null,
    val pairCode: String? = null,
    val pin: String? = null,
    val pairExpiresAt: Long = 0,
    val controllers: List<PairedController> = emptyList(),
    val activeSessions: Int = 0,
    val log: List<String> = emptyList(),
    val error: String? = null,
)

/** Owns the server, pairing window and storage; the foreground service just starts/stops it. */
object ReceiverRuntime {
    val state = MutableStateFlow(ReceiverUiState())

    private var store: ReceiverStore? = null
    private var server: RemoteServer? = null
    private var nsd: NsdAdvertiser? = null
    private var serverId = ByteArray(0)
    private var port = 0
    private val deviceName: String = (Build.MODEL ?: "TV box").take(32)
    private val window = PairingWindow()

    private val authority = object : ServerAuthority {
        override fun secretFor(mode: Int, clientId: ByteArray): ByteArray? = when (mode) {
            Handshake.MODE_PAIR -> window.secretMaterial()
            Handshake.MODE_SESSION -> store?.keyFor(Crypto.b64(clientId))
            else -> null
        }

        override fun onAuthFailure(mode: Int, clientId: ByteArray) {
            if (mode == Handshake.MODE_PAIR) {
                window.recordFailure()
                log("Wrong PIN or code during pairing")
                publish()
            } else {
                log("Session authentication failed")
            }
        }
    }

    @Synchronized
    fun start(context: Context) {
        if (server != null) return
        val app = context.applicationContext
        try {
            val st = ReceiverStore(app)
            store = st
            serverId = st.serverId()
            val srv = RemoteServer(
                serverId = serverId,
                authority = authority,
                onPaired = { clientId, name, key ->
                    st.add(PairedController(Crypto.b64(clientId), name, Crypto.b64(key), System.currentTimeMillis()))
                    window.close()
                    log("Paired with $name")
                    publish()
                },
                isPaired = { id -> st.keyFor(id) != null },
                executor = CommandExecutor(app),
                log = { msg -> log(msg) },
                onSessions = { n -> state.update { it.copy(activeSessions = n) } },
            )
            port = srv.start(Protocol.DEFAULT_PORT)
            server = srv
            nsd = NsdAdvertiser(app).also { it.start(deviceName, port, Crypto.b64(serverId)) }
            window.open()
            state.update { it.copy(running = true, deviceName = deviceName, port = port, error = null) }
            publish()
            log("Listening on port $port (local network only)")
        } catch (e: Exception) {
            state.update { it.copy(running = false, error = e.message ?: "Could not start") }
            log("Start failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    @Synchronized
    fun stop() {
        nsd?.stop()
        nsd = null
        server?.stop()
        server = null
        window.close()
        state.update { it.copy(running = false, pairUri = null, pin = null, pairCode = null) }
    }

    /** Called periodically: if the Wi-Fi address changed, update the QR code and mDNS record. */
    fun refreshNetwork() {
        val ip = NetUtil.localIpv4()
        if (ip != state.value.ip) {
            nsd?.restart()
            publish()
        }
    }

    fun newPairingCode() {
        window.open()
        log("New pairing code generated")
        publish()
    }

    fun revoke(controllerId: String) {
        val st = store ?: return
        st.remove(controllerId)
        server?.closeSessionsFor(controllerId)
        log("Revoked a controller")
        publish()
    }

    private fun publish() {
        val st = store ?: return
        val offer = window.current()
        val ip = NetUtil.localIpv4()
        val uri = if (offer != null && ip != null) {
            PairingPayload(serverId, ip, port, offer.secret, deviceName).toUri()
        } else {
            null
        }
        state.update {
            it.copy(
                ip = ip,
                pairUri = uri,
                pairCode = offer?.let { o -> Crypto.b64(o.secret) },
                pin = offer?.pin,
                pairExpiresAt = offer?.expiresAt ?: 0,
                controllers = st.controllers(),
            )
        }
    }

    private fun log(msg: String) {
        val stamp = LocalTime.now().withNano(0).toString()
        state.update { it.copy(log = (it.log + "$stamp  $msg").takeLast(100)) }
    }
}
