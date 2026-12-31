package com.example.system

import android.app.ActivityManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import com.example.brain.OpenJarvisEventBus
import com.example.brain.OpenRouterPoolSnapshot
import com.example.shell.ShellEnvironmentSnapshot
import com.example.shell.WorkspaceShellEngine
import com.example.shizuku.ShizukuSnapshot
import com.example.ui.state.ReportPanel
import com.example.ui.state.ReportPanelKind
import com.example.voice.VoiceDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class ToolCommRecord(
    val toolName: String,
    val transport: String,
    val status: String,
    val latencyMs: Long,
    val summary: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class EnvironmentSnapshot(
    val collectedAtMs: Long,
    val deviceLabel: String,
    val androidVersion: String,
    val sdkInt: Int,
    val abi: String,
    val cpuCores: Int,
    val uptimeMinutes: Long,
    val ramFreeMb: Long,
    val ramTotalMb: Long,
    val ramLowMemory: Boolean,
    val storageFreeGb: Double,
    val storageTotalGb: Double,
    val batteryPct: Int,
    val batteryCharging: Boolean,
    val batteryTempC: Double,
    val powerSaveMode: Boolean,
    val networkLabel: String,
    val networkValidated: Boolean,
    val mediaVolumePct: Int,
    val notificationListenerEnabled: Boolean,
    val assistantRoleHeld: Boolean,
    val shizukuConnected: Boolean,
    val shizukuTransport: String,
    val shizukuUid: Int,
    val shizukuDetail: String,
    val ubuntuVersion: String,
    val ubuntuFilesCount: Int,
    val ubuntuMountedStorage: Boolean,
    val ubuntuMountedName: String,
    val termuxInstalled: Boolean,
    val voice: VoiceDiagnostics,
    val openRouterAvailable: Int,
    val openRouterTotal: Int,
    val openRouterCooldown: Int,
    val openRouterActiveModel: String,
    val avgLatencyMs: Long,
    val energyNote: String,
    val consentedCount: Int,
    val activeToolsCount: Int,
    val recentToolCalls: List<ToolCommRecord>,
    val healthWarnings: List<String>
)

class EnvironmentReportEngine(
    private val context: Context,
    private val shellEngine: WorkspaceShellEngine
) {
    private val cacheTtlMs = 4_000L
    @Volatile private var cachedSnapshot: EnvironmentSnapshot? = null
    private val toolHistory = ArrayDeque<ToolCommRecord>()

    fun recordToolCall(
        toolName: String,
        transport: String,
        status: String,
        latencyMs: Long,
        summary: String
    ) {
        synchronized(toolHistory) {
            if (toolHistory.size >= 16) toolHistory.removeFirst()
            toolHistory.addLast(
                ToolCommRecord(
                    toolName = toolName,
                    transport = transport,
                    status = status,
                    latencyMs = latencyMs,
                    summary = summary.take(110)
                )
            )
        }
    }

    fun getRecentToolCalls(limit: Int = 8): List<ToolCommRecord> = synchronized(toolHistory) {
        toolHistory.toList().takeLast(limit).reversed()
    }

    fun getCachedSnapshot(): EnvironmentSnapshot? = cachedSnapshot

    suspend fun collect(
        shizukuSnapshot: ShizukuSnapshot,
        voiceDiagnostics: VoiceDiagnostics,
        openRouterPool: OpenRouterPoolSnapshot,
        consentedCount: Int,
        activeToolsCount: Int,
        forceRefresh: Boolean = false
    ): EnvironmentSnapshot = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = cachedSnapshot
        if (!forceRefresh && existing != null && (now - existing.collectedAtMs) < cacheTtlMs) {
            return@withContext existing.copy(
                voice = voiceDiagnostics,
                openRouterAvailable = openRouterPool.availableNow,
                openRouterTotal = openRouterPool.totalFreeModels,
                openRouterCooldown = openRouterPool.inCooldown,
                openRouterActiveModel = OpenJarvisEventBus.telemetry.value.activeModel,
                recentToolCalls = getRecentToolCalls(6)
            )
        }

        val shellSnap: ShellEnvironmentSnapshot
        val ramPair: Triple<Long, Long, Boolean>
        val diskPair: Pair<Double, Double>
        val batteryTriple: Triple<Int, Boolean, Double>
        val netPair: Pair<String, Boolean>

        coroutineScope {
            val shellDef = async { runCatching { shellEngine.getEnvironmentSnapshot() }.getOrNull() }
            val ramDef = async { readRamInfo() }
            val diskDef = async { readStorageInfo() }
            val batDef = async { readBatteryInfo() }
            val netDef = async { readNetworkInfo() }

            ramPair = ramDef.await()
            diskPair = diskDef.await()
            batteryTriple = batDef.await()
            netPair = netDef.await()
            shellSnap = shellDef.await() ?: ShellEnvironmentSnapshot(
                kernelRelease = System.getProperty("os.version").orEmpty().ifBlank { "Linux" },
                architecture = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "arm64" },
                cpuCores = Runtime.getRuntime().availableProcessors(),
                ramAvailableMb = ramPair.first,
                ramTotalMb = ramPair.second,
                diskFreeGb = diskPair.first,
                diskTotalGb = diskPair.second,
                workspacePath = context.filesDir.absolutePath,
                workspaceFilesCount = 0,
                workspaceBytes = 0L,
                shizukuConnected = shizukuSnapshot.isConnected,
                shizukuUid = shizukuSnapshot.uid,
                termuxInstalled = false,
                termuxVersion = "",
                ubuntuBridgeScriptReady = false
            )
        }

        val pm = context.getSystemService(PowerManager::class.java)
        val powerSave = pm?.isPowerSaveMode == true
        val am = context.getSystemService(AudioManager::class.java)
        val musicVol = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val musicMax = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1).coerceAtLeast(1)
        val musicPct = (musicVol * 100) / musicMax
        val notifEnabled = CapitainNotificationService.isListenerEnabled(context)
        val assistantHeld = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
            }.getOrDefault(false)
        } else {
            false
        }
        val telemetry = OpenJarvisEventBus.telemetry.value

        val warnings = buildList {
            if (voiceDiagnostics.spanishVoiceMissing && !voiceDiagnostics.kokoroRemoteReady) {
                add("Falta paquete de voz española en Android (instala 'Español' en Ajustes → Voz).")
            }
            if (voiceDiagnostics.kokoroEnabled && voiceDiagnostics.kokoroRemoteReady && !voiceDiagnostics.kokoroIsSpanishVoice) {
                add("La voz Kokoro (${voiceDiagnostics.kokoroVoiceId}) no es española; usa ef_dora o em_alex.")
            }
            if (voiceDiagnostics.kokoroCooldownSec > 0L) {
                add("Kokoro en pausa temporal (${voiceDiagnostics.kokoroCooldownSec}s); usando voz local ES.")
            }
            if (voiceDiagnostics.mediaSilenced) {
                add("Audio silenciado por ventana multimedia activa.")
            }
            if (!netPair.second) {
                add("Sin internet validado (${netPair.first}).")
            }
            if (ramPair.third) {
                add("Memoria RAM baja en el dispositivo.")
            }
            if (batteryTriple.first in 1..15 && !batteryTriple.second) {
                add("Batería baja (${batteryTriple.first}%).")
            }
            if (!shizukuSnapshot.isConnected) {
                add("Shizuku no conectado (herramientas privilegiadas en espera).")
            }
            if (openRouterPool.totalFreeModels > 0 && openRouterPool.availableNow == 0) {
                add("Todos los modelos gratuitos de OpenRouter están en enfriamiento.")
            }
        }

        val snap = EnvironmentSnapshot(
            collectedAtMs = now,
            deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = Build.VERSION.RELEASE ?: "Android",
            sdkInt = Build.VERSION.SDK_INT,
            abi = shellSnap.architecture,
            cpuCores = shellSnap.cpuCores,
            uptimeMinutes = SystemClock.elapsedRealtime() / 60_000L,
            ramFreeMb = ramPair.first,
            ramTotalMb = ramPair.second,
            ramLowMemory = ramPair.third,
            storageFreeGb = diskPair.first,
            storageTotalGb = diskPair.second,
            batteryPct = batteryTriple.first,
            batteryCharging = batteryTriple.second,
            batteryTempC = batteryTriple.third,
            powerSaveMode = powerSave,
            networkLabel = netPair.first,
            networkValidated = netPair.second,
            mediaVolumePct = musicPct,
            notificationListenerEnabled = notifEnabled,
            assistantRoleHeld = assistantHeld,
            shizukuConnected = shizukuSnapshot.isConnected,
            shizukuTransport = shizukuSnapshot.transportLabel,
            shizukuUid = shizukuSnapshot.uid,
            shizukuDetail = shizukuSnapshot.detail,
            ubuntuVersion = shellSnap.ubuntuLayerVersion,
            ubuntuFilesCount = shellSnap.workspaceFilesCount,
            ubuntuMountedStorage = shellSnap.mountedStorageReady,
            ubuntuMountedName = shellSnap.mountedStorageName,
            termuxInstalled = shellSnap.termuxInstalled,
            voice = voiceDiagnostics,
            openRouterAvailable = openRouterPool.availableNow,
            openRouterTotal = openRouterPool.totalFreeModels,
            openRouterCooldown = openRouterPool.inCooldown,
            openRouterActiveModel = telemetry.activeModel,
            avgLatencyMs = telemetry.avgLatencyMs,
            energyNote = telemetry.estimatedEnergyNote,
            consentedCount = consentedCount,
            activeToolsCount = activeToolsCount,
            recentToolCalls = getRecentToolCalls(6),
            healthWarnings = warnings
        )
        cachedSnapshot = snap
        snap
    }

    private fun readRamInfo(): Triple<Long, Long, Boolean> {
        return runCatching {
            val act = context.getSystemService(ActivityManager::class.java)
            val mem = ActivityManager.MemoryInfo()
            act?.getMemoryInfo(mem)
            val availMb = mem.availMem / (1024L * 1024L)
            val totalMb = mem.totalMem / (1024L * 1024L)
            Triple(availMb, totalMb, mem.lowMemory)
        }.getOrDefault(Triple(0L, 0L, false))
    }

    private fun readStorageInfo(): Pair<Double, Double> {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            val totalGb = stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            Pair(freeGb, totalGb)
        }.getOrDefault(Pair(0.0, 0.0))
    }

    private fun readBatteryInfo(): Triple<Int, Boolean, Double> {
        return runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            Triple(pct, charging, tempTenths / 10.0)
        }.getOrDefault(Triple(-1, false, 0.0))
    }

    private fun readNetworkInfo(): Pair<String, Boolean> {
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching Pair("Desconocida", false)
            val network = cm.activeNetwork ?: return@runCatching Pair("Sin conexión", false)
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching Pair("Sin conexión", false)
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val label = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Datos móviles"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Conectada"
            }
            Pair(label, validated)
        }.getOrDefault(Pair("Desconocida", false))
    }

    fun toSpokenSummary(s: EnvironmentSnapshot): String {
        val voiceState = when {
            s.voice.activeBackend == "KOKORO-82M" -> "Kokoro activo"
            s.voice.spanishVoiceMissing -> "alerta, falta voz española instalada en Android"
            else -> "voz española local lista (${s.voice.activeLocaleTag})"
        }
        val shizukuTxt = if (s.shizukuConnected) "Shizuku conectado" else "Shizuku desconectado"
        val warningsTxt = if (s.healthWarnings.isEmpty()) {
            "Sin alertas críticas."
        } else {
            "Detecto ${s.healthWarnings.size} aviso(s): ${s.healthWarnings.first()}"
        }
        return "Reporte de entorno listo, jefe. Red ${s.networkLabel}, batería al ${s.batteryPct} por ciento, ${s.ramFreeMb} megabytes de RAM libres y ${String.format(Locale.US, "%.1f", s.storageFreeGb)} gigabytes disponibles. Voz: $voiceState. $shizukuTxt. Ubuntu ${s.ubuntuVersion} con ${s.ubuntuFilesCount} archivo(s). $warningsTxt"
    }

    fun toPromptContext(s: EnvironmentSnapshot): String {
        return buildString {
            append("- Hardware: ").append(s.deviceLabel).append(" (SDK ").append(s.sdkInt).append(", ").append(s.cpuCores).append(" cores)\n")
            append("- Recursos: RAM ").append(s.ramFreeMb).append("/").append(s.ramTotalMb).append(" MB")
                .append(" · Disco ").append(String.format(Locale.US, "%.1f", s.storageFreeGb)).append("/").append(String.format(Locale.US, "%.1f", s.storageTotalGb)).append(" GB")
                .append(" · Batería ").append(s.batteryPct).append("%").append(if (s.batteryCharging) " (cargando)" else "")
                .append(" · Red ").append(s.networkLabel).append('\n')
            append("- Voz: ").append(s.voice.activeBackend)
                .append(" · ").append(s.voice.activeVoiceName).append(" (").append(s.voice.activeLocaleTag).append(")")
                .append(" · voces ES: ").append(s.voice.spanishVoicesCount)
                .append(if (s.voice.spanishVoiceMissing) " [FALTA ES]" else "")
                .append(if (s.voice.mediaSilenced) " [SILENCIADO]" else "")
                .append('\n')
            append("- Ubuntu: ").append(s.ubuntuVersion).append(" · ").append(s.ubuntuFilesCount).append(" archivos")
                .append(if (s.ubuntuMountedStorage) " · /mnt/storage=${s.ubuntuMountedName}" else " · /mnt/storage sin montar")
                .append('\n')
            append("- OpenRouter: ").append(s.openRouterAvailable).append("/").append(s.openRouterTotal)
                .append(" modelos gratis listos · avg ").append(s.avgLatencyMs).append("ms · ").append(s.energyNote)
            if (s.recentToolCalls.isNotEmpty()) {
                append("\n- Últimas herramientas: ")
                append(s.recentToolCalls.take(4).joinToString(" | ") { "${it.toolName}:${it.status}(${it.latencyMs}ms)" })
            }
            if (s.healthWarnings.isNotEmpty()) {
                append("\n- Alertas: ").append(s.healthWarnings.take(3).joinToString("; "))
            }
        }
    }

    fun toJsonString(s: EnvironmentSnapshot): String {
        val recentArr = JSONArray()
        s.recentToolCalls.forEach { r ->
            recentArr.put(
                JSONObject()
                    .put("tool", r.toolName)
                    .put("transport", r.transport)
                    .put("status", r.status)
                    .put("latency_ms", r.latencyMs)
                    .put("summary", r.summary)
            )
        }
        val warnArr = JSONArray(s.healthWarnings)
        return JSONObject()
            .put("device", s.deviceLabel)
            .put("android", s.androidVersion)
            .put("sdk", s.sdkInt)
            .put("ram_free_mb", s.ramFreeMb)
            .put("ram_total_mb", s.ramTotalMb)
            .put("storage_free_gb", String.format(Locale.US, "%.1f", s.storageFreeGb))
            .put("storage_total_gb", String.format(Locale.US, "%.1f", s.storageTotalGb))
            .put("battery_pct", s.batteryPct)
            .put("battery_charging", s.batteryCharging)
            .put("battery_temp_c", s.batteryTempC)
            .put("power_save", s.powerSaveMode)
            .put("network", s.networkLabel)
            .put("network_validated", s.networkValidated)
            .put("media_volume_pct", s.mediaVolumePct)
            .put("assistant_role_held", s.assistantRoleHeld)
            .put("shizuku_connected", s.shizukuConnected)
            .put("shizuku_transport", s.shizukuTransport)
            .put("shizuku_uid", s.shizukuUid)
            .put("ubuntu_version", s.ubuntuVersion)
            .put("ubuntu_files", s.ubuntuFilesCount)
            .put("storage_mounted", s.ubuntuMountedStorage)
            .put("voice_backend", s.voice.activeBackend)
            .put("voice_name", s.voice.activeVoiceName)
            .put("voice_locale", s.voice.activeLocaleTag)
            .put("spanish_voices_count", s.voice.spanishVoicesCount)
            .put("spanish_voice_missing", s.voice.spanishVoiceMissing)
            .put("kokoro_ready", s.voice.kokoroRemoteReady)
            .put("kokoro_cooldown_sec", s.voice.kokoroCooldownSec)
            .put("openrouter_available", s.openRouterAvailable)
            .put("openrouter_total", s.openRouterTotal)
            .put("openrouter_cooldown", s.openRouterCooldown)
            .put("avg_latency_ms", s.avgLatencyMs)
            .put("energy_note", s.energyNote)
            .put("active_tools_count", s.activeToolsCount)
            .put("consented_categories", s.consentedCount)
            .put("recent_tool_calls", recentArr)
            .put("warnings", warnArr)
            .toString()
    }

    fun toReportPanels(s: EnvironmentSnapshot): List<ReportPanel> {
        val ramPctFree = if (s.ramTotalMb > 0) ((s.ramFreeMb * 100) / s.ramTotalMb).toInt() else 0
        val recentToolsBody = if (s.recentToolCalls.isEmpty()) {
            "Sin llamadas recientes registradas en esta sesión."
        } else {
            s.recentToolCalls.take(5).joinToString("\n") {
                "• ${it.toolName} [${it.status}] · ${it.latencyMs} ms · ${it.transport}"
            }
        }
        val warningsBody = if (s.healthWarnings.isEmpty()) {
            "Todos los subsistemas principales operan con normalidad."
        } else {
            s.healthWarnings.joinToString("\n") { "• $it" }
        }
        return listOf(
            ReportPanel(
                id = "env_overview",
                kind = ReportPanelKind.METRIC,
                eyebrow = "Hardware & Sistema",
                headline = "${s.deviceLabel} · Android ${s.androidVersion}",
                body = "Red: ${s.networkLabel} (${if (s.networkValidated) "Internet OK" else "Limitada"}) · Batería ${s.batteryPct}% (${if (s.batteryCharging) "cargando" else "${s.batteryTempC}°C"}) · Volumen multimedia ${s.mediaVolumePct}% · Uptime ${s.uptimeMinutes} min.",
                metricValue = if (s.healthWarnings.isEmpty()) "OK" else "${s.healthWarnings.size}!"
            ),
            ReportPanel(
                id = "env_resources",
                kind = ReportPanelKind.METRIC,
                eyebrow = "Memoria & Disco",
                headline = "${s.ramFreeMb} MB RAM libres ($ramPctFree%)",
                body = "RAM total: ${s.ramTotalMb} MB · Almacenamiento libre: ${String.format(Locale.US, "%.1f", s.storageFreeGb)} GB de ${String.format(Locale.US, "%.1f", s.storageTotalGb)} GB · Núcleos CPU: ${s.cpuCores} (${s.abi}).",
                metricValue = "${String.format(Locale.US, "%.1f", s.storageFreeGb)}G"
            ),
            ReportPanel(
                id = "env_voice",
                kind = ReportPanelKind.SUMMARY,
                eyebrow = "Motor de Voz Español",
                headline = "${s.voice.activeBackend} · ${s.voice.activeLocaleTag}",
                body = "Voz local: ${s.voice.activeVoiceName} · Voces ES detectadas: ${s.voice.spanishVoicesCount} · Kokoro: ${if (s.voice.kokoroRemoteReady) (if (s.voice.kokoroCooldownSec > 0) "cooldown ${s.voice.kokoroCooldownSec}s" else "${s.voice.kokoroVoiceId} listo") else "sin clave (respaldo ES local)"}. ${s.voice.statusSummary}"
            ),
            ReportPanel(
                id = "env_ubuntu_shizuku",
                kind = ReportPanelKind.SUMMARY,
                eyebrow = "Capas de Control",
                headline = "Ubuntu ${s.ubuntuVersion} · Shizuku ${if (s.shizukuConnected) "UID ${s.shizukuUid}" else "OFF"}",
                body = "Workspace: ${s.ubuntuFilesCount} archivo(s) · /mnt/storage: ${if (s.ubuntuMountedStorage) s.ubuntuMountedName else "sin montar"} · Termux: ${if (s.termuxInstalled) "detectado" else "no instalado"} · Asistente por defecto (Home): ${if (s.assistantRoleHeld) "ACTIVO" else "pendiente"} · Notificaciones: ${if (s.notificationListenerEnabled) "activas" else "inactivas"}."
            ),
            ReportPanel(
                id = "env_brain_tools",
                kind = ReportPanelKind.SUMMARY,
                eyebrow = "Cerebro & Comunicación",
                headline = "OpenRouter ${s.openRouterAvailable}/${s.openRouterTotal} gratis · ${s.activeToolsCount} tools",
                body = "Modelo activo: ${s.openRouterActiveModel} · Latencia media: ${s.avgLatencyMs} ms · ${s.energyNote} · Consentimientos: ${s.consentedCount}.\n$recentToolsBody"
            ),
            ReportPanel(
                id = "env_alerts",
                kind = ReportPanelKind.SUMMARY,
                eyebrow = "Diagnóstico Rápido",
                headline = if (s.healthWarnings.isEmpty()) "Entorno saludable" else "${s.healthWarnings.size} aviso(s) detectado(s)",
                body = warningsBody
            )
        )
    }
}
