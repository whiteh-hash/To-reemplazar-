package com.example.system

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.shizuku.ShizukuSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class DiagnosticCheckItem(
    val id: String,
    val title: String,
    val detail: String,
    val ok: Boolean
)

data class UpdateCheckResult(
    val latestTag: String,
    val releaseUrl: String,
    val notes: String,
    val isNewer: Boolean
)

object DiagnosticsEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    fun runChecks(context: Context, shizukuSnapshot: ShizukuSnapshot): List<DiagnosticCheckItem> {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoringBattery = pm.isIgnoringBatteryOptimizations(context.packageName)
        val notifListener = CapitainNotificationService.isListenerEnabled(context)
        val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val locGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val calGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        val contactsGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val exactAlarm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
        } else {
            true
        }
        return listOf(
            DiagnosticCheckItem(
                id = "device",
                title = "Dispositivo / Android",
                detail = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                ok = Build.VERSION.SDK_INT >= 29
            ),
            DiagnosticCheckItem(
                id = "shizuku",
                title = "Puente Shizuku UID 2000",
                detail = shizukuSnapshot.detail,
                ok = shizukuSnapshot.isConnected
            ),
            DiagnosticCheckItem(
                id = "battery",
                title = "Supervivencia batería (Doze)",
                detail = if (ignoringBattery) "Excluido de optimización" else "Restringido por batería / One UI",
                ok = ignoringBattery
            ),
            DiagnosticCheckItem(
                id = "notif",
                title = "Escucha de notificaciones",
                detail = if (notifListener) "Activo con filtro OTP/bancos" else "Sin acceso de notificaciones",
                ok = notifListener
            ),
            DiagnosticCheckItem(
                id = "alarms",
                title = "Alarmas exactas",
                detail = if (exactAlarm) "Permitidas" else "Inexactas (ajustable en sistema)",
                ok = exactAlarm
            ),
            DiagnosticCheckItem(
                id = "mic",
                title = "Micrófono",
                detail = if (micGranted) "Concedido" else "Pendiente de permiso",
                ok = micGranted
            ),
            DiagnosticCheckItem(
                id = "location",
                title = "Ubicación (clima local)",
                detail = if (locGranted) "Concedida" else "Opcional (usa ciudad fija)",
                ok = locGranted
            ),
            DiagnosticCheckItem(
                id = "calendar",
                title = "Calendario",
                detail = if (calGranted) "Concedido" else "Opcional",
                ok = calGranted
            ),
            DiagnosticCheckItem(
                id = "contacts",
                title = "Contactos",
                detail = if (contactsGranted) "Concedido" else "Opcional",
                ok = contactsGranted
            )
        )
    }

    fun exportDiagnosticBundleJson(
        context: Context,
        shizukuSnapshot: ShizukuSnapshot,
        consentedIds: Set<String>,
        activeModel: String,
        callCount: Long
    ): String {
        val checks = runChecks(context, shizukuSnapshot)
        val checksArr = JSONArray()
        checks.forEach {
            checksArr.put(JSONObject().put("id", it.id).put("title", it.title).put("ok", it.ok).put("detail", it.detail))
        }
        return JSONObject()
            .put("app", "C.A.P.I.T.A.I.N.")
            .put("versionName", BuildConfig.VERSION_NAME)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("sdk", Build.VERSION.SDK_INT)
            .put("shizukuConnected", shizukuSnapshot.isConnected)
            .put("shizukuTransport", shizukuSnapshot.transportLabel)
            .put("consentedCount", consentedIds.size)
            .put("activeModel", activeModel)
            .put("openRouterCalls", callCount)
            .put("checks", checksArr)
            .toString(2)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { runCatching { context.startActivity(fallback) } }
    }

    suspend fun checkGitHubRelease(repoSlug: String): Result<UpdateCheckResult> = withContext(Dispatchers.IO) {
        val clean = repoSlug.trim().trim('/')
        if (!Regex("""^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$""").matches(clean)) {
            return@withContext Result.failure(IllegalArgumentException("Formato esperado: usuario/repositorio"))
        }
        val url = "https://api.github.com/repos/$clean/releases/latest"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "CapitainUpdater/1.0")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("GitHub HTTP ${resp.code}")
                val json = JSONObject(resp.body?.string().orEmpty())
                val tag = json.optString("tag_name").ifBlank { "desconocido" }
                val htmlUrl = json.optString("html_url")
                val body = json.optString("body").take(300)
                val normalized = tag.removePrefix("v").trim()
                val isNewer = normalized != BuildConfig.VERSION_NAME && normalized.isNotBlank()
                UpdateCheckResult(tag, htmlUrl, body, isNewer)
            }
        }
    }
}
