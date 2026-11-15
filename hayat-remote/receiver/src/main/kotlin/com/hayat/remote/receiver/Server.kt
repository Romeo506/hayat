package com.hayat.remote.receiver

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.hayat.remote.core.Ack
import com.hayat.remote.core.AckStatus
import com.hayat.remote.core.CommandMsg
import com.hayat.remote.core.Commands
import com.hayat.remote.core.Protocol
import com.hayat.remote.core.crypto.Crypto
import com.hayat.remote.core.net.Handshake
import com.hayat.remote.core.net.SecureChannel
import com.hayat.remote.core.net.ServerAuthority
import com.hayat.remote.core.net.ServerSession
import com.hayat.remote.core.storage.SecureStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

data class PairedController(val id: String, val name: String, val key: String, val createdAt: Long)

/** Persistent receiver identity and paired controllers; Keystore-encrypted. */
class ReceiverStore(context: Context) {
    private val store = SecureStore(context, "receiver_secure")
    private val lock = Any()

    fun serverId(): ByteArray = synchronized(lock) {
        store.getString("server_id")?.let { return@synchronized Crypto.unb64(it) }
        val id = Crypto.randomBytes(16)
        store.putString("server_id", Crypto.b64(id))
        id
    }

    fun controllers(): List<PairedController> = synchronized(lock) { load() }

    fun add(c: PairedController) = synchronized(lock) { write(load().filter { it.id != c.id } + c) }

    fun remove(id: String) = synchronized(lock) { write(load().filter { it.id != id }) }

    fun keyFor(id: String): ByteArray? = synchronized(lock) {
        load().firstOrNull { it.id == id }?.let { Crypto.unb64(it.key) }
    }

    private fun load(): List<PairedController> {
        val arr = JSONArray(store.getString("controllers") ?: "[]")
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            PairedController(o.getString("id"), o.getString("name"), o.getString("key"), o.optLong("createdAt"))
        }
    }

    private fun write(list: List<PairedController>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("key", it.key).put("createdAt", it.createdAt))
        }
        store.putString("controllers", arr.toString())
    }
}

/**
 * Phase 1 executes only PING and CAPS. Everything else is answered UNSUPPORTED with a reason;
 * a command is never reported as executed unless it really was.
 */
class CommandExecutor {
    fun execute(c: CommandMsg): Ack = when (c.cmd) {
        Commands.PING -> Ack(c.id, AckStatus.EXECUTED, "pong")
        Commands.CAPS -> Ack(c.id, AckStatus.EXECUTED, capabilities())
        else -> Ack(c.id, AckStatus.UNSUPPORTED, "${c.cmd} is not implemented in Phase 1 (pairing and transport only)")
    }

    private fun capabilities(): String = JSONObject()
        .put("sdk", Build.VERSION.SDK_INT)
        .put("model", Build.MODEL)
        .put("device", Build.DEVICE)
        .put("protocol", Protocol.VERSION)
        .put("accessibilityService", "not implemented yet (Phase 2)")
        .put("volumeAndMedia", "not implemented yet (Phase 2)")
        .put("hdmiCec", "not tested")
        .put("localAdb", "not tested")
        .toString()
}

/** Advertises this receiver over mDNS so controllers can find its current address. */
class NsdAdvertiser(context: Context) {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var listener: NsdManager.RegistrationListener? = null
    private var name = ""
    private var port = 0
    private var idB64 = ""

    fun start(name: String, port: Int, idB64: String) {
        stop()
        this.name = name
        this.port = port
        this.idB64 = idB64
        val info = NsdServiceInfo()
        info.serviceName = "HAYAT $name"
        info.serviceType = Protocol.SERVICE_TYPE
        info.port = port
        info.setAttribute("id", idB64)
        info.setAttribute("v", Protocol.VERSION.toString())
        val l = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
        }
        listener = l
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) }
    }

    fun restart() {
        if (name.isNotEmpty()) start(name, port, idB64)
    }

    fun stop() {
        listener?.let { runCatching { nsd.unregisterService(it) } }
        listener = null
    }
}

/**
 * Accepts TCP connections from the local network only, runs the authenticated handshake and
 * then serves encrypted commands. Plain blocking sockets on a cached thread pool.
 */
class RemoteServer(
    private val serverId: ByteArray,
    private val authority: ServerAuthority,
    private val onPaired: (clientId: ByteArray, name: String, pairKey: ByteArray) -> Unit,
    private val isPaired: (clientIdB64: String) -> Boolean,
    private val executor: CommandExecutor,
    private val log: (String) -> Unit,
    private val onSessions: (Int) -> Unit,
) {
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val sessions = ConcurrentHashMap<Socket, String>()

    fun start(preferredPort: Int): Int {
        val ss = try {
            ServerSocket(preferredPort)
        } catch (e: IOException) {
            ServerSocket(0)
        }
        serverSocket = ss
        pool.execute { acceptLoop(ss) }
        return ss.localPort
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        sessions.keys.forEach { runCatching { it.close() } }
        pool.shutdownNow()
    }

    /** Immediately drops live sessions of a revoked controller. */
    fun closeSessionsFor(clientIdB64: String) {
        sessions.entries.filter { it.value == clientIdB64 }.forEach { runCatching { it.key.close() } }
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (!ss.isClosed) {
            val s = try {
                ss.accept()
            } catch (e: IOException) {
                break
            }
            try {
                pool.execute { handle(s) }
            } catch (e: RejectedExecutionException) {
                runCatching { s.close() }
                break
            }
        }
    }

    private fun handle(sock: Socket) {
        val peer = sock.inetAddress
        try {
            if (!(peer.isSiteLocalAddress || peer.isLoopbackAddress || peer.isLinkLocalAddress)) {
                log("Rejected connection from a non-local address")
                return
            }
            sock.soTimeout = 10_000
            sock.tcpNoDelay = true
            sock.keepAlive = true
            val sess = try {
                Handshake.server(
                    DataInputStream(BufferedInputStream(sock.getInputStream())),
                    DataOutputStream(BufferedOutputStream(sock.getOutputStream())),
                    serverId,
                    authority,
                )
            } catch (e: Exception) {
                log("Handshake from ${peer.hostAddress} failed: ${e.message ?: e.javaClass.simpleName}")
                return
            }
            if (sess.mode == Handshake.MODE_PAIR) {
                handlePairing(sess)
            } else {
                serveSession(sock, sess)
            }
        } catch (e: Exception) {
            log("Connection error: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            runCatching { sock.close() }
        }
    }

    private fun handlePairing(sess: ServerSession) {
        val ch = sess.channel
        val hello = JSONObject(ch.receiveText())
        if (hello.optString("t") != "hello") {
            log("Pairing aborted: unexpected message")
            return
        }
        val name = hello.optString("name", "Controller").take(40)
        onPaired(sess.clientId, name, sess.pairKey)
        ch.sendText(Ack("hello", AckStatus.EXECUTED, "paired").toJson())
    }

    private fun serveSession(sock: Socket, sess: ServerSession) {
        val ch: SecureChannel = sess.channel
        val id = Crypto.b64(sess.clientId)
        sock.soTimeout = 0
        sessions[sock] = id
        onSessions(sessions.size)
        log("Controller connected from ${sock.inetAddress.hostAddress}")
        try {
            while (true) {
                val msg = JSONObject(ch.receiveText())
                if (!isPaired(id)) {
                    log("Session closed: pairing was revoked")
                    break
                }
                if (msg.optString("t") != "cmd") continue
                val cmd = CommandMsg.parse(msg)
                val ack = try {
                    executor.execute(cmd)
                } catch (e: Exception) {
                    Ack(cmd.id, AckStatus.FAILED, e.message ?: "error")
                }
                log("${cmd.cmd} -> ${ack.status}")
                ch.sendText(ack.toJson())
            }
        } catch (e: IOException) {
            // Controller went away or the socket was closed on revoke.
        } finally {
            sessions.remove(sock)
            onSessions(sessions.size)
            log("Controller disconnected")
        }
    }
}
