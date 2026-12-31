package com.example.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.KeyEvent
import com.example.data.CapitainRepository
import com.example.security.SecureTokenStore
import com.example.system.CalendarContactsEngine
import com.example.system.CapitainNotificationService
import com.example.system.DeviceSensorsEngine
import com.example.system.MediaControlEngine
import com.example.system.ReminderScheduler
import com.example.system.WeatherEngine
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceToolHandlers(
    private val context: Context,
    private val repository: CapitainRepository,
    private val sensors: DeviceSensorsEngine,
    private val weather: WeatherEngine,
    private val media: MediaControlEngine,
    private val tokenStore: SecureTokenStore
) {
    suspend fun handleWeather(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val city = args.optString("city").trim().ifBlank { tokenStore.getDefaultCity() }
        return weather.fetchWeather(city).fold(
            onSuccess = { w ->
                val summary = String.format(
                    Locale.forLanguageTag("es-419"),
                    "Clima en %s: %.1f °C (%s), sensación %.1f °C, humedad %d%%, viento %.0f km/h. Máxima %.1f y mínima %.1f.",
                    w.place, w.tempC, w.condition, w.feelsLikeC, w.humidityPct, w.windKmh, w.maxC, w.minC
                )
                val payload = JSONObject()
                    .put("place", w.place)
                    .put("temp_c", w.tempC)
                    .put("condition", w.condition)
                    .put("humidity", w.humidityPct)
                    .put("wind_kmh", w.windKmh)
                    .put("max_c", w.maxC)
                    .put("min_c", w.minC)
                    .toString()
                repository.appendAudit(actor, "get_weather", "city=$city", modelUsed, "OPEN_METEO", "OK", w.place)
                ToolExecutionResult.Completed(summary, payload, "OPEN_METEO")
            },
            onFailure = { err ->
                val msg = err.message ?: "Error al consultar el clima."
                repository.appendAudit(actor, "get_weather", "city=$city", modelUsed, "OPEN_METEO", "ERROR", msg)
                ToolExecutionResult.Denied(msg)
            }
        )
    }

    suspend fun handleFlashlight(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val enabled = args.optBoolean("enabled", true)
        return sensors.setTorch(enabled).fold(
            onSuccess = { msg ->
                repository.appendAudit(actor, "set_flashlight", "enabled=$enabled", modelUsed, "CAMERA_TORCH", "OK", msg)
                ToolExecutionResult.Completed(msg, JSONObject().put("enabled", enabled).toString(), "CAMERA_TORCH")
            },
            onFailure = { err ->
                ToolExecutionResult.Denied(err.message ?: "Linterna no disponible.")
            }
        )
    }

    suspend fun handleAlarm(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val hour = args.optInt("hour", -1)
        val minute = args.optInt("minute", 0)
        val label = args.optString("label", "Alarma C.A.P.I.T.A.I.N.")
        if (hour !in 0..23 || minute !in 0..59) {
            return ToolExecutionResult.Denied("Hora inválida para alarma.")
        }
        return CalendarContactsEngine.setSystemAlarm(context, hour, minute, label).fold(
            onSuccess = { msg ->
                repository.appendAudit(actor, "set_alarm", "$hour:$minute", modelUsed, "ALARM_CLOCK", "OK", label)
                ToolExecutionResult.Completed(msg, JSONObject().put("hour", hour).put("minute", minute).toString(), "ALARM_CLOCK")
            },
            onFailure = { ToolExecutionResult.Denied(it.message ?: "No se pudo configurar la alarma.") }
        )
    }

    suspend fun handleTimer(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val secs = args.optInt("seconds", -1)
        if (secs <= 0) return ToolExecutionResult.Denied("Duración inválida para temporizador.")
        val label = args.optString("label", "Temporizador")
        return CalendarContactsEngine.startSystemTimer(context, secs, label).fold(
            onSuccess = { msg ->
                repository.appendAudit(actor, "start_timer", "seconds=$secs", modelUsed, "ALARM_CLOCK", "OK", label)
                ToolExecutionResult.Completed(msg, JSONObject().put("seconds", secs).toString(), "ALARM_CLOCK")
            },
            onFailure = { ToolExecutionResult.Denied(it.message ?: "No se pudo iniciar el temporizador.") }
        )
    }

    suspend fun handleAddTask(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val title = args.optString("title").trim()
        if (title.isBlank()) return ToolExecutionResult.Denied("Falta el título de la tarea.")
        val inMinutes = args.optInt("in_minutes", 0).coerceIn(0, 10_080)
        val dueAt = if (inMinutes > 0) System.currentTimeMillis() + inMinutes * 60_000L else 0L
        val code = if (dueAt > 0L) (System.currentTimeMillis() % 1_000_000L).toInt() + 2000 else 0
        val id = repository.addTask(title, dueAt, code)
        val scheduled = if (dueAt > 0L) ReminderScheduler.schedule(context, title, dueAt, code) else false
        val summary = if (scheduled) {
            "Recordatorio guardado, jefe: \"$title\" en $inMinutes minutos."
        } else {
            "Tarea guardada, jefe: \"$title\"."
        }
        repository.appendAudit(actor, "add_task", "in_minutes=$inMinutes", modelUsed, "ROOM_DB", "OK", title.take(80))
        return ToolExecutionResult.Completed(
            summary,
            JSONObject().put("id", id).put("title", title).put("due_at", dueAt).put("scheduled", scheduled).toString(),
            "ROOM_DB"
        )
    }

    suspend fun handleListTasks(actor: String, modelUsed: String): ToolExecutionResult {
        val tasks = repository.getAllTasks().filter { !it.done }.take(15)
        val arr = JSONArray()
        tasks.forEach {
            arr.put(JSONObject().put("id", it.id).put("title", it.title).put("due_at", it.dueAtMillis))
        }
        val summary = if (tasks.isEmpty()) "No tienes tareas pendientes, jefe." else "Tienes ${tasks.size} tareas pendientes."
        repository.appendAudit(actor, "list_tasks", "{}", modelUsed, "ROOM_DB", "OK", "${tasks.size} pendientes")
        return ToolExecutionResult.Completed(summary, JSONObject().put("tasks", arr).toString(), "ROOM_DB")
    }

    suspend fun handleAddNote(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val content = args.optString("content").trim()
        if (content.isBlank()) return ToolExecutionResult.Denied("La nota está vacía.")
        val title = args.optString("title").trim().ifBlank { content.take(32) }
        val tag = args.optString("tag", "general")
        val id = repository.addNote(title, content, tag)
        repository.appendAudit(actor, "add_note", "tag=$tag", modelUsed, "ROOM_DB", "OK", title)
        return ToolExecutionResult.Completed(
            "Nota guardada, jefe: \"$title\".",
            JSONObject().put("id", id).put("title", title).toString(),
            "ROOM_DB"
        )
    }

    suspend fun handleSearchMemory(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val query = args.optString("query").trim()
        if (query.isBlank()) return ToolExecutionResult.Denied("Falta término de búsqueda.")
        val facts = repository.searchFacts(query).take(8)
        val notes = repository.searchNotes(query).take(6)
        val episodes = repository.searchEpisodes(query).take(6)
        val payload = JSONObject()
            .put("facts", JSONArray().apply { facts.forEach { put(JSONObject().put("key", it.key).put("value", it.value)) } })
            .put("notes", JSONArray().apply { notes.forEach { put(JSONObject().put("title", it.title).put("content", it.content.take(180))) } })
            .put("episodes", JSONArray().apply { episodes.forEach { put(JSONObject().put("user", it.userInput.take(100)).put("assistant", it.assistantOutput.take(180))) } })
            .toString()
        val total = facts.size + notes.size + episodes.size
        repository.appendAudit(actor, "search_memory", "q=$query", modelUsed, "ROOM_DB", "OK", "$total coincidencias")
        return ToolExecutionResult.Completed("$total coincidencias en memoria local.", payload, "ROOM_DB")
    }

    suspend fun handleCalendar(actor: String, modelUsed: String): ToolExecutionResult {
        val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.forLanguageTag("es-419"))
        return CalendarContactsEngine.getUpcomingEvents(context).fold(
            onSuccess = { events ->
                val arr = JSONArray()
                events.forEach {
                    arr.put(JSONObject().put("title", it.title).put("start", fmt.format(Date(it.beginMillis))).put("location", it.location))
                }
                val summary = if (events.isEmpty()) "No hay eventos próximos en tu calendario." else "${events.size} eventos próximos encontrados."
                repository.appendAudit(actor, "get_calendar_events", "{}", modelUsed, "CALENDAR_API", "OK", "${events.size} eventos")
                ToolExecutionResult.Completed(summary, JSONObject().put("events", arr).toString(), "CALENDAR_API")
            },
            onFailure = { ToolExecutionResult.Denied(it.message ?: "No se pudo leer el calendario.") }
        )
    }

    suspend fun handleSearchContacts(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val q = args.optString("query").trim()
        return CalendarContactsEngine.searchContacts(context, q).fold(
            onSuccess = { contacts ->
                val arr = JSONArray()
                contacts.forEach { arr.put(JSONObject().put("name", it.name).put("phone", it.phone)) }
                repository.appendAudit(actor, "search_contacts", "q=$q", modelUsed, "CONTACTS_API", "OK", "${contacts.size} contactos")
                ToolExecutionResult.Completed("${contacts.size} contactos encontrados.", JSONObject().put("contacts", arr).toString(), "CONTACTS_API")
            },
            onFailure = { ToolExecutionResult.Denied(it.message ?: "No se pudo leer contactos.") }
        )
    }

    suspend fun handleOpenDialer(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val phone = args.optString("phone").trim()
        return CalendarContactsEngine.openDialer(context, phone).fold(
            onSuccess = { msg ->
                repository.appendAudit(actor, "open_dialer", "len=${phone.length}", modelUsed, "INTENT", "OK", msg)
                ToolExecutionResult.Completed(msg, JSONObject().put("phone", phone).toString(), "INTENT")
            },
            onFailure = { ToolExecutionResult.Denied(it.message ?: "Error al abrir marcador.") }
        )
    }

    suspend fun handleOpenSms(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val phone = args.optString("phone").trim()
        val message = args.optString("message").trim()
        return CalendarContactsEngine.openSmsComposer(context, phone, message).fold(
            onSuccess = { msg ->
                repository.appendAudit(actor, "open_sms", "len=${phone.length}", modelUsed, "INTENT", "OK", msg)
                ToolExecutionResult.Completed(msg, JSONObject().put("phone", phone).toString(), "INTENT")
            },
            onFailure = { ToolExecutionResult.Denied(it.message ?: "Error al abrir SMS.") }
        )
    }

    suspend fun handleMediaControl(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val action = args.optString("action", "play_pause").trim().lowercase()
        val key = when (action) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        return media.sendMediaKey(key).fold(
            onSuccess = { msg ->
                repository.appendAudit(actor, "media_control", "action=$action", modelUsed, "MEDIA_KEY", "OK", msg)
                ToolExecutionResult.Completed(msg, JSONObject().put("action", action).toString(), "MEDIA_KEY")
            },
            onFailure = { ToolExecutionResult.Denied(it.message ?: "Error en control multimedia.") }
        )
    }

    suspend fun handleReadNotifications(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        if (!CapitainNotificationService.isListenerEnabled(context)) {
            return ToolExecutionResult.Denied("Acceso a notificaciones desactivado. Actívalo en Ajustes del sistema dentro de C.A.P.I.T.A.I.N.")
        }
        val limit = args.optInt("limit", 8).coerceIn(1, 15)
        val items = repository.getRecentNotifications(limit)
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("app", it.appLabel)
                    .put("title", it.title)
                    .put("text", it.text)
                    .put("key", it.notificationKey)
                    .put("can_reply", it.canReply)
            )
        }
        val summary = if (items.isEmpty()) {
            "Sin notificaciones recientes no sensibles, jefe."
        } else {
            val top = items.take(3).joinToString(". ") { "${it.appLabel}: ${it.title}, ${it.text.take(60)}" }
            "${items.size} notificaciones recientes. $top"
        }
        repository.appendAudit(actor, "read_recent_notifications", "limit=$limit", modelUsed, "NOTIF_LISTENER", "OK", "${items.size} leídas")
        return ToolExecutionResult.Completed(summary, JSONObject().put("notifications", arr).toString(), "NOTIF_LISTENER")
    }

    suspend fun handleReplyNotification(
        args: JSONObject,
        actor: String,
        modelUsed: String,
        confirmed: Boolean
    ): ToolExecutionResult {
        val key = args.optString("key").trim()
        val message = args.optString("message").trim()
        if (key.isBlank() || message.isBlank()) return ToolExecutionResult.Denied("Falta clave de notificación o mensaje.")
        if (!confirmed) {
            return ToolExecutionResult.NeedsConfirmation(
                PendingConfirmation(
                    id = "reply_${System.currentTimeMillis()}",
                    toolName = "reply_notification",
                    argsJson = args.toString(),
                    title = "Responder notificación",
                    description = "Enviar respuesta: \"$message\"",
                    risk = RiskLevel.MEDIUM,
                    requiresBiometric = false
                )
            )
        }
        return CapitainNotificationService.sendReply(context, key, message).fold(
            onSuccess = { msg ->
                repository.appendAudit(actor, "reply_notification", "len=${message.length}", modelUsed, "REMOTE_INPUT", "OK", msg)
                ToolExecutionResult.Completed(msg, JSONObject().put("result", msg).toString(), "REMOTE_INPUT")
            },
            onFailure = { ToolExecutionResult.Denied(it.message ?: "Error al responder notificación.") }
        )
    }

    suspend fun handleReadClipboard(actor: String, modelUsed: String): ToolExecutionResult {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.take(500).orEmpty()
        repository.appendAudit(actor, "read_clipboard", "{}", modelUsed, "CLIPBOARD", "OK", "${text.length} chars")
        return ToolExecutionResult.Completed(
            if (text.isBlank()) "El portapapeles está vacío." else "Portapapeles leído.",
            JSONObject().put("text", text).toString(),
            "CLIPBOARD"
        )
    }

    suspend fun handleWriteClipboard(args: JSONObject, actor: String, modelUsed: String): ToolExecutionResult {
        val text = args.optString("text")
        if (text.isBlank()) return ToolExecutionResult.Denied("Texto vacío.")
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("C.A.P.I.T.A.I.N.", text))
        repository.appendAudit(actor, "write_clipboard", "len=${text.length}", modelUsed, "CLIPBOARD", "OK", "Texto copiado")
        return ToolExecutionResult.Completed("Texto copiado al portapapeles, jefe.", JSONObject().put("copied", true).toString(), "CLIPBOARD")
    }
}
