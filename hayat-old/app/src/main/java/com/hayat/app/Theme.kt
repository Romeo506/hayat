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
        HPalette("🌌 Midnight", Color(0xFF111214), Color(0xFF1E1F24), Color(0xFF23252A), Color(0xFFB1B0BB), Color(0xFF839593), Color(0xFF9AA4C0)),
        HPalette("🌊 Ocean", Color(0xFF101112), Color(0xFF1E2123), Color(0xFF23272A), Color(0xFF848F97), Color(0xFF9DABA9), Color(0xFFB4BABF)),
        HPalette("🌸 Rose", Color(0xFF181308), Color(0xFF2A220E), Color(0xFF2E2510), Color(0xFFECBB48), Color(0xFFFDA4AF), Color(0xFFE3D3AC)),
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
