package com.nozomilaq.savepoint

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * SAVEPOINT's own rendering layer: animated ambient lighting, orbital accents,
 * glass material and a restrained editorial palette. All screens share this layer.
 */
internal object SavepointVisuals {
    val Void = Color(0xFF080711)
    val Ink = Color(0xFF100C1D)
    val Violet = Color(0xFF8C4BFF)
    val Iris = Color(0xFFC19BFF)
    val Ice = Color(0xFF9BD8FF)
    val Rose = Color(0xFFFF9BCB)
    val Text = Color(0xFFF7F2FF)
    val Muted = Color(0xFFB8ADC9)
}

@Composable
internal fun SavepointAtmosphere(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "savepoint-atmosphere")
    val phase = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(18000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ambient-phase"
    )
    val shimmer = transition.animateFloat(
        initialValue = .12f, targetValue = .28f,
        animationSpec = infiniteRepeatable(tween(6200), RepeatMode.Reverse),
        label = "ambient-shimmer"
    )
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF090713), Color(0xFF120B23), Color(0xFF0B0917))))
        val drift = phase.value
        val first = Offset(w * (.12f + drift * .15f), h * (.10f + drift * .05f))
        val second = Offset(w * (.93f - drift * .12f), h * (.64f - drift * .08f))
        drawCircle(Brush.radialGradient(listOf(Color(0x665F31B9), Color(0x225B2C9B), Color.Transparent), first, w * .78f),
            radius = w * .78f, center = first)
        drawCircle(Brush.radialGradient(listOf(Color(0x333C7AB2), Color(0x183A5B9C), Color.Transparent), second, w * .72f),
            radius = w * .72f, center = second)
        drawCircle(Brush.radialGradient(listOf(Color(0x22C16CFF), Color.Transparent), Offset(w * .52f, h * .92f), w * .55f),
            radius = w * .55f, center = Offset(w * .52f, h * .92f))
        // Fine orbital rings and sparse light points add depth without turning the UI into a wallpaper.
        val ringCenter = Offset(w * .92f, h * .18f)
        for (i in 0..2) {
            val radius = w * (.12f + i * .055f)
            drawCircle(Color.White.copy(alpha = .025f + shimmer.value * .025f), radius, ringCenter, style = Stroke(1.dp.toPx()))
        }
        for (i in 0..22) {
            val x = ((i * 73) % 101) / 101f * w
            val y = ((i * 47 + 13) % 97) / 97f * h
            val twinkle = (.5f + .5f * sin(drift * 2.0 * PI + i)).toFloat()
            drawCircle(Color(0xFFDDC7FF).copy(alpha = .06f + twinkle * .10f), (1.0f + (i % 3) * .35f).dp.toPx(), Offset(x, y))
        }
    }
}

internal fun Modifier.savepointGlass(
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    emphasis: Boolean = false
): Modifier = this
    .clip(shape)
    .background(
        Brush.linearGradient(
            if (emphasis) listOf(Color(0xE52A1A43), Color(0xD51B1635), Color(0xE51A122D))
            else listOf(Color(0xC9231A39), Color(0xB91A1730), Color(0xD51B142E))
        )
    )
    .border(
        1.dp,
        Brush.linearGradient(listOf(Color(0x66D9B8FF), Color(0x223D8BBF), Color(0x557E59B5))),
        shape
    )
