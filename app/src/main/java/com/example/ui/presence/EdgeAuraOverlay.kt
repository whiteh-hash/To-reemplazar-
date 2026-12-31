package com.example.ui.presence

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.state.AuraPhase
import com.example.ui.state.AuraState
import com.example.ui.theme.AmberAttention
import com.example.ui.theme.CyanPresence

@Composable
fun EdgeAuraFrame(
    auraState: AuraState,
    reducedMotion: Boolean,
    lowBatteryDisabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val active = auraState.phase != AuraPhase.OFF && !lowBatteryDisabled
    val targetAlpha = when {
        !active -> 0f
        auraState.dimmed -> 0.22f
        auraState.phase == AuraPhase.DONE -> 0.85f
        else -> 1f
    }
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = if (active) 260 else 380, easing = FastOutSlowInEasing),
        label = "aura_alpha"
    )
    val smoothProgress by animateFloatAsState(
        targetValue = auraState.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "aura_progress"
    )

    val transition = rememberInfiniteTransition(label = "aura_loop")
    val breath by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (reducedMotion) 1500 else 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aura_breath"
    )
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aura_sweep"
    )

    val color = if (auraState.phase == AuraPhase.ERROR) AmberAttention else CyanPresence

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithContent {
                drawContent()
                if (animatedAlpha <= 0.01f) return@drawWithContent
                val cornerPx = 28.dp.toPx()
                val strokeBase = 2.5.dp.toPx()
                val haloWidths = listOf(22.dp.toPx(), 13.dp.toPx(), 6.dp.toPx())
                val haloAlphas = listOf(0.08f, 0.14f, 0.28f)
                val pulseAlpha = animatedAlpha * (if (reducedMotion) 0.55f else breath)

                val inset = strokeBase
                val rectSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                val cr = CornerRadius(cornerPx, cornerPx)

                haloWidths.forEachIndexed { idx, width ->
                    drawRoundRect(
                        color = color.copy(alpha = haloAlphas[idx] * pulseAlpha),
                        topLeft = topLeft,
                        size = rectSize,
                        cornerRadius = cr,
                        style = Stroke(width = width)
                    )
                }

                val perimeterPath = Path().apply {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            left = inset,
                            top = inset,
                            right = size.width - inset,
                            bottom = size.height - inset,
                            cornerRadius = cr
                        )
                    )
                }
                val measure = PathMeasure().apply { setPath(perimeterPath, forceClosed = true) }
                val totalLength = measure.length

                if (auraState.phase == AuraPhase.SEARCHING || auraState.phase == AuraPhase.LOADING) {
                    val activeFraction = smoothProgress.coerceIn(0.18f, 1f)
                    val progressPath = Path()
                    val startOffset = if (reducedMotion) 0f else (sweep * totalLength)
                    val endOffset = startOffset + totalLength * activeFraction
                    if (endOffset <= totalLength) {
                        measure.getSegment(startOffset, endOffset, progressPath, startWithMoveTo = true)
                    } else {
                        measure.getSegment(startOffset, totalLength, progressPath, startWithMoveTo = true)
                        measure.getSegment(0f, endOffset - totalLength, progressPath, startWithMoveTo = true)
                    }
                    drawPath(
                        path = progressPath,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                color.copy(alpha = 0.2f * animatedAlpha),
                                color.copy(alpha = 0.95f * animatedAlpha),
                                Color.White.copy(alpha = 0.65f * animatedAlpha)
                            )
                        ),
                        style = Stroke(width = strokeBase, cap = StrokeCap.Round)
                    )
                } else {
                    drawRoundRect(
                        color = color.copy(alpha = 0.9f * animatedAlpha),
                        topLeft = topLeft,
                        size = rectSize,
                        cornerRadius = cr,
                        style = Stroke(width = strokeBase)
                    )
                }
            }
    ) {
        content()
    }
}
