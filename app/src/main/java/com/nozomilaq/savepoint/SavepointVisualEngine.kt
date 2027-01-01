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
import kotlin.math.cos
import kotlin.math.sin

/** Midnight Glass renderer: layered night gradients, drifting aurora and restrained luminous particles. */
internal object SavepointVisuals {
    val Void = Color(0xFF090612)
    val Ink = Color(0xFF120B20)
    val Violet = Color(0xFFA66BFF)
    val Iris = Color(0xFFD4B7FF)
    val Ice = Color(0xFF83CFFF)
    val Rose = Color(0xFFE6A5D4)
    val Text = Color(0xFFF7F1FF)
    val Muted = Color(0xFFB8A9CA)
}

@Composable
internal fun SavepointAtmosphere(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "midnight-glass-atmosphere")
    val drift = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(28000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "aurora-drift"
    )
    val breathe = transition.animateFloat(
        initialValue = .45f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ambient-breathe"
    )
    val shimmer = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(11000, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "light-sweep"
    )
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(Brush.linearGradient(
            colors = listOf(Color(0xFF080510), Color(0xFF10091D), Color(0xFF160D27), Color(0xFF090612)),
            start = Offset(0f, 0f), end = Offset(w * .85f, h)
        ))
        val p = drift.value
        val glow = breathe.value
        val left = Offset(w * (.04f + .18f * p), h * (.10f + .12f * p))
        val right = Offset(w * (.94f - .17f * p), h * (.44f - .08f * p))
        val low = Offset(w * (.48f + .12f * cos(p * PI).toFloat()), h * 1.02f)
        drawCircle(
            Brush.radialGradient(listOf(Color(0x665D25A8).copy(alpha = .52f * glow), Color(0x332D1760), Color.Transparent), left, w * .82f),
            w * .82f, left
        )
        drawCircle(
            Brush.radialGradient(listOf(Color(0x554C75D8).copy(alpha = .42f * glow), Color(0x222E3E91), Color.Transparent), right, w * .76f),
            w * .76f, right
        )
        drawCircle(
            Brush.radialGradient(listOf(Color(0x554D1C73).copy(alpha = .48f * glow), Color(0x22210D3B), Color.Transparent), low, w * .88f),
            w * .88f, low
        )
        // Soft diagonal aurora ribbons, deliberately subtle behind readable content.
        for (i in 0..2) {
            val y = h * (.20f + i * .115f) + sin((p * 2.0 * PI) + i) .toFloat() * h * .035f
            val start = Offset(-w * .15f, y)
            val end = Offset(w * 1.12f, y - h * (.12f + i * .025f))
            drawLine(
                brush = Brush.linearGradient(listOf(Color.Transparent, Color(0x183E8DFF), Color(0x224D1A83), Color.Transparent), start, end),
                start = start, end = end, strokeWidth = h * .055f
            )
        }
        // Slow moving dust motes and tiny glints.
        for (i in 0..25) {
            val seed = i.toFloat()
            val x = ((i * 73) % 101) / 101f * w + sin(p * 2.0 * PI + seed) .toFloat() * w * .012f
            val y = ((i * 47 + 13) % 97) / 97f * h + cos(p * 2.0 * PI + seed) .toFloat() * h * .008f
            val twinkle = (.5f + .5f * sin(shimmer.value * 2.0 * PI + seed)).toFloat()
            drawCircle(Color(0xFFDCC8FF).copy(alpha = .07f + twinkle * .13f), (1.0f + (i % 3) * .35f).dp.toPx(), Offset(x, y))
        }
        val orbit = Offset(w * (.88f - .04f * p), h * .15f)
        for (i in 0..2) {
            drawCircle(
                Color(0x66D9B7FF).copy(alpha = (.10f + .08f * glow)),
                w * (.10f + i * .055f), orbit,
                style = Stroke(width = 1.dp.toPx())
            )
        }
        val sweepX = -w * .25f + shimmer.value * w * 1.5f
        drawLine(
            Brush.linearGradient(listOf(Color.Transparent, Color(0x087F54D9), Color.Transparent)),
            Offset(sweepX, h * .24f), Offset(sweepX + w * .18f, h * .24f), strokeWidth = 2.dp.toPx()
        )
    }
}

internal fun Modifier.savepointGlass(
    shape: RoundedCornerShape = RoundedCornerShape(28.dp),
    emphasis: Boolean = false
): Modifier = this
    .clip(shape)
    .background(
        Brush.linearGradient(
            if (emphasis) listOf(Color(0xE82D1B48), Color(0xD91B1430), Color(0xE824183B))
            else listOf(Color(0xD91C142E), Color(0xC9161026), Color(0xD9211737))
        )
    )
    .border(
        1.dp,
        Brush.linearGradient(listOf(Color(0x66E2C7FF), Color(0x223D8FFF), Color(0x557E52B7))),
        shape
    )
