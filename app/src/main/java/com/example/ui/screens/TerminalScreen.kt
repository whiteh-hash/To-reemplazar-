package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.shell.PlaybookSummary
import com.example.shell.ShellEnvironmentSnapshot
import com.example.shell.TerminalEntry
import com.example.shell.WorkspaceFileItem
import com.example.ui.theme.AmberAttention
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
import java.util.Locale

@Composable
fun TerminalScreen(
    entries: List<TerminalEntry>,
    env: ShellEnvironmentSnapshot?,
    workspaceFiles: List<WorkspaceFileItem>,
    workspaceDir: String,
    playbooks: List<PlaybookSummary>,
    previewFileTitle: String?,
    previewFileContent: String?,
    onRunCommand: (String) -> Unit,
    onClearTerminal: () -> Unit,
    onRefreshWorkspace: (String) -> Unit,
    onOpenWorkspaceFile: (String) -> Unit,
    onDismissFilePreview: () -> Unit,
    onCreateWorkspaceFile: (String, String) -> Unit,
    onDeleteWorkspaceFile: (String) -> Unit,
    onGenerateUbuntuScript: () -> Unit,
    onOpenTermux: () -> Unit,
    onRunPlaybook: (String) -> Unit,
    onCreatePlaybook: (String, String, String, String) -> Unit,
    modifier: Modifier = Modifier,
    commandHistory: List<String> = emptyList(),
    onGetSuggestions: (String) -> List<String> = { emptyList() },
    onMountStorage: (Uri) -> Unit = {},
    onUnmountStorage: () -> Unit = {}
) {
    var activeTab by remember { mutableIntStateOf(0) }
    var commandDraft by remember { mutableStateOf("") }
    var historyIndex by remember { mutableIntStateOf(-1) }
    var savedDraft by remember { mutableStateOf("") }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showNewPlaybookDialog by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    val storagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) onMountStorage(uri)
    }

    val quickCommands = remember {
        listOf(
            "neofetch",
            "mount",
            "ubuntu",
            "ls -la",
            "apt list",
            "mkscript demo.sh echo hola; ls",
            "sh scripts/hello_pipeline.sh",
            "alias",
            "env",
            "tree",
            "sysinfo",
            "df -h",
            "ps",
            "help"
        )
    }

    val liveSuggestions = remember(commandDraft, env?.currentDir, commandHistory.size) {
        onGetSuggestions(commandDraft)
    }

    val promptPath = env?.currentDir ?: "~"

    LaunchedEffect(entries.size, activeTab) {
        if (activeTab == 0 && entries.isNotEmpty()) {
            listState.animateScrollToItem(entries.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            EnvironmentHeaderStrip(
                env = env,
                onRefresh = { onRefreshWorkspace(workspaceDir) },
                onClear = onClearTerminal,
                showClear = activeTab == 0
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Consola", "Workspace", "Playbooks").forEachIndexed { idx, label ->
                    FilterChip(
                        selected = activeTab == idx,
                        onClick = {
                            activeTab = idx
                            if (idx != 0) onRefreshWorkspace(workspaceDir)
                        },
                        label = { Text(label, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanDeepContainer,
                            selectedLabelColor = CyanPresence
                        ),
                        modifier = Modifier.testTag("terminal_tab_$idx")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            when (activeTab) {
                0 -> {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(quickCommands) { cmd ->
                            AssistChip(
                                onClick = { onRunCommand(cmd) },
                                label = {
                                    Text(
                                        text = cmd,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = ObsidianElevated,
                                    labelColor = TitaniumPrimary
                                ),
                                border = BorderStroke(1.dp, ObsidianOutline)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (entries.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ObsidianSurface,
                                    border = BorderStroke(1.dp, ObsidianOutline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Outlined.Terminal, contentDescription = null, tint = CyanPresence, modifier = Modifier.size(20.dp))
                                            Text(
                                                "Ubuntu ${env?.ubuntuLayerVersion ?: "24.04 LTS"} · Shell avanzado",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = TitaniumPrimary
                                            )
                                        }
                                        Text(
                                            text = "Entorno offline compilado en el APK con tuberías (|), cadenas (&&, ||, ;), redirección (>, >>), variables (\$VAR/export), alias, cd/pwd, scripts sh, curl HTTPS, apt y utilidades GNU. Combínalo con Shizuku UID 2000 o usa 'ubuntu setup' para binarios ARM64 en Termux + PRoot.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TitaniumSecondary
                                        )
                                    }
                                }
                            }
                        } else {
                            items(entries, key = { it.id }) { entry ->
                                TerminalEntryCard(
                                    entry = entry,
                                    onCopy = { clipboard.setText(AnnotatedString(entry.output)) },
                                    onReplay = {
                                        commandDraft = entry.command
                                        historyIndex = -1
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    if (commandDraft.isNotBlank() && liveSuggestions.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp)
                                .testTag("terminal_autocomplete_strip")
                        ) {
                            items(liveSuggestions) { suggestion ->
                                AssistChip(
                                    onClick = {
                                        val trimmedStart = commandDraft.trimStart()
                                        commandDraft = if (!trimmedStart.contains(' ')) {
                                            suggestion
                                        } else {
                                            commandDraft.substringBeforeLast(' ') + " " + suggestion
                                        }
                                        historyIndex = -1
                                    },
                                    label = {
                                        Text(
                                            text = suggestion,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp
                                        )
                                    },
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = CyanDeepContainer,
                                        labelColor = CyanPresence
                                    ),
                                    border = BorderStroke(1.dp, CyanPresence.copy(alpha = 0.4f))
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "capitain@ubuntu:$promptPath$",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AmberAttention,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("terminal_prompt_label")
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    if (commandHistory.isEmpty()) return@IconButton
                                    if (historyIndex == -1) {
                                        savedDraft = commandDraft
                                        historyIndex = commandHistory.lastIndex
                                    } else if (historyIndex > 0) {
                                        historyIndex -= 1
                                    }
                                    commandDraft = commandHistory[historyIndex]
                                },
                                enabled = commandHistory.isNotEmpty(),
                                modifier = Modifier.testTag("terminal_history_up")
                            ) {
                                Icon(
                                    Icons.Outlined.KeyboardArrowUp,
                                    contentDescription = "Comando anterior",
                                    tint = if (commandHistory.isNotEmpty()) CyanPresence else TitaniumSecondary.copy(alpha = 0.35f)
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (historyIndex == -1) return@IconButton
                                    val nextIndex = historyIndex + 1
                                    if (nextIndex >= commandHistory.size) {
                                        historyIndex = -1
                                        commandDraft = savedDraft
                                    } else {
                                        historyIndex = nextIndex
                                        commandDraft = commandHistory[nextIndex]
                                    }
                                },
                                enabled = historyIndex != -1,
                                modifier = Modifier.testTag("terminal_history_down")
                            ) {
                                Icon(
                                    Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = "Siguiente comando",
                                    tint = if (historyIndex != -1) CyanPresence else TitaniumSecondary.copy(alpha = 0.35f)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = commandDraft,
                            onValueChange = {
                                commandDraft = it
                                historyIndex = -1
                            },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "neofetch, ls | grep sh, cat f > out...",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                color = TitaniumPrimary
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (commandDraft.isNotBlank()) {
                                        onRunCommand(commandDraft)
                                        commandDraft = ""
                                        historyIndex = -1
                                    }
                                }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyanPresence,
                                unfocusedBorderColor = ObsidianOutline,
                                focusedContainerColor = ObsidianSurface,
                                unfocusedContainerColor = ObsidianSurface
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("terminal_command_input")
                        )
                        Button(
                            onClick = {
                                if (commandDraft.isNotBlank()) {
                                    onRunCommand(commandDraft)
                                    commandDraft = ""
                                    historyIndex = -1
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPresence,
                                contentColor = ObsidianVoid
                            ),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("terminal_run_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Ejecutar comando", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                1 -> {
                    val browsingStorage = workspaceDir.startsWith("__storage__")
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            UbuntuStorageAndBridgeCard(
                                env = env,
                                onMountFolder = { storagePickerLauncher.launch(null) },
                                onUnmountFolder = onUnmountStorage,
                                onBrowseStorage = { onRefreshWorkspace("__storage__") },
                                onBrowseRoot = { onRefreshWorkspace("") },
                                browsingStorage = browsingStorage,
                                onGenerateScript = {
                                    onGenerateUbuntuScript()
                                    activeTab = 0
                                },
                                onOpenTermux = onOpenTermux
                            )
                        }
                        item {
                            val displayDir = when {
                                browsingStorage -> {
                                    val sub = workspaceDir.removePrefix("__storage__").trimStart('/')
                                    if (sub.isEmpty()) "/mnt/storage" else "/mnt/storage/$sub"
                                }
                                workspaceDir.isBlank() -> "/workspace"
                                else -> "/workspace/$workspaceDir"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = displayDir,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (browsingStorage) EmeraldNominal else CyanPresence,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row {
                                    val canGoUp = if (browsingStorage) {
                                        workspaceDir.removePrefix("__storage__").trimStart('/').isNotEmpty()
                                    } else {
                                        workspaceDir.isNotBlank()
                                    }
                                    if (canGoUp) {
                                        TextButton(onClick = {
                                            val parent = workspaceDir.substringBeforeLast('/', if (browsingStorage) "__storage__" else "")
                                            onRefreshWorkspace(parent)
                                        }) {
                                            Text("Subir")
                                        }
                                    }
                                    IconButton(onClick = { showNewFileDialog = true }) {
                                        Icon(Icons.Outlined.Add, contentDescription = "Nuevo archivo", tint = CyanPresence)
                                    }
                                }
                            }
                        }
                        if (workspaceFiles.isEmpty()) {
                            item {
                                Text(
                                    text = "Carpeta vacía.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TitaniumSecondary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        } else {
                            items(workspaceFiles, key = { it.relativePath }) { item ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ObsidianSurface,
                                    border = BorderStroke(1.dp, ObsidianOutline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (item.isDirectory) {
                                                onRefreshWorkspace(item.relativePath)
                                            } else {
                                                onOpenWorkspaceFile(item.relativePath)
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (item.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                                            contentDescription = null,
                                            tint = if (item.isDirectory) AmberAttention else CyanPresence,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, style = MaterialTheme.typography.bodyMedium, color = TitaniumPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = if (item.isDirectory) "Carpeta" else "${item.sizeBytes} bytes",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TitaniumSecondary
                                            )
                                        }
                                        IconButton(onClick = { onDeleteWorkspaceFile(item.relativePath) }) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar", tint = TitaniumSecondary, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Automatizaciones guardadas",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TitaniumPrimary
                                )
                                OutlinedButton(onClick = { showNewPlaybookDialog = true }) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Nuevo")
                                }
                            }
                        }
                        items(playbooks, key = { it.id }) { pb ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ObsidianSurface,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(pb.name, style = MaterialTheme.typography.titleSmall, color = TitaniumPrimary)
                                        Text(pb.description, style = MaterialTheme.typography.bodySmall, color = TitaniumSecondary)
                                        Text(
                                            text = "${pb.id} · ${pb.stepsCount} pasos",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = CyanPresence
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Button(
                                        onClick = {
                                            onRunPlaybook(pb.id)
                                            activeTab = 0
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = CyanPresence,
                                            contentColor = ObsidianVoid
                                        ),
                                        modifier = Modifier.testTag("run_playbook_${pb.id}")
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, contentDescription = "Ejecutar", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (previewFileTitle != null && previewFileContent != null) {
        AlertDialog(
            onDismissRequest = onDismissFilePreview,
            containerColor = ObsidianSurface,
            title = {
                Text(previewFileTitle, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleSmall, color = CyanPresence)
            },
            text = {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ObsidianVoid,
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = previewFileContent.take(3000),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = TitaniumPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(previewFileContent))
                    onDismissFilePreview()
                }) {
                    Text("Copiar")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissFilePreview) { Text("Cerrar") }
            }
        )
    }

    if (showNewFileDialog) {
        var pathDraft by remember { mutableStateOf("scripts/nota.txt") }
        var bodyDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            containerColor = ObsidianSurface,
            title = { Text("Crear archivo en workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pathDraft,
                        onValueChange = { pathDraft = it },
                        singleLine = true,
                        label = { Text("Ruta relativa") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bodyDraft,
                        onValueChange = { bodyDraft = it },
                        minLines = 3,
                        maxLines = 6,
                        label = { Text("Contenido") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (pathDraft.isNotBlank()) {
                            onCreateWorkspaceFile(pathDraft.trim(), bodyDraft)
                            showNewFileDialog = false
                        }
                    }
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showNewPlaybookDialog) {
        var idDraft by remember { mutableStateOf("mi_rutina") }
        var nameDraft by remember { mutableStateOf("Mi rutina") }
        var descDraft by remember { mutableStateOf("Secuencia automática de consola") }
        var cmdsDraft by remember { mutableStateOf("sysinfo\ndu") }
        AlertDialog(
            onDismissRequest = { showNewPlaybookDialog = false },
            containerColor = ObsidianSurface,
            title = { Text("Nuevo playbook") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = idDraft, onValueChange = { idDraft = it }, singleLine = true, label = { Text("ID (minúsculas)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = nameDraft, onValueChange = { nameDraft = it }, singleLine = true, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = descDraft, onValueChange = { descDraft = it }, singleLine = true, label = { Text("Descripción") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = cmdsDraft, onValueChange = { cmdsDraft = it }, minLines = 3, label = { Text("Comandos (1 por línea)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreatePlaybook(idDraft, nameDraft, descDraft, cmdsDraft)
                        showNewPlaybookDialog = false
                    }
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showNewPlaybookDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun EnvironmentHeaderStrip(
    env: ShellEnvironmentSnapshot?,
    onRefresh: () -> Unit,
    onClear: () -> Unit,
    showClear: Boolean
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val ubuntuVersion = env?.ubuntuLayerVersion ?: "24.04 LTS"
                val currentDir = env?.currentDir ?: "~"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "UBUNTU $ubuntuVersion",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = AmberAttention
                    )
                    val statusLabel = when {
                        env?.mountedStorageReady == true -> "STORAGE MONTADO"
                        env?.shizukuConnected == true -> "ANDROID UID ${env.shizukuUid}"
                        else -> "FUENTE ÚNICA"
                    }
                    val statusColor = when {
                        env?.mountedStorageReady == true -> EmeraldNominal
                        env?.shizukuConnected == true -> CyanPresence
                        else -> TitaniumSecondary
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor
                    )
                }
                Text(
                    text = "capitain@ubuntu:$currentDir" + if (env != null && env.aliasesCount > 0) " · ${env.aliasesCount} alias" else "",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = CyanPresence,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (env != null) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "%s · RAM %d/%d MB · %.1f GB libres",
                            env.architecture,
                            env.ramAvailableMb,
                            env.ramTotalMb,
                            env.diskFreeGb
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = TitaniumSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Actualizar entorno", tint = TitaniumSecondary, modifier = Modifier.size(18.dp))
            }
            if (showClear) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = "Limpiar consola", tint = TitaniumSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun TerminalEntryCard(
    entry: TerminalEntry,
    onCopy: () -> Unit,
    onReplay: () -> Unit
) {
    val badgeColor = when {
        entry.isError -> CrimsonRisk
        entry.source.contains("STORAGE") -> EmeraldNominal
        entry.source.contains("ANDROID") -> AmberAttention
        entry.source.contains("POLICY") -> CrimsonRisk
        else -> CyanPresence
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianVoid,
        border = BorderStroke(1.dp, if (entry.isError) CrimsonRisk.copy(alpha = 0.55f) else ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$ ${entry.command}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TitaniumPrimary,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onReplay() },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${entry.source} · ${entry.durationMs}ms",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = badgeColor
                )
                IconButton(onClick = onCopy) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar salida", tint = TitaniumSecondary, modifier = Modifier.size(16.dp))
                }
            }
            Text(
                text = entry.output,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = if (entry.isError) CrimsonRisk.copy(alpha = 0.9f) else TitaniumSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ObsidianSurface.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .padding(8.dp)
            )
        }
    }
}

@Composable
private fun UbuntuStorageAndBridgeCard(
    env: ShellEnvironmentSnapshot?,
    onMountFolder: () -> Unit,
    onUnmountFolder: () -> Unit,
    onBrowseStorage: () -> Unit,
    onBrowseRoot: () -> Unit,
    browsingStorage: Boolean,
    onGenerateScript: () -> Unit,
    onOpenTermux: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianElevated,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "UBUNTU ${env?.ubuntuLayerVersion ?: "24.04 LTS"} · ALMACENAMIENTO Y ENTORNO",
                style = MaterialTheme.typography.labelLarge,
                color = AmberAttention
            )
            Text(
                text = if (env?.mountedStorageReady == true) {
                    "Almacenamiento montado en /mnt/storage (${env.mountedStorageName}). Los comandos ls, find, grep, sed -i, write, mkscript y sh funcionan directamente sobre esa carpeta."
                } else {
                    "Monta cualquier carpeta real de tu dispositivo en /mnt/storage mediante el selector oficial de Android (sin permisos invasivos) para buscar, editar y ejecutar scripts desde Ubuntu."
                },
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumSecondary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onMountFolder,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldNominal, contentColor = ObsidianVoid),
                    modifier = Modifier.testTag("ubuntu_mount_storage_button")
                ) {
                    Text(if (env?.mountedStorageReady == true) "Cambiar carpeta" else "Montar carpeta")
                }
                if (env?.mountedStorageReady == true) {
                    OutlinedButton(
                        onClick = onUnmountFolder,
                        modifier = Modifier.testTag("ubuntu_unmount_storage_button")
                    ) {
                        Text("Desmontar")
                    }
                }
            }
            if (env?.mountedStorageReady == true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !browsingStorage,
                        onClick = onBrowseRoot,
                        label = { Text("/workspace") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanDeepContainer,
                            selectedLabelColor = CyanPresence
                        )
                    )
                    FilterChip(
                        selected = browsingStorage,
                        onClick = onBrowseStorage,
                        label = { Text("/mnt/storage") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldNominal.copy(alpha = 0.2f),
                            selectedLabelColor = EmeraldNominal
                        )
                    )
                }
            }
            Text(
                text = if (env?.termuxInstalled == true) {
                    "Termux ${env.termuxVersion} detectado. Para binarios ELF nativos ARM64 (python3, git, gcc) genera el script PRoot oficial."
                } else {
                    "Nota de compilación: esta capa Ubuntu está compilada en el APK. Por seguridad W^X de Android, los binarios nativos ARM64 (python3, git, gcc) requieren Termux + PRoot ('ubuntu setup')."
                },
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumSecondary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onGenerateScript,
                    modifier = Modifier.testTag("ubuntu_generate_script_button")
                ) {
                    Text("Script Termux PRoot")
                }
                if (env?.termuxInstalled == true) {
                    OutlinedButton(onClick = onOpenTermux) {
                        Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Abrir Termux")
                    }
                }
            }
        }
    }
}
