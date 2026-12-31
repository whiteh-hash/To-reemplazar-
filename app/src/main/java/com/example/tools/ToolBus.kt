package com.example.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import com.example.brain.EventSeverity
import com.example.brain.EventSubsystem
import com.example.brain.OpenJarvisEventBus
import com.example.brain.OpenRouterPoolSnapshot
import com.example.data.ActionUndoManager
import com.example.data.CapitainRepository
import com.example.scraper.WebScraperEngine
import com.example.shell.PlaybookStep
import com.example.shell.WorkspaceShellEngine
import com.example.shizuku.ShizukuGateway
import com.example.system.EnvironmentReportEngine
import com.example.system.HumanTypingEngine
import com.example.voice.VoiceDiagnostics
import com.example.voice.VoiceEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

data class PendingConfirmation(
    val id: String,
    val toolName: String,
    val argsJson: String,
    val title: String,
    val description: String,
    val risk: RiskLevel,
    val requiresBiometric: Boolean
)

sealed interface ToolExecutionResult {
    data class Completed(val summary: String, val payloadJson: String, val transport: String) : ToolExecutionResult
    data class NeedsConfirmation(val request: PendingConfirmation) : ToolExecutionResult
    data class Denied(val reason: String) : ToolExecutionResult
}

class ToolBus(
    private val context: Context,
    private val shizuku: ShizukuGateway,
    private val shell: WorkspaceShellEngine,
    private val scraper: WebScraperEngine,
    private val repository: CapitainRepository,
    private val deviceHandlers: DeviceToolHandlers,
    private val undoManager: ActionUndoManager,
    private val environmentEngine: EnvironmentReportEngine? = null,
    private val voiceEngine: VoiceEngine? = null,
    private val openRouterPoolProvider: () -> OpenRouterPoolSnapshot = { OpenRouterPoolSnapshot() }
) {
    private val packageRegex = Regex("""^[a-zA-Z0-9._]+$""")
    private val permissionRegex = Regex("""^android\.permission\.[A-Z0-9_]+$""")
    private val appOpRegex = Regex("""^[A-Z_]+$""")
    private val asciiTextRegex = Regex("""^[a-zA-Z0-9 .,_@:/+!?-]+$""")
    private val numericSettingRegex = Regex("""^\d+(?:\.\d+)?$""")
    private val boundsRegex = Regex("""bounds="\[(\d+),(\d+)]\[(\d+),(\d+)]"""")
    private val textAttrRegex = Regex("""text="([^"]+)"""")
    private val descAttrRegex = Regex("""content-desc="([^"]+)"""")
    private val idAttrRegex = Regex("""resource-id="([^"]+)"""")
    private val allowedDndModes = setOf("off", "priority", "total_silence", "alarms_only")
    private val allowedAppOpModes = setOf("allow", "deny", "default", "ignore")
    private val allowedBuckets = setOf("active", "working_set", "frequent", "rare", "restricted")
    private val allowedReadNamespaces = setOf("system", "global", "secure")
    private val allowedWriteNamespaces = setOf("system", "global")
    private val allowedSettingKeys = setOf(
        "screen_off_timeout",
        "accelerometer_rotation",
        "screen_brightness_mode",
        "font_scale",
        "window_animation_scale",
        "transition_animation_scale",
        "animator_duration_scale",
        "haptic_feedback_enabled"
    )
    private val protectedPackages = setOf(
        "com.android.systemui",
        "com.android.settings",
        "com.sec.android.app.launcher",
        "com.google.android.apps.nexuslauncher",
        "com.google.android.apps.walletnfcrel",
        "com.samsung.android.spay"
    )
    private val sensitiveKeywords = listOf(
        "bank", "banco", "wallet", "pay", "paypal", "binance", "coinbase",
        "bitwarden", "1password", "keepass", "lastpass", "authenticator", "authy"
    )

    fun buildOpenRouterToolsSchema(consentedCategories: Set<String>): JSONArray {
        return ToolSchemas.buildOpenRouterToolsSchema(consentedCategories)
    }

    fun getActiveToolNames(consentedCategories: Set<String>, shizukuConnected: Boolean): List<String> {
        return ToolSchemas.getActiveToolNames(consentedCategories, shizukuConnected)
    }

    suspend fun execute(
        toolName: String,
        argsJson: String,
        actor: String,
        modelUsed: String,
        confirmed: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> },
        onOpenWindow: (urlOrQuery: String, title: String, kind: String, autoPlay: Boolean) -> Unit = { _, _, _, _ -> }
    ): ToolExecutionResult {
        val startedMs = System.currentTimeMillis()
        val args = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }

        val result = dispatchTool(toolName, args, argsJson, actor, modelUsed, confirmed, onProgress, onOpenWindow)
        val latencyMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
        val (statusLabel, transportLabel, detailText, severity) = when (result) {
            is ToolExecutionResult.Completed -> listOf("OK", result.transport, result.summary, EventSeverity.NOMINAL)
            is ToolExecutionResult.NeedsConfirmation -> listOf("CONFIRM", "AUTH", result.request.title, EventSeverity.WARNING)
            is ToolExecutionResult.Denied -> listOf("DENIED", "GUARD", result.reason, EventSeverity.WARNING)
        }
        val status = statusLabel as String
        val transport = transportLabel as String
        val detail = (detailText as String).take(120)
        val sev = severity as EventSeverity
        environmentEngine?.recordToolCall(toolName, transport, status, latencyMs, detail)
        OpenJarvisEventBus.emit(
            subsystem = EventSubsystem.TOOL,
            title = "$toolName [$status]",
            detail = "$transport · $detail",
            latencyMs = latencyMs,
            severity = sev
        )
        return result
    }

    private suspend fun dispatchTool(
        toolName: String,
        args: JSONObject,
        argsJson: String,
        actor: String,
        modelUsed: String,
        confirmed: Boolean,
        onProgress: (Float, String) -> Unit,
        onOpenWindow: (urlOrQuery: String, title: String, kind: String, autoPlay: Boolean) -> Unit
    ): ToolExecutionResult {
        return when (toolName) {
            "web_search" -> handleWebSearch(args, actor, modelUsed, onProgress)
            "web_extract" -> handleWebExtract(args, actor, modelUsed, onProgress)
            "open_in_app_window" -> handleOpenInAppWindow(args, actor, modelUsed, onOpenWindow)
            "remember_fact" -> handleRememberFact(args, actor, modelUsed)
            "forget_fact" -> handleForgetFact(args, actor, modelUsed)
            "device_status" -> handleDeviceStatus(actor, modelUsed)
            "environment_report" -> handleEnvironmentReport(args, actor, modelUsed)
            "set_volume" -> handleSetVolume(args, actor, modelUsed)
            "list_installed_apps" -> handleListInstalledApps(args, actor, modelUsed)
            "get_weather" -> deviceHandlers.handleWeather(args, actor, modelUsed)
            "set_flashlight" -> deviceHandlers.handleFlashlight(args, actor, modelUsed)
            "set_alarm" -> deviceHandlers.handleAlarm(args, actor, modelUsed)
            "start_timer" -> deviceHandlers.handleTimer(args, actor, modelUsed)
            "add_task" -> deviceHandlers.handleAddTask(args, actor, modelUsed)
            "list_tasks" -> deviceHandlers.handleListTasks(actor, modelUsed)
            "add_note" -> deviceHandlers.handleAddNote(args, actor, modelUsed)
            "search_memory" -> deviceHandlers.handleSearchMemory(args, actor, modelUsed)
            "get_calendar_events" -> deviceHandlers.handleCalendar(actor, modelUsed)
            "search_contacts" -> deviceHandlers.handleSearchContacts(args, actor, modelUsed)
            "open_dialer" -> deviceHandlers.handleOpenDialer(args, actor, modelUsed)
            "open_sms" -> deviceHandlers.handleOpenSms(args, actor, modelUsed)
            "media_control" -> deviceHandlers.handleMediaControl(args, actor, modelUsed)
            "read_recent_notifications" -> deviceHandlers.handleReadNotifications(args, actor, modelUsed)
            "reply_notification" -> deviceHandlers.handleReplyNotification(args, actor, modelUsed, confirmed)
            "read_clipboard" -> deviceHandlers.handleReadClipboard(actor, modelUsed)
            "write_clipboard" -> deviceHandlers.handleWriteClipboard(args, actor, modelUsed)
            "shell_exec" -> handleShellExec(args, actor, modelUsed)
            "workspace_list" -> handleWorkspaceList(args, actor, modelUsed)
            "workspace_read" -> handleWorkspaceRead(args, actor, modelUsed)
            "workspace_write" -> handleWorkspaceWrite(args, actor, modelUsed)
            "workspace_search" -> handleWorkspaceSearch(args, actor, modelUsed)
            "workspace_delete" -> handleWorkspaceDelete(args, actor, modelUsed)
            "ubuntu_status" -> handleUbuntuStatus(args, actor, modelUsed)
            "list_playbooks" -> handleListPlaybooks(actor, modelUsed)
            "save_playbook" -> handleSavePlaybook(args, actor, modelUsed)
            "set_brightness" -> runPrivileged(toolName, argsJson, ConsentCategory.SYSTEM_SETTINGS, RiskLevel.LOW, actor, modelUsed, confirmed, "Ajustar brillo") {
                val value = args.optInt("value", -1)
                if (value !in 0..255) return@runPrivileged Result.failure(IllegalArgumentException("Valor fuera de rango 0..255"))
                val prev = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(-1)
                shizuku.execArgv(arrayOf("settings", "put", "system", "screen_brightness", value.toString())).map {
                    if (prev in 0..255) {
                        undoManager.push("Restaurar brillo a ${(prev * 100) / 255}%", "set_brightness", JSONObject().put("value", prev).toString())
                    }
                    "Brillo ajustado a $value/255."
                }
            }
            "set_dnd" -> runPrivileged(toolName, argsJson, ConsentCategory.SYSTEM_SETTINGS, RiskLevel.LOW, actor, modelUsed, confirmed, "Cambiar No Molestar") {
                val mode = args.optString("mode").trim().lowercase()
                if (mode !in allowedDndModes) return@runPrivileged Result.failure(IllegalArgumentException("Modo DND inválido"))
                shizuku.execArgv(arrayOf("cmd", "notification", "set_dnd", mode)).map {
                    val revertMode = if (mode == "off") "priority" else "off"
                    undoManager.push("Revertir No Molestar a $revertMode", "set_dnd", JSONObject().put("mode", revertMode).toString())
                    "Modo No Molestar: $mode."
                }
            }
            "get_system_setting" -> runPrivileged(toolName, argsJson, ConsentCategory.SYSTEM_SETTINGS, RiskLevel.LOW, actor, modelUsed, confirmed, "Leer ajuste del sistema") {
                val ns = args.optString("namespace").trim().lowercase()
                val key = args.optString("key").trim().lowercase()
                if (ns !in allowedReadNamespaces || key !in allowedSettingKeys) {
                    return@runPrivileged Result.failure(SecurityException("Ajuste no incluido en allowlist segura"))
                }
                shizuku.execArgv(arrayOf("settings", "get", ns, key)).map { "$ns/$key = $it" }
            }
            "set_system_setting" -> runPrivileged(toolName, argsJson, ConsentCategory.SYSTEM_SETTINGS, RiskLevel.LOW, actor, modelUsed, confirmed, "Cambiar ajuste del sistema") {
                val ns = args.optString("namespace").trim().lowercase()
                val key = args.optString("key").trim().lowercase()
                val value = args.optString("value").trim()
                if (ns !in allowedWriteNamespaces || key !in allowedSettingKeys) {
                    return@runPrivileged Result.failure(SecurityException("Ajuste no permitido por política"))
                }
                if (!numericSettingRegex.matches(value)) {
                    return@runPrivileged Result.failure(IllegalArgumentException("El valor debe ser numérico"))
                }
                val prev = shizuku.execArgv(arrayOf("settings", "get", ns, key)).getOrNull()?.trim().orEmpty()
                shizuku.execArgv(arrayOf("settings", "put", ns, key, value)).map {
                    if (numericSettingRegex.matches(prev)) {
                        undoManager.push(
                            "Revertir $key a $prev",
                            "set_system_setting",
                            JSONObject().put("namespace", ns).put("key", key).put("value", prev).toString()
                        )
                    }
                    "Ajuste $ns/$key actualizado a $value."
                }
            }
            "toggle_dark_mode" -> runPrivileged(toolName, argsJson, ConsentCategory.SYSTEM_SETTINGS, RiskLevel.LOW, actor, modelUsed, confirmed, "Cambiar modo oscuro") {
                val mode = args.optString("mode", "yes").trim().lowercase()
                if (mode !in setOf("yes", "no", "auto")) return@runPrivileged Result.failure(IllegalArgumentException("Modo inválido: usa yes, no o auto"))
                shizuku.execArgv(arrayOf("cmd", "uimode", "night", mode)).map {
                    val revert = if (mode == "yes") "no" else "yes"
                    undoManager.push("Revertir tema del sistema", "toggle_dark_mode", JSONObject().put("mode", revert).toString())
                    when (mode) {
                        "yes" -> "Modo oscuro del sistema activado."
                        "no" -> "Modo claro del sistema activado."
                        else -> "Modo de tema automático activado."
                    }
                }
            }
            "set_animation_speed" -> runPrivileged(toolName, argsJson, ConsentCategory.SYSTEM_SETTINGS, RiskLevel.LOW, actor, modelUsed, confirmed, "Velocidad de animaciones") {
                val raw = args.optString("scale", "0.5").trim()
                val scale = raw.toFloatOrNull()?.coerceIn(0.0f, 2.0f) ?: return@runPrivileged Result.failure(IllegalArgumentException("Escala inválida"))
                val s = scale.toString()
                val r1 = shizuku.execArgv(arrayOf("settings", "put", "global", "window_animation_scale", s))
                val r2 = shizuku.execArgv(arrayOf("settings", "put", "global", "transition_animation_scale", s))
                val r3 = shizuku.execArgv(arrayOf("settings", "put", "global", "animator_duration_scale", s))
                if (r1.isFailure || r2.isFailure || r3.isFailure) {
                    Result.failure(r1.exceptionOrNull() ?: r2.exceptionOrNull() ?: r3.exceptionOrNull() ?: IllegalStateException("Error al ajustar animaciones"))
                } else {
                    undoManager.push("Restaurar animaciones a 1.0x", "set_animation_speed", JSONObject().put("scale", "1.0").toString())
                    Result.success("Animaciones ajustadas a ${s}x.")
                }
            }
            "set_screen_timeout" -> runPrivileged(toolName, argsJson, ConsentCategory.SYSTEM_SETTINGS, RiskLevel.LOW, actor, modelUsed, confirmed, "Tiempo de pantalla") {
                val secs = args.optInt("seconds", 60).coerceIn(15, 1800)
                val ms = (secs * 1000).toString()
                shizuku.execArgv(arrayOf("settings", "put", "system", "screen_off_timeout", ms)).map {
                    "Tiempo de espera de pantalla ajustado a $secs segundos."
                }
            }
            "set_auto_rotate" -> runPrivileged(toolName, argsJson, ConsentCategory.SYSTEM_SETTINGS, RiskLevel.LOW, actor, modelUsed, confirmed, "Rotación automática") {
                val enabled = args.optBoolean("enabled", true)
                shizuku.execArgv(arrayOf("settings", "put", "system", "accelerometer_rotation", if (enabled) "1" else "0")).map {
                    undoManager.push(if (enabled) "Bloquear rotación" else "Activar rotación", "set_auto_rotate", JSONObject().put("enabled", !enabled).toString())
                    if (enabled) "Rotación automática activada." else "Rotación automática bloqueada."
                }
            }
            "set_font_scale" -> runPrivileged(toolName, argsJson, ConsentCategory.SYSTEM_SETTINGS, RiskLevel.LOW, actor, modelUsed, confirmed, "Escala de fuente") {
                val scale = args.optString("scale", "1.0").toFloatOrNull()?.coerceIn(0.85f, 1.45f)
                    ?: return@runPrivileged Result.failure(IllegalArgumentException("Escala de fuente inválida"))
                shizuku.execArgv(arrayOf("settings", "put", "system", "font_scale", scale.toString())).map {
                    "Escala de fuente del sistema ajustada a ${scale}x."
                }
            }
            "toggle_wifi" -> runPrivileged(toolName, argsJson, ConsentCategory.NETWORK_POWER, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Conmutar Wi-Fi") {
                val enabled = args.optBoolean("enabled", true)
                shizuku.execArgv(arrayOf("svc", "wifi", if (enabled) "enable" else "disable")).map {
                    undoManager.push(if (enabled) "Apagar Wi-Fi" else "Encender Wi-Fi", "toggle_wifi", JSONObject().put("enabled", !enabled).toString())
                    if (enabled) "Wi-Fi activado." else "Wi-Fi desactivado."
                }
            }
            "toggle_bluetooth" -> runPrivileged(toolName, argsJson, ConsentCategory.NETWORK_POWER, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Conmutar Bluetooth") {
                val enabled = args.optBoolean("enabled", true)
                shizuku.execArgv(arrayOf("svc", "bluetooth_manager", if (enabled) "enable" else "disable")).map {
                    undoManager.push(if (enabled) "Apagar Bluetooth" else "Encender Bluetooth", "toggle_bluetooth", JSONObject().put("enabled", !enabled).toString())
                    if (enabled) "Bluetooth activado." else "Bluetooth desactivado."
                }
            }
            "set_mobile_data" -> runPrivileged(toolName, argsJson, ConsentCategory.NETWORK_POWER, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Conmutar datos móviles") {
                val enabled = args.optBoolean("enabled", true)
                shizuku.execArgv(arrayOf("svc", "data", if (enabled) "enable" else "disable")).map {
                    if (enabled) "Datos móviles activados." else "Datos móviles desactivados."
                }
            }
            "set_nfc" -> runPrivileged(toolName, argsJson, ConsentCategory.NETWORK_POWER, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Conmutar NFC") {
                val enabled = args.optBoolean("enabled", true)
                shizuku.execArgv(arrayOf("svc", "nfc", if (enabled) "enable" else "disable")).map {
                    if (enabled) "NFC activado." else "NFC desactivado."
                }
            }
            "set_low_power" -> runPrivileged(toolName, argsJson, ConsentCategory.NETWORK_POWER, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Ahorro de energía") {
                val enabled = args.optBoolean("enabled", true)
                shizuku.execArgv(arrayOf("settings", "put", "global", "low_power", if (enabled) "1" else "0")).map {
                    if (enabled) "Ahorro de energía activado." else "Ahorro de energía desactivado."
                }
            }
            "set_stay_awake" -> runPrivileged(toolName, argsJson, ConsentCategory.NETWORK_POWER, RiskLevel.LOW, actor, modelUsed, confirmed, "Mantener pantalla encendida") {
                val enabled = args.optBoolean("enabled", false)
                shizuku.execArgv(arrayOf("settings", "put", "global", "stay_on_while_plugged_in", if (enabled) "3" else "0")).map {
                    if (enabled) "Pantalla activa mientras carga." else "Apagado normal al cargar restaurado."
                }
            }
            "set_airplane_mode" -> runPrivileged(toolName, argsJson, ConsentCategory.NETWORK_POWER, RiskLevel.HIGH, actor, modelUsed, confirmed, "Modo avión") {
                val enabled = args.optBoolean("enabled", false)
                shizuku.execArgv(arrayOf("cmd", "connectivity", "airplane-mode", if (enabled) "enable" else "disable")).map {
                    if (enabled) "Modo avión activado." else "Modo avión desactivado."
                }
            }
            "battery_whitelist" -> runPrivileged(toolName, argsJson, ConsentCategory.NETWORK_POWER, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Exclusión de batería") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                shizuku.execArgv(arrayOf("dumpsys", "deviceidle", "whitelist", "+$pkg")).map { "$pkg añadido a whitelist de energía." }
            }
            "set_standby_bucket" -> runPrivileged(toolName, argsJson, ConsentCategory.NETWORK_POWER, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Cambiar bucket de batería") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                val bucket = args.optString("bucket").trim().lowercase()
                if (bucket !in allowedBuckets || pkg in protectedPackages) {
                    return@runPrivileged Result.failure(SecurityException("Bucket o paquete no permitido"))
                }
                shizuku.execArgv(arrayOf("am", "set-standby-bucket", pkg, bucket)).map { "Bucket de $pkg cambiado a $bucket." }
            }
            "launch_app" -> runPrivileged(toolName, argsJson, ConsentCategory.APPS_PACKAGES, RiskLevel.LOW, actor, modelUsed, confirmed, "Abrir aplicación") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                launchPackage(pkg)
            }
            "stop_app" -> runPrivileged(toolName, argsJson, ConsentCategory.APPS_PACKAGES, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Detener aplicación") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                if (pkg in protectedPackages || isSensitivePackage(pkg) || pkg == context.packageName) {
                    return@runPrivileged Result.failure(SecurityException("Paquete protegido por política de seguridad"))
                }
                shizuku.execArgv(arrayOf("am", "force-stop", pkg)).map { "Aplicación $pkg detenida." }
            }
            "kill_background_app" -> runPrivileged(toolName, argsJson, ConsentCategory.APPS_PACKAGES, RiskLevel.LOW, actor, modelUsed, confirmed, "Liberar RAM de app") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                if (pkg in protectedPackages || isSensitivePackage(pkg) || pkg == context.packageName) {
                    return@runPrivileged Result.failure(SecurityException("Paquete protegido"))
                }
                shizuku.execArgv(arrayOf("am", "kill", pkg)).map { "Procesos en segundo plano de $pkg liberados." }
            }
            "set_app_enabled" -> runPrivileged(toolName, argsJson, ConsentCategory.APPS_PACKAGES, RiskLevel.HIGH, actor, modelUsed, confirmed, "Habilitar o deshabilitar app") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                if (pkg in protectedPackages || isSensitivePackage(pkg) || pkg == context.packageName) {
                    return@runPrivileged Result.failure(SecurityException("Paquete protegido por política"))
                }
                val enabled = args.optBoolean("enabled", true)
                val argv = if (enabled) arrayOf("pm", "enable", pkg) else arrayOf("pm", "disable-user", "--user", "0", pkg)
                shizuku.execArgv(argv).map { if (enabled) "$pkg habilitada." else "$pkg deshabilitada." }
            }
            "get_app_info" -> runPrivileged(toolName, argsJson, ConsentCategory.APPS_PACKAGES, RiskLevel.LOW, actor, modelUsed, confirmed, "Información de aplicación") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                shizuku.execArgv(arrayOf("dumpsys", "package", pkg)).map { raw ->
                    raw.lineSequence().filter {
                        it.contains("versionName=") || it.contains("versionCode=") || it.contains("firstInstallTime=") || it.contains("lastUpdateTime=") || it.contains("targetSdk=")
                    }.take(10).joinToString("\n").ifBlank { raw.take(500) }
                }
            }
            "get_foreground_app" -> runPrivileged(toolName, argsJson, ConsentCategory.DIAGNOSTICS_CAPTURE, RiskLevel.LOW, actor, modelUsed, confirmed, "Consultar primer plano") {
                val pkg = shizuku.getForegroundPackage()
                Result.success(if (pkg.isBlank()) "Sin paquete en primer plano detectable." else "Primer plano: $pkg")
            }
            "get_battery_info" -> runPrivileged(toolName, argsJson, ConsentCategory.DIAGNOSTICS_CAPTURE, RiskLevel.LOW, actor, modelUsed, confirmed, "Diagnóstico de batería") {
                shizuku.execArgv(arrayOf("dumpsys", "battery")).map { it.take(900) }
            }
            "get_system_telemetry" -> handleFastTelemetry(actor, modelUsed)
            "list_running_tasks" -> runPrivileged(toolName, argsJson, ConsentCategory.DIAGNOSTICS_CAPTURE, RiskLevel.LOW, actor, modelUsed, confirmed, "Apps recientes activas") {
                val raw = shizuku.execArgv(arrayOf("dumpsys", "activity", "recents")).getOrDefault("")
                val pkgs = Regex("""baseIntent=.*?cmp=([a-zA-Z0-9._]+)/""")
                    .findAll(raw).map { it.groupValues[1] }
                    .filter { !isSensitivePackage(it) && it != "com.android.settings" }
                    .distinct()
                    .take(12)
                    .toList()
                Result.success(if (pkgs.isEmpty()) "Sin apps recientes listables." else "Recientes: ${pkgs.joinToString(", ")}")
            }
            "get_ui_dump" -> runPrivileged(toolName, argsJson, ConsentCategory.DIAGNOSTICS_CAPTURE, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Inspeccionar pantalla", guardForeground = true) {
                dumpUiHierarchy()
            }
            "capture_screen_meta" -> runPrivileged(toolName, argsJson, ConsentCategory.DIAGNOSTICS_CAPTURE, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Verificar captura", guardForeground = true) {
                val path = "/data/local/tmp/capitain_cap.png"
                val cap = shizuku.execArgv(arrayOf("screencap", "-p", path))
                if (cap.isFailure) return@runPrivileged cap
                val sizeOut = shizuku.execArgv(arrayOf("wc", "-c", path)).getOrDefault("0").trim()
                shizuku.execArgv(arrayOf("rm", "-f", path))
                Result.success("Captura puntual verificada ($sizeOut bytes) y eliminada temporalmente.")
            }
            "input_tap" -> runPrivileged(toolName, argsJson, ConsentCategory.UI_INPUT, RiskLevel.HIGH, actor, modelUsed, confirmed, "Toque en pantalla", guardForeground = true) {
                val x = args.optInt("x", -1)
                val y = args.optInt("y", -1)
                if (x !in 0..4000 || y !in 0..5000) return@runPrivileged Result.failure(IllegalArgumentException("Coordenadas fuera de rango"))
                shizuku.execArgv(arrayOf("input", "tap", x.toString(), y.toString())).map { "Toque enviado en ($x, $y)." }
            }
            "input_swipe" -> runPrivileged(toolName, argsJson, ConsentCategory.UI_INPUT, RiskLevel.HIGH, actor, modelUsed, confirmed, "Deslizamiento en pantalla", guardForeground = true) {
                val x1 = args.optInt("x1", -1)
                val y1 = args.optInt("y1", -1)
                val x2 = args.optInt("x2", -1)
                val y2 = args.optInt("y2", -1)
                val duration = args.optInt("duration_ms", 300).coerceIn(80, 1500)
                if (x1 !in 0..4000 || x2 !in 0..4000 || y1 !in 0..5000 || y2 !in 0..5000) {
                    return@runPrivileged Result.failure(IllegalArgumentException("Coordenadas fuera de rango"))
                }
                shizuku.execArgv(arrayOf("input", "swipe", x1.toString(), y1.toString(), x2.toString(), y2.toString(), duration.toString()))
                    .map { "Deslizamiento enviado ($x1,$y1)->($x2,$y2)." }
            }
            "input_keyevent" -> runPrivileged(toolName, argsJson, ConsentCategory.UI_INPUT, RiskLevel.HIGH, actor, modelUsed, confirmed, "Tecla de sistema", guardForeground = true) {
                val code = args.optInt("code", -1)
                if (code !in 1..300) return@runPrivileged Result.failure(IllegalArgumentException("Keyevent inválido"))
                shizuku.execArgv(arrayOf("input", "keyevent", code.toString())).map { "Keyevent $code enviado." }
            }
            "input_text" -> runPrivileged(toolName, argsJson, ConsentCategory.UI_INPUT, RiskLevel.HIGH, actor, modelUsed, confirmed, "Escribir texto ASCII", guardForeground = true) {
                val raw = args.optString("text")
                if (!asciiTextRegex.matches(raw) || raw.length > 120) {
                    return@runPrivileged Result.failure(IllegalArgumentException("Texto no permitido por validación ASCII"))
                }
                shizuku.execArgv(arrayOf("input", "text", raw.replace(" ", "%s"))).map { "Texto enviado." }
            }
            "type_text_smart" -> runPrivileged(toolName, argsJson, ConsentCategory.UI_INPUT, RiskLevel.MEDIUM, actor, modelUsed, confirmed, "Escritura rápida humana", guardForeground = true) {
                val text = args.optString("text")
                val mode = args.optString("mode", "smart")
                HumanTypingEngine.typeTextSmart(context, shizuku, text, mode)
            }
            "press_nav_key" -> runPrivileged(toolName, argsJson, ConsentCategory.UI_INPUT, RiskLevel.LOW, actor, modelUsed, confirmed, "Tecla de navegación", guardForeground = true) {
                val action = args.optString("action").trim().lowercase()
                when (action) {
                    "home" -> shizuku.execArgv(arrayOf("input", "keyevent", "3")).map { "Inicio pulsado." }
                    "back" -> shizuku.execArgv(arrayOf("input", "keyevent", "4")).map { "Atrás pulsado." }
                    "recents" -> shizuku.execArgv(arrayOf("input", "keyevent", "187")).map { "Apps recientes abierto." }
                    "enter" -> shizuku.execArgv(arrayOf("input", "keyevent", "66")).map { "Enter enviado." }
                    "backspace" -> shizuku.execArgv(arrayOf("input", "keyevent", "67")).map { "Retroceso enviado." }
                    "tab" -> shizuku.execArgv(arrayOf("input", "keyevent", "61")).map { "Tab enviado." }
                    "paste" -> shizuku.execArgv(arrayOf("input", "keyevent", "279")).map { "Pegado enviado." }
                    "lock" -> shizuku.execArgv(arrayOf("input", "keyevent", "223")).map { "Pantalla bloqueada." }
                    "wake" -> shizuku.execArgv(arrayOf("input", "keyevent", "224")).map { "Pantalla despertada." }
                    "notifications" -> shizuku.execArgv(arrayOf("cmd", "statusbar", "expand-notifications")).map { "Notificaciones expandidas." }
                    "quick_settings" -> shizuku.execArgv(arrayOf("cmd", "statusbar", "expand-settings")).map { "Panel rápido expandido." }
                    else -> Result.failure(IllegalArgumentException("Acción de tecla desconocida: $action"))
                }
            }
            "grant_permission" -> runPrivileged(toolName, argsJson, ConsentCategory.APP_PERMISSIONS, RiskLevel.HIGH, actor, modelUsed, confirmed, "Otorgar permiso") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                val perm = args.optString("permission").trim()
                if (!permissionRegex.matches(perm) || isSensitivePackage(pkg)) return@runPrivileged Result.failure(SecurityException("Permiso o paquete rechazado"))
                shizuku.execArgv(arrayOf("pm", "grant", pkg, perm)).map { "Permiso $perm otorgado a $pkg." }
            }
            "revoke_permission" -> runPrivileged(toolName, argsJson, ConsentCategory.APP_PERMISSIONS, RiskLevel.HIGH, actor, modelUsed, confirmed, "Revocar permiso") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                val perm = args.optString("permission").trim()
                if (!permissionRegex.matches(perm) || isSensitivePackage(pkg) || pkg in protectedPackages) {
                    return@runPrivileged Result.failure(SecurityException("Permiso o paquete rechazado"))
                }
                shizuku.execArgv(arrayOf("pm", "revoke", pkg, perm)).map { "Permiso $perm revocado de $pkg." }
            }
            "set_appops" -> runPrivileged(toolName, argsJson, ConsentCategory.APP_PERMISSIONS, RiskLevel.HIGH, actor, modelUsed, confirmed, "Configurar AppOps") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                val op = args.optString("op").trim().uppercase()
                val mode = args.optString("mode").trim().lowercase()
                if (!appOpRegex.matches(op) || mode !in allowedAppOpModes || isSensitivePackage(pkg)) {
                    return@runPrivileged Result.failure(SecurityException("Operación AppOps rechazada"))
                }
                shizuku.execArgv(arrayOf("cmd", "appops", "set", pkg, op, mode)).map { "AppOps $op=$mode aplicado a $pkg." }
            }
            "get_app_permissions" -> runPrivileged(toolName, argsJson, ConsentCategory.APP_PERMISSIONS, RiskLevel.LOW, actor, modelUsed, confirmed, "Auditar permisos de app") {
                val pkg = validatePackage(args.optString("package")) ?: return@runPrivileged Result.failure(IllegalArgumentException("Paquete inválido"))
                shizuku.execArgv(arrayOf("dumpsys", "package", pkg)).map { raw ->
                    raw.lineSequence()
                        .filter { it.contains("android.permission.") && it.contains("granted=") }
                        .map { it.trim() }
                        .take(30)
                        .joinToString("\n")
                        .ifBlank { "Sin permisos runtime listados para $pkg." }
                }
            }
            else -> {
                repository.appendAudit(actor, toolName, argsJson, modelUsed, "NONE", "DENIED", "Herramienta no registrada")
                ToolExecutionResult.Denied("Herramienta desconocida: $toolName")
            }
        }
    }

    private suspend fun handleOpenInAppWindow(
        args: JSONObject,
        actor: String,
        modelUsed: String,
        onOpenWindow: (urlOrQuery: String, title: String, kind: String, autoPlay: Boolean) -> Unit
    ): ToolExecutionResult {
        val target = args.optString("url_or_query").trim()
        if (target.isBlank()) return ToolExecutionResult.Denied("Falta destino para la ventana interna.")
        val kind = args.optString("kind", "web").trim().lowercase()
        val autoPlay = args.optBoolean("autoplay", false)
        val title = args.optString("title").trim().ifBlank { if (kind == "youtube") "YouTube" else "Ventana web" }
        onOpenWindow(target, title, kind, autoPlay)
        repository.appendAudit(actor, "open_in_app_window", "kind=$kind,autoplay=$autoPlay,title=$title", modelUsed, "INAPP_WEBVIEW", "OK", target.take(120))
        return ToolExecutionResult.Completed(
            summary = if (autoPlay) "Buscando y reproduciendo $title en ventana interna, jefe." else "Ventana interna de $title abierta dentro de C.A.P.I.T.A.I.N., jefe.",
            payloadJson = JSONObject().put("title", title).put("kind", kind).put("autoplay", autoPlay).put("target", target).toString(),
            transport = "INAPP_WEBVIEW"
        )
    }

    private suspend fun handleRememberFact(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val key = args.optString("key").trim().lowercase().take(48)
        val value = args.optString("value").trim().take(240)
        if (key.isBlank() || value.isBlank()) return ToolExecutionResult.Denied("Clave o valor vacío para memoria.")
        repository.upsertFact(key, value)
        repository.appendAudit(actor, "remember_fact", "key=$key", modelUsed, "ROOM_DB", "OK", "Dato memorizado")
        return ToolExecutionResult.Completed("Guardado en memoria, jefe: $key.", JSONObject().put("key", key).put("value", value).toString(), "ROOM_DB")
    }

    private suspend fun handleForgetFact(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val key = args.optString("key").trim().lowercase().take(48)
        if (key.isBlank()) return ToolExecutionResult.Denied("Falta clave para olvidar.")
        repository.forgetFact(key)
        repository.appendAudit(actor, "forget_fact", "key=$key", modelUsed, "ROOM_DB", "OK", "Dato eliminado")
        return ToolExecutionResult.Completed("Eliminado de memoria, jefe: $key.", JSONObject().put("key", key).toString(), "ROOM_DB")
    }

    private suspend fun handleListInstalledApps(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val query = args.optString("query").trim().lowercase()
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveList = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
        }.getOrDefault(emptyList())

        val items = linkedMapOf<String, String>()
        resolveList.forEach { info ->
            val pkg = info.activityInfo?.packageName ?: return@forEach
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
            if (query.isEmpty() || label.lowercase().contains(query) || pkg.lowercase().contains(query)) {
                items[pkg] = label
            }
        }
        var transport = "STANDARD_API"
        if (items.size < 5 && repository.isConsentAccepted(ConsentCategory.APPS_PACKAGES.id) && shizuku.snapshot.value.isConnected) {
            shizuku.execArgv(arrayOf("pm", "list", "packages", "-3")).getOrNull()?.let { raw ->
                transport = shizuku.snapshot.value.transportLabel
                raw.lineSequence()
                    .map { it.removePrefix("package:").trim() }
                    .filter { it.isNotBlank() && (query.isEmpty() || it.lowercase().contains(query)) }
                    .take(40)
                    .forEach { pkg -> items.putIfAbsent(pkg, pkg) }
            }
        }
        val arr = JSONArray()
        items.entries.take(35).forEach { (pkg, label) -> arr.put(JSONObject().put("name", label).put("package", pkg)) }
        val payload = JSONObject().put("query", query).put("count", arr.length()).put("apps", arr).toString()
        repository.appendAudit(actor, "list_installed_apps", "query=$query", modelUsed, transport, "OK", "${arr.length()} apps")
        return ToolExecutionResult.Completed("${arr.length()} aplicaciones encontradas.", payload, transport)
    }

    private suspend fun launchPackage(pkg: String): Result<String> {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(intent)
                "Aplicación $pkg abierta."
            }
        }
        val resolved = shizuku.execArgv(arrayOf("cmd", "package", "resolve-activity", "--brief", "-c", "android.intent.category.LAUNCHER", pkg)).getOrNull()
        val component = resolved?.lineSequence()?.map { it.trim() }?.lastOrNull { it.contains("/") && !it.startsWith("No ") }
        if (component != null && component.startsWith("$pkg/")) {
            return shizuku.execArgv(arrayOf("am", "start", "-n", component)).map { "Aplicación $pkg abierta vía Shizuku." }
        }
        return shizuku.execArgv(arrayOf("monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1")).map { "Aplicación $pkg iniciada vía Shizuku." }
    }

    private suspend fun dumpUiHierarchy(): Result<String> {
        val dumpPath = "/data/local/tmp/capitain_ui.xml"
        val dumpResult = shizuku.execArgv(arrayOf("uiautomator", "dump", dumpPath))
        if (dumpResult.isFailure) return dumpResult
        val rawXml = shizuku.execArgv(arrayOf("cat", dumpPath))
        shizuku.execArgv(arrayOf("rm", "-f", dumpPath))
        return rawXml.map { xml ->
            val nodes = JSONArray()
            xml.split("<node ").drop(1).forEach { chunk ->
                if (nodes.length() >= 45) return@forEach
                val clickable = chunk.contains("clickable=\"true\"")
                val text = textAttrRegex.find(chunk)?.groupValues?.getOrNull(1).orEmpty()
                val desc = descAttrRegex.find(chunk)?.groupValues?.getOrNull(1).orEmpty()
                val resId = idAttrRegex.find(chunk)?.groupValues?.getOrNull(1).orEmpty()
                if (!clickable && text.isBlank() && desc.isBlank()) return@forEach
                val b = boundsRegex.find(chunk) ?: return@forEach
                val x1 = b.groupValues[1].toIntOrNull() ?: return@forEach
                val y1 = b.groupValues[2].toIntOrNull() ?: return@forEach
                val x2 = b.groupValues[3].toIntOrNull() ?: return@forEach
                val y2 = b.groupValues[4].toIntOrNull() ?: return@forEach
                nodes.put(
                    JSONObject()
                        .put("text", text.ifBlank { desc }.take(60))
                        .put("id", resId.substringAfterLast("/").take(40))
                        .put("clickable", clickable)
                        .put("x", (x1 + x2) / 2)
                        .put("y", (y1 + y2) / 2)
                )
            }
            JSONObject().put("elements", nodes).toString()
        }
    }

    private suspend fun handleWebSearch(args: JSONObject, actor: String, modelUsed: String, onProgress: (Float, String) -> Unit): ToolExecutionResult {
        val query = args.optString("query").trim()
        val max = args.optInt("max_results", 6).coerceIn(1, 8)
        val response = scraper.search(query, max, onProgress)
        val arr = JSONArray()
        response.results.forEach {
            arr.put(JSONObject().put("title", it.title).put("url", it.url).put("snippet", it.snippet).put("engine", it.engine).put("image_url", it.imageUrl))
        }
        val payload = JSONObject().put("query", response.query).put("engine", response.engineUsed).put("from_cache", response.fromCache).put("warning", response.warning ?: "").put("results", arr).toString()
        repository.appendAudit(actor, "web_search", "query=$query,max=$max", modelUsed, "SCRAPER_${response.engineUsed.uppercase()}", if (response.results.isNotEmpty()) "OK" else "EMPTY", "${response.results.size} resultados")
        return ToolExecutionResult.Completed(
            if (response.results.isEmpty()) "Sin resultados para \"$query\" (${response.warning.orEmpty()})." else "${response.results.size} fuentes obtenidas vía ${response.engineUsed}.",
            payload,
            response.engineUsed
        )
    }

    private suspend fun handleWebExtract(args: JSONObject, actor: String, modelUsed: String, onProgress: (Float, String) -> Unit): ToolExecutionResult {
        val url = args.optString("url").trim()
        val result = scraper.extractArticle(url, true, onProgress)
        return result.fold(
            onSuccess = { page ->
                val payload = JSONObject().put("url", page.url).put("title", page.title).put("byline", page.byline).put("engine", page.engine).put("truncated", page.truncated).put("image_url", page.imageUrl).put("content", page.content).toString()
                repository.appendAudit(actor, "web_extract", "url=$url", modelUsed, page.engine.uppercase(), "OK", "${page.content.length} chars")
                ToolExecutionResult.Completed("Extracto obtenido de ${page.title} (${page.content.length} caracteres).", payload, page.engine)
            },
            onFailure = { error ->
                val msg = error.message ?: "Error al extraer URL"
                repository.appendAudit(actor, "web_extract", "url=$url", modelUsed, "SCRAPER", "ERROR", msg)
                ToolExecutionResult.Denied(msg)
            }
        )
    }

    private suspend fun handleEnvironmentReport(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val env = environmentEngine ?: return handleDeviceStatus(actor, modelUsed)
        val snap = shizuku.refreshState()
        val consents = repository.getAcceptedConsentIds()
        val voiceDiag = voiceEngine?.getDiagnostics() ?: defaultVoiceDiagnostics()
        val pool = openRouterPoolProvider()
        val activeTools = getActiveToolNames(consents, snap.isConnected).size
        val report = env.collect(
            shizukuSnapshot = snap,
            voiceDiagnostics = voiceDiag,
            openRouterPool = pool,
            consentedCount = consents.size,
            activeToolsCount = activeTools,
            forceRefresh = args.optBoolean("force_refresh", true)
        )
        val summary = env.toSpokenSummary(report)
        repository.appendAudit(actor, "environment_report", "{}", modelUsed, "NATIVE_ENV", "OK", "${report.healthWarnings.size} alertas")
        return ToolExecutionResult.Completed(summary, env.toJsonString(report), "NATIVE_ENV")
    }

    private suspend fun handleFastTelemetry(actor: String, modelUsed: String): ToolExecutionResult {
        val env = environmentEngine ?: return handleDeviceStatus(actor, modelUsed)
        val snap = shizuku.refreshState()
        val consents = repository.getAcceptedConsentIds()
        val voiceDiag = voiceEngine?.getDiagnostics() ?: defaultVoiceDiagnostics()
        val report = env.collect(
            shizukuSnapshot = snap,
            voiceDiagnostics = voiceDiag,
            openRouterPool = openRouterPoolProvider(),
            consentedCount = consents.size,
            activeToolsCount = getActiveToolNames(consents, snap.isConnected).size,
            forceRefresh = true
        )
        val shizukuExtra = if (snap.isConnected && ConsentCategory.DIAGNOSTICS_CAPTURE.id in consents) {
            coroutineScope {
                val fgDef = async { runCatching { shizuku.getForegroundPackage() }.getOrDefault("") }
                val fg = fgDef.await()
                if (fg.isNotBlank()) "\nPrimer plano (Shizuku): $fg" else ""
            }
        } else {
            ""
        }
        val summary = "RAM: ${report.ramFreeMb}/${report.ramTotalMb} MB libres · Almacenamiento: ${String.format(java.util.Locale.US, "%.1f", report.storageFreeGb)}/${String.format(java.util.Locale.US, "%.1f", report.storageTotalGb)} GB · Batería: ${report.batteryPct}% (${report.batteryTempC}°C) · Red: ${report.networkLabel}$shizukuExtra"
        repository.appendAudit(actor, "get_system_telemetry", "{}", modelUsed, "NATIVE_FAST", "OK", summary.take(120))
        return ToolExecutionResult.Completed(summary, env.toJsonString(report), "NATIVE_FAST")
    }

    private fun defaultVoiceDiagnostics(): VoiceDiagnostics = VoiceDiagnostics(
        activeBackend = "DESCONOCIDO",
        ttsInitialized = false,
        ttsEnginePackage = "sistema",
        activeVoiceName = "desconocida",
        activeLocaleTag = "es",
        spanishVoicesCount = 0,
        spanishVoiceMissing = false,
        kokoroEnabled = false,
        kokoroRemoteReady = false,
        kokoroVoiceId = "",
        kokoroIsSpanishVoice = false,
        kokoroCooldownSec = 0L,
        kokoroLastLatencyMs = 0L,
        mediaSilenced = false,
        statusSummary = "Sin referencia a motor de voz"
    )

    private suspend fun handleDeviceStatus(actor: String, modelUsed: String): ToolExecutionResult {
        val snap = shizuku.refreshState()
        val brightness = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(-1)
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val musicVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val musicMax = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val musicPct = (musicVol * 100) / musicMax
        val env = environmentEngine
        val voiceDiag = voiceEngine?.getDiagnostics() ?: defaultVoiceDiagnostics()
        val json = JSONObject()
            .put("android_sdk", Build.VERSION.SDK_INT)
            .put("device_model", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("shizuku_status", snap.status.name)
            .put("shizuku_uid", snap.uid)
            .put("shizuku_detail", snap.detail)
            .put("brightness_raw", brightness)
            .put("media_volume_pct", musicPct)
            .put("voice_backend", voiceDiag.activeBackend)
            .put("voice_locale", voiceDiag.activeLocaleTag)
            .put("spanish_voices", voiceDiag.spanishVoicesCount)
        val summary = if (env != null) {
            val consents = repository.getAcceptedConsentIds()
            val report = env.collect(
                shizukuSnapshot = snap,
                voiceDiagnostics = voiceDiag,
                openRouterPool = openRouterPoolProvider(),
                consentedCount = consents.size,
                activeToolsCount = getActiveToolNames(consents, snap.isConnected).size,
                forceRefresh = false
            )
            json.put("ram_free_mb", report.ramFreeMb)
                .put("battery_pct", report.batteryPct)
                .put("network", report.networkLabel)
                .put("ubuntu_files", report.ubuntuFilesCount)
            env.toSpokenSummary(report)
        } else {
            "Dispositivo ${Build.MODEL}, volumen multimedia $musicPct%, Shizuku: ${snap.detail}."
        }
        repository.appendAudit(actor, "device_status", "{}", modelUsed, "STANDARD_API", "OK", snap.status.name)
        return ToolExecutionResult.Completed(summary, json.toString(), "STANDARD_API")
    }

    private suspend fun handleSetVolume(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val stream = args.optInt("stream", AudioManager.STREAM_MUSIC)
        val allowedStreams = setOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_ALARM, AudioManager.STREAM_NOTIFICATION)
        val safeStream = if (stream in allowedStreams) stream else AudioManager.STREAM_MUSIC
        val pct = args.optInt("percent", -1).coerceIn(0, 100)
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(safeStream).coerceAtLeast(1)
        val prevPct = (audio.getStreamVolume(safeStream) * 100) / max
        val target = (pct * max) / 100
        audio.setStreamVolume(safeStream, target, 0)
        undoManager.push("Restaurar volumen a $prevPct%", "set_volume", JSONObject().put("stream", safeStream).put("percent", prevPct).toString())
        repository.appendAudit(actor, "set_volume", "stream=$safeStream,percent=$pct", modelUsed, "STANDARD_API", "OK", "target=$target/$max")
        return ToolExecutionResult.Completed("Volumen ajustado a $pct%.", JSONObject().put("stream", safeStream).put("percent", pct).toString(), "STANDARD_API")
    }

    private suspend fun handleShellExec(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val cmd = args.optString("command").trim()
        if (cmd.isEmpty()) return ToolExecutionResult.Denied("Comando vacío.")
        val allowShizuku = repository.isConsentAccepted(ConsentCategory.DIAGNOSTICS_CAPTURE.id)
        val entry = shell.executeCommand(cmd, allowShizuku = allowShizuku, recordHistory = true)
        val status = if (entry.isError) "ERROR" else "OK"
        repository.appendAudit(actor, "shell_exec", cmd, modelUsed, entry.source, status, entry.output.take(180))
        val payload = JSONObject()
            .put("command", entry.command)
            .put("source", entry.source)
            .put("is_error", entry.isError)
            .put("output", entry.output)
            .put("duration_ms", entry.durationMs)
            .toString()
        return if (entry.isError) {
            ToolExecutionResult.Denied(entry.output)
        } else {
            ToolExecutionResult.Completed(entry.output, payload, entry.source)
        }
    }

    private suspend fun handleWorkspaceList(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val path = args.optString("path")
        val items = shell.listFiles(path)
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("path", it.relativePath)
                    .put("name", it.name)
                    .put("is_dir", it.isDirectory)
                    .put("size_bytes", it.sizeBytes)
            )
        }
        val summary = if (items.isEmpty()) "El directorio está vacío." else items.joinToString("\n") {
            if (it.isDirectory) "[DIR] ${it.relativePath}/" else "${it.relativePath} (${it.sizeBytes} B)"
        }
        repository.appendAudit(actor, "workspace_list", path, modelUsed, "WORKSPACE", "OK", "${items.size} items")
        return ToolExecutionResult.Completed(summary, JSONObject().put("items", arr).toString(), "WORKSPACE")
    }

    private suspend fun handleWorkspaceRead(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val path = args.optString("path")
        return shell.readFile(path).fold(
            onSuccess = { content ->
                repository.appendAudit(actor, "workspace_read", path, modelUsed, "WORKSPACE", "OK", "${content.length} chars")
                ToolExecutionResult.Completed(
                    content.take(4000),
                    JSONObject().put("path", path).put("content", content.take(6000)).toString(),
                    "WORKSPACE"
                )
            },
            onFailure = { err ->
                val msg = err.message ?: "No se pudo leer el archivo."
                repository.appendAudit(actor, "workspace_read", path, modelUsed, "WORKSPACE", "ERROR", msg)
                ToolExecutionResult.Denied(msg)
            }
        )
    }

    private suspend fun handleWorkspaceWrite(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val path = args.optString("path")
        val content = args.optString("content")
        val append = args.optBoolean("append", false)
        return shell.writeFile(path, content, append).fold(
            onSuccess = { msg ->
                repository.appendAudit(actor, "workspace_write", path, modelUsed, "WORKSPACE", "OK", msg)
                ToolExecutionResult.Completed(msg, JSONObject().put("path", path).put("message", msg).toString(), "WORKSPACE")
            },
            onFailure = { err ->
                val msg = err.message ?: "No se pudo escribir el archivo."
                repository.appendAudit(actor, "workspace_write", path, modelUsed, "WORKSPACE", "ERROR", msg)
                ToolExecutionResult.Denied(msg)
            }
        )
    }

    private suspend fun handleWorkspaceSearch(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val query = args.optString("query")
        val path = args.optString("path")
        val result = shell.searchFiles(query, path)
        repository.appendAudit(actor, "workspace_search", "$query ($path)", modelUsed, "WORKSPACE", "OK", result.take(120))
        return ToolExecutionResult.Completed(result, JSONObject().put("matches", result).toString(), "WORKSPACE")
    }

    private suspend fun handleWorkspaceDelete(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val path = args.optString("path")
        return shell.deletePath(path).fold(
            onSuccess = { msg ->
                repository.appendAudit(actor, "workspace_delete", path, modelUsed, "WORKSPACE", "OK", msg)
                ToolExecutionResult.Completed(msg, JSONObject().put("message", msg).toString(), "WORKSPACE")
            },
            onFailure = { err ->
                val msg = err.message ?: "No se pudo eliminar."
                repository.appendAudit(actor, "workspace_delete", path, modelUsed, "WORKSPACE", "ERROR", msg)
                ToolExecutionResult.Denied(msg)
            }
        )
    }

    private suspend fun handleUbuntuStatus(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val gen = args.optBoolean("generate_script", false)
        val cmd = if (gen) "ubuntu setup" else "ubuntu"
        val entry = shell.executeCommand(cmd, allowShizuku = false, recordHistory = false)
        repository.appendAudit(actor, "ubuntu_status", cmd, modelUsed, "UBUNTU-BRIDGE", "OK", entry.output.take(140))
        return ToolExecutionResult.Completed(entry.output, JSONObject().put("report", entry.output).toString(), "UBUNTU-BRIDGE")
    }

    private suspend fun handleListPlaybooks(actor: String, modelUsed: String): ToolExecutionResult {
        val list = shell.listPlaybooks()
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("description", it.description)
                    .put("steps_count", it.stepsCount)
            )
        }
        val summary = if (list.isEmpty()) "No hay playbooks." else list.joinToString("\n") {
            "- ${it.id}: ${it.name} (${it.stepsCount} pasos)"
        }
        repository.appendAudit(actor, "list_playbooks", "", modelUsed, "PLAYBOOK", "OK", "${list.size} playbooks")
        return ToolExecutionResult.Completed(summary, JSONObject().put("playbooks", arr).toString(), "PLAYBOOK")
    }

    private suspend fun handleSavePlaybook(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val id = args.optString("id")
        val name = args.optString("name")
        val description = args.optString("description")
        val rawSteps = args.optString("steps_json")
        val stepsArr = runCatching { JSONArray(rawSteps) }.getOrElse {
            return ToolExecutionResult.Denied("steps_json inválido.")
        }
        val steps = buildList {
            for (i in 0 until stepsArr.length()) {
                val obj = stepsArr.optJSONObject(i) ?: continue
                val cmd = obj.optString("command").trim()
                if (cmd.isNotEmpty()) {
                    add(
                        PlaybookStep(
                            kind = obj.optString("kind", "shell"),
                            command = cmd,
                            argsJson = obj.optString("args_json", "{}")
                        )
                    )
                }
            }
        }
        return shell.savePlaybook(id, name, description, steps).fold(
            onSuccess = { saved ->
                val msg = "Playbook '${saved.name}' guardado (${saved.stepsCount} pasos) en ${saved.filePath}."
                repository.appendAudit(actor, "save_playbook", saved.id, modelUsed, "PLAYBOOK", "OK", msg)
                ToolExecutionResult.Completed(msg, JSONObject().put("id", saved.id).put("path", saved.filePath).toString(), "PLAYBOOK")
            },
            onFailure = { err ->
                val msg = err.message ?: "No se pudo guardar el playbook."
                repository.appendAudit(actor, "save_playbook", id, modelUsed, "PLAYBOOK", "ERROR", msg)
                ToolExecutionResult.Denied(msg)
            }
        )
    }

    private suspend fun runPrivileged(
        toolName: String,
        argsJson: String,
        category: ConsentCategory,
        risk: RiskLevel,
        actor: String,
        modelUsed: String,
        confirmed: Boolean,
        summaryTitle: String,
        guardForeground: Boolean = false,
        block: suspend () -> Result<String>
    ): ToolExecutionResult {
        val consented = repository.isConsentAccepted(category.id)
        if (!consented) {
            val reason = "Requiere aceptar el consentimiento explícito de \"${category.title}\" en Privilegios."
            repository.appendAudit(actor, toolName, argsJson, modelUsed, "SHIZUKU", "DENIED", reason)
            return ToolExecutionResult.Denied(reason)
        }
        val state = shizuku.refreshState()
        if (!state.isConnected) {
            repository.appendAudit(actor, toolName, argsJson, modelUsed, "SHIZUKU", "UNAVAILABLE", state.detail)
            return ToolExecutionResult.Denied(state.detail)
        }
        if (guardForeground) {
            val fg = shizuku.getForegroundPackage()
            if (isSensitivePackage(fg)) {
                val reason = "Acción bloqueada sobre aplicación sensible en primer plano ($fg)."
                repository.appendAudit(actor, toolName, argsJson, modelUsed, state.transportLabel, "BLOCKED", reason)
                return ToolExecutionResult.Denied(reason)
            }
        }
        if (risk.confirmationLevel > 0 && !confirmed) {
            return ToolExecutionResult.NeedsConfirmation(
                PendingConfirmation(
                    id = "${toolName}_${System.currentTimeMillis()}",
                    toolName = toolName,
                    argsJson = argsJson,
                    title = summaryTitle,
                    description = "Categoría: ${category.title} · Riesgo ${risk.label} · Argumentos: $argsJson",
                    risk = risk,
                    requiresBiometric = risk.confirmationLevel >= 2
                )
            )
        }
        return block().fold(
            onSuccess = { msg ->
                repository.appendAudit(actor, toolName, argsJson, modelUsed, state.transportLabel, "OK", msg)
                ToolExecutionResult.Completed(msg, JSONObject().put("result", msg).put("transport", state.transportLabel).toString(), state.transportLabel)
            },
            onFailure = { err ->
                val msg = err.message ?: "Error al ejecutar comando"
                repository.appendAudit(actor, toolName, argsJson, modelUsed, state.transportLabel, "ERROR", msg)
                ToolExecutionResult.Denied(msg)
            }
        )
    }

    private fun validatePackage(raw: String): String? {
        val pkg = raw.trim()
        return if (pkg.length in 3..150 && packageRegex.matches(pkg)) pkg else null
    }

    private fun isSensitivePackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return sensitiveKeywords.any { lower.contains(it) }
    }
}
