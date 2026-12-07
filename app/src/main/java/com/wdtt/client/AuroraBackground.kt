package com.wdtt.client

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.runtime.Composable

private val LogoCyan = Color(0xFF00D6F8)
private val LogoCobalt = Color(0xFF1F58FF)

@Composable
internal fun AuroraBackground(modifier: Modifier = Modifier) {
    val drift = rememberInfiniteTransition(label = "aurora").animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(16_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "flare drift",
    )

    Canvas(modifier.drawWithCache {
        val radius = size.minDimension.coerceAtLeast(1f)
        val upper = Flare(LogoCyan, Offset(size.width * 0.83f, size.height * 0.14f), radius * 0.69f, 0.32f)
        val middle = Flare(LogoCobalt, Offset(size.width * 0.04f, size.height * 0.36f), radius * 0.85f, 0.47f)
        val lower = Flare(HopletBlue, Offset(size.width * 0.91f, size.height * 0.81f), radius * 0.84f, 0.33f)
        val reflection = Flare(LogoCyan, Offset(size.width * 0.17f, size.height * 0.98f), radius * 0.62f, 0.21f)
        val base = Brush.verticalGradient(listOf(Color(0xFF07111F), HopletNight, Color(0xFF070F20)))
        onDrawBehind {
            val shift = drift.value * radius
            drawRect(base)
            middle.draw(this, Offset(shift * 0.08f, shift * 0.07f), -34f, 0.66f)
            upper.draw(this, Offset(-shift * 0.13f, shift * 0.05f), -32f, 0.59f)
            lower.draw(this, Offset(shift * 0.12f, -shift * 0.06f), -26f, 0.73f)
            reflection.draw(this, Offset(shift * 0.10f, shift * 0.04f), -32f, 0.62f)
        }
    }) {}
}

private class Flare(color: Color, private val origin: Offset, private val radius: Float, strength: Float) {
    private val light = Brush.radialGradient(
        0f to color.copy(alpha = strength),
        0.30f to color.copy(alpha = strength * 0.76f),
        0.62f to color.copy(alpha = strength * 0.30f),
        0.83f to color.copy(alpha = strength * 0.08f),
        1f to color.copy(alpha = 0f),
        center = origin,
        radius = radius,
    )

    fun draw(scope: DrawScope, drift: Offset, angle: Float, heightScale: Float) = with(scope) {
        withTransform({
            translate(drift.x, drift.y)
            rotate(angle, origin)
            scale(1.25f, heightScale, origin)
        }) {
            drawCircle(light, radius, origin)
        }
    }
}
