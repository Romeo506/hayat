package com.hayat.remote.controller

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.hayat.remote.core.Ack
import com.hayat.remote.core.AckStatus
import com.hayat.remote.core.CommandMsg
import com.hayat.remote.core.Protocol
import com.hayat.remote.core.crypto.Crypto
import com.hayat.remote.core.net.Handshake
import com.hayat.remote.core.net.PairingPayload
import com.hayat.remote.core.net.PairingWindow
import com.hayat.remote.core.net.SecureChannel
import com.hayat.remote.core.storage.SecureStore
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

data class PairedReceiver(val id: String, val name: String, val host: String, val port: Int, val pairKey: String)

/** Persistent controller identity and paired receivers; everything is Keystore-encrypted. */
class ControllerStore(context: Context) {
    private val store = SecureStore(context, "controller_secure")
    private val lock = Any()

    fun clientId(): ByteArray = synchronized(lock) {
        store.getString("client_id")?.let { return@synchronized Crypto.unb64(it) }
        val id = Crypto.randomBytes(16)
        store.putString("client_id", Crypto.b64(id))
        id
    }

    fun receivers(): List<PairedReceiver> = synchronized(lock) { load() }

    fun save(r: PairedReceiver) = synchronized(lock) { write(load().filter { it.id != r.id } + r) }

    fun remove(id: String) = synchronized(lock) { write(load().filter { it.id != id }) }

    fun lastId(): String? = synchronized(lock) { store.getString("last_id") }

    fun setLastId(id: String) = synchronized(lock) { store.putString("last_id", id) }

    private fun load(): List<PairedReceiver> {
        val arr = JSONArray(store.getString("receivers") ?: "[]")
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            PairedReceiver(o.getString("id"), o.getString("name"), o.getString("host"), o.getInt("port"), o.getString("key"))
        }
    }

    private fun write(list: List<PairedReceiver>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("host", it.host).put("port", it.port).put("key", it.pairKey))
        }
        store.putString("receivers", arr.toString())
    }
}

/** Blocking client: call from a background dispatcher. */
class RemoteClient(private val store: ControllerStore) {

    sealed interface State {
        object Disconnected : State
        data class Connecting(val name: String) : State
        data class Connected(val receiver: PairedReceiver) : State
        data class Failed(val reason: String) : State
    }

    val state = MutableStateFlow<State>(State.Disconnected)

    private val lock = Any()
    private var socket: Socket? = null
    private var channel: SecureChannel? = null
    private var current: PairedReceiver? = null

    private fun open(host: String, port: Int): Socket = Socket().apply {
        connect(InetSocketAddress(host, port), 5000)
        soTimeout = 10_000
        tcpNoDelay = true
        keepAlive = true
    }

    /** First-time pairing. The receiver must be showing a live QR code and PIN. */
    fun pair(p: PairingPayload, pin: String): PairedReceiver {
        val expectedId = p.serverId
        val sock = open(p.host, p.port)
        try {
            val sess = Handshake.client(
                DataInputStream(BufferedInputStream(sock.getInputStream())),
                DataOutputStream(BufferedOutputStream(sock.getOutputStream())),
                store.clientId(),
                Handshake.MODE_PAIR,
                PairingWindow.material(p.secret, pin),
            )
            if (expectedId != null && !expectedId.contentEquals(sess.peerId)) {
                throw IOException("Receiver identity does not match the QR code")
            }
            sess.channel.sendText(JSONObject().put("t", "hello").put("name", Build.MODEL ?: "Phone").toString())
            val ack = Ack.parse(JSONObject(sess.channel.receiveText()))
            if (ack.status != AckStatus.EXECUTED) throw IOException(ack.detail)
            val receiver = PairedReceiver(Crypto.b64(sess.peerId), p.name, p.host, p.port, Crypto.b64(sess.pairKey))
            store.save(receiver)
            return receiver
        } finally {
            runCatching { sock.close() }
        }
    }

    fun connect(r: PairedReceiver) {
        synchronized(lock) { connectLocked(r) }
    }

    private fun connectLocked(r: PairedReceiver) {
        closeQuietly()
        state.value = State.Connecting(r.name)
        var sock: Socket? = null
        try {
            sock = open(r.host, r.port)
            val sess = Handshake.client(
                DataInputStream(BufferedInputStream(sock.getInputStream())),
                DataOutputStream(BufferedOutputStream(sock.getOutputStream())),
                store.clientId(),
                Handshake.MODE_SESSION,
                Crypto.unb64(r.pairKey),
            )
            if (Crypto.b64(sess.peerId) != r.id) throw IOException("Receiver identity changed")
            socket = sock
            channel = sess.channel
            current = r
            state.value = State.Connected(r)
        } catch (e: Exception) {
            runCatching { sock?.close() }
            state.value = State.Failed(describe(e))
            throw e
        }
    }

    /**
     * Sends one command and waits for its Ack. If the connection was lost before the command
     * could be written, it reconnects once and resends. If the command was written but no
     * answer arrives, it is NOT resent: the command may or may not have run.
     */
    fun send(cmd: String, args: JSONObject = JSONObject()): Ack {
        return synchronized(lock) {
            val r = current ?: throw IOException("Not connected")
            val id = UUID.randomUUID().toString()
            val payload = CommandMsg(id, cmd, args).toJson()
            try {
                val ch = channel ?: throw IOException("Not connected")
                ch.sendText(payload)
            } catch (e: IOException) {
                connectLocked(r)
                channel!!.sendText(payload)
            }
            try {
                var result: Ack? = null
                while (result == null) {
                    val msg = JSONObject(channel!!.receiveText())
                    if (msg.optString("t") == "ack" && msg.optString("id") == id) result = Ack.parse(msg)
                }
                checkNotNull(result)
            } catch (e: Exception) {
                closeQuietly()
                state.value = State.Failed("No answer from receiver (${describe(e)}). The command may or may not have run.")
                throw e
            }
        }
    }

    /** High-rate fire-and-forget commands (cursor moves). The receiver sends no reply. */
    fun sendNoAck(cmd: String, args: JSONObject) {
        synchronized(lock) {
            val ch = channel ?: return
            try {
                ch.sendText(CommandMsg(UUID.randomUUID().toString(), cmd, args.put("noack", true)).toJson())
            } catch (e: IOException) {
                closeQuietly()
                state.value = State.Failed(describe(e))
            }
        }
    }

    fun disconnect() {
        synchronized(lock) {
            closeQuietly()
            current = null
            state.value = State.Disconnected
        }
    }

    private fun closeQuietly() {
        runCatching { socket?.close() }
        socket = null
        channel = null
    }

    companion object {
        fun describe(e: Throwable): String = when (e) {
            is java.net.SocketTimeoutException -> "timed out"
            is java.net.ConnectException -> "could not reach the receiver (is it running and on the same Wi-Fi?)"
            is java.io.EOFException, is java.net.SocketException ->
                "the receiver closed the connection (wrong PIN, expired code, pairing locked, or revoked)"
            else -> e.message ?: e.javaClass.simpleName
        }
    }
}

/** mDNS discovery of receivers advertising [Protocol.SERVICE_TYPE]. */
class NsdDiscovery(
    context: Context,
    private val onFound: (Discovered) -> Unit,
    private val onLost: (String) -> Unit,
) {
    data class Discovered(val name: String, val host: String, val port: Int, val id: String?)

    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var running = false

    private val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {}
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            synchronized(this@NsdDiscovery) { queue.addLast(serviceInfo) }
            next()
        }
        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            onLost(serviceInfo.serviceName)
        }
        override fun onDiscoveryStopped(serviceType: String) {}
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
    }

    fun start() {
        if (running) return
        running = runCatching { nsd.discoverServices(Protocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess
    }

    fun stop() {
        if (!running) return
        runCatching { nsd.stopServiceDiscovery(listener) }
        running = false
    }

    private fun finishResolve() {
        synchronized(this) { resolving = false }
        next()
    }

    private fun next() {
        var service: NsdServiceInfo? = null
        synchronized(this) {
            if (!resolving) {
                service = queue.removeFirstOrNull()
                if (service != null) resolving = true
            }
        }
        val target = service ?: return
        @Suppress("DEPRECATION")
        nsd.resolveService(
            target,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    finishResolve()
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    val host = serviceInfo.host?.hostAddress
                    if (host != null) {
                        val id = serviceInfo.attributes["id"]?.let { String(it) }
                        onFound(Discovered(serviceInfo.serviceName, host, serviceInfo.port, id))
                    }
                    finishResolve()
                }
            },
        )
    }
}
