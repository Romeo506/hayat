package com.hayat.remote.core.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import com.hayat.remote.core.crypto.Crypto

/** AES-256-GCM key that lives in the Android Keystore and never leaves it. */
class KeyVault(private val alias: String) {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    fun encrypt(plain: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ct = cipher.doFinal(plain)
        return Crypto.b64(cipher.iv + ct)
    }

    fun decrypt(text: String): ByteArray {
        val raw = Crypto.unb64(text)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
        return cipher.doFinal(raw, 12, raw.size - 12)
    }
}

/** SharedPreferences whose values are encrypted with a Keystore-backed key. */
class SecureStore(context: Context, name: String) {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val vault = KeyVault("hayat_$name")

    fun getString(key: String): String? =
        prefs.getString(key, null)?.let { runCatching { String(vault.decrypt(it), Charsets.UTF_8) }.getOrNull() }

    fun putString(key: String, value: String) {
        prefs.edit().putString(key, vault.encrypt(value.toByteArray(Charsets.UTF_8))).apply()
    }
}
