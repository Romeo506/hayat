package com.hayat.remote.core.net

import com.hayat.remote.core.Protocol
import com.hayat.remote.core.crypto.AeadDirection
import com.hayat.remote.core.crypto.Crypto
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/** Encrypted, length-prefixed frames over a TCP stream. */
class SecureChannel(
    private val input: DataInputStream,
    private val output: DataOutputStream,
    private val tx: AeadDirection,
    private val rx: AeadDirection,
) {
    @Synchronized
    fun send(plain: ByteArray) {
        val ct = tx.seal(plain)
        output.writeInt(ct.size)
        output.write(ct)
        output.flush()
    }

    fun receive(): ByteArray {
        val n = input.readInt()
        if (n < 16 || n > Protocol.MAX_FRAME) throw IOException("Invalid frame length $n")
        val buf = ByteArray(n)
        input.readFully(buf)
        return rx.open(buf)
    }

    fun sendText(text: String) = send(text.toByteArray(Charsets.UTF_8))

    fun receiveText(): String = String(receive(), Charsets.UTF_8)
}

class HandshakeException(message: String) : Exception(message)

/** Implemented by the receiver: decides which shared secret may be used for an attempt. */
interface ServerAuthority {
    /** Secret material for this attempt, or null to refuse the connection. */
    fun secretFor(mode: Int, clientId: ByteArray): ByteArray?

    /** Called when the peer failed to prove knowledge of the secret. */
    fun onAuthFailure(mode: Int, clientId: ByteArray)
}

class ClientSession(val channel: SecureChannel, val pairKey: ByteArray, val peerId: ByteArray)

class ServerSession(
    val channel: SecureChannel,
    val mode: Int,
    val clientId: ByteArray,
    val pairKey: ByteArray,
)

/**
 * Mutual-authentication handshake with forward secrecy.
 *
 *  1. Both sides send an ephemeral P-256 public key and a nonce.
 *  2. Z = ECDH(own ephemeral private, peer ephemeral public).
 *  3. keys = HKDF(Z || secret, salt = SHA-256(transcript)) -> auth, c2s, s2c, pairKey.
 *  4. Each side proves it derived the same auth key with an HMAC over the transcript.
 *
 * MODE_PAIR uses secret = (16-byte QR token || PIN digits). Only someone who saw the TV
 * screen knows both. MODE_SESSION uses the long-term pairKey produced by an earlier pairing.
 * A passive or active attacker without the secret cannot complete step 4.
 */
object Handshake {
    const val MODE_PAIR = 1
    const val MODE_SESSION = 2
    const val ID_LEN = 16
    private const val NONCE_LEN = 16

    private class Keys(val auth: ByteArray, val c2s: ByteArray, val s2c: ByteArray, val pair: ByteArray)

    private fun writeFrame(out: DataOutputStream, data: ByteArray) {
        out.writeInt(data.size)
        out.write(data)
        out.flush()
    }

    private fun readFrame(inp: DataInputStream): ByteArray {
        val n = inp.readInt()
        if (n < 1 || n > 1024) throw HandshakeException("Bad handshake frame size")
        val buf = ByteArray(n)
        inp.readFully(buf)
        return buf
    }

    private fun derive(z: ByteArray, secret: ByteArray, transcript: ByteArray, mode: Int): Keys {
        val okm = Crypto.hkdf(z + secret, transcript, "hayat-v1-mode$mode".toByteArray(), 128)
        return Keys(
            okm.copyOfRange(0, 32),
            okm.copyOfRange(32, 64),
            okm.copyOfRange(64, 96),
            okm.copyOfRange(96, 128),
        )
    }

    private fun transcript(m1: ByteArray, m2: ByteArray): ByteArray = Crypto.sha256(m1, m2)

    private fun proof(auth: ByteArray, label: String, transcript: ByteArray): ByteArray =
        Crypto.hmac(auth, label.toByteArray(), transcript)

    fun client(
        inp: DataInputStream,
        out: DataOutputStream,
        clientId: ByteArray,
        mode: Int,
        secret: ByteArray,
    ): ClientSession {
        require(clientId.size == ID_LEN) { "clientId must be $ID_LEN bytes" }
        val kp = Crypto.generateEcdh()
        val cPub = kp.public.encoded
        val m1Bytes = ByteArrayOutputStream()
        DataOutputStream(m1Bytes).apply {
            writeByte(mode)
            write(clientId)
            writeShort(cPub.size)
            write(cPub)
            write(Crypto.randomBytes(NONCE_LEN))
            flush()
        }
        val m1 = m1Bytes.toByteArray()
        writeFrame(out, m1)

        val m2 = readFrame(inp)
        val d2 = DataInputStream(ByteArrayInputStream(m2))
        val serverId = ByteArray(ID_LEN).also { d2.readFully(it) }
        val sPubLen = d2.readUnsignedShort()
        if (sPubLen !in 1..256) throw HandshakeException("Bad server key length")
        val sPub = ByteArray(sPubLen).also { d2.readFully(it) }
        ByteArray(NONCE_LEN).also { d2.readFully(it) }

        val z = Crypto.ecdh(kp.private, sPub)
        val t = transcript(m1, m2)
        val keys = derive(z, secret, t, mode)
        writeFrame(out, proof(keys.auth, "C", t))
        val serverProof = readFrame(inp)
        if (!Crypto.constantTimeEquals(serverProof, proof(keys.auth, "S", t))) {
            throw HandshakeException("Receiver failed to authenticate")
        }
        return ClientSession(
            SecureChannel(inp, out, AeadDirection(keys.c2s), AeadDirection(keys.s2c)),
            keys.pair,
            serverId,
        )
    }

    fun server(
        inp: DataInputStream,
        out: DataOutputStream,
        serverId: ByteArray,
        authority: ServerAuthority,
    ): ServerSession {
        require(serverId.size == ID_LEN) { "serverId must be $ID_LEN bytes" }
        val m1 = readFrame(inp)
        val d1 = DataInputStream(ByteArrayInputStream(m1))
        val mode = d1.readUnsignedByte()
        if (mode != MODE_PAIR && mode != MODE_SESSION) throw HandshakeException("Unknown mode $mode")
        val clientId = ByteArray(ID_LEN).also { d1.readFully(it) }
        val cPubLen = d1.readUnsignedShort()
        if (cPubLen !in 1..256) throw HandshakeException("Bad client key length")
        val cPub = ByteArray(cPubLen).also { d1.readFully(it) }
        ByteArray(NONCE_LEN).also { d1.readFully(it) }

        val secret = authority.secretFor(mode, clientId)
            ?: throw HandshakeException(
                if (mode == MODE_PAIR) "Pairing is not open (or locked after failed attempts)" else "Unknown controller",
            )

        val kp = Crypto.generateEcdh()
        val sPub = kp.public.encoded
        val m2Bytes = ByteArrayOutputStream()
        DataOutputStream(m2Bytes).apply {
            write(serverId)
            writeShort(sPub.size)
            write(sPub)
            write(Crypto.randomBytes(NONCE_LEN))
            flush()
        }
        val m2 = m2Bytes.toByteArray()
        writeFrame(out, m2)

        val z = Crypto.ecdh(kp.private, cPub)
        val t = transcript(m1, m2)
        val keys = derive(z, secret, t, mode)
        val clientProof = readFrame(inp)
        if (!Crypto.constantTimeEquals(clientProof, proof(keys.auth, "C", t))) {
            authority.onAuthFailure(mode, clientId)
            throw HandshakeException("Controller failed to authenticate")
        }
        writeFrame(out, proof(keys.auth, "S", t))
        return ServerSession(
            SecureChannel(inp, out, AeadDirection(keys.s2c), AeadDirection(keys.c2s)),
            mode,
            clientId,
            keys.pair,
        )
    }
}

/**
 * Content of the pairing QR code. The PIN is deliberately NOT included: it is shown next to
 * the QR code on the TV and typed on the phone, so a photographed QR code alone is useless.
 */
class PairingPayload(
    val serverId: ByteArray?,
    val host: String,
    val port: Int,
    val secret: ByteArray,
    val name: String,
) {
    fun toUri(): String {
        val sb = StringBuilder("hayat://pair?v=1")
        if (serverId != null) sb.append("&id=").append(Crypto.b64(serverId))
        sb.append("&h=").append(URLEncoder.encode(host, "UTF-8"))
        sb.append("&p=").append(port)
        sb.append("&s=").append(Crypto.b64(secret))
        sb.append("&n=").append(URLEncoder.encode(name, "UTF-8"))
        return sb.toString()
    }

    companion object {
        fun parse(text: String): PairingPayload? = try {
            val trimmed = text.trim()
            if (!trimmed.startsWith("hayat://pair?")) {
                null
            } else {
                val q = trimmed.substringAfter('?')
                    .split('&')
                    .mapNotNull { part ->
                        val i = part.indexOf('=')
                        if (i <= 0) null else part.substring(0, i) to URLDecoder.decode(part.substring(i + 1), "UTF-8")
                    }
                    .toMap()
                val id = q["id"]?.let { Crypto.unb64(it) }
                val secret = Crypto.unb64(q["s"] ?: "")
                val port = (q["p"] ?: "").toInt()
                val host = q["h"] ?: ""
                if ((id != null && id.size != Handshake.ID_LEN) || secret.size != 16 || port !in 1..65535 || host.isBlank()) {
                    null
                } else {
                    PairingPayload(id, host, port, secret, q["n"] ?: "TV box")
                }
            }
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * Receiver-side pairing window: a fresh random token + 6-digit PIN, valid for a limited time,
 * locked after too many wrong attempts, and closed as soon as one pairing succeeds.
 */
class PairingWindow(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ttlMs: Long = 5 * 60_000L,
    private val maxFailures: Int = 5,
) {
    class Offer(val secret: ByteArray, val pin: String, val expiresAt: Long)

    private var offer: Offer? = null
    private var failures = 0

    @Synchronized
    fun open(): Offer {
        val pin = String.format(Locale.ROOT, "%06d", Crypto.randomInt(1_000_000))
        failures = 0
        return Offer(Crypto.randomBytes(16), pin, clock() + ttlMs).also { offer = it }
    }

    @Synchronized
    fun current(): Offer? {
        val o = offer ?: return null
        return if (clock() > o.expiresAt || failures >= maxFailures) null else o
    }

    @Synchronized
    fun secretMaterial(): ByteArray? = current()?.let { material(it.secret, it.pin) }

    @Synchronized
    fun recordFailure() {
        failures++
    }

    @Synchronized
    fun close() {
        offer = null
    }

    companion object {
        fun material(secret: ByteArray, pin: String): ByteArray = secret + pin.toByteArray(Charsets.UTF_8)
    }
}

object NetUtil {
    /** First site-local IPv4 address of an active interface (the Wi-Fi/LAN address). */
    fun localIpv4(): String? = try {
        NetworkInterface.getNetworkInterfaces()
            ?.toList()
            ?.filter { it.isUp && !it.isLoopback }
            ?.flatMap { it.inetAddresses.toList() }
            ?.filterIsInstance<Inet4Address>()
            ?.firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
    } catch (e: Exception) {
        null
    }
}
