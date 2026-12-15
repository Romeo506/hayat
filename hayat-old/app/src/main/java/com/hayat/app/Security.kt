package com.hayat.app

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * App Lock: PIN (salted PBKDF2, galat PIN par wait barhta jata hai) + phone ka fingerprint / pattern.
 * Lock on ho to: app khulte hi lock screen, background se wapas aane par lock, aur background awaaz
 * se sensitive kaam (call, WhatsApp) tab tak nahi hote jab tak aap ne haal hi mein unlock na kiya ho.
 */
object AppLock {
    var locked by mutableStateOf(false)
    var waitUntil by mutableStateOf(0L)
    private var lastBackground = 0L
    private var lastUnlock = 0L

    private const val GRACE_MS = 20_000L          // itni der mein wapas aaye to dobara lock nahi
    private const val VOICE_WINDOW_MS = 30 * 60_000L

    fun hasPin(c: Context): Boolean = Store.getStr(c, "pin_hash").isNotEmpty()
    fun enabled(c: Context): Boolean = Store.lockOn(c) && hasPin(c)

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
        return f.generateSecret(PBEKeySpec(pin.toCharArray(), salt, 60_000, 256)).encoded
    }

    fun setPin(c: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Store.putStr(c, "pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
        Store.putStr(c, "pin_hash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
        Store.putLong(c, "pin_fail", 0)
        Store.putLong(c, "pin_until", 0)
    }

    fun clearPin(c: Context) {
        Store.putStr(c, "pin_salt", ""); Store.putStr(c, "pin_hash", "")
        Store.setLockOn(c, false)
        locked = false
    }

    /** true = sahi PIN. Galat par wait lagta hai (5 ghalti ke baad 30s, phir dugna, max 15 min). */
    fun check(c: Context, pin: String): Boolean {
        val now = System.currentTimeMillis()
        val until = Store.getLong(c, "pin_until")
        if (now < until) { waitUntil = until; return false }
        val ok = try {
            val salt = Base64.decode(Store.getStr(c, "pin_salt"), Base64.NO_WRAP)
            val want = Base64.decode(Store.getStr(c, "pin_hash"), Base64.NO_WRAP)
            MessageDigest.isEqual(hash(pin, salt), want)
        } catch (_: Exception) { false }
        if (ok) {
            Store.putLong(c, "pin_fail", 0); Store.putLong(c, "pin_until", 0)
            waitUntil = 0
            markUnlocked()
            return true
        }
        val fails = Store.getLong(c, "pin_fail") + 1
        Store.putLong(c, "pin_fail", fails)
        if (fails >= 5) {
            val step = (fails - 5).coerceAtMost(5).toInt()
            val w = (30_000L shl step).coerceAtMost(15 * 60_000L)
            Store.putLong(c, "pin_until", now + w)
            waitUntil = now + w
        }
        return false
    }

    fun failsLeft(c: Context): Int = (5 - (Store.getLong(c, "pin_fail") % 5).toInt()).coerceIn(1, 5)

    fun markUnlocked() {
        locked = false
        lastUnlock = System.currentTimeMillis()
    }

    /** Process shuru hote hi (service / boot se bhi): lock on ho to locked se shuru. */
    fun init(c: Context) { if (enabled(c)) locked = true }

    fun onAppStart(c: Context, cold: Boolean) {
        if (!enabled(c)) { locked = false; return }
        if (cold && lastUnlock == 0L) { locked = true; return }
        if (System.currentTimeMillis() - lastBackground > GRACE_MS) locked = true
    }

    fun onAppStop() { lastBackground = System.currentTimeMillis() }

    /** Background awaaz / commands ke liye: lock on ho to haal hi mein unlock hona zaroori. */
    fun commandsAllowed(c: Context): Boolean {
        if (!enabled(c)) return true
        if (locked) return false
        if (Brain.uiVisible) return true
        return System.currentTimeMillis() - lastUnlock < VOICE_WINDOW_MS
    }

    /** Phone ka apna lock (fingerprint / pattern / PIN) istemal karne ke liye. null = phone par lock laga hi nahi. */
    fun credentialIntent(c: Context): Intent? {
        val km = c.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return null
        if (!km.isDeviceSecure) return null
        return km.createConfirmDeviceCredentialIntent("HAYAT unlock", "Phone ka lock lagayein")
    }
}
