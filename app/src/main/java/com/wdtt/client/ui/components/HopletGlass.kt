package com.wdtt.client.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val HopletRevealEasing = CubicBezierEasing(0.18f, 0.82f, 0.24f, 1f)

@Composable
internal fun HopletGlassSurface(
    shape: Shape,
    tint: Color,
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
    shadowElevation: Dp = 0.dp,
    tonalElevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val highlight = MaterialTheme.colorScheme.tertiary
    val reflection = MaterialTheme.colorScheme.secondary
    val rim = border ?: remember(highlight, reflection) {
        BorderStroke(
            1.dp,
            Brush.linearGradient(
                0f to highlight.copy(alpha = 0.43f),
                0.36f to highlight.copy(alpha = 0.10f),
                0.66f to reflection.copy(alpha = 0.10f),
                1f to reflection.copy(alpha = 0.32f),
            ),
        )
    }
    Surface(
        modifier = modifier,
        shape = shape,
        color = tint,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = rim,
        shadowElevation = shadowElevation,
        tonalElevation = tonalElevation,
    ) {
        Box(
            modifier = Modifier.drawWithCache {
                val sheen = Brush.linearGradient(
                    0f to highlight.copy(alpha = 0.095f),
                    0.38f to highlight.copy(alpha = 0.015f),
                    0.64f to Color.Transparent,
                    1f to reflection.copy(alpha = 0.06f),
                    start = Offset.Zero,
                    end = Offset(size.width * 0.58f, size.height),
                )
                onDrawBehind { drawRect(sheen) }
            },
            propagateMinConstraints = true,
        ) { content() }
    }
}
