package com.example.system

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.CapitainApp
import com.example.data.NotificationLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class ReplyHandle(
    val key: String,
    val appLabel: String,
    val senderTitle: String,
    val action: Notification.Action,
    val remoteInput: RemoteInput
)

class CapitainNotificationService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBar = sbn ?: return
        val pkg = statusBar.packageName ?: return
        if (pkg == packageName) return
        val app = applicationContext as? CapitainApp ?: return
        if (isSensitiveOrBlocked(pkg, app)) return

        val notif = statusBar.notification ?: return
        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        if (looksLikeOtpOrSecret("$title $text")) return

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))

        val replyPair = findReplyAction(notif)
        if (replyPair != null) {
            replyHandles[statusBar.key] = ReplyHandle(
                key = statusBar.key,
                appLabel = appLabel,
                senderTitle = title.ifBlank { appLabel },
                action = replyPair.first,
                remoteInput = replyPair.second
            )
        }

        serviceScope.launch {
            app.repository.addNotificationLog(
                NotificationLogEntity(
                    packageName = pkg,
                    appLabel = appLabel,
                    title = title.take(100),
                    text = text.take(280),
                    notificationKey = statusBar.key,
                    canReply = replyPair != null,
                    timestamp = System.currentTimeMillis()
                )
            )
        }

        if (app.tokenStore.isReadNotificationsAloud() && !isQuietHoursNow(app)) {
            val speakable = "Jefe, notificación de $appLabel: ${title.take(40)}. ${text.take(90)}."
            onLiveNotificationSpeak?.invoke(speakable)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn?.key?.let { replyHandles.remove(it) }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun isSensitiveOrBlocked(pkg: String, app: CapitainApp): Boolean {
        val lower = pkg.lowercase()
        val custom = app.tokenStore.getCustomBlocklist()
        if (custom.any { lower.contains(it) }) return true
        return defaultBlockedKeywords.any { lower.contains(it) }
    }

    private fun looksLikeOtpOrSecret(content: String): Boolean {
        val lower = content.lowercase()
        val keywords = listOf("otp", "verification code", "código de verificación", "codigo de verificacion", "clave temporal", "2fa", "token de acceso", "pin de")
        if (keywords.any { lower.contains(it) }) return true
        return otpCodeRegex.containsMatchIn(content) && (lower.contains("code") || lower.contains("código") || lower.contains("codigo"))
    }

    private fun findReplyAction(notification: Notification): Pair<Notification.Action, RemoteInput>? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val inputs = action.remoteInputs ?: continue
            val first = inputs.firstOrNull() ?: continue
            return action to first
        }
        return null
    }

    private fun isQuietHoursNow(app: CapitainApp): Boolean {
        if (!app.tokenStore.isQuietHoursEnabled()) return false
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val start = app.tokenStore.getQuietStartHour()
        val end = app.tokenStore.getQuietEndHour()
        return if (start <= end) hour in start until end else (hour >= start || hour < end)
    }

    companion object {
        private val replyHandles = ConcurrentHashMap<String, ReplyHandle>()
        private val otpCodeRegex = Regex("""\b\d{4,8}\b""")
        private val defaultBlockedKeywords = listOf(
            "bank", "banco", "wallet", "pay", "paypal", "binance", "coinbase",
            "bitwarden", "1password", "keepass", "lastpass", "authenticator", "authy",
            "android.systemui", "gms.chimera"
        )

        @Volatile
        var onLiveNotificationSpeak: ((String) -> Unit)? = null

        fun isListenerEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            val expected = ComponentName(context, CapitainNotificationService::class.java).flattenToString()
            return flat.contains(expected)
        }

        fun openNotificationAccessSettings(context: Context) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        }

        fun sendReply(context: Context, key: String, replyText: String): Result<String> {
            val handle = replyHandles[key]
                ?: return Result.failure(IllegalStateException("La notificación ya no admite respuesta directa."))
            val fillIn = Intent()
            val bundle = Bundle().apply {
                putCharSequence(handle.remoteInput.resultKey, replyText.trim())
            }
            RemoteInput.addResultsToIntent(arrayOf(handle.remoteInput), fillIn, bundle)
            return runCatching {
                handle.action.actionIntent.send(context, 0, fillIn)
                "Respuesta enviada a ${handle.senderTitle} (${handle.appLabel})."
            }
        }
    }
}
