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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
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
                    Color(0xFF030509),
                    Color(0xFF050810),
                    Color(0xFF08101C),
                    Color(0xFF04060A)
                )
            )
        )

        val orbCenter = Offset(size.width * 0.5f, size.height * 0.42f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.14f),
                    accentColor.copy(alpha = 0.04f),
                    Color.Transparent
                ),
                center = orbCenter,
                radius = size.minDimension * 0.88f
            ),
            radius = size.minDimension * 0.88f,
            center = orbCenter
        )

        // Ultra-subtle warm champagne-gold horizon studio glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE2C799).copy(alpha = 0.075f),
                    Color(0xFFE2C799).copy(alpha = 0.02f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f, size.height * 0.88f),
                radius = size.width * 0.72f
            ),
            radius = size.width * 0.72f,
            center = Offset(size.width * 0.5f, size.height * 0.88f)
        )

        // Architectural polar reticle behind the presence orb
        val reticleStroke = 0.8.dp.toPx()
        val ringColor = Color(0xFFF2ECE1).copy(alpha = 0.042f)
        val innerR = size.minDimension * 0.36f
        val outerR = size.minDimension * 0.47f
        drawCircle(color = ringColor, radius = innerR, center = orbCenter, style = Stroke(width = reticleStroke))
        drawCircle(color = accentColor.copy(alpha = 0.055f), radius = outerR, center = orbCenter, style = Stroke(width = reticleStroke))
        for (deg in listOf(0f, 90f, 180f, 270f)) {
            val rad = deg * (PI / 180.0)
            val start = Offset(
                orbCenter.x + (outerR - 6.dp.toPx()) * cos(rad).toFloat(),
                orbCenter.y + (outerR - 6.dp.toPx()) * sin(rad).toFloat()
            )
            val end = Offset(
                orbCenter.x + (outerR + 8.dp.toPx()) * cos(rad).toFloat(),
                orbCenter.y + (outerR + 8.dp.toPx()) * sin(rad).toFloat()
            )
            drawLine(color = Color(0xFFE2C799).copy(alpha = 0.10f), start = start, end = end, strokeWidth = 1.dp.toPx())
        }

        val t = if (reducedMotion) 0f else drift
        for (p in particles) {
            val yDrift = (p.yFrac + sin(t * p.speedFactor + p.phaseOffset) * 0.022f).coerceIn(0f, 1f)
            val xDrift = (p.xFrac + sin(t * 0.5f * p.speedFactor + p.phaseOffset * 1.4f) * 0.014f).coerceIn(0f, 1f)
            val twinkle = 0.55f + 0.45f * sin(t * 2f + p.phaseOffset)
            val moteColor = when (p.phaseOffset.toInt() % 4) {
                0 -> accentColor.copy(alpha = (p.baseAlpha * twinkle).coerceIn(0.03f, 0.42f))
                1 -> Color(0xFFE2C799).copy(alpha = (p.baseAlpha * twinkle * 0.72f).coerceIn(0.02f, 0.30f))
                else -> Color(0xFFF2ECE1).copy(alpha = (p.baseAlpha * twinkle * 0.58f).coerceIn(0.02f, 0.28f))
            }
            drawCircle(
                color = moteColor,
                radius = p.radiusDp.dp.toPx(),
                center = Offset(xDrift * size.width, yDrift * size.height)
            )
        }
    }
}
