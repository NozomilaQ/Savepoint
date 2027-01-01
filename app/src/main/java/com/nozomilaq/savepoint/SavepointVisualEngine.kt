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

/** SAVEPOINT soft-material renderer. A quiet ambient canvas sits behind translucent UI surfaces. */
internal object SavepointVisuals {
    val Void = Color(0xFFF5F2F8)
    val Ink = Color(0xFF292238)
    val Violet = Color(0xFF8968C8)
    val Iris = Color(0xFFBBA8DB)
    val Ice = Color(0xFFB8D7E8)
    val Rose = Color(0xFFE9B8C9)
    val Text = Color(0xFF292238)
    val Muted = Color(0xFF81788D)
}

@Composable
internal fun SavepointAtmosphere(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "savepoint-soft-atmosphere")
    val phase = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(24000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ambient-drift"
    )
    val glow = transition.animateFloat(
        initialValue = .10f, targetValue = .20f,
        animationSpec = infiniteRepeatable(tween(9000), RepeatMode.Reverse),
        label = "ambient-glow"
    )
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFFF8F6FB), Color(0xFFF1EDF7), Color(0xFFF7F5FA))))
        val drift = phase.value
        val a = Offset(w * (.08f + drift * .16f), h * (.10f + drift * .04f))
        val b = Offset(w * (.92f - drift * .13f), h * (.57f - drift * .08f))
        drawCircle(Brush.radialGradient(listOf(Color(0x55C6B3E8), Color(0x22C6B3E8), Color.Transparent), a, w * .78f), w * .78f, a)
        drawCircle(Brush.radialGradient(listOf(Color(0x44B9D8E8), Color(0x18B9D8E8), Color.Transparent), b, w * .70f), w * .70f, b)
        drawCircle(Brush.radialGradient(listOf(Color(0x33E7C7D7), Color.Transparent), Offset(w * .50f, h * .96f), w * .58f), w * .58f, Offset(w * .50f, h * .96f))
        val center = Offset(w * .91f, h * .17f)
        for (i in 0..2) drawCircle(Color.White.copy(alpha = .16f + glow.value * .18f), w * (.12f + i * .052f), center, style = Stroke(1.dp.toPx()))
        for (i in 0..17) {
            val x = ((i * 73) % 101) / 101f * w
            val y = ((i * 47 + 13) % 97) / 97f * h
            val twinkle = (.5f + .5f * sin(drift * 2.0 * PI + i)).toFloat()
            drawCircle(Color.White.copy(alpha = .20f + twinkle * .15f), (1.1f + (i % 3) * .3f).dp.toPx(), Offset(x, y))
        }
    }
}

internal fun Modifier.savepointGlass(
    shape: RoundedCornerShape = RoundedCornerShape(28.dp),
    emphasis: Boolean = false
): Modifier = this
    .clip(shape)
    .background(
        Brush.linearGradient(
            if (emphasis) listOf(Color(0xF5FFFFFF), Color(0xDDF4EFFA), Color(0xE8FFFFFF))
            else listOf(Color(0xEFFFFFFF), Color(0xCCF7F4FA), Color(0xDFFFFFFF))
        )
    )
    .border(
        1.dp,
        Brush.linearGradient(listOf(Color.White.copy(alpha = .98f), Color(0x66C7B6DF), Color(0x88FFFFFF))),
        shape
    )
