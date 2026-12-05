package com.romeo.hayat

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypted storage for API keys.
 * The AES-256 master key lives in the Android Keystore and never leaves it.
 * Each value is encrypted with AES-GCM (random IV) before it is written to SharedPreferences.
 */
object SecureStore {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "hayat_master_key_v1"
    private const val PREFS = "hayat_secure"
    private const val OLD_PREFS = "hayat_prefs"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12

    /** Names of values that are secrets and must never be stored as plain text. */
    private val SECRET_NAMES = setOf("groq", "gemini", "openrouter", "elevenlabs", "sunnah", "marketstack")

    fun isSecret(name: String): Boolean = name in SECRET_NAMES

    private fun masterKey(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        val existing = ks.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    /** Saves [value] encrypted. A blank value deletes the entry. Returns false if encryption failed. */
    @Synchronized
    fun put(ctx: Context, name: String, value: String): Boolean {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (value.isBlank()) {
            p.edit().remove(name).apply()
            return true
        }
        return try {
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.ENCRYPT_MODE, masterKey())
            val iv = c.iv
            val enc = c.doFinal(value.toByteArray(Charsets.UTF_8))
            p.edit().putString(name, Base64.encodeToString(iv + enc, Base64.NO_WRAP)).apply()
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Returns the decrypted value, or an empty string if missing or unreadable. */
    @Synchronized
    fun get(ctx: Context, name: String): String {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(name, null) ?: return ""
        return try {
            val blob = Base64.decode(raw, Base64.NO_WRAP)
            if (blob.size <= IV_BYTES) return ""
            val iv = blob.copyOfRange(0, IV_BYTES)
            val data = blob.copyOfRange(IV_BYTES, blob.size)
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(128, iv))
            String(c.doFinal(data), Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
    }

    /** One-time move of keys saved by older versions (plain text) into encrypted storage. */
    fun migrate(ctx: Context) {
        val old = ctx.getSharedPreferences(OLD_PREFS, Context.MODE_PRIVATE)
        val editor = old.edit()
        var changed = false
        for (n in SECRET_NAMES) {
            val v = old.getString(n, "") ?: ""
            if (v.isNotBlank() && put(ctx, n, v)) {
                editor.remove(n)
                changed = true
            }
        }
        if (changed) editor.apply()
    }
}
