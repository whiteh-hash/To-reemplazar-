package com.example.ui.presence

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private data class AmbientParticle(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val speedFactor: Float,
    val phaseOffset: Float,
    val baseAlpha: Float
)

@Composable
fun AmbientSpaceBackdrop(
    accentColor: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val particles = remember {
        List(34) { idx ->
            val seed = (idx * 73 + 19) % 997
            val seed2 = (idx * 151 + 41) % 997
            AmbientParticle(
                xFrac = seed / 997f,
                yFrac = seed2 / 997f,
                radiusDp = 0.7f + ((idx * 17) % 10) * 0.14f,
                speedFactor = 0.45f + ((idx * 13) % 8) * 0.12f,
                phaseOffset = idx * 0.63f,
                baseAlpha = 0.10f + ((idx * 23) % 10) * 0.022f
            )
        }
    }

    val transition = rememberInfiniteTransition(label = "ambient_space")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ambient_drift"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF03060C),
                    Color(0xFF040A13),
                    Color(0xFF06111F),
                    Color(0xFF03060B)
                )
            )
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.13f),
                    accentColor.copy(alpha = 0.04f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f, size.height * 0.42f),
                radius = size.minDimension * 0.85f
            ),
            radius = size.minDimension * 0.85f,
            center = Offset(size.width * 0.5f, size.height * 0.42f)
        )

        val t = if (reducedMotion) 0f else drift
        for (p in particles) {
            val yDrift = (p.yFrac + sin(t * p.speedFactor + p.phaseOffset) * 0.025f).coerceIn(0f, 1f)
            val xDrift = (p.xFrac + sin(t * 0.5f * p.speedFactor + p.phaseOffset * 1.4f) * 0.015f).coerceIn(0f, 1f)
            val twinkle = 0.6f + 0.4f * sin(t * 2f + p.phaseOffset)
            drawCircle(
                color = if (p.phaseOffset.toInt() % 3 == 0) {
                    accentColor.copy(alpha = (p.baseAlpha * twinkle).coerceIn(0.03f, 0.45f))
                } else {
                    Color.White.copy(alpha = (p.baseAlpha * twinkle * 0.72f).coerceIn(0.02f, 0.35f))
                },
                radius = p.radiusDp.dp.toPx(),
                center = Offset(xDrift * size.width, yDrift * size.height)
            )
        }
    }
}
