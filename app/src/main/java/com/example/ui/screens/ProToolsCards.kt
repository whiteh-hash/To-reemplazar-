package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.system.ConversionCategory
import com.example.system.SmartUtilities
import com.example.ui.theme.AmberAttention
import com.example.ui.theme.CyanPresence
import com.example.ui.theme.EmeraldNominal
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TitaniumPrimary
import com.example.ui.theme.TitaniumSecondary

enum class FocusMode(val label: String, val seconds: Int) {
    FOCUS_25("Enfoque 25m", 25 * 60),
    DEEP_45("Profundo 45m", 45 * 60),
    BREAK_5("Descanso 5m", 5 * 60)
}

data class FocusTimerState(
    val running: Boolean = false,
    val mode: FocusMode = FocusMode.FOCUS_25,
    val remainingSeconds: Int = FocusMode.FOCUS_25.seconds,
    val totalSeconds: Int = FocusMode.FOCUS_25.seconds,
    val completedRounds: Int = 0,
    val stopwatchRunning: Boolean = false,
    val stopwatchSeconds: Int = 0
)

data class QuickLaunchAppItem(
    val key: String,
    val label: String,
    val query: String,
    val dotColor: Color
)

val defaultQuickLaunchApps: List<QuickLaunchAppItem> = listOf(
    QuickLaunchAppItem("youtube", "YouTube", "youtube", Color(0xFFFF4E45)),
    QuickLaunchAppItem("spotify", "Spotify", "spotify", Color(0xFF1DB954)),
    QuickLaunchAppItem("twitch", "Twitch", "twitch", Color(0xFF9146FF)),
    QuickLaunchAppItem("x", "X", "x", Color(0xFFE2E8F0)),
    QuickLaunchAppItem("tiktok", "TikTok", "tiktok", Color(0xFF25F4EE)),
    QuickLaunchAppItem("github", "GitHub", "github", Color(0xFF94A3B8)),
    QuickLaunchAppItem("wikipedia", "Wikipedia", "wikipedia", Color(0xFFE2C799)),
    QuickLaunchAppItem("translate", "Traductor", "traductor", Color(0xFF5CE1FF)),
    QuickLaunchAppItem("maps", "Maps", "maps", Color(0xFF34D399)),
    QuickLaunchAppItem("reddit", "Reddit", "reddit", Color(0xFFFF6E40))
)

@Composable
fun FocusPomodoroCard(
    state: FocusTimerState,
    onSelectMode: (FocusMode) -> Unit,
    onToggleFocus: () -> Unit,
    onResetFocus: () -> Unit,
    onToggleStopwatch: () -> Unit,
    onResetStopwatch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progressTarget = if (state.totalSeconds > 0) {
        (state.remainingSeconds.toFloat() / state.totalSeconds.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val progress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 320),
        label = "focus_arc"
    )
    val mins = state.remainingSeconds / 60
    val secs = state.remainingSeconds % 60
    val swMins = state.stopwatchSeconds / 60
    val swSecs = state.stopwatchSeconds % 60

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ObsidianSurface.copy(alpha = 0.90f),
        border = BorderStroke(
            1.dp,
            if (state.running) AmberAttention.copy(alpha = 0.55f) else ObsidianOutline
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Timer, contentDescription = null, tint = AmberAttention, modifier = Modifier.size(18.dp))
                    Text(
                        text = "ESTUDIO DE ENFOQUE",
                        style = MaterialTheme.typography.labelLarge.copy(
                            letterSpacing = 1.6.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = CyanPresence
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ObsidianElevated,
                    border = BorderStroke(1.dp, AmberAttention.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "${state.completedRounds} rondas",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberAttention,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FocusMode.entries) { mode ->
                    FilterChip(
                        selected = state.mode == mode,
                        onClick = { onSelectMode(mode) },
                        label = { Text(mode.label, maxLines = 1) },
                        modifier = Modifier.testTag("focus_mode_${mode.name.lowercase()}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier.size(104.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(104.dp)) {
                        val strokeW = 7.dp.toPx()
                        val inset = strokeW / 2f
                        val arcSize = Size(size.width - strokeW, size.height - strokeW)
                        drawArc(
                            color = ObsidianOutline,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(AmberAttention, CyanPresence, EmeraldNominal, AmberAttention)
                            ),
                            startAngle = -90f,
                            sweepAngle = progress * 360f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        text = String.format("%02d:%02d", mins, secs),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp
                        ),
                        color = TitaniumPrimary
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (state.running) "Sesión en curso..." else state.mode.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.running) EmeraldNominal else TitaniumSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onToggleFocus,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.running) AmberAttention else CyanPresence,
                                contentColor = ObsidianVoid
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("focus_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (state.running) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (state.running) "Pausa" else "Iniciar", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onResetFocus,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("focus_reset_button")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Reiniciar enfoque", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianElevated.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, ObsidianOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("CRONÓMETRO", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp), color = TitaniumSecondary)
                        Text(
                            text = String.format("%02d:%02d", swMins, swSecs),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                            color = TitaniumPrimary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleStopwatch,
                            modifier = Modifier.testTag("stopwatch_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (state.stopwatchRunning) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = "Iniciar o pausar cronómetro",
                                tint = CyanPresence
                            )
                        }
                        IconButton(
                            onClick = onResetStopwatch,
                            modifier = Modifier.testTag("stopwatch_reset_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Reiniciar cronómetro",
                                tint = TitaniumSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SmartUtilityLabCard(
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var activeTab by remember { mutableIntStateOf(0) }
    var calcExpr by remember { mutableStateOf("1250 * 0.16") }
    var convValue by remember { mutableStateOf("10") }
    var convCategory by remember { mutableStateOf(ConversionCategory.LENGTH) }
    var fromIdx by remember { mutableIntStateOf(0) }
    var toIdx by remember { mutableIntStateOf(3) }
    var pwdLen by remember { mutableFloatStateOf(16f) }
    var pwdSymbols by remember { mutableStateOf(true) }
    var generatedPwd by remember { mutableStateOf(SmartUtilities.generatePassword(16, true)) }
    var decisionText by remember { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ObsidianSurface.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Calculate, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(18.dp))
                Text(
                    text = "UTILIDADES RÁPIDAS",
                    style = MaterialTheme.typography.labelLarge.copy(
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = CyanPresence
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        label = { Text("Calculadora") },
                        modifier = Modifier.testTag("utility_tab_calc")
                    )
                }
                item {
                    FilterChip(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        label = { Text("Conversor") },
                        modifier = Modifier.testTag("utility_tab_conv")
                    )
                }
                item {
                    FilterChip(
                        selected = activeTab == 2,
                        onClick = { activeTab = 2 },
                        label = { Text("Claves & Azar") },
                        modifier = Modifier.testTag("utility_tab_pwd")
                    )
                }
            }

            when (activeTab) {
                0 -> {
                    val result = SmartUtilities.evaluateExpression(
                        calcExpr.replace("×", "*").replace("÷", "/").replace(',', '.')
                    )
                    OutlinedTextField(
                        value = calcExpr,
                        onValueChange = { calcExpr = it },
                        label = { Text("Expresión (+ - * / ^ % sqrt)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("utility_calc_input")
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianElevated,
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = result?.let { "= ${SmartUtilities.formatNumber(it)}" } ?: "Expresión incompleta",
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
                                color = if (result != null) AmberAttention else TitaniumSecondary
                            )
                            if (result != null) {
                                IconButton(
                                    onClick = { clipboard.setText(AnnotatedString(SmartUtilities.formatNumber(result))) },
                                    modifier = Modifier.testTag("utility_calc_copy")
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar resultado", tint = CyanPresence)
                                }
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("sqrt(144)", "(45+15)*3", "2^10", "1800*1.16")) { sample ->
                            FilterChip(
                                selected = false,
                                onClick = { calcExpr = sample },
                                label = { Text(sample) }
                            )
                        }
                    }
                }
                1 -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ConversionCategory.entries) { cat ->
                            FilterChip(
                                selected = convCategory == cat,
                                onClick = {
                                    convCategory = cat
                                    fromIdx = 0
                                    toIdx = if (cat.units.size > 1) 1 else 0
                                },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                    val numVal = convValue.replace(',', '.').toDoubleOrNull() ?: 0.0
                    val safeFrom = fromIdx.coerceIn(0, convCategory.units.lastIndex)
                    val safeTo = toIdx.coerceIn(0, convCategory.units.lastIndex)
                    val outVal = SmartUtilities.convert(numVal, convCategory, safeFrom, safeTo)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = convValue,
                            onValueChange = { convValue = it },
                            label = { Text(convCategory.units[safeFrom].symbol) },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("utility_conv_input")
                        )
                        IconButton(
                            onClick = {
                                val prev = safeFrom
                                fromIdx = safeTo
                                toIdx = prev
                            },
                            modifier = Modifier.testTag("utility_conv_swap")
                        ) {
                            Icon(Icons.Outlined.SwapHoriz, contentDescription = "Invertir unidades", tint = AmberAttention)
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianElevated,
                            border = BorderStroke(1.dp, ObsidianOutline),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(convCategory.units[safeTo].symbol, style = MaterialTheme.typography.labelSmall, color = CyanPresence)
                                Text(
                                    text = SmartUtilities.formatNumber(outVal),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = TitaniumPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(convCategory.units.indices.toList()) { i ->
                            FilterChip(
                                selected = safeFrom == i,
                                onClick = { fromIdx = i },
                                label = { Text("De ${convCategory.units[i].symbol}") }
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(convCategory.units.indices.toList()) { i ->
                            FilterChip(
                                selected = safeTo == i,
                                onClick = { toIdx = i },
                                label = { Text("A ${convCategory.units[i].symbol}") }
                            )
                        }
                    }
                }
                else -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianElevated,
                        border = BorderStroke(1.dp, AmberAttention.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = generatedPwd,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                color = TitaniumPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { clipboard.setText(AnnotatedString(generatedPwd)) },
                                modifier = Modifier.testTag("utility_pwd_copy")
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar contraseña", tint = CyanPresence)
                            }
                        }
                    }
                    Text(
                        text = "Longitud: ${pwdLen.toInt()} caracteres",
                        style = MaterialTheme.typography.bodySmall,
                        color = TitaniumSecondary
                    )
                    Slider(
                        value = pwdLen,
                        onValueChange = {
                            pwdLen = it
                            generatedPwd = SmartUtilities.generatePassword(it.toInt(), pwdSymbols)
                        },
                        valueRange = 8f..32f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Incluir símbolos", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = pwdSymbols,
                            onCheckedChange = {
                                pwdSymbols = it
                                generatedPwd = SmartUtilities.generatePassword(pwdLen.toInt(), it)
                            }
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { generatedPwd = SmartUtilities.generatePassword(pwdLen.toInt(), pwdSymbols) },
                            colors = ButtonDefaults.buttonColors(containerColor = CyanPresence, contentColor = ObsidianVoid),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("utility_pwd_generate")
                        ) {
                            Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Nueva clave", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { decisionText = "Moneda: ${SmartUtilities.flipCoin()} · Dado: ${SmartUtilities.rollDice(6)}" },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("utility_random_button")
                        ) {
                            Icon(Icons.Outlined.Casino, contentDescription = null, modifier = Modifier.size(16.dp), tint = AmberAttention)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Moneda/Dado", maxLines = 1)
                        }
                    }
                    if (decisionText.isNotBlank()) {
                        Text(decisionText, style = MaterialTheme.typography.labelLarge, color = AmberAttention)
                    }
                }
            }
        }
    }
}

@Composable
fun InAppLaunchpadCard(
    onLaunchApp: (query: String, title: String, kind: String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ObsidianSurface.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Apps, contentDescription = null, tint = AmberAttention, modifier = Modifier.size(18.dp))
                Text(
                    text = "LANZADOR INTERNO",
                    style = MaterialTheme.typography.labelLarge.copy(
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = CyanPresence
                )
            }
            Text(
                text = "Abre cualquier app en ventana flotante sin salir de C.A.P.I.T.A.I.N.",
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumSecondary
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(defaultQuickLaunchApps, key = { it.key }) { app ->
                    Surface(
                        onClick = { onLaunchApp(app.query, app.label, app.key) },
                        shape = RoundedCornerShape(50),
                        color = ObsidianElevated,
                        border = BorderStroke(1.dp, app.dotColor.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("launchpad_${app.key}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(app.dotColor)
                            )
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = TitaniumPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
