package com.hayat.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

class HPalette(
    val name: String,
    val bg: Color,
    val bg2: Color,
    val panel: Color,
    val primary: Color,
    val accent: Color,
    val muted: Color
)

/** App ke rang (theme). Control page se badla ja sakta hai. */
object HTheme {
    val palettes = listOf(
        HPalette("🌌 Midnight", Color(0xFF0B0E1A), Color(0xFF121830), Color(0xFF171E36), Color(0xFF7C6CFF), Color(0xFF38E0C8), Color(0xFF9AA4C0)),
        HPalette("🌊 Ocean", Color(0xFF06121C), Color(0xFF0B2236), Color(0xFF10283D), Color(0xFF2B9CF0), Color(0xFF5EEAD4), Color(0xFFA3BCD0)),
        HPalette("🌸 Rose", Color(0xFF160A14), Color(0xFF281022), Color(0xFF2A1426), Color(0xFFEC4899), Color(0xFFFDA4AF), Color(0xFFD7B9C8)),
        HPalette("🌿 Emerald", Color(0xFF07130E), Color(0xFF0D2619), Color(0xFF10261B), Color(0xFF10B981), Color(0xFFFDE68A), Color(0xFFB2CDBE)),
        HPalette("🔥 Ember", Color(0xFF140C08), Color(0xFF26140D), Color(0xFF2A1A12), Color(0xFFF97316), Color(0xFFFBBF24), Color(0xFFD6BFAE))
    )

    var idx by mutableIntStateOf(0)

    val p: HPalette
        get() = palettes[idx.coerceIn(0, palettes.size - 1)]

    fun load(c: Context) { idx = Store.themeIdx(c) }

    fun set(c: Context, i: Int) {
        idx = i
        Store.setThemeIdx(c, i)
    }
}
