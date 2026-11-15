package com.hayat.remote.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val CyberDark = darkColorScheme(
    primary = Color(0xFF5B8CFF),
    secondary = Color(0xFF9B6BFF),
    tertiary = Color(0xFF38E1FF),
    background = Color(0xFF070B18),
    surface = Color(0xFF0E1428),
    surfaceVariant = Color(0xFF182040),
    onBackground = Color(0xFFE8ECFF),
    onSurface = Color(0xFFE8ECFF),
    error = Color(0xFFFF5C7A),
)

private val CyberLight = lightColorScheme(
    primary = Color(0xFF3A62E0),
    secondary = Color(0xFF7440E0),
    tertiary = Color(0xFF0B8FB5),
    background = Color(0xFFF3F5FD),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE3E8FA),
    error = Color(0xFFC62F4B),
)

@Composable
fun HayatTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) CyberDark else CyberLight, content = content)
}

/** Translucent card with a blue/violet gradient edge. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(c.primary.copy(alpha = 0.14f), c.secondary.copy(alpha = 0.08f))))
            .border(1.dp, Brush.linearGradient(listOf(c.primary.copy(alpha = 0.6f), c.secondary.copy(alpha = 0.3f))), shape)
            .padding(16.dp),
        content = content,
    )
}
