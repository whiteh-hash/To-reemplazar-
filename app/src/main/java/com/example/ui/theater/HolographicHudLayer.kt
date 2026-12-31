package com.example.ui.theater

import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HolographicBackdrop(
    accentColor: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "holo_bg")
    val scanY by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isPlaying) 3600 else 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "holo_scan_y"
    )
    val glowPulse by transition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.22f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "holo_glow"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val gridStep = 34.dp.toPx()
        var x = 0f
        while (x <= size.width) {
            drawLine(
                color = accentColor.copy(alpha = 0.045f),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 0.7.dp.toPx()
            )
            x += gridStep
        }
        var y = 0f
        while (y <= size.height) {
            drawLine(
                color = accentColor.copy(alpha = 0.045f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 0.7.dp.toPx()
            )
            y += gridStep
        }

        val beamTop = (scanY * (size.height + 120f)) - 120f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    accentColor.copy(alpha = glowPulse * 0.55f),
                    accentColor.copy(alpha = glowPulse),
                    Color.Transparent
                ),
                startY = beamTop,
                endY = beamTop + 120f
            ),
            topLeft = Offset(0f, beamTop),
            size = Size(size.width, 120f)
        )
    }
}

@Composable
fun HolographicCornerBrackets(
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val len = 18.dp.toPx()
        val stroke = 2.dp.toPx()
        val inset = 2.dp.toPx()
        val c = accentColor.copy(alpha = 0.85f)

        drawLine(c, Offset(inset, inset), Offset(inset + len, inset), stroke, cap = StrokeCap.Round)
        drawLine(c, Offset(inset, inset), Offset(inset, inset + len), stroke, cap = StrokeCap.Round)

        drawLine(c, Offset(size.width - inset - len, inset), Offset(size.width - inset, inset), stroke, cap = StrokeCap.Round)
        drawLine(c, Offset(size.width - inset, inset), Offset(size.width - inset, inset + len), stroke, cap = StrokeCap.Round)

        drawLine(c, Offset(inset, size.height - inset), Offset(inset + len, size.height - inset), stroke, cap = StrokeCap.Round)
        drawLine(c, Offset(inset, size.height - inset - len), Offset(inset, size.height - inset), stroke, cap = StrokeCap.Round)

        drawLine(c, Offset(size.width - inset - len, size.height - inset), Offset(size.width - inset, size.height - inset), stroke, cap = StrokeCap.Round)
        drawLine(c, Offset(size.width - inset, size.height - inset - len), Offset(size.width - inset, size.height - inset), stroke, cap = StrokeCap.Round)
    }
}

@Composable
fun HolographicDataCoreVisual(
    accentColor: Color,
    amplitude: Float,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "data_core")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "core_angle"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "core_pulse"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val r = (size.minDimension * 0.38f).coerceAtLeast(36.dp.toPx())

        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.24f + amplitude * 0.14f),
                    Color(0xFF071222),
                    Color(0xFF040810)
                ),
                center = center,
                radius = size.maxDimension * 0.72f
            )
        )

        drawCircle(
            color = accentColor.copy(alpha = 0.28f),
            radius = r * pulse,
            center = center,
            style = Stroke(width = 1.2.dp.toPx())
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.18f),
            radius = r * 1.38f,
            center = center,
            style = Stroke(width = 0.9.dp.toPx())
        )

        val arcSz = Size(r * 2.24f, r * 2.24f)
        val arcTL = Offset(center.x - r * 1.12f, center.y - r * 1.12f)
        drawArc(
            color = accentColor.copy(alpha = 0.82f),
            startAngle = angle,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = arcTL,
            size = arcSz,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
        drawArc(
            color = Color.White.copy(alpha = 0.55f),
            startAngle = -angle * 1.4f,
            sweepAngle = 48f,
            useCenter = false,
            topLeft = arcTL,
            size = arcSz,
            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
        )

        for (i in 0 until 24) {
            val theta = (i * 15f + angle * 0.25f) * PI.toFloat() / 180f
            val inner = r * 0.72f
            val outer = r * (0.82f + (if (i % 3 == 0) 0.18f else 0.08f) + amplitude * 0.12f)
            drawLine(
                color = accentColor.copy(alpha = if (i % 3 == 0) 0.65f else 0.28f),
                start = Offset(center.x + cos(theta) * inner, center.y + sin(theta) * inner),
                end = Offset(center.x + cos(theta) * outer, center.y + sin(theta) * outer),
                strokeWidth = if (i % 3 == 0) 1.5.dp.toPx() else 0.8.dp.toPx()
            )
        }

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White, accentColor, Color.Transparent),
                center = center,
                radius = r * 0.42f * pulse
            ),
            radius = r * 0.42f * pulse,
            center = center
        )
    }
}

@Composable
fun MicroAudioBars(
    accentColor: Color,
    isPlaying: Boolean,
    amplitude: Float,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "hud_bars")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hud_bar_phase"
    )
    Canvas(modifier = modifier) {
        val count = 12
        val gap = size.width / count
        val barW = (gap * 0.46f).coerceIn(2.dp.toPx(), 4.dp.toPx())
        for (i in 0 until count) {
            val factor = if (isPlaying) {
                (0.25f + 0.75f * kotlin.math.abs(sin(phase + i * 0.65f)) * amplitude.coerceIn(0.35f, 1f))
            } else {
                0.2f
            }
            val h = (size.height * factor).coerceAtLeast(2.dp.toPx())
            drawLine(
                color = accentColor.copy(alpha = if (isPlaying) 0.9f else 0.35f),
                start = Offset(i * gap + gap / 2f, size.height - h),
                end = Offset(i * gap + gap / 2f, size.height),
                strokeWidth = barW,
                cap = StrokeCap.Round
            )
        }
    }
}
