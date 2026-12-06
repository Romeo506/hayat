package com.romeo.hayat

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts provider API keys with an AES-256 key held by Android Keystore.
 * The encryption key is non-exportable; only ciphertext is stored in app preferences.
 *
 * [read] returns a key typed in Settings if there is one; otherwise the key that was built in from
 * GitHub Actions secrets (so you do not have to type anything). Built-in keys are inside the APK:
 * use this APK only on your own phone and do not share it.
 */
object KeyVault {
    private const val STORE = "hayat_encrypted_keys"
    private const val ALIAS = "hayat_api_keys_aes_gcm"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    /** Key that was built into the APK from GitHub secrets (empty if none). */
    private fun builtIn(name: String): String = when (name) {
        "groq" -> BuildConfig.GROQ_KEY
        "gemini" -> BuildConfig.GEMINI_KEY
        "openrouter" -> BuildConfig.OPENROUTER_KEY
        "elevenlabs" -> BuildConfig.ELEVENLABS_KEY
        "sunnah" -> BuildConfig.SUNNAH_KEY
        "marketstack" -> BuildConfig.MARKETSTACK_KEY
        else -> ""
    }

    fun save(context: Context, name: String, value: String) {
        if (value.isBlank()) {
            context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().remove(name).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.trim().toByteArray(StandardCharsets.UTF_8))
        val packed = ByteBuffer.allocate(cipher.iv.size + encrypted.size)
            .put(cipher.iv)
            .put(encrypted)
            .array()
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            .edit()
            .putString(name, Base64.encodeToString(packed, Base64.NO_WRAP))
            .apply()
    }

    /** Typed-in key if present, otherwise the built-in key. */
    fun read(context: Context, name: String): String =
        readStored(context, name).ifBlank { builtIn(name) }

    /** Only what the user typed in Settings (encrypted on the phone), without the built-in fallback. */
    fun readStored(context: Context, name: String): String {
        val encoded = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getString(name, null)
            ?: return ""
        return try {
            val packed = Base64.decode(encoded, Base64.NO_WRAP)
            require(packed.size > 12)
            val iv = packed.copyOfRange(0, 12)
            val encrypted = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            // If the Android Keystore key was invalidated, fail closed instead of returning corrupt data.
            context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().remove(name).apply()
            ""
        }
    }
}
