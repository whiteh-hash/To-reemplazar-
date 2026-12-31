package com.example.ui.theater

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberAttention
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanDeepContainer
import com.example.ui.theme.CyanPresence
import com.example.ui.theme.EmeraldNominal
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TitaniumPrimary
import com.example.ui.theme.TitaniumSecondary

enum class AgentExecStatus {
    AWAITING_AUTH,
    RUNNING,
    COMPLETED,
    DENIED,
    ERROR
}

data class ExecutionLayerStep(
    val label: String,
    val done: Boolean = false,
    val active: Boolean = false,
    val failed: Boolean = false
)

data class AgentExecutionWindowState(
    val id: String,
    val title: String,
    val subtitle: String,
    val commandPreview: String,
    val scriptPath: String? = null,
    val scriptContent: String? = null,
    val outputLines: List<String> = emptyList(),
    val status: AgentExecStatus = AgentExecStatus.AWAITING_AUTH,
    val riskLabel: String = "MEDIO",
    val sourceTag: String = "UBUNTU",
    val durationMs: Long = 0L,
    val layers: List<ExecutionLayerStep> = emptyList()
)

@Composable
fun CinematicExecutionWindow(
    state: AgentExecutionWindowState,
    onAuthorize: () -> Unit,
    onDeny: () -> Unit,
    onDismiss: () -> Unit,
    onOpenTerminal: () -> Unit,
    onCancel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accentColor = when (state.status) {
        AgentExecStatus.AWAITING_AUTH -> AmberAttention
        AgentExecStatus.RUNNING -> CyanPresence
        AgentExecStatus.COMPLETED -> EmeraldNominal
        AgentExecStatus.DENIED -> CrimsonRisk
        AgentExecStatus.ERROR -> CrimsonRisk
    }
    val statusBadge = when (state.status) {
        AgentExecStatus.AWAITING_AUTH -> "AUTORIZACIÓN REQUERIDA"
        AgentExecStatus.RUNNING -> "EJECUTANDO EN VIVO"
        AgentExecStatus.COMPLETED -> "COMPLETADO"
        AgentExecStatus.DENIED -> "ACCESO DENEGADO"
        AgentExecStatus.ERROR -> "ERROR"
    }
    val statusBg = when (state.status) {
        AgentExecStatus.AWAITING_AUTH -> AmberContainer
        AgentExecStatus.RUNNING -> CyanDeepContainer
        AgentExecStatus.COMPLETED -> Color(0xFF0E2B22)
        AgentExecStatus.DENIED, AgentExecStatus.ERROR -> CrimsonContainer
    }

    val pulseTransition = rememberInfiniteTransition(label = "agent_exec_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val outerShape = RoundedCornerShape(22.dp)
    val contentScroll = rememberScrollState()
    LaunchedEffect(state.outputLines.size) {
        if (state.outputLines.isNotEmpty()) {
            contentScroll.animateScrollTo(contentScroll.maxValue)
        }
    }

    AnimatedVisibility(
        visible = true,
        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f),
        exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.94f),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianVoid.copy(alpha = 0.80f))
                .padding(horizontal = 14.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            HolographicBackdrop(
                accentColor = accentColor,
                isPlaying = state.status == AgentExecStatus.RUNNING || state.status == AgentExecStatus.AWAITING_AUTH,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .shadow(28.dp, outerShape)
                    .clip(outerShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ObsidianElevated.copy(alpha = 0.98f),
                                ObsidianSurface.copy(alpha = 0.98f),
                                Color(0xFF060A10)
                            )
                        )
                    )
                    .border(1.5.dp, accentColor.copy(alpha = 0.72f), outerShape)
                    .testTag("agent_exec_window")
            ) {
                HolographicCornerBrackets(
                    accentColor = accentColor,
                    modifier = Modifier.matchParentSize()
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Top header bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        accentColor.copy(
                                            alpha = if (state.status == AgentExecStatus.RUNNING || state.status == AgentExecStatus.AWAITING_AUTH) {
                                                pulseAlpha
                                            } else 1f
                                        )
                                    )
                            )
                            Text(
                                text = "${state.sourceTag} · AGENTE",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    letterSpacing = 1.4.sp,
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = statusBg,
                                border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = statusBadge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.6.sp
                                    ),
                                    color = accentColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    maxLines = 1
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("agent_exec_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Cerrar ventana de ejecución",
                                tint = TitaniumSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Title + subtitle
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TitaniumPrimary
                        )
                        Text(
                            text = state.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.status == AgentExecStatus.AWAITING_AUTH) AmberAttention else TitaniumSecondary
                        )
                    }

                    // Execution layers pipeline
                    if (state.layers.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.layers.forEach { layer ->
                                val layerColor = when {
                                    layer.failed -> CrimsonRisk
                                    layer.done -> EmeraldNominal
                                    layer.active -> accentColor
                                    else -> TitaniumSecondary.copy(alpha = 0.45f)
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = ObsidianVoid.copy(alpha = 0.72f),
                                    border = BorderStroke(0.8.dp, layerColor.copy(alpha = if (layer.active || layer.done || layer.failed) 0.75f else 0.25f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(layerColor)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = layer.label,
                                            fontSize = 10.sp,
                                            color = layerColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.status == AgentExecStatus.RUNNING) {
                        LinearProgressIndicator(
                            color = CyanPresence,
                            trackColor = ObsidianOutline,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }

                    // Scrollable body: command + script preview + live console output
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 360.dp)
                            .verticalScroll(contentScroll),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Command preview box
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF05080D),
                            border = BorderStroke(1.dp, ObsidianOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Terminal,
                                    contentDescription = null,
                                    tint = CyanPresence,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "$ ${state.commandPreview}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = CyanPresence,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = ObsidianElevated
                                ) {
                                    Text(
                                        text = state.riskLabel,
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (state.riskLabel == "ALTO") CrimsonRisk else AmberAttention,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        // Script preview (when agent created a script)
                        if (!state.scriptContent.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF070B12),
                                border = BorderStroke(0.9.dp, accentColor.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Code,
                                            contentDescription = null,
                                            tint = AmberAttention,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = state.scriptPath ?: "script.sh",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = AmberAttention
                                        )
                                    }
                                    Text(
                                        text = state.scriptContent.trim(),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        color = TitaniumPrimary.copy(alpha = 0.9f)
                                    )
                                }
                            }
                        }

                        // Live execution console output
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF030508),
                            border = BorderStroke(0.9.dp, ObsidianOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "SALIDA EN VIVO",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        letterSpacing = 1.sp,
                                        color = TitaniumSecondary
                                    )
                                    if (state.durationMs > 0L) {
                                        Text(
                                            text = "${state.durationMs} ms",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            color = EmeraldNominal
                                        )
                                    }
                                }
                                if (state.outputLines.isEmpty()) {
                                    Text(
                                        text = when (state.status) {
                                            AgentExecStatus.AWAITING_AUTH -> "En espera de tu orden. Di «acceso autorizado» o «acceso denegado»."
                                            AgentExecStatus.RUNNING -> "Inicializando capa Ubuntu 24.04..."
                                            AgentExecStatus.DENIED -> "Ejecución abortada por el jefe."
                                            else -> "(Sin salida)"
                                        },
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = TitaniumSecondary
                                    )
                                } else {
                                    state.outputLines.forEach { line ->
                                        Text(
                                            text = line,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp,
                                            color = when {
                                                state.status == AgentExecStatus.ERROR -> CrimsonRisk
                                                line.startsWith("[OK]") || line.startsWith("✓") -> EmeraldNominal
                                                line.startsWith("[!") -> AmberAttention
                                                else -> TitaniumPrimary
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Bottom action bar
                    when (state.status) {
                        AgentExecStatus.AWAITING_AUTH -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Mic,
                                    contentDescription = null,
                                    tint = AmberAttention,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Voz o toque: «acceso autorizado» / «acceso denegado»",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TitaniumSecondary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onDeny,
                                    border = BorderStroke(1.dp, CrimsonRisk.copy(alpha = 0.8f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonRisk),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("agent_exec_deny_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Acceso denegado", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Button(
                                    onClick = onAuthorize,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldNominal,
                                        contentColor = ObsidianVoid
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("agent_exec_approve_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Acceso autorizado",
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        AgentExecStatus.RUNNING -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Shield,
                                        contentDescription = null,
                                        tint = CyanPresence,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Ejecutando en vivo...",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = CyanPresence,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    onClick = onCancel,
                                    border = BorderStroke(1.dp, CrimsonRisk.copy(alpha = 0.85f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonRisk),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("agent_exec_stop_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Stop,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Detener", maxLines = 1)
                                }
                            }
                        }

                        AgentExecStatus.COMPLETED, AgentExecStatus.DENIED, AgentExecStatus.ERROR -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenTerminal,
                                    border = BorderStroke(1.dp, CyanPresence.copy(alpha = 0.65f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanPresence),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("agent_exec_open_terminal_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Terminal,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ver consola", maxLines = 1)
                                }
                                Button(
                                    onClick = onDismiss,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ObsidianElevated,
                                        contentColor = TitaniumPrimary
                                    ),
                                    border = BorderStroke(1.dp, ObsidianOutline),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("agent_exec_done_close_button")
                                ) {
                                    Icon(
                                        imageVector = when (state.status) {
                                            AgentExecStatus.COMPLETED -> Icons.Outlined.CheckCircle
                                            else -> Icons.Outlined.ErrorOutline
                                        },
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cerrar", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
