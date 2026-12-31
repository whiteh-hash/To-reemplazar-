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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Podcasts
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Reply
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.NotificationLogEntity
import com.example.data.RoutineEntity
import com.example.data.TaskEntity
import com.example.system.CalendarEventItem
import com.example.system.ContactMatch
import com.example.system.PodcastEpisode
import com.example.system.SensorSnapshot
import com.example.system.WeatherReport
import com.example.ui.theme.AmberAttention
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanPresence
import com.example.ui.theme.EmeraldNominal
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AgendaToolsScreen(
    weather: WeatherReport?,
    weatherLoading: Boolean,
    sensors: SensorSnapshot,
    tasks: List<TaskEntity>,
    routines: List<RoutineEntity>,
    notifications: List<NotificationLogEntity>,
    calendarEvents: List<CalendarEventItem>,
    contacts: List<ContactMatch>,
    podcasts: List<PodcastEpisode>,
    notificationListenerEnabled: Boolean,
    onStartSensors: () -> Unit,
    onStopSensors: () -> Unit,
    onRefreshWeather: () -> Unit,
    onToggleTorch: () -> Unit,
    onMediaAction: (String) -> Unit,
    onPickLocalAudio: () -> Unit,
    onPickVisionImage: () -> Unit,
    onAddTask: (String, Int) -> Unit,
    onToggleTaskDone: (Long, Boolean) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onRunRoutine: (RoutineEntity) -> Unit,
    onRequestCalendar: () -> Unit,
    onSearchContacts: (String) -> Unit,
    onDialContact: (String) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onReplyNotification: (String, String) -> Unit,
    onClearNotifications: () -> Unit,
    onLoadPodcastFeed: (String) -> Unit,
    onPlayPodcast: (PodcastEpisode) -> Unit,
    modifier: Modifier = Modifier,
    focusTimer: FocusTimerState = FocusTimerState(),
    onSelectFocusMode: (FocusMode) -> Unit = {},
    onToggleFocusTimer: () -> Unit = {},
    onResetFocusTimer: () -> Unit = {},
    onToggleStopwatch: () -> Unit = {},
    onResetStopwatch: () -> Unit = {},
    onLaunchInApp: (query: String, title: String, kind: String) -> Unit = { _, _, _ -> }
) {
    DisposableEffect(Unit) {
        onStartSensors()
        onDispose { onStopSensors() }
    }

    var taskTitle by remember { mutableStateOf("") }
    var taskMins by remember { mutableStateOf("15") }
    var contactQuery by remember { mutableStateOf("") }
    var rssUrl by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<NotificationLogEntity?>(null) }
    var replyDraft by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.forLanguageTag("es-419")) }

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
                FocusPomodoroCard(
                    state = focusTimer,
                    onSelectMode = onSelectFocusMode,
                    onToggleFocus = onToggleFocusTimer,
                    onResetFocus = onResetFocusTimer,
                    onToggleStopwatch = onToggleStopwatch,
                    onResetStopwatch = onResetStopwatch
                )
            }

            item {
                InAppLaunchpadCard(
                    onLaunchApp = onLaunchInApp
                )
            }

            item {
                SmartUtilityLabCard()
            }

            item {
                WeatherCard(
                    weather = weather,
                    loading = weatherLoading,
                    onRefresh = onRefreshWeather
                )
            }

            item {
                QuickHardwareCard(
                    torchOn = sensors.torchOn,
                    onToggleTorch = onToggleTorch,
                    onMediaAction = onMediaAction,
                    onPickLocalAudio = onPickLocalAudio,
                    onPickVisionImage = onPickVisionImage
                )
            }

            item {
                SensorsCard(sensors = sensors)
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.Alarm, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(20.dp))
                            Text("TAREAS Y RECORDATORIOS", style = MaterialTheme.typography.labelLarge, color = CyanPresence)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = taskTitle,
                                onValueChange = { taskTitle = it },
                                placeholder = { Text("Nueva tarea") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("agenda_task_input")
                            )
                            OutlinedTextField(
                                value = taskMins,
                                onValueChange = { taskMins = it.filter { c -> c.isDigit() }.take(4) },
                                label = { Text("Min") },
                                singleLine = true,
                                modifier = Modifier.width(72.dp)
                            )
                            IconButton(
                                onClick = {
                                    if (taskTitle.isNotBlank()) {
                                        onAddTask(taskTitle, taskMins.toIntOrNull() ?: 0)
                                        taskTitle = ""
                                    }
                                },
                                modifier = Modifier.testTag("agenda_task_add_button")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "Agregar tarea", tint = CyanPresence)
                            }
                        }
                        if (tasks.isEmpty()) {
                            Text("Sin tareas pendientes.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            tasks.take(12).forEach { task ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { onToggleTaskDone(task.id, !task.done) }) {
                                        Icon(
                                            imageVector = if (task.done) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                            contentDescription = "Marcar tarea",
                                            tint = if (task.done) EmeraldNominal else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = task.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (task.dueAtMillis > 0L) {
                                            Text(
                                                text = fmt.format(Date(task.dueAtMillis)),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = CyanPresence
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteTask(task.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar", tint = CrimsonRisk)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("RUTINAS AUTOMÁTICAS", style = MaterialTheme.typography.labelLarge, color = CyanPresence)
                        routines.forEach { routine ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianElevated,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(routine.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
                                        Text(routine.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Button(
                                        onClick = { onRunRoutine(routine) },
                                        colors = ButtonDefaults.buttonColors(containerColor = CyanPresence, contentColor = ObsidianVoid),
                                        modifier = Modifier.testTag("run_routine_${routine.id}")
                                    ) {
                                        Text("Ejecutar")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.CalendarToday, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(18.dp))
                                Text("CALENDARIO", style = MaterialTheme.typography.labelLarge, color = CyanPresence)
                            }
                            TextButton(onClick = onRequestCalendar) { Text("Leer eventos", color = CyanPresence) }
                        }
                        if (calendarEvents.isEmpty()) {
                            Text("Pulsa Leer eventos para consultar tu agenda local.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            calendarEvents.take(6).forEach { ev ->
                                Text(
                                    text = "${fmt.format(Date(ev.beginMillis))} · ${ev.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.Contacts, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(18.dp))
                            Text("CONTACTOS RÁPIDOS", style = MaterialTheme.typography.labelLarge, color = CyanPresence)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = contactQuery,
                                onValueChange = { contactQuery = it },
                                placeholder = { Text("Buscar contacto") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = { onSearchContacts(contactQuery) }) { Text("Buscar") }
                        }
                        contacts.take(6).forEach { c ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(c.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                                    Text(c.phone, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onDialContact(c.phone) }) {
                                    Icon(Icons.Outlined.Phone, contentDescription = "Abrir marcador", tint = CyanPresence)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Notifications, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(18.dp))
                                Text("NOTIFICACIONES", style = MaterialTheme.typography.labelLarge, color = CyanPresence)
                            }
                            Row {
                                if (!notificationListenerEnabled) {
                                    TextButton(onClick = onOpenNotificationSettings) { Text("Activar", color = AmberAttention) }
                                } else {
                                    TextButton(onClick = onClearNotifications) { Text("Limpiar", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                            }
                        }
                        if (!notificationListenerEnabled) {
                            Text(
                                "Activa el acceso a notificaciones para que C.A.P.I.T.A.I.N. las lea y responda (bancos y códigos OTP siempre se ignoran).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (notifications.isEmpty()) {
                            Text("Sin notificaciones recientes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            notifications.take(8).forEach { n ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = ObsidianElevated,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${n.appLabel} · ${n.title}", style = MaterialTheme.typography.labelMedium, color = CyanPresence, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(n.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                        if (n.canReply) {
                                            IconButton(onClick = { replyTarget = n; replyDraft = "" }) {
                                                Icon(Icons.Outlined.Reply, contentDescription = "Responder", tint = CyanPresence)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.Podcasts, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(18.dp))
                            Text("PODCASTS RSS", style = MaterialTheme.typography.labelLarge, color = CyanPresence)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = rssUrl,
                                onValueChange = { rssUrl = it },
                                placeholder = { Text("https://feed-rss.xml") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = { if (rssUrl.isNotBlank()) onLoadPodcastFeed(rssUrl) }) { Text("Cargar") }
                        }
                        podcasts.forEach { ep ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ep.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(ep.showTitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onPlayPodcast(ep) }) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Reproducir episodio", tint = CyanPresence)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    replyTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { replyTarget = null },
            containerColor = ObsidianSurface,
            title = { Text("Responder a ${target.title}") },
            text = {
                OutlinedTextField(
                    value = replyDraft,
                    onValueChange = { replyDraft = it },
                    placeholder = { Text("Escribe tu respuesta") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (replyDraft.isNotBlank()) {
                            onReplyNotification(target.notificationKey, replyDraft)
                        }
                        replyTarget = null
                    }
                ) { Text("Enviar") }
            },
            dismissButton = {
                TextButton(onClick = { replyTarget = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun WeatherCard(
    weather: WeatherReport?,
    loading: Boolean,
    onRefresh: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, CyanPresence.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Cloud, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(18.dp))
                    Text("CLIMA EN VIVO", style = MaterialTheme.typography.labelSmall, color = CyanPresence)
                }
                Spacer(modifier = Modifier.height(4.dp))
                if (weather == null) {
                    Text(
                        text = if (loading) "Consultando Open-Meteo..." else "Pulsa actualizar para obtener clima real.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = String.format(Locale.forLanguageTag("es-419"), "%.1f °C · %s", weather.tempC, weather.condition),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${weather.place} · Hum ${weather.humidityPct}% · Viento ${weather.windKmh.toInt()} km/h",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onRefresh, modifier = Modifier.testTag("weather_refresh_button")) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Actualizar clima", tint = CyanPresence)
            }
        }
    }
}

@Composable
private fun QuickHardwareCard(
    torchOn: Boolean,
    onToggleTorch: () -> Unit,
    onMediaAction: (String) -> Unit,
    onPickLocalAudio: () -> Unit,
    onPickVisionImage: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("CONTROLES RÁPIDOS Y VISIÓN", style = MaterialTheme.typography.labelLarge, color = CyanPresence)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onToggleTorch,
                    border = BorderStroke(1.dp, if (torchOn) AmberAttention else ObsidianOutline),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(
                        imageVector = if (torchOn) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff,
                        contentDescription = null,
                        tint = if (torchOn) AmberAttention else CyanPresence,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (torchOn) "Apagar" else "Linterna", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onPickVisionImage,
                    border = BorderStroke(1.dp, CyanPresence.copy(alpha = 0.5f)),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.ImageSearch, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Analizar foto", maxLines = 1)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onMediaAction("previous") }) {
                    Icon(Icons.Outlined.SkipPrevious, contentDescription = "Anterior", tint = MaterialTheme.colorScheme.onBackground)
                }
                IconButton(onClick = { onMediaAction("play_pause") }) {
                    Icon(Icons.Outlined.Pause, contentDescription = "Play o pausa", tint = CyanPresence)
                }
                IconButton(onClick = { onMediaAction("next") }) {
                    Icon(Icons.Outlined.SkipNext, contentDescription = "Siguiente", tint = MaterialTheme.colorScheme.onBackground)
                }
                IconButton(onClick = { onMediaAction("stop") }) {
                    Icon(Icons.Outlined.Stop, contentDescription = "Detener", tint = CrimsonRisk)
                }
                IconButton(onClick = onPickLocalAudio) {
                    Icon(Icons.Outlined.AudioFile, contentDescription = "Audio local", tint = CyanPresence)
                }
            }
        }
    }
}

@Composable
private fun SensorsCard(sensors: SensorSnapshot) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Explore, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(18.dp))
                Text("SENSORES EN VIVO", style = MaterialTheme.typography.labelLarge, color = CyanPresence)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Brújula", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        if (sensors.hasCompass) "${sensors.azimuthDeg.toInt()}° ${sensors.cardinal}" else "No disponible",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column {
                    Text("Nivel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        String.format(Locale.US, "P %.0f° · R %.0f°", sensors.pitchDeg, sensors.rollDeg),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column {
                    Text("Pasos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        if (sensors.hasStepCounter) "${sensors.steps}" else "N/D",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    }
}
