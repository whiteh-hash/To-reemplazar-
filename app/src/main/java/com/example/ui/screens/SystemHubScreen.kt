package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.brain.KeyUsageInfo
import com.example.brain.OpenJarvisTelemetrySnapshot
import com.example.brain.OpenRouterClient
import com.example.brain.OpenRouterPoolSnapshot
import com.example.security.CapitainAccentTheme
import com.example.system.DiagnosticCheckItem
import com.example.system.UpdateCheckResult
import com.example.ui.theme.AmberAttention
import com.example.ui.theme.CyanPresence
import com.example.ui.theme.EmeraldNominal
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Assistant
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.sp
import com.example.ui.theme.TitaniumPrimary
import com.example.ui.theme.TitaniumSecondary
import com.example.ui.theme.VoiceFontPreset
import com.example.voice.KokoroConfig
import com.example.voice.KokoroVoiceCatalog
import com.example.voice.VoiceOption
import java.util.Locale

data class SystemSettingsSnapshot(
    val selectedVoiceName: String = "",
    val speechRate: Float = 1.04f,
    val speechPitch: Float = 1.0f,
    val preferOfflineStt: Boolean = false,
    val continuousLoop: Boolean = false,
    val carMode: Boolean = false,
    val quietHoursEnabled: Boolean = false,
    val shakeToTalk: Boolean = false,
    val strictLocalOnly: Boolean = false,
    val accentTheme: CapitainAccentTheme = CapitainAccentTheme.CYAN,
    val highContrast: Boolean = false,
    val fontScaleBoost: Float = 1.0f,
    val reducedMotion: Boolean = false,
    val adBlockEnabled: Boolean = true,
    val readNotificationsAloud: Boolean = false,
    val defaultCity: String = "",
    val githubRepo: String = "",
    val preferredModel: String = "",
    val voiceFontPreset: VoiceFontPreset = VoiceFontPreset.MIXED_ARTISTIC,
    val kokoroEnabled: Boolean = true,
    val kokoroVoiceId: String = KokoroConfig.DEFAULT_VOICE_ID,
    val kokoroEndpoint: String = KokoroConfig.DEFAULT_ENDPOINT,
    val kokoroModel: String = KokoroConfig.DEFAULT_MODEL,
    val kokoroKeyMasked: String = ""
)

@Composable
fun SystemHubScreen(
    settings: SystemSettingsSnapshot,
    voices: List<VoiceOption>,
    diagnostics: List<DiagnosticCheckItem>,
    keyUsage: KeyUsageInfo?,
    modelLatencyText: String,
    updateResult: UpdateCheckResult?,
    diagnosticJson: String?,
    onUpdateSettings: (SystemSettingsSnapshot) -> Unit,
    onProbeLatency: (String) -> Unit,
    onFetchKeyUsage: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSelfWhitelistBattery: () -> Unit,
    onExportDiagnostic: () -> Unit,
    onCheckGitHubUpdate: (String) -> Unit,
    modifier: Modifier = Modifier,
    activeVoiceBackend: String = "KOKORO-82M",
    kokoroStatus: String = "",
    onSaveKokoroApiKey: (String) -> Unit = {},
    onTestKokoro: () -> Unit = {},
    spanishVoiceMissing: Boolean = false,
    onTestLocalSpanishVoice: () -> Unit = {},
    onInstallSpanishVoices: () -> Unit = {},
    onRunEnvironmentReport: () -> Unit = {},
    openRouterPool: OpenRouterPoolSnapshot = OpenRouterPoolSnapshot(),
    jarvTelemetry: OpenJarvisTelemetrySnapshot = OpenJarvisTelemetrySnapshot(),
    onRefreshFreeModels: () -> Unit = {},
    onSetDefaultAssistant: () -> Unit = {}
) {
    val clipboard = LocalClipboardManager.current
    var cityDraft by remember(settings.defaultCity) { mutableStateOf(settings.defaultCity) }
    var repoDraft by remember(settings.githubRepo) { mutableStateOf(settings.githubRepo) }
    var kokoroEndpointDraft by remember(settings.kokoroEndpoint) { mutableStateOf(settings.kokoroEndpoint) }
    var kokoroModelDraft by remember(settings.kokoroModel) { mutableStateOf(settings.kokoroModel) }
    var kokoroKeyDraft by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SettingsSection("VOZ Y CONVERSACIÓN") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianElevated.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                    Icon(
                                        imageVector = Icons.Outlined.GraphicEq,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "KOKORO-82M NEURAL",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            letterSpacing = 1.4.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = TitaniumPrimary
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = ObsidianSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (activeVoiceBackend == "KOKORO-82M") EmeraldNominal.copy(alpha = 0.65f)
                                        else AmberAttention.copy(alpha = 0.55f)
                                    )
                                ) {
                                    Text(
                                        text = activeVoiceBackend,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            letterSpacing = 1.1.sp
                                        ),
                                        color = if (activeVoiceBackend == "KOKORO-82M") EmeraldNominal else AmberAttention,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            ToggleRow("Usar motor neuronal Kokoro-82M", settings.kokoroEnabled) {
                                onUpdateSettings(settings.copy(kokoroEnabled = it))
                            }

                            Text(
                                text = "Voz Kokoro (español y multilingüe)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(KokoroVoiceCatalog.voices, key = { it.id }) { profile ->
                                    FilterChip(
                                        selected = settings.kokoroVoiceId.equals(profile.id, ignoreCase = true),
                                        onClick = { onUpdateSettings(settings.copy(kokoroVoiceId = profile.id)) },
                                        label = { Text("${profile.label} ${profile.localeLabel}", maxLines = 1) },
                                        modifier = Modifier.testTag("kokoro_voice_${profile.id}")
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = kokoroEndpointDraft,
                                onValueChange = { kokoroEndpointDraft = it },
                                label = { Text("Endpoint HTTPS (OpenAI /v1/audio/speech)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("kokoro_endpoint_input")
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = kokoroModelDraft,
                                    onValueChange = { kokoroModelDraft = it },
                                    label = { Text("Modelo Kokoro") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("kokoro_model_input")
                                )
                                OutlinedButton(
                                    onClick = {
                                        onUpdateSettings(
                                            settings.copy(
                                                kokoroEndpoint = kokoroEndpointDraft.trim(),
                                                kokoroModel = kokoroModelDraft.trim()
                                            )
                                        )
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Aplicar", maxLines = 1)
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = kokoroKeyDraft,
                                    onValueChange = { kokoroKeyDraft = it },
                                    label = {
                                        Text(
                                            if (settings.kokoroKeyMasked.isNotBlank()) {
                                                "API Key (${settings.kokoroKeyMasked})"
                                            } else {
                                                "API Key Kokoro (opcional si es local)"
                                            }
                                        )
                                    },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("kokoro_api_key_input")
                                )
                                Button(
                                    onClick = {
                                        onSaveKokoroApiKey(kokoroKeyDraft)
                                        kokoroKeyDraft = ""
                                    },
                                    modifier = Modifier.height(48.dp).testTag("kokoro_save_key_button")
                                ) {
                                    Text("Guardar", maxLines = 1)
                                }
                            }

                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item {
                                    OutlinedButton(
                                        onClick = {
                                            onUpdateSettings(
                                                settings.copy(
                                                    kokoroEndpoint = kokoroEndpointDraft.trim(),
                                                    kokoroModel = kokoroModelDraft.trim()
                                                )
                                            )
                                            onTestKokoro()
                                        },
                                        modifier = Modifier.height(48.dp).testTag("kokoro_test_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Probar Kokoro", maxLines = 1)
                                    }
                                }
                                item {
                                    OutlinedButton(
                                        onClick = onTestLocalSpanishVoice,
                                        modifier = Modifier.height(48.dp).testTag("local_es_voice_test_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.GraphicEq,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Probar voz ES", maxLines = 1)
                                    }
                                }
                                item {
                                    if (spanishVoiceMissing) {
                                        Button(
                                            onClick = onInstallSpanishVoices,
                                            modifier = Modifier.height(48.dp).testTag("install_es_voice_button")
                                        ) {
                                            Text("Instalar voces ES", maxLines = 1)
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = onInstallSpanishVoices,
                                            modifier = Modifier.height(48.dp).testTag("install_es_voice_button")
                                        ) {
                                            Text("Voces Android", maxLines = 1)
                                        }
                                    }
                                }
                                item {
                                    OutlinedButton(
                                        onClick = onRunEnvironmentReport,
                                        modifier = Modifier.height(48.dp).testTag("env_report_button")
                                    ) {
                                        Text("Reporte entorno", maxLines = 1)
                                    }
                                }
                            }

                            if (spanishVoiceMissing) {
                                Text(
                                    text = "Aviso: Android reportó que falta un paquete de voz española local. Pulsa 'Instalar voces ES' o configura Kokoro HTTPS.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmberAttention
                                )
                            }

                            if (kokoroStatus.isNotBlank()) {
                                Text(
                                    text = kokoroStatus,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TitaniumSecondary
                                )
                            }
                        }
                    }

                    Text(
                        text = "Velocidad: ${String.format(Locale.US, "%.2fx", settings.speechRate)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = settings.speechRate,
                        onValueChange = { onUpdateSettings(settings.copy(speechRate = it)) },
                        valueRange = 0.7f..1.5f
                    )
                    Text(
                        text = "Tono (respaldo local): ${String.format(Locale.US, "%.2f", settings.speechPitch)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = settings.speechPitch,
                        onValueChange = { onUpdateSettings(settings.copy(speechPitch = it)) },
                        valueRange = 0.75f..1.3f
                    )
                    if (voices.isNotEmpty()) {
                        Text(
                            text = "Respaldo local Android (cuando Kokoro no está disponible)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(voices, key = { it.name }) { voice ->
                                FilterChip(
                                    selected = settings.selectedVoiceName == voice.name,
                                    onClick = { onUpdateSettings(settings.copy(selectedVoiceName = voice.name)) },
                                    label = { Text(voice.label, maxLines = 1) }
                                )
                            }
                        }
                    }
                    ToggleRow("Preferir STT offline", settings.preferOfflineStt) {
                        onUpdateSettings(settings.copy(preferOfflineStt = it))
                    }
                    ToggleRow("Conversación continua", settings.continuousLoop) {
                        onUpdateSettings(settings.copy(continuousLoop = it))
                    }
                    ToggleRow("Modo coche (solo voz)", settings.carMode) {
                        onUpdateSettings(settings.copy(carMode = it))
                    }
                    ToggleRow("Agitar para hablar", settings.shakeToTalk) {
                        onUpdateSettings(settings.copy(shakeToTalk = it))
                    }
                    ToggleRow("Horas de silencio (23:00–07:00)", settings.quietHoursEnabled) {
                        onUpdateSettings(settings.copy(quietHoursEnabled = it))
                    }
                    ToggleRow("Leer notificaciones en voz alta", settings.readNotificationsAloud) {
                        onUpdateSettings(settings.copy(readNotificationsAloud = it))
                    }
                }
            }

            item {
                SettingsSection("APARIENCIA Y ACCESIBILIDAD") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(CapitainAccentTheme.entries) { theme ->
                            FilterChip(
                                selected = settings.accentTheme == theme,
                                onClick = { onUpdateSettings(settings.copy(accentTheme = theme)) },
                                label = { Text(theme.label) }
                            )
                        }
                    }
                    Text(
                        text = "Tipografía artística en tiempo real",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPresence
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(VoiceFontPreset.entries) { preset ->
                            FilterChip(
                                selected = settings.voiceFontPreset == preset,
                                onClick = { onUpdateSettings(settings.copy(voiceFontPreset = preset)) },
                                label = { Text(preset.label, maxLines = 1) },
                                modifier = Modifier.testTag("settings_voice_font_${preset.id}")
                            )
                        }
                    }
                    Text(
                        text = "Escala de texto: ${String.format(Locale.US, "%.0f%%", settings.fontScaleBoost * 100f)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = settings.fontScaleBoost,
                        onValueChange = { onUpdateSettings(settings.copy(fontScaleBoost = it)) },
                        valueRange = 0.9f..1.3f
                    )
                    ToggleRow("Alto contraste", settings.highContrast) {
                        onUpdateSettings(settings.copy(highContrast = it))
                    }
                    ToggleRow("Movimiento reducido", settings.reducedMotion) {
                        onUpdateSettings(settings.copy(reducedMotion = it))
                    }
                    ToggleRow("Bloqueo de rastreadores en ventanas", settings.adBlockEnabled) {
                        onUpdateSettings(settings.copy(adBlockEnabled = it))
                    }
                }
            }

            item {
                SettingsSection("CEREBRO OPENROUTER Y PRIVACIDAD") {
                    ToggleRow("Modo estricto solo local (bloquea nube)", settings.strictLocalOnly) {
                        onUpdateSettings(settings.copy(strictLocalOnly = it))
                    }
                    Text("Modelo preferido", style = MaterialTheme.typography.labelSmall, color = CyanPresence)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = settings.preferredModel.isBlank(),
                                onClick = { onUpdateSettings(settings.copy(preferredModel = "")) },
                                label = { Text("Auto failover") }
                            )
                        }
                        items(OpenRouterClient.TOOL_MODEL_FAILOVER_POOL) { model ->
                            FilterChip(
                                selected = settings.preferredModel == model,
                                onClick = { onUpdateSettings(settings.copy(preferredModel = model)) },
                                label = { Text(model.substringAfterLast("/").take(18)) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { onProbeLatency(settings.preferredModel.ifBlank { OpenRouterClient.TOOL_MODEL_FAILOVER_POOL.first() }) }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Outlined.Speed, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanPresence)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Probar latencia", maxLines = 1)
                        }
                        OutlinedButton(onClick = onFetchKeyUsage, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("Ver cuota", maxLines = 1)
                        }
                    }
                    if (modelLatencyText.isNotBlank()) {
                        Text(modelLatencyText, style = MaterialTheme.typography.labelSmall, color = CyanPresence)
                    }
                    keyUsage?.let { info ->
                        Surface(shape = RoundedCornerShape(10.dp), color = ObsidianElevated, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("Clave: ${info.label} · ${info.latencyMs} ms", style = MaterialTheme.typography.labelMedium, color = CyanPresence)
                                val limitStr = if (info.limitUsd < 0) "sin límite" else String.format(Locale.US, "$%.2f", info.limitUsd)
                                Text(
                                    text = String.format(Locale.US, "Uso: $%.4f · Límite: %s · Tier gratuito: %s", info.usageUsd, limitStr, if (info.isFreeTier) "sí" else "no"),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = cityDraft,
                            onValueChange = { cityDraft = it },
                            label = { Text("Ciudad fija para clima") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { onUpdateSettings(settings.copy(defaultCity = cityDraft)) }) { Text("Guardar") }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianElevated,
                        border = BorderStroke(1.dp, CyanPresence.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "POOL GRATUITO OPENROUTER",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanPresence,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${openRouterPool.availableNow}/${openRouterPool.totalFreeModels} listos · ${openRouterPool.inCooldown} cooldown",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = if (openRouterPool.availableNow > 0) EmeraldNominal else AmberAttention
                                )
                            }
                            Text(
                                text = "Activo: ${openRouterPool.activeModel.substringAfterLast('/')} · ${jarvTelemetry.estimatedEnergyNote} · ${jarvTelemetry.avgLatencyMs} ms",
                                style = MaterialTheme.typography.bodySmall,
                                color = TitaniumSecondary
                            )
                            OutlinedButton(
                                onClick = onRefreshFreeModels,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("refresh_openrouter_pool_button")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanPresence)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Actualizar modelos gratis (:free)")
                            }
                            if (jarvTelemetry.recentEvents.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    jarvTelemetry.recentEvents.take(4).forEach { ev ->
                                        Text(
                                            text = "${ev.timeLabel} [${ev.subsystem.tag}] ${ev.title}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            color = TitaniumSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                SettingsSection("ASISTENTE PREDETERMINADO (BOTÓN HOME)") {
                    Text(
                        text = "Establece C.A.P.I.T.A.I.N. como asistente predeterminado para invocarlo manteniendo pulsado el botón Home desde cualquier app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TitaniumSecondary
                    )
                    Button(
                        onClick = onSetDefaultAssistant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("set_default_assistant_button")
                    ) {
                        Icon(Icons.Outlined.Assistant, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Establecer como asistente predeterminado")
                    }
                }
            }

            item {
                SettingsSection("COMPATIBILIDAD Y SUPERVIVENCIA S20") {
                    diagnostics.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (item.ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = if (item.ok) EmeraldNominal else AmberAttention,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onBackground)
                                Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onOpenBatterySettings, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Outlined.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Batería", maxLines = 1)
                        }
                        OutlinedButton(onClick = onOpenNotificationSettings, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Outlined.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Notif.", maxLines = 1)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onSelfWhitelistBattery, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("Doze Shizuku", maxLines = 1)
                        }
                        OutlinedButton(onClick = onExportDiagnostic, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Diagnóstico", maxLines = 1)
                        }
                    }
                    if (diagnosticJson != null) {
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(diagnosticJson)) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Copiar reporte diagnóstico limpio") }
                    }
                }
            }

            item {
                SettingsSection("ACTUALIZACIONES GITHUB RELEASES") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = repoDraft,
                            onValueChange = { repoDraft = it },
                            placeholder = { Text("usuario/repositorio") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("github_repo_input")
                        )
                        Button(onClick = {
                            onUpdateSettings(settings.copy(githubRepo = repoDraft))
                            onCheckGitHubUpdate(repoDraft)
                        }) {
                            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Revisar")
                        }
                    }
                    updateResult?.let { u ->
                        Text(
                            text = if (u.isNewer) "Nueva versión disponible: ${u.latestTag}" else "Al día (${u.latestTag})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (u.isNewer) EmeraldNominal else CyanPresence
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ObsidianSurface.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.9f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondary)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            content()
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
