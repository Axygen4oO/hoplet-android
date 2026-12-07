package com.wdtt.client

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().drawWithCache {
        val blueGlow = Brush.radialGradient(
            colors = listOf(HopletBlue.copy(alpha = 0.27f), Color.Transparent),
            center = Offset(size.width * 0.02f, size.height * 0.21f),
            radius = size.maxDimension * 0.58f,
        )
        val cyanGlow = Brush.radialGradient(
            colors = listOf(HopletCyan.copy(alpha = 0.13f), Color.Transparent),
            center = Offset(size.width * 0.92f, size.height * 0.08f),
            radius = size.maxDimension * 0.48f,
        )
        onDrawBehind {
            drawRect(HopletNight)
            drawRect(blueGlow)
            drawRect(cyanGlow)
        }
    })
}
