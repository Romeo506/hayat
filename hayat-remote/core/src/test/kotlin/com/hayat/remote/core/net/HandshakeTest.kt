package com.hayat.remote.core.net

import com.hayat.remote.core.Ack
import com.hayat.remote.core.AckStatus
import com.hayat.remote.core.CommandMsg
import com.hayat.remote.core.crypto.Crypto
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** Real sockets on the loopback interface: client and server run the full handshake. */
class HandshakeTest {

    private class Auth(private val secret: ByteArray?) : ServerAuthority {
        @Volatile var failures = 0
        override fun secretFor(mode: Int, clientId: ByteArray): ByteArray? = secret
        override fun onAuthFailure(mode: Int, clientId: ByteArray) {
            failures++
        }
    }

    private class Outcome(
        val client: ClientSession?,
        val server: ServerSession?,
        val echo: String?,
        val failures: Int,
    )

    private fun attempt(mode: Int, clientSecret: ByteArray, serverSecret: ByteArray?): Outcome {
        val serverId = Crypto.randomBytes(16)
        val clientId = Crypto.randomBytes(16)
        val auth = Auth(serverSecret)
        var server: ServerSession? = null
        var client: ClientSession? = null
        var echo: String? = null

        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { ss ->
            val worker = thread(isDaemon = true) {
                try {
                    ss.accept().use { s ->
                        s.soTimeout = 5000
                        val sess = Handshake.server(
                            DataInputStream(BufferedInputStream(s.getInputStream())),
                            DataOutputStream(BufferedOutputStream(s.getOutputStream())),
                            serverId,
                            auth,
                        )
                        server = sess
                        sess.channel.sendText(sess.channel.receiveText().uppercase())
                    }
                } catch (_: Exception) {
                }
            }
            try {
                Socket(InetAddress.getLoopbackAddress(), ss.localPort).use { s ->
                    s.soTimeout = 5000
                    val c = Handshake.client(
                        DataInputStream(BufferedInputStream(s.getInputStream())),
                        DataOutputStream(BufferedOutputStream(s.getOutputStream())),
                        clientId,
                        mode,
                        clientSecret,
                    )
                    client = c
                    c.channel.sendText("ping")
                    echo = c.channel.receiveText()
                }
            } catch (_: Exception) {
            }
            worker.join(6000)
        }
        return Outcome(client, server, echo, auth.failures)
    }

    @Test
    fun pairingWithCorrectPinSucceedsAndBothSidesDeriveTheSameKey() {
        val secret = PairingWindow.material(Crypto.randomBytes(16), "123456")
        val o = attempt(Handshake.MODE_PAIR, secret, secret)
        assertNotNull(o.client)
        assertNotNull(o.server)
        assertArrayEquals(o.client!!.pairKey, o.server!!.pairKey)
        assertEquals("PING", o.echo)
        assertEquals(0, o.failures)
    }

    @Test
    fun wrongPinIsRejectedAndCounted() {
        val token = Crypto.randomBytes(16)
        val o = attempt(
            Handshake.MODE_PAIR,
            PairingWindow.material(token, "000000"),
            PairingWindow.material(token, "123456"),
        )
        assertNull(o.client)
        assertNull(o.server)
        assertNull(o.echo)
        assertEquals(1, o.failures)
    }

    @Test
    fun refusedWhenPairingWindowIsClosed() {
        val secret = PairingWindow.material(Crypto.randomBytes(16), "123456")
        val o = attempt(Handshake.MODE_PAIR, secret, null)
        assertNull(o.client)
        assertNull(o.server)
        assertEquals(0, o.failures)
    }

    @Test
    fun sessionWithStoredPairKeyWorksAndWrongKeyFails() {
        val key = Crypto.randomBytes(32)
        val ok = attempt(Handshake.MODE_SESSION, key, key)
        assertNotNull(ok.server)
        assertEquals("PING", ok.echo)

        val bad = attempt(Handshake.MODE_SESSION, Crypto.randomBytes(32), key)
        assertNull(bad.server)
        assertNull(bad.echo)
        assertEquals(1, bad.failures)
    }

    @Test
    fun pairingPayloadRoundTrips() {
        val id = Crypto.randomBytes(16)
        val secret = Crypto.randomBytes(16)
        val parsed = PairingPayload.parse(PairingPayload(id, "192.168.100.13", 48555, secret, "X96Q & TV").toUri())
        assertNotNull(parsed)
        assertArrayEquals(id, parsed!!.serverId)
        assertArrayEquals(secret, parsed.secret)
        assertEquals("192.168.100.13", parsed.host)
        assertEquals(48555, parsed.port)
        assertEquals("X96Q & TV", parsed.name)
    }

    @Test
    fun pairingPayloadRejectsGarbage() {
        assertNull(PairingPayload.parse("https://example.com"))
        assertNull(PairingPayload.parse("hayat://pair?v=1&h=1.2.3.4&p=99999&s=AAAA"))
        assertNull(PairingPayload.parse("hayat://pair?v=1&h=&p=1&s=" + Crypto.b64(Crypto.randomBytes(16))))
    }

    @Test
    fun pairingWindowExpiresAndLocksAfterFailures() {
        var now = 1_000L
        val w = PairingWindow(clock = { now }, ttlMs = 100, maxFailures = 2)
        assertNull(w.current())
        w.open()
        assertNotNull(w.current())
        now += 101
        assertNull(w.current())

        w.open()
        w.recordFailure()
        assertNotNull(w.current())
        w.recordFailure()
        assertNull(w.current())
        assertNull(w.secretMaterial())
    }

    @Test
    fun messagesRoundTrip() {
        val cmd = CommandMsg.parse(JSONObject(CommandMsg("1", "PING").toJson()))
        assertEquals("PING", cmd.cmd)
        val ack = Ack.parse(JSONObject(Ack("1", AckStatus.UNSUPPORTED, "nope").toJson()))
        assertEquals(AckStatus.UNSUPPORTED, ack.status)
        assertEquals("nope", ack.detail)
    }
}
