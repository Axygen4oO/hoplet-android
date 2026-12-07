package com.wdtt.client.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wdtt.client.HopletBlue
import com.wdtt.client.HopletCyan
import com.wdtt.client.HopletNight
import com.wdtt.client.WDTTColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class ConnectionControlState {
    READY, CONNECTING, RECONNECTING, CONNECTED, DISCONNECTING, ERROR, DISABLED,
}

@Composable
internal fun TunnelConnectionButton(
    title: String,
    subtitle: String,
    enabled: Boolean,
    state: ConnectionControlState,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent by animateColorAsState(
        targetValue = when (state) {
            ConnectionControlState.READY -> lerp(HopletBlue, HopletCyan, 0.43f)
            ConnectionControlState.CONNECTING -> if (enabled) Color(0xFF9DCEFF) else colors.secondary
            ConnectionControlState.RECONNECTING -> Color(0xFFA8A4F5)
            ConnectionControlState.CONNECTED -> HopletCyan
            ConnectionControlState.DISCONNECTING, ConnectionControlState.DISABLED -> WDTTColors.warning
            ConnectionControlState.ERROR -> colors.error
        },
        animationSpec = tween(280),
        label = "connection accent",
    )
    val cycleMs = when (state) {
        ConnectionControlState.READY -> 4_800
        ConnectionControlState.CONNECTING -> 1_550
        ConnectionControlState.RECONNECTING -> 1_850
        ConnectionControlState.CONNECTED -> 2_500
        ConnectionControlState.DISCONNECTING -> 1_200
        ConnectionControlState.ERROR -> 2_900
        ConnectionControlState.DISABLED -> 3_800
    }
    val phase = rememberInfiniteTransition(label = "connection motion").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(cycleMs, easing = LinearEasing), RepeatMode.Restart),
        label = "connection phase",
    )

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && enabled) 0.94f else 1f,
        animationSpec = tween(durationMillis = if (pressed) 95 else 240, easing = FastOutSlowInEasing),
        label = "connection press",
    )
    val stopAction = enabled && when (state) {
        ConnectionControlState.CONNECTED, ConnectionControlState.CONNECTING, ConnectionControlState.RECONNECTING -> true
        else -> false
    }
    val icon = when {
        stopAction || state == ConnectionControlState.DISCONNECTING -> Icons.Rounded.Stop
        state == ConnectionControlState.ERROR -> Icons.Rounded.ErrorOutline
        state == ConnectionControlState.DISABLED -> Icons.Rounded.HourglassEmpty
        else -> Icons.Rounded.PowerSettingsNew
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(modifier = Modifier.size(156.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val turn = phase.value
                val pulse = (0.5 - 0.5 * cos(2.0 * PI * turn)).toFloat()
                val trackRadius = size.minDimension * 0.425f
                val trackStroke = 1.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        0.68f to Color.Transparent,
                        0.84f to accent.copy(alpha = 0.08f + pulse * 0.06f),
                        1f to Color.Transparent,
                    ),
                    radius = size.minDimension * 0.50f,
                )
                drawCircle(accent.copy(alpha = 0.17f), trackRadius, style = Stroke(trackStroke))
                val ringTopLeft = center - Offset(trackRadius, trackRadius)
                val ringSize = Size(trackRadius * 2f, trackRadius * 2f)
                when (state) {
                    ConnectionControlState.CONNECTING, ConnectionControlState.RECONNECTING -> {
                        val direction = if (state == ConnectionControlState.CONNECTING) 1f else -1f
                        val angle = -90f + direction * turn * 360f
                        val sweep = 54f + 36f * pulse
                        drawArc(
                            accent.copy(alpha = 0.28f), angle - 48f, 36f, false,
                            ringTopLeft, ringSize, style = Stroke(trackStroke, cap = StrokeCap.Round),
                        )
                        drawArc(
                            accent.copy(alpha = 0.92f), angle, sweep, false,
                            ringTopLeft, ringSize, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
                        )
                        val tipAngle = (angle + if (direction > 0) sweep else 0f) * PI / 180.0
                        val tip = center + Offset(cos(tipAngle).toFloat(), sin(tipAngle).toFloat()) * trackRadius
                        drawCircle(lerp(accent, Color.White, 0.45f), 1.8.dp.toPx(), tip)
                    }
                    ConnectionControlState.CONNECTED -> {
                        drawCircle(accent.copy(alpha = 0.64f), trackRadius, style = Stroke(trackStroke))
                        drawCircle(
                            accent.copy(alpha = (1f - turn) * 0.34f),
                            trackRadius + turn * 10.dp.toPx(),
                            style = Stroke(trackStroke),
                        )
                    }
                    ConnectionControlState.DISCONNECTING -> {
                        drawArc(
                            accent.copy(alpha = 0.88f - 0.45f * pulse),
                            -90f - turn * 360f, 46f + 38f * (1f - pulse), false,
                            ringTopLeft, ringSize, style = Stroke(trackStroke, cap = StrokeCap.Round),
                        )
                    }
                    ConnectionControlState.ERROR -> {
                        drawCircle(accent.copy(alpha = 0.40f + pulse * 0.36f), trackRadius, style = Stroke(trackStroke))
                        drawCircle(
                            accent.copy(alpha = (1f - turn) * 0.25f),
                            trackRadius + turn * 8.dp.toPx(), style = Stroke(1.dp.toPx()),
                        )
                    }
                    ConnectionControlState.DISABLED -> {
                        drawArc(
                            accent.copy(alpha = 0.47f), -90f + turn * 360f, 28f, false,
                            ringTopLeft, ringSize, style = Stroke(trackStroke, cap = StrokeCap.Round),
                        )
                    }
                    ConnectionControlState.READY -> {
                        drawArc(
                            accent.copy(alpha = 0.48f + pulse * 0.36f),
                            -139f + pulse * 13f, 66f, false,
                            ringTopLeft, ringSize, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(122.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            0f to lerp(Color(0xFF162943), accent, if (enabled) 0.29f else 0.16f),
                            0.46f to lerp(HopletNight, accent, 0.13f),
                            1f to HopletNight,
                        )
                    )
                    .border(
                        1.dp,
                        Brush.linearGradient(
                            listOf(lerp(accent, Color.White, 0.33f).copy(alpha = 0.52f), accent.copy(alpha = 0.12f)),
                        ),
                        CircleShape,
                    )
                    .semantics {
                        contentDescription = title
                        if (subtitle.isNotBlank()) stateDescription = subtitle
                    }
                    .clickable(interaction, ripple(), enabled, role = Role.Button, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = icon,
                    transitionSpec = {
                        (fadeIn(tween(190)) + scaleIn(tween(220), initialScale = 0.75f)) togetherWith
                            (fadeOut(tween(110)) + scaleOut(tween(140), targetScale = 0.85f))
                    },
                    label = "connection symbol",
                ) { symbol ->
                    Icon(
                        imageVector = symbol,
                        contentDescription = null,
                        tint = if (state == ConnectionControlState.ERROR) colors.error else lerp(colors.onSurface, accent, 0.22f),
                        modifier = Modifier.size(35.dp),
                    )
                }
            }
        }

        AnimatedContent(
            targetState = title,
            transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(110)) },
            modifier = Modifier.clearAndSetSemantics {},
            label = "connection action",
        ) { action ->
            Text(
                text = action,
                color = colors.onSurface,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                modifier = Modifier.clearAndSetSemantics {},
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
    }
}
