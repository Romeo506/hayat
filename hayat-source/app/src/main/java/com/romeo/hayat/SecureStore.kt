package com.romeo.hayat

import android.content.Context

/**
 * Kept only so older call sites keep compiling.
 * All key encryption now lives in [KeyVault] (Android Keystore, AES-256-GCM).
 */
object SecureStore {
    /** One-time move of keys saved by older versions (plain text) into the encrypted [KeyVault]. */
    fun migrate(ctx: Context) = Brain.migrateLegacyKeys(ctx)
}
