package com.example.ui.presence

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.state.PresenceMode
import com.example.ui.theme.AmberAttention
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanMuted
import com.example.ui.theme.CyanPresence
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

@Composable
fun PresenceOrb(
    mode: PresenceMode,
    amplitude: Float,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 278.dp,
    showFloorReflection: Boolean = true,
    forceVisible: Boolean = false,
    moodColor: Color? = null
) {
    val visible = forceVisible || (mode != PresenceMode.SLEEP)
    val orbCd = stringResource(R.string.cd_presence_orb)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240)) + scaleIn(spring(stiffness = 380f, dampingRatio = 0.76f), initialScale = 0.4f),
        exit = fadeOut(tween(160)) + scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.16f),
        modifier = modifier
    ) {
        val smoothAmp by animateFloatAsState(
            targetValue = amplitude.coerceIn(0f, 1f),
            animationSpec = tween(durationMillis = 55),
            label = "orb_amp"
        )

        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val pressScale by animateFloatAsState(
            targetValue = if (isPressed) 0.94f else 1f,
            animationSpec = spring(stiffness = 520f, dampingRatio = 0.65f),
            label = "orb_press"
        )

        val targetAccent = when (mode) {
            PresenceMode.ERROR -> CrimsonRisk
            PresenceMode.LISTENING -> moodColor ?: CyanPresence
            PresenceMode.SPEAKING -> moodColor ?: CyanMuted
            PresenceMode.WORKING -> moodColor ?: CyanPresence
            else -> moodColor ?: CyanPresence
        }
        val accentColor by animateColorAsState(
            targetValue = targetAccent,
            animationSpec = tween(420),
            label = "orb_accent"
        )

        val transition = rememberInfiniteTransition(label = "orb_loop")
        val rotSlow by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (mode == PresenceMode.WORKING) 7500 else 18000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orb_rot_slow"
        )
        val rotReverse by transition.animateFloat(
            initialValue = 360f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (mode == PresenceMode.WORKING) 5200 else 11500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orb_rot_rev"
        )
        val orbitPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orb_satellites"
        )
        val breath by transition.animateFloat(
            initialValue = 0.95f,
            targetValue = 1.055f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (mode) {
                        PresenceMode.SPEAKING -> 760
                        PresenceMode.WORKING -> 1000
                        PresenceMode.LISTENING -> 1400
                        else -> 2400
                    },
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orb_breath"
        )
        val sonarPulse by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orb_sonar"
        )

        val scaleFactor = (if (reducedMotion) {
            1f + smoothAmp * 0.04f
        } else {
            when (mode) {
                PresenceMode.SPEAKING -> (0.94f + smoothAmp * 0.17f) * breath
                PresenceMode.LISTENING -> (0.96f + smoothAmp * 0.13f) * breath
                PresenceMode.WORKING -> 0.95f * breath
                PresenceMode.ERROR -> 0.95f
                else -> 0.94f + (breath - 0.95f) * 0.65f
            }
        }) * pressScale

        val tiltAngle = if (reducedMotion) 0f else sin((rotSlow * PI / 180f).toFloat()) * when (mode) {
            PresenceMode.SPEAKING -> 6.8f
            PresenceMode.WORKING -> 4.5f
            PresenceMode.LISTENING -> 3.4f
            else -> 2.1f
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(orbSize)
                    .testTag("presence_orb_button")
                    .semantics { contentDescription = orbCd }
                    .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxR = size.minDimension / 2f
                    val glowStrength = when (mode) {
                        PresenceMode.SPEAKING -> 0.48f + smoothAmp * 0.25f
                        PresenceMode.LISTENING -> 0.40f + smoothAmp * 0.22f
                        PresenceMode.WORKING -> 0.44f
                        PresenceMode.ERROR -> 0.42f
                        else -> 0.26f
                    }

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = glowStrength),
                                accentColor.copy(alpha = glowStrength * 0.36f),
                                Color(0xFF0A3978).copy(alpha = glowStrength * 0.22f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = maxR
                        ),
                        radius = maxR,
                        center = center
                    )

                    if (!reducedMotion && (mode == PresenceMode.LISTENING || mode == PresenceMode.WORKING || mode == PresenceMode.SPEAKING)) {
                        val pulseR = maxR * (0.58f + sonarPulse * 0.40f)
                        val pulseAlpha = (1f - sonarPulse) * if (mode == PresenceMode.WORKING) 0.55f else 0.35f + smoothAmp * 0.2f
                        drawCircle(
                            color = accentColor.copy(alpha = pulseAlpha.coerceIn(0f, 0.7f)),
                            radius = pulseR,
                            center = center,
                            style = Stroke(width = 1.4.dp.toPx())
                        )
                    }

                    val rAngle = if (reducedMotion) 0f else rotSlow
                    val rAngle2 = if (reducedMotion) 0f else rotReverse
                    val activeOrbit = if (reducedMotion) 0f else orbitPhase

                    withTransform({
                        rotate(degrees = 24f + rAngle * 0.08f, pivot = center)
                    }) {
                        val w = maxR * 1.92f
                        val h = maxR * 0.64f
                        drawOval(
                            color = accentColor.copy(alpha = if (mode == PresenceMode.WORKING) 0.52f else 0.26f),
                            topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                            size = Size(w, h),
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                        val px = center.x + cos(activeOrbit) * (w / 2f)
                        val py = center.y + sin(activeOrbit) * (h / 2f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White, accentColor, Color.Transparent),
                                center = Offset(px, py),
                                radius = 6.dp.toPx()
                            ),
                            radius = 6.dp.toPx(),
                            center = Offset(px, py)
                        )
                    }

                    withTransform({
                        rotate(degrees = -32f - rAngle2 * 0.05f, pivot = center)
                    }) {
                        val w = maxR * 1.84f
                        val h = maxR * 0.56f
                        drawOval(
                            color = Color(0xFF7CAEFF).copy(alpha = 0.22f),
                            topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                            size = Size(w, h),
                            style = Stroke(width = 1.dp.toPx())
                        )
                        val px = center.x + cos(-activeOrbit * 1.25f + 1.8f) * (w / 2f)
                        val py = center.y + sin(-activeOrbit * 1.25f + 1.8f) * (h / 2f)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.9f),
                            radius = 2.4.dp.toPx(),
                            center = Offset(px, py)
                        )
                    }

                    val arcR1 = maxR * 0.91f
                    val arcTL1 = Offset(center.x - arcR1, center.y - arcR1)
                    val arcSz1 = Size(arcR1 * 2f, arcR1 * 2f)
                    drawArc(
                        color = accentColor.copy(alpha = 0.58f),
                        startAngle = rAngle + 16f,
                        sweepAngle = if (mode == PresenceMode.WORKING) 128f else 84f,
                        useCenter = false,
                        topLeft = arcTL1,
                        size = arcSz1,
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = accentColor.copy(alpha = 0.34f),
                        startAngle = rAngle + 148f,
                        sweepAngle = 92f,
                        useCenter = false,
                        topLeft = arcTL1,
                        size = arcSz1,
                        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = Color(0xFF5CA8FF).copy(alpha = 0.35f),
                        startAngle = rAngle + 275f,
                        sweepAngle = 60f,
                        useCenter = false,
                        topLeft = arcTL1,
                        size = arcSz1,
                        style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                    )

                    val dotRingR = maxR * 0.96f
                    val dotCount = 60
                    val dotOffset = if (reducedMotion) 0f else (rotReverse * PI / 180f).toFloat()
                    for (i in 0 until dotCount) {
                        val theta = (i.toFloat() / dotCount) * (2f * PI).toFloat() + dotOffset
                        val band = sin(theta * 2f)
                        if (band > -0.25f) {
                            val spike = if (mode == PresenceMode.SPEAKING || mode == PresenceMode.LISTENING) {
                                smoothAmp * 5.dp.toPx() * abs(sin(theta * 6f + activeOrbit * 2f))
                            } else {
                                0f
                            }
                            val px = center.x + cos(theta) * (dotRingR + spike)
                            val py = center.y + sin(theta) * (dotRingR + spike)
                            drawCircle(
                                color = accentColor.copy(alpha = (0.16f + 0.42f * band).coerceIn(0f, 0.65f)),
                                radius = if (i % 5 == 0) 1.7.dp.toPx() else 0.9.dp.toPx(),
                                center = Offset(px, py)
                            )
                        }
                    }

                    val innerArcR = maxR * 0.82f
                    val innerTL = Offset(center.x - innerArcR, center.y - innerArcR)
                    val innerSz = Size(innerArcR * 2f, innerArcR * 2f)
                    drawArc(
                        color = accentColor.copy(alpha = if (mode == PresenceMode.SPEAKING) 0.78f else 0.42f),
                        startAngle = rAngle2 + 8f,
                        sweepAngle = 112f,
                        useCenter = false,
                        topLeft = innerTL,
                        size = innerSz,
                        style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = accentColor.copy(alpha = 0.25f),
                        startAngle = rAngle2 + 190f,
                        sweepAngle = 98f,
                        useCenter = false,
                        topLeft = innerTL,
                        size = innerSz,
                        style = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                Image(
                    painter = painterResource(id = R.drawable.capitain_orb_core),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth(1.0f)
                        .aspectRatio(760f / 564f)
                        .alpha(if (mode == PresenceMode.ERROR) 0.75f else 1f)
                        .graphicsLayer {
                            scaleX = scaleFactor
                            scaleY = scaleFactor
                            rotationZ = tiltAngle
                        }
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scaleFactor
                            scaleY = scaleFactor
                        }
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val tintAlpha = when (mode) {
                        PresenceMode.ERROR -> 0.34f
                        PresenceMode.SPEAKING -> 0.22f + smoothAmp * 0.14f
                        PresenceMode.WORKING -> 0.26f
                        else -> 0.15f
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (mode == PresenceMode.SPEAKING) 0.22f + smoothAmp * 0.18f else 0.08f),
                                accentColor.copy(alpha = tintAlpha),
                                if (mode == PresenceMode.ERROR) AmberAttention.copy(alpha = 0.12f) else Color.Transparent
                            ),
                            center = center,
                            radius = size.minDimension * 0.38f
                        ),
                        radius = size.minDimension * 0.38f,
                        center = center,
                        blendMode = BlendMode.Screen
                    )
                }
            }

            if (showFloorReflection) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .height(38.dp)
                ) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val floorGlow = (0.28f + smoothAmp * 0.36f).coerceIn(0.22f, 0.80f)

                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = floorGlow * 0.38f),
                                accentColor.copy(alpha = floorGlow),
                                accentColor.copy(alpha = floorGlow * 0.18f),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = size.width * 0.36f
                        ),
                        topLeft = Offset(cx - size.width * 0.38f, cy - size.height * 0.44f),
                        size = Size(size.width * 0.76f, size.height * 0.88f)
                    )

                    val pulseBoost = if (mode == PresenceMode.SPEAKING || mode == PresenceMode.WORKING) 1.15f else 0.75f
                    listOf(0.98f to 0.22f, 0.78f to 0.38f, 0.54f to 0.62f, 0.32f to 0.72f).forEach { (wRatio, alpha) ->
                        val w = size.width * wRatio
                        val h = size.height * (0.44f + (1f - wRatio) * 0.22f)
                        drawOval(
                            color = accentColor.copy(alpha = (alpha * pulseBoost).coerceAtMost(0.9f)),
                            topLeft = Offset(cx - w / 2f, cy - h / 2f),
                            size = Size(w, h),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VoiceWaveformBar(
    mode: PresenceMode,
    amplitude: Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    moodColor: Color? = null
) {
    val active = mode == PresenceMode.LISTENING || mode == PresenceMode.SPEAKING
    val smoothAmp by animateFloatAsState(
        targetValue = when {
            active -> amplitude.coerceIn(0.18f, 1f)
            mode == PresenceMode.WORKING -> 0.42f
            else -> 0.05f
        },
        animationSpec = tween(durationMillis = 65),
        label = "wave_amp"
    )
    val transition = rememberInfiniteTransition(label = "wave_loop")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val targetColor = when (mode) {
        PresenceMode.ERROR -> CrimsonRisk
        else -> moodColor ?: CyanPresence
    }
    val barColor by animateColorAsState(targetValue = targetColor, animationSpec = tween(360), label = "wave_color")

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
    ) {
        val count = 51
        val mid = (count - 1) / 2f
        val step = size.width / count
        val barWidth = (step * 0.40f).coerceIn(2.dp.toPx(), 4.dp.toPx())
        val cy = size.height / 2f
        val maxHalfH = size.height * 0.47f

        for (i in 0 until count) {
            val dist = (i - mid) / mid
            val envelope = exp(-(dist * dist) * 4.8f)
            val dynamicWave = if (reducedMotion || (!active && mode != PresenceMode.WORKING)) {
                0.35f + 0.65f * envelope
            } else {
                0.28f + 0.72f * abs(sin(phase + i * 0.54f)) * abs(cos(phase * 0.65f - i * 0.28f))
            }
            val barHalfH = (1.5.dp.toPx() + maxHalfH * envelope * smoothAmp * dynamicWave)
                .coerceAtMost(maxHalfH)
            val x = i * step + (step - barWidth) / 2f
            val alpha = (0.28f + 0.72f * envelope * (if (active || mode == PresenceMode.WORKING) 1f else 0.52f)).coerceIn(0f, 1f)
            drawRoundRect(
                color = barColor.copy(alpha = alpha),
                topLeft = Offset(x, cy - barHalfH),
                size = Size(barWidth, barHalfH * 2f),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
