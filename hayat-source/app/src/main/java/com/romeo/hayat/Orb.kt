package com.romeo.hayat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** The five states of the Living AI Orb. */
enum class OrbState { IDLE, LISTENING, THINKING, SPEAKING, HAPPY }

/**
 * Living AI Orb: a glowing core with holographic rings.
 * IDLE: slow breathing. LISTENING: cyan ripples. THINKING: fast violet rings and orbiting dots.
 * SPEAKING: pulsing core with a wave ring. HAPPY: warm pink/gold sparkles.
 * The animation follows HAYAT's state; it does not measure the real audio level.
 */
@Composable
fun LivingOrb(state: OrbState, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "orb")
    val t by inf.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart),
        label = "orbSlow"
    )
    val fast by inf.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "orbFast"
    )

    Canvas(modifier) {
        val twoPi = (2.0 * PI).toFloat()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val c = Offset(cx, cy)
        val base = min(size.width, size.height) / 2f

        val c1: Color
        val c2: Color
        when (state) {
            OrbState.IDLE -> { c1 = Color(0xFF4DD0FF); c2 = Color(0xFF7C4DFF) }
            OrbState.LISTENING -> { c1 = Color(0xFF00E5FF); c2 = Color(0xFF2979FF) }
            OrbState.THINKING -> { c1 = Color(0xFFB388FF); c2 = Color(0xFF5C6BFF) }
            OrbState.SPEAKING -> { c1 = Color(0xFF00E5FF); c2 = Color(0xFFFF6BB5) }
            OrbState.HAPPY -> { c1 = Color(0xFFFFD36B); c2 = Color(0xFFFF6BB5) }
        }

        val pulse = when (state) {
            OrbState.IDLE -> 0.04f * sin(t * twoPi)
            OrbState.LISTENING -> 0.07f * sin(fast * twoPi)
            OrbState.THINKING -> 0.05f * sin(fast * twoPi * 2f)
            OrbState.SPEAKING -> 0.10f * sin(fast * twoPi * 3f) * cos(t * twoPi * 7f)
            OrbState.HAPPY -> 0.12f * abs(sin(fast * twoPi))
        }
        val r = base * 0.40f * (1f + pulse)

        // outer glow
        drawCircle(
            brush = Brush.radialGradient(listOf(c1.copy(alpha = 0.50f), c2.copy(alpha = 0.22f), Color.Transparent), center = c, radius = base),
            radius = base, center = c
        )

        // rotating rings
        for (i in 0..2) {
            val rr = base * (0.56f + 0.13f * i)
            val speed = if (state == OrbState.THINKING) 3f else 1f
            val dir = if (i % 2 == 0) 1f else -1f
            val start = t * 360f * speed * dir + i * 60f
            val sweep = if (state == OrbState.THINKING) 200f else 110f
            drawArc(
                color = c1.copy(alpha = 0.85f - 0.22f * i),
                startAngle = start, sweepAngle = sweep, useCenter = false,
                topLeft = Offset(cx - rr, cy - rr), size = Size(rr * 2f, rr * 2f),
                style = Stroke(width = (2.5f + i * 0.5f).dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // core
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.95f), c1, c2),
                center = Offset(cx - r * 0.25f, cy - r * 0.30f), radius = r * 1.4f
            ),
            radius = r, center = c
        )

        when (state) {
            OrbState.LISTENING -> {
                for (k in 0..2) {
                    val phase = (fast + k / 3f) % 1f
                    drawCircle(
                        color = c1.copy(alpha = (1f - phase) * 0.5f),
                        radius = r + phase * (base - r), center = c,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
            OrbState.THINKING -> {
                for (i in 0 until 5) {
                    val a = t * twoPi * 2f + i * twoPi / 5f
                    val p = Offset(cx + cos(a) * base * 0.78f, cy + sin(a) * base * 0.78f)
                    drawCircle(color = Color.White.copy(alpha = 0.9f), radius = 3.5f.dp.toPx(), center = p)
                }
            }
            OrbState.SPEAKING -> {
                val bars = 48
                for (i in 0 until bars) {
                    val a = i.toFloat() / bars * twoPi
                    val amp = (0.5f + 0.5f * sin(a * 3f + fast * twoPi * 2f)) * (0.5f + 0.5f * sin(fast * twoPi * 5f + i))
                    val inner = r * 1.14f
                    val len = amp * base * 0.2f + 2.dp.toPx()
                    drawLine(
                        color = c1.copy(alpha = 0.9f),
                        start = Offset(cx + cos(a) * inner, cy + sin(a) * inner),
                        end = Offset(cx + cos(a) * (inner + len), cy + sin(a) * (inner + len)),
                        strokeWidth = 2.5f.dp.toPx(), cap = StrokeCap.Round
                    )
                }
            }
            OrbState.HAPPY -> {
                for (i in 0 until 12) {
                    val a = i.toFloat() / 12f * twoPi
                    val phase = (fast + i / 12f) % 1f
                    val d = r + phase * (base - r)
                    drawCircle(
                        color = c1.copy(alpha = 1f - phase),
                        radius = 3.dp.toPx(),
                        center = Offset(cx + cos(a) * d, cy + sin(a) * d)
                    )
                }
            }
            OrbState.IDLE -> { /* breathing only */ }
        }
    }
}

private data class Spark(val x: Float, val y: Float, val r: Float, val k: Int)

/** Animated holographic background: deep gradient, soft colour glows and floating particles. */
@Composable
fun HoloBackground() {
    val inf = rememberInfiniteTransition(label = "bg")
    val t by inf.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(40000, easing = LinearEasing), RepeatMode.Restart),
        label = "bgT"
    )
    val sparks = remember {
        val rnd = Random(7)
        List(36) { Spark(rnd.nextFloat(), rnd.nextFloat(), 1f + rnd.nextFloat() * 2.5f, 1 + rnd.nextInt(3)) }
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF05060F), Color(0xFF0D0A24), Color(0xFF06182A))))
        val blue = Offset(size.width * 0.15f, size.height * 0.18f)
        val violet = Offset(size.width * 0.90f, size.height * 0.75f)
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0x405B6CFF), Color.Transparent), center = blue, radius = size.width * 0.75f),
            radius = size.width * 0.75f, center = blue
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0x40B36BFF), Color.Transparent), center = violet, radius = size.width * 0.8f),
            radius = size.width * 0.8f, center = violet
        )
        for (p in sparks) {
            val yy = (((p.y - t * p.k) % 1f) + 1f) % 1f
            drawCircle(
                color = Color(0xFF9BE7FF).copy(alpha = 0.10f + 0.22f * (p.r / 3.5f)),
                radius = p.r.dp.toPx(),
                center = Offset(p.x * size.width, yy * size.height)
            )
        }
    }
}
