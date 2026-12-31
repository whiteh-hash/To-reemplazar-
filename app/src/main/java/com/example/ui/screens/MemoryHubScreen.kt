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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BookmarkEntity
import com.example.data.EpisodeEntity
import com.example.data.FactEntity
import com.example.data.MediaQueueEntity
import com.example.data.NoteEntity
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanPresence
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface

@Composable
fun MemoryHubScreen(
    facts: List<FactEntity>,
    notes: List<NoteEntity>,
    bookmarks: List<BookmarkEntity>,
    mediaQueue: List<MediaQueueEntity>,
    episodes: List<EpisodeEntity>,
    exportedBackupPayload: String?,
    onAddFact: (String, String) -> Unit,
    onDeleteFact: (String) -> Unit,
    onAddNote: (String, String) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onOpenUrlInWindow: (String, String, String, Boolean) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onRemoveFromQueue: (Long) -> Unit,
    onDeleteEpisode: (Long) -> Unit,
    onExportEncryptedBackup: (String) -> Unit,
    onDismissBackupExport: () -> Unit,
    onImportEncryptedBackup: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var searchQuery by remember { mutableStateOf("") }
    var activeTab by remember { mutableIntStateOf(0) }
    var factKey by remember { mutableStateOf("") }
    var factValue by remember { mutableStateOf("") }
    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }
    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    var importPayload by remember { mutableStateOf("") }

    val q = searchQuery.trim().lowercase()
    val tabs = listOf("Hechos", "Notas", "Marcadores", "Cola Media", "Historial")

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.fillMaxSize().widthIn(max = 720.dp)) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = CyanPresence) },
                placeholder = { Text("Buscar en memoria, notas e historial") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("memory_search_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { passphrase = ""; showExportDialog = true },
                    border = BorderStroke(1.dp, CyanPresence.copy(alpha = 0.5f)),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanPresence)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Exportar cifrado", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { passphrase = ""; importPayload = ""; showImportDialog = true },
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Restaurar", maxLines = 1)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tabs.indices.toList()) { idx ->
                    FilterChip(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        label = { Text(tabs[idx]) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ObsidianSurface,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = factKey,
                                        onValueChange = { factKey = it },
                                        placeholder = { Text("Clave") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.4f)
                                    )
                                    OutlinedTextField(
                                        value = factValue,
                                        onValueChange = { factValue = it },
                                        placeholder = { Text("Valor") },
                                        singleLine = true,
                                        modifier = Modifier.weight(0.6f)
                                    )
                                    IconButton(onClick = {
                                        if (factKey.isNotBlank() && factValue.isNotBlank()) {
                                            onAddFact(factKey, factValue)
                                            factKey = ""
                                            factValue = ""
                                        }
                                    }) {
                                        Icon(Icons.Outlined.Add, contentDescription = "Guardar hecho", tint = CyanPresence)
                                    }
                                }
                            }
                        }
                        val filtered = facts.filter { q.isEmpty() || it.key.lowercase().contains(q) || it.value.lowercase().contains(q) }
                        items(filtered, key = { it.id }) { fact ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianElevated,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(fact.key.uppercase(), style = MaterialTheme.typography.labelSmall, color = CyanPresence)
                                        Text(fact.value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                                    }
                                    IconButton(onClick = { onDeleteFact(fact.key) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar hecho", tint = CrimsonRisk)
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ObsidianSurface,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = noteTitle,
                                        onValueChange = { noteTitle = it },
                                        placeholder = { Text("Título de la nota") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = noteBody,
                                        onValueChange = { noteBody = it },
                                        placeholder = { Text("Contenido") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(onClick = {
                                        if (noteBody.isNotBlank()) {
                                            onAddNote(noteTitle, noteBody)
                                            noteTitle = ""
                                            noteBody = ""
                                        }
                                    }) { Text("Guardar nota") }
                                }
                            }
                        }
                        val filtered = notes.filter { q.isEmpty() || it.title.lowercase().contains(q) || it.content.lowercase().contains(q) }
                        items(filtered, key = { it.id }) { note ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianElevated,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(note.title, style = MaterialTheme.typography.titleMedium, color = CyanPresence)
                                        Text(note.content, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                                    }
                                    IconButton(onClick = { onDeleteNote(note.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar nota", tint = CrimsonRisk)
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        val filtered = bookmarks.filter { q.isEmpty() || it.title.lowercase().contains(q) || it.url.lowercase().contains(q) }
                        items(filtered, key = { it.id }) { bm ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianElevated,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(bm.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(bm.url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { onOpenUrlInWindow(bm.url, bm.title, bm.kind, bm.kind == "youtube") }) {
                                        Icon(Icons.Outlined.OpenInNew, contentDescription = "Abrir en ventana", tint = CyanPresence)
                                    }
                                    IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar marcador", tint = CrimsonRisk)
                                    }
                                }
                            }
                        }
                    }
                    3 -> {
                        val filtered = mediaQueue.filter { q.isEmpty() || it.title.lowercase().contains(q) }
                        items(filtered, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianElevated,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.PlayCircle, contentDescription = null, tint = CyanPresence)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(item.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    IconButton(onClick = { onOpenUrlInWindow(item.url, item.title, "youtube", true) }) {
                                        Icon(Icons.Outlined.OpenInNew, contentDescription = "Reproducir", tint = CyanPresence)
                                    }
                                    IconButton(onClick = { onRemoveFromQueue(item.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Quitar", tint = CrimsonRisk)
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val filtered = episodes.filter { q.isEmpty() || it.userInput.lowercase().contains(q) || it.assistantOutput.lowercase().contains(q) }
                        items(filtered, key = { it.id }) { ep ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianElevated,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ep.userInput, style = MaterialTheme.typography.labelLarge, color = CyanPresence, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(ep.assistantOutput, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { onDeleteEpisode(ep.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Borrar entrada", tint = CrimsonRisk)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            containerColor = ObsidianSurface,
            title = { Text("Exportar respaldo cifrado AES-256") },
            text = {
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Contraseña de cifrado (mín. 6 caracteres)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = passphrase.length >= 6,
                    onClick = {
                        onExportEncryptedBackup(passphrase)
                        showExportDialog = false
                    }
                ) { Text("Generar") }
            },
            dismissButton = { TextButton(onClick = { showExportDialog = false }) { Text("Cancelar") } }
        )
    }

    if (exportedBackupPayload != null) {
        AlertDialog(
            onDismissRequest = onDismissBackupExport,
            containerColor = ObsidianSurface,
            title = { Text("Respaldo cifrado listo") },
            text = {
                Text(
                    text = exportedBackupPayload.take(260) + "...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(onClick = {
                    clipboard.setText(AnnotatedString(exportedBackupPayload))
                    onDismissBackupExport()
                }) { Text("Copiar y cerrar") }
            },
            dismissButton = { TextButton(onClick = onDismissBackupExport) { Text("Cerrar") } }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = ObsidianSurface,
            title = { Text("Restaurar respaldo cifrado") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = importPayload,
                        onValueChange = { importPayload = it },
                        label = { Text("Cadena CAPITAIN_ENC_V1:...") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Contraseña") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = importPayload.isNotBlank() && passphrase.length >= 6,
                    onClick = {
                        onImportEncryptedBackup(importPayload, passphrase)
                        showImportDialog = false
                    }
                ) { Text("Restaurar") }
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text("Cancelar") } }
        )
    }
}
