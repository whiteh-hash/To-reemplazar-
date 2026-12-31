package com.example.shell

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import android.util.Base64
import com.example.shizuku.ShizukuGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class WorkspaceShellEngine(
    private val context: Context,
    private val shizuku: ShizukuGateway
) {
    val rootDir: File = File(context.filesDir, "workspace").apply { mkdirs() }
    private val scriptsDir: File = File(rootDir, "scripts").apply { mkdirs() }
    private val playbooksDir: File = File(rootDir, "playbooks").apply { mkdirs() }
    private val reportsDir: File = File(rootDir, "reportes").apply { mkdirs() }
    private val historyFile: File = File(rootDir, ".shell_history")
    private val maxOutputChars = 8_000
    private val maxFileBytes = 512_000L
    private val maxHistoryLines = 100

    init {
        seedDefaultsIfNeeded()
    }

    private fun seedDefaultsIfNeeded() {
        val readme = File(rootDir, "README.txt")
        if (!readme.exists()) {
            readme.writeText(
                buildString {
                    appendLine("C.A.P.I.T.A.I.N. · Espacio de trabajo y consola segura")
                    appendLine("Directorios: scripts/, playbooks/, reportes/")
                    appendLine("Usa 'help' en la consola para ver comandos locales y consultas Shizuku UID 2000.")
                    appendLine("Usa 'ubuntu' para verificar compatibilidad e integración opcional con Termux + PRoot.")
                }
            )
        }
        val auditPb = File(playbooksDir, "auditoria_sistema.json")
        if (!auditPb.exists()) {
            val json = JSONObject()
                .put("id", "auditoria_sistema")
                .put("name", "Auditoría de sistema")
                .put("description", "Recopila kernel, memoria, disco, estado Ubuntu/Termux y guarda un reporte local.")
                .put(
                    "steps",
                    JSONArray()
                        .put(JSONObject().put("kind", "shell").put("command", "sysinfo"))
                        .put(JSONObject().put("kind", "shell").put("command", "ubuntu"))
                        .put(JSONObject().put("kind", "tool").put("command", "device_status").put("args_json", "{}"))
                )
            auditPb.writeText(json.toString(2))
        }
        val cleanupPb = File(playbooksDir, "estado_workspace.json")
        if (!cleanupPb.exists()) {
            val json = JSONObject()
                .put("id", "estado_workspace")
                .put("name", "Mapa del workspace")
                .put("description", "Muestra el árbol de archivos, espacio utilizado y playbooks disponibles.")
                .put(
                    "steps",
                    JSONArray()
                        .put(JSONObject().put("kind", "shell").put("command", "tree"))
                        .put(JSONObject().put("kind", "shell").put("command", "du"))
                        .put(JSONObject().put("kind", "shell").put("command", "playbooks"))
                )
            cleanupPb.writeText(json.toString(2))
        }
        val morningPb = File(playbooksDir, "briefing_matutino.json")
        if (!morningPb.exists()) {
            val json = JSONObject()
                .put("id", "briefing_matutino")
                .put("name", "Briefing rápido")
                .put("description", "Consulta clima actual, tareas pendientes y estado del dispositivo.")
                .put(
                    "steps",
                    JSONArray()
                        .put(JSONObject().put("kind", "tool").put("command", "get_weather").put("args_json", "{}"))
                        .put(JSONObject().put("kind", "tool").put("command", "list_tasks").put("args_json", "{}"))
                        .put(JSONObject().put("kind", "tool").put("command", "device_status").put("args_json", "{}"))
                )
            morningPb.writeText(json.toString(2))
        }
    }

    suspend fun getEnvironmentSnapshot(): ShellEnvironmentSnapshot = withContext(Dispatchers.IO) {
        val am = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val stat = StatFs(context.filesDir.absolutePath)
        val diskFreeGb = stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val diskTotalGb = stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val shizukuSnap = shizuku.snapshot.value
        val (termuxInstalled, termuxVer) = checkTermux()
        val files = rootDir.walkTopDown().filter { it.isFile && it != historyFile }.toList()
        val totalBytes = files.sumOf { it.length() }
        val bridgeScript = File(scriptsDir, "setup_ubuntu_termux.sh")
        ShellEnvironmentSnapshot(
            kernelRelease = System.getProperty("os.version") ?: "desconocido",
            architecture = Build.SUPPORTED_ABIS.firstOrNull() ?: "desconocida",
            cpuCores = Runtime.getRuntime().availableProcessors(),
            ramAvailableMb = memInfo.availMem / (1024L * 1024L),
            ramTotalMb = memInfo.totalMem / (1024L * 1024L),
            diskFreeGb = diskFreeGb,
            diskTotalGb = diskTotalGb,
            workspacePath = "files/workspace",
            workspaceFilesCount = files.size,
            workspaceBytes = totalBytes,
            shizukuConnected = shizukuSnap.isConnected,
            shizukuUid = shizukuSnap.uid,
            termuxInstalled = termuxInstalled,
            termuxVersion = termuxVer,
            ubuntuBridgeScriptReady = bridgeScript.exists()
        )
    }

    suspend fun executeCommand(
        rawCommand: String,
        allowShizuku: Boolean = true,
        recordHistory: Boolean = true
    ): TerminalEntry = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) {
            return@withContext TerminalEntry(
                id = startedAt,
                command = "",
                output = "Escribe 'help' para listar comandos disponibles.",
                source = "LOCAL",
                isError = false,
                durationMs = 0L
            )
        }
        if (recordHistory && !trimmed.equals("clear", ignoreCase = true)) {
            appendHistory(trimmed)
        }
        val tokens = ShellPolicyGuard.tokenize(trimmed)
        val cmd = tokens.firstOrNull()?.lowercase().orEmpty()
        val args = if (tokens.size > 1) tokens.drop(1) else emptyList()

        val result = when {
            cmd in setOf("ls", "cat") && args.firstOrNull()?.startsWith("/") == true &&
                (args.first().startsWith("/proc") || args.first().startsWith("/system") ||
                    args.first().startsWith("/sdcard") || args.first().startsWith("/storage")) -> {
                executeShizukuRead(trimmed, allowShizuku)
            }
            ShellPolicyGuard.isBuiltin(cmd) -> executeBuiltin(cmd, args, trimmed)
            else -> executeShizukuRead(trimmed, allowShizuku)
        }
        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        TerminalEntry(
            id = System.nanoTime(),
            command = trimmed,
            output = truncate(result.first),
            source = result.second,
            isError = result.third,
            durationMs = elapsed
        )
    }

    private suspend fun executeShizukuRead(
        rawCommand: String,
        allowShizuku: Boolean
    ): Triple<String, String, Boolean> {
        val decision = ShellPolicyGuard.classifyForShizuku(rawCommand)
        if (decision.tier == ShellCommandTier.BLOCKED) {
            return Triple(decision.reason, "POLICY", true)
        }
        if (!allowShizuku) {
            return Triple(
                "Comando del sistema bloqueado: falta consentimiento de Diagnóstico y captura en Privilegios.",
                "POLICY",
                true
            )
        }
        val snap = shizuku.refreshState()
        if (!snap.isConnected) {
            return Triple(
                "Shizuku no está conectado (${snap.detail}). Los comandos de workspace local (help, ls, calc, json, csv, ubuntu, playbooks) sí están disponibles.",
                "SHIZUKU",
                true
            )
        }
        val outcome = shizuku.execArgv(decision.argv.toTypedArray())
        return outcome.fold(
            onSuccess = { out -> Triple(out.ifBlank { "OK" }, "SHIZUKU · UID ${snap.uid}", false) },
            onFailure = { err -> Triple(err.message ?: "Error al ejecutar comando.", "SHIZUKU", true) }
        )
    }

    private suspend fun executeBuiltin(
        cmd: String,
        args: List<String>,
        raw: String
    ): Triple<String, String, Boolean> {
        return runCatching {
            when (cmd) {
                "help" -> Triple(buildHelpText(), "LOCAL", false)
                "pwd" -> Triple("/workspace (${rootDir.name})", "LOCAL", false)
                "whoami" -> {
                    val snap = shizuku.snapshot.value
                    val who = if (snap.isConnected) "capitain (shizuku uid=${snap.uid})" else "capitain (sandbox local)"
                    Triple(who, "LOCAL", false)
                }
                "id" -> {
                    val snap = shizuku.snapshot.value
                    val uid = android.os.Process.myUid()
                    val text = if (snap.isConnected) "app_uid=$uid shizuku_uid=${snap.uid}" else "app_uid=$uid shizuku=desconectado"
                    Triple(text, "LOCAL", false)
                }
                "uname" -> {
                    val env = getEnvironmentSnapshot()
                    Triple("Linux Android ${Build.VERSION.RELEASE} ${env.kernelRelease} ${env.architecture} (${env.cpuCores} cores)", "LOCAL", false)
                }
                "date" -> {
                    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.forLanguageTag("es-419"))
                    Triple(fmt.format(Date()), "LOCAL", false)
                }
                "echo" -> Triple(args.joinToString(" "), "LOCAL", false)
                "ls" -> Triple(listDirectory(args.firstOrNull().orEmpty()), "WORKSPACE", false)
                "tree" -> Triple(buildTree(args.firstOrNull().orEmpty()), "WORKSPACE", false)
                "cat" -> {
                    val path = args.firstOrNull() ?: return@runCatching Triple("Uso: cat <ruta>", "WORKSPACE", true)
                    val file = requireExistingFile(path) ?: return@runCatching Triple("Archivo no encontrado o fuera del workspace.", "WORKSPACE", true)
                    Triple(file.readText(), "WORKSPACE", false)
                }
                "head" -> {
                    val count = if (args.firstOrNull() == "-n") args.getOrNull(1)?.toIntOrNull() ?: 20 else 20
                    val path = if (args.firstOrNull() == "-n") args.getOrNull(2) else args.firstOrNull()
                    if (path == null) return@runCatching Triple("Uso: head [-n N] <archivo>", "WORKSPACE", true)
                    val file = requireExistingFile(path) ?: return@runCatching Triple("Archivo no encontrado.", "WORKSPACE", true)
                    Triple(file.readLines().take(count.coerceIn(1, 200)).joinToString("\n"), "WORKSPACE", false)
                }
                "tail" -> {
                    val count = if (args.firstOrNull() == "-n") args.getOrNull(1)?.toIntOrNull() ?: 20 else 20
                    val path = if (args.firstOrNull() == "-n") args.getOrNull(2) else args.firstOrNull()
                    if (path == null) return@runCatching Triple("Uso: tail [-n N] <archivo>", "WORKSPACE", true)
                    val file = requireExistingFile(path) ?: return@runCatching Triple("Archivo no encontrado.", "WORKSPACE", true)
                    Triple(file.readLines().takeLast(count.coerceIn(1, 200)).joinToString("\n"), "WORKSPACE", false)
                }
                "wc" -> {
                    val path = args.firstOrNull() ?: return@runCatching Triple("Uso: wc <archivo>", "WORKSPACE", true)
                    val file = requireExistingFile(path) ?: return@runCatching Triple("Archivo no encontrado.", "WORKSPACE", true)
                    val text = file.readText()
                    val lines = if (text.isEmpty()) 0 else text.lines().size
                    val words = if (text.isBlank()) 0 else text.trim().split(Regex("""\s+""")).size
                    Triple("$lines líneas · $words palabras · ${file.length()} bytes (${relativeOf(file)})", "WORKSPACE", false)
                }
                "write" -> {
                    val path = args.firstOrNull() ?: return@runCatching Triple("Uso: write <archivo> <contenido>", "WORKSPACE", true)
                    val content = raw.substringAfter(path).trimStart()
                    if (content.isEmpty()) return@runCatching Triple("Contenido vacío. Uso: write <archivo> <contenido>", "WORKSPACE", true)
                    val msg = writeFile(path, content, append = false).getOrElse { return@runCatching Triple(it.message ?: "Error", "WORKSPACE", true) }
                    Triple(msg, "WORKSPACE", false)
                }
                "append" -> {
                    val path = args.firstOrNull() ?: return@runCatching Triple("Uso: append <archivo> <texto>", "WORKSPACE", true)
                    val content = raw.substringAfter(path).trimStart()
                    val msg = writeFile(path, content + "\n", append = true).getOrElse { return@runCatching Triple(it.message ?: "Error", "WORKSPACE", true) }
                    Triple(msg, "WORKSPACE", false)
                }
                "mkdir" -> {
                    val path = args.firstOrNull() ?: return@runCatching Triple("Uso: mkdir <carpeta>", "WORKSPACE", true)
                    val target = ShellPolicyGuard.resolveConfinedPath(rootDir, path)
                        ?: return@runCatching Triple("Ruta fuera del workspace.", "POLICY", true)
                    target.mkdirs()
                    Triple("Carpeta lista: ${relativeOf(target)}", "WORKSPACE", false)
                }
                "cp" -> {
                    val srcPath = args.getOrNull(0)
                    val dstPath = args.getOrNull(1)
                    if (srcPath == null || dstPath == null) return@runCatching Triple("Uso: cp <origen> <destino>", "WORKSPACE", true)
                    val src = requireExistingFile(srcPath) ?: return@runCatching Triple("Origen no encontrado.", "WORKSPACE", true)
                    val dst = ShellPolicyGuard.resolveConfinedPath(rootDir, dstPath) ?: return@runCatching Triple("Destino inválido.", "POLICY", true)
                    dst.parentFile?.mkdirs()
                    src.copyTo(dst, overwrite = true)
                    Triple("Copiado a ${relativeOf(dst)} (${dst.length()} bytes).", "WORKSPACE", false)
                }
                "mv" -> {
                    val srcPath = args.getOrNull(0)
                    val dstPath = args.getOrNull(1)
                    if (srcPath == null || dstPath == null) return@runCatching Triple("Uso: mv <origen> <destino>", "WORKSPACE", true)
                    val src = ShellPolicyGuard.resolveConfinedPath(rootDir, srcPath) ?: return@runCatching Triple("Origen inválido.", "POLICY", true)
                    val dst = ShellPolicyGuard.resolveConfinedPath(rootDir, dstPath) ?: return@runCatching Triple("Destino inválido.", "POLICY", true)
                    if (!src.exists() || src == rootDir.canonicalFile) return@runCatching Triple("Origen no encontrado o protegido.", "WORKSPACE", true)
                    dst.parentFile?.mkdirs()
                    src.copyRecursively(dst, overwrite = true)
                    src.deleteRecursively()
                    Triple("Movido a ${relativeOf(dst)}.", "WORKSPACE", false)
                }
                "rm" -> {
                    val path = args.firstOrNull() ?: return@runCatching Triple("Uso: rm <archivo_o_carpeta>", "WORKSPACE", true)
                    val msg = deletePath(path).getOrElse { return@runCatching Triple(it.message ?: "Error", "WORKSPACE", true) }
                    Triple(msg, "WORKSPACE", false)
                }
                "find" -> {
                    val pattern = args.firstOrNull()?.lowercase().orEmpty()
                    val matches = rootDir.walkTopDown()
                        .filter { it != rootDir && it != historyFile && (pattern.isEmpty() || it.name.lowercase().contains(pattern)) }
                        .take(80)
                        .map { relativeOf(it) + if (it.isDirectory) "/" else "" }
                        .toList()
                    Triple(if (matches.isEmpty()) "Sin coincidencias." else matches.joinToString("\n"), "WORKSPACE", false)
                }
                "grep" -> {
                    val term = args.getOrNull(0) ?: return@runCatching Triple("Uso: grep <texto> [archivo]", "WORKSPACE", true)
                    val msg = searchFiles(term, args.getOrNull(1).orEmpty())
                    Triple(msg, "WORKSPACE", false)
                }
                "stat" -> {
                    val path = args.firstOrNull() ?: return@runCatching Triple("Uso: stat <ruta>", "WORKSPACE", true)
                    val target = ShellPolicyGuard.resolveConfinedPath(rootDir, path) ?: return@runCatching Triple("Ruta inválida.", "POLICY", true)
                    if (!target.exists()) return@runCatching Triple("No existe: $path", "WORKSPACE", true)
                    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
                    val type = if (target.isDirectory) "directorio" else "archivo"
                    Triple("Ruta: ${relativeOf(target)}\nTipo: $type\nTamaño: ${target.length()} bytes\nModificado: ${fmt.format(Date(target.lastModified()))}", "WORKSPACE", false)
                }
                "du" -> {
                    val files = rootDir.walkTopDown().filter { it.isFile && it != historyFile }.toList()
                    val total = files.sumOf { it.length() }
                    val biggest = files.sortedByDescending { it.length() }.take(6)
                        .joinToString("\n") { "  ${formatBytes(it.length()).padStart(9)}  ${relativeOf(it)}" }
                    Triple("Workspace: ${files.size} archivos · ${formatBytes(total)}\n$biggest", "WORKSPACE", false)
                }
                "sha256", "hash" -> {
                    val arg = args.joinToString(" ")
                    if (arg.isBlank()) return@runCatching Triple("Uso: hash <archivo_o_texto>", "LOCAL", true)
                    val maybeFile = ShellPolicyGuard.resolveConfinedPath(rootDir, arg)?.takeIf { it.isFile }
                    val bytes = maybeFile?.readBytes() ?: arg.toByteArray(Charsets.UTF_8)
                    val digest = sha256Hex(bytes)
                    val label = maybeFile?.let { "archivo ${relativeOf(it)}" } ?: "texto"
                    Triple("SHA-256 ($label):\n$digest", "LOCAL", false)
                }
                "base64" -> {
                    val mode = args.firstOrNull()?.lowercase()
                    val payload = args.drop(1).joinToString(" ")
                    when (mode) {
                        "enc" -> Triple(Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.NO_WRAP), "LOCAL", false)
                        "dec" -> Triple(String(Base64.decode(payload, Base64.DEFAULT), Charsets.UTF_8), "LOCAL", false)
                        else -> Triple("Uso: base64 enc|dec <texto>", "LOCAL", true)
                    }
                }
                "calc" -> {
                    val expr = args.joinToString(" ")
                    SafeMathEvaluator.evaluate(expr).fold(
                        onSuccess = { v ->
                            val formatted = if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(Locale.US, "%.6f", v).trimEnd('0').trimEnd('.')
                            Triple("$expr = $formatted", "LOCAL", false)
                        },
                        onFailure = { e -> Triple(e.message ?: "Error de cálculo.", "LOCAL", true) }
                    )
                }
                "json" -> {
                    val path = args.firstOrNull() ?: return@runCatching Triple("Uso: json <archivo.json> [ruta.clave]", "WORKSPACE", true)
                    val file = requireExistingFile(path) ?: return@runCatching Triple("Archivo no encontrado.", "WORKSPACE", true)
                    Triple(queryJson(file.readText(), args.getOrNull(1).orEmpty()), "WORKSPACE", false)
                }
                "csv" -> {
                    val path = args.firstOrNull() ?: return@runCatching Triple("Uso: csv <archivo.csv>", "WORKSPACE", true)
                    val file = requireExistingFile(path) ?: return@runCatching Triple("Archivo no encontrado.", "WORKSPACE", true)
                    Triple(summarizeCsv(file.readText()), "WORKSPACE", false)
                }
                "zip" -> {
                    val outPath = args.getOrNull(0)
                    val srcPath = args.getOrNull(1)
                    if (outPath == null || srcPath == null) return@runCatching Triple("Uso: zip <destino.zip> <origen>", "WORKSPACE", true)
                    Triple(zipPath(outPath, srcPath), "WORKSPACE", false)
                }
                "unzip" -> {
                    val zipPath = args.getOrNull(0) ?: return@runCatching Triple("Uso: unzip <archivo.zip> [destino]", "WORKSPACE", true)
                    val destPath = args.getOrNull(1).orEmpty()
                    Triple(unzipPath(zipPath, destPath), "WORKSPACE", false)
                }
                "sysinfo" -> Triple(buildSysInfoText(), "LOCAL", false)
                "env" -> Triple(buildEnvText(), "LOCAL", false)
                "ubuntu", "termux" -> {
                    if (args.firstOrNull()?.lowercase() == "setup") {
                        Triple(generateUbuntuBridgeScript(), "UBUNTU-BRIDGE", false)
                    } else {
                        Triple(buildUbuntuStatusReport(), "UBUNTU-BRIDGE", false)
                    }
                }
                "playbooks" -> {
                    val list = listPlaybooks()
                    if (list.isEmpty()) Triple("Sin playbooks guardados.", "PLAYBOOK", false)
                    else Triple(list.joinToString("\n") { "- ${it.id}: ${it.name} (${it.stepsCount} pasos) — ${it.description}" }, "PLAYBOOK", false)
                }
                "history" -> {
                    val hist = getHistory()
                    if (hist.isEmpty()) Triple("Historial vacío.", "LOCAL", false)
                    else Triple(hist.mapIndexed { idx, line -> "${idx + 1}. $line" }.joinToString("\n"), "LOCAL", false)
                }
                "clear" -> Triple("", "CLEAR", false)
                "run" -> Triple("Usa el botón Ejecutar en la pestaña Playbooks o pide por voz 'ejecuta playbook <id>'.", "PLAYBOOK", false)
                else -> Triple("Comando no reconocido. Escribe 'help'.", "LOCAL", true)
            }
        }.getOrElse { err ->
            Triple(err.message ?: "Error al ejecutar $cmd.", "LOCAL", true)
        }
    }

    fun writeFile(relativePath: String, content: String, append: Boolean = false): Result<String> = runCatching {
        val target = ShellPolicyGuard.resolveConfinedPath(rootDir, relativePath)
            ?: throw SecurityException("Ruta bloqueada: debe permanecer dentro de workspace/.")
        require(target != rootDir.canonicalFile) { "Especifica un nombre de archivo válido." }
        val bytes = content.toByteArray(Charsets.UTF_8)
        val currentSize = if (append && target.exists()) target.length() else 0L
        require(currentSize + bytes.size <= maxFileBytes) { "Límite de tamaño por archivo alcanzado (500 KB)." }
        target.parentFile?.mkdirs()
        if (append) target.appendText(content, Charsets.UTF_8) else target.writeText(content, Charsets.UTF_8)
        val verb = if (append) "Anexado en" else "Guardado"
        "$verb ${relativeOf(target)} (${target.length()} bytes)."
    }

    fun readFile(relativePath: String): Result<String> = runCatching {
        val target = requireExistingFile(relativePath)
            ?: throw IllegalArgumentException("Archivo no encontrado dentro del workspace: $relativePath")
        require(target.length() <= maxFileBytes) { "El archivo supera el límite de lectura (500 KB)." }
        target.readText(Charsets.UTF_8)
    }

    fun deletePath(relativePath: String): Result<String> = runCatching {
        val target = ShellPolicyGuard.resolveConfinedPath(rootDir, relativePath)
            ?: throw SecurityException("Ruta fuera del workspace.")
        require(target != rootDir.canonicalFile) { "No se puede borrar la raíz del workspace." }
        require(target.exists()) { "No existe: $relativePath" }
        val ok = target.deleteRecursively()
        if (ok) "Eliminado: ${relativeOf(target)}" else throw IllegalStateException("No se pudo eliminar $relativePath.")
    }

    fun listFiles(relativeDir: String = ""): List<WorkspaceFileItem> {
        val target = ShellPolicyGuard.resolveConfinedPath(rootDir, relativeDir) ?: return emptyList()
        if (!target.exists() || !target.isDirectory) return emptyList()
        return target.listFiles()
            ?.filter { it != historyFile }
            ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
            ?.map {
                WorkspaceFileItem(
                    relativePath = relativeOf(it),
                    name = it.name,
                    isDirectory = it.isDirectory,
                    sizeBytes = if (it.isDirectory) 0L else it.length(),
                    lastModified = it.lastModified()
                )
            }.orEmpty()
    }

    fun searchFiles(term: String, relativePath: String = ""): String {
        val q = term.trim()
        if (q.isEmpty()) return "Término de búsqueda vacío."
        val start = ShellPolicyGuard.resolveConfinedPath(rootDir, relativePath)
            ?: return "Ruta fuera del workspace."
        if (!start.exists()) return "Ruta no encontrada."
        val hits = mutableListOf<String>()
        val targets = if (start.isFile) listOf(start) else start.walkTopDown().filter { it.isFile && it != historyFile && it.length() <= maxFileBytes }.toList()
        for (file in targets) {
            if (hits.size >= 80) break
            runCatching {
                file.readLines().forEachIndexed { idx, line ->
                    if (hits.size < 80 && line.contains(q, ignoreCase = true)) {
                        hits.add("${relativeOf(file)}:${idx + 1}: ${line.trim().take(120)}")
                    }
                }
            }
        }
        return if (hits.isEmpty()) "Sin coincidencias para '$q'." else hits.joinToString("\n")
    }

    fun listPlaybooks(): List<PlaybookSummary> {
        return playbooksDir.listFiles { f -> f.isFile && f.extension.equals("json", true) }
            ?.sortedBy { it.name.lowercase() }
            ?.mapNotNull { file ->
                runCatching {
                    val obj = JSONObject(file.readText())
                    val steps = obj.optJSONArray("steps") ?: JSONArray()
                    PlaybookSummary(
                        id = obj.optString("id", file.nameWithoutExtension),
                        name = obj.optString("name", file.nameWithoutExtension),
                        description = obj.optString("description", "Automatización local"),
                        stepsCount = steps.length(),
                        filePath = relativeOf(file)
                    )
                }.getOrNull()
            }.orEmpty()
    }

    fun savePlaybook(
        rawId: String,
        name: String,
        description: String,
        steps: List<PlaybookStep>
    ): Result<PlaybookSummary> = runCatching {
        val safeId = rawId.trim().lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9_-]"""), "_")
            .trim('_')
            .take(40)
        require(safeId.isNotBlank()) { "ID de playbook inválido." }
        require(steps.isNotEmpty() && steps.size <= 12) { "Un playbook debe tener entre 1 y 12 pasos." }
        val stepsArr = JSONArray()
        steps.forEach { step ->
            stepsArr.put(
                JSONObject()
                    .put("kind", step.kind)
                    .put("command", step.command)
                    .put("args_json", step.argsJson)
            )
        }
        val obj = JSONObject()
            .put("id", safeId)
            .put("name", name.ifBlank { safeId })
            .put("description", description.ifBlank { "Rutina automatizada" })
            .put("steps", stepsArr)
        val file = File(playbooksDir, "$safeId.json")
        file.writeText(obj.toString(2), Charsets.UTF_8)
        PlaybookSummary(safeId, obj.getString("name"), obj.getString("description"), steps.size, relativeOf(file))
    }

    fun loadPlaybookSteps(idOrName: String): Pair<PlaybookSummary, List<PlaybookStep>>? {
        val needle = idOrName.trim().lowercase(Locale.ROOT)
        val files = playbooksDir.listFiles { f -> f.isFile && f.extension.equals("json", true) }.orEmpty()
        for (file in files) {
            val parsed = runCatching {
                val obj = JSONObject(file.readText())
                val id = obj.optString("id", file.nameWithoutExtension)
                val name = obj.optString("name", id)
                if (id.lowercase(Locale.ROOT) == needle || name.lowercase(Locale.ROOT).contains(needle)) {
                    val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                    val steps = buildList {
                        for (i in 0 until stepsArr.length()) {
                            val s = stepsArr.optJSONObject(i) ?: continue
                            add(
                                PlaybookStep(
                                    kind = s.optString("kind", "shell"),
                                    command = s.optString("command"),
                                    argsJson = s.optString("args_json", "{}")
                                )
                            )
                        }
                    }
                    PlaybookSummary(id, name, obj.optString("description"), steps.size, relativeOf(file)) to steps
                } else {
                    null
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    fun generateUbuntuBridgeScript(): String {
        val script = """
            #!/data/data/com.termux/files/usr/bin/bash
            set -e
            echo "[C.A.P.I.T.A.I.N.] Configurando Ubuntu real en Termux (PRoot)..."
            pkg update -y
            pkg install -y proot-distro python git curl jq
            proot-distro install ubuntu || true
            echo "[OK] Ubuntu listo. Ejecuta: proot-distro login ubuntu"
        """.trimIndent() + "\n"
        val file = File(scriptsDir, "setup_ubuntu_termux.sh")
        file.writeText(script, Charsets.UTF_8)
        return buildString {
            appendLine("Script generado en ${relativeOf(file)}.")
            appendLine("Pasos para Ubuntu real en tu Galaxy S20 (sin root):")
            appendLine("1. Instala Termux (desde F-Droid o GitHub oficial).")
            appendLine("2. Ejecuta: pkg install -y proot-distro && proot-distro install ubuntu")
            appendLine("3. Entra con: proot-distro login ubuntu")
            appendLine("Nota: Android 13 y las políticas de Play prohíben empaquetar o descargar ejecutables Linux dentro de este APK.")
        }.trim()
    }

    fun openTermuxIfInstalled(): Result<String> = runCatching {
        val intent = context.packageManager.getLaunchIntentForPackage("com.termux")
            ?: throw IllegalStateException("Termux no está instalado en este dispositivo.")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        "Abriendo Termux."
    }

    fun getHistory(): List<String> {
        if (!historyFile.exists()) return emptyList()
        return runCatching { historyFile.readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
    }

    private fun appendHistory(cmd: String) {
        runCatching {
            val existing = getHistory().toMutableList()
            if (existing.lastOrNull() != cmd) {
                existing.add(cmd)
                val trimmed = existing.takeLast(maxHistoryLines)
                historyFile.writeText(trimmed.joinToString("\n") + "\n", Charsets.UTF_8)
            }
        }
    }

    private fun checkTermux(): Pair<Boolean, String> {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo("com.termux", PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo("com.termux", 0)
            }
            true to (info.versionName ?: "instalado")
        }.getOrDefault(false to "")
    }

    private fun listDirectory(relativePath: String): String {
        val items = listFiles(relativePath)
        if (items.isEmpty()) return "(directorio vacío)"
        return items.joinToString("\n") { item ->
            val kind = if (item.isDirectory) "DIR " else "FILE"
            val size = if (item.isDirectory) "-" else formatBytes(item.sizeBytes)
            "$kind  ${size.padStart(9)}  ${item.name}${if (item.isDirectory) "/" else ""}"
        }
    }

    private fun buildTree(relativePath: String): String {
        val target = ShellPolicyGuard.resolveConfinedPath(rootDir, relativePath) ?: return "Ruta inválida."
        if (!target.exists()) return "No existe: $relativePath"
        val sb = StringBuilder()
        var count = 0
        fun walk(dir: File, prefix: String) {
            val children = dir.listFiles()?.filter { it != historyFile }
                ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }).orEmpty()
            children.forEachIndexed { idx, child ->
                if (count >= 120) return
                count++
                val last = idx == children.lastIndex
                val branch = if (last) "`-- " else "|-- "
                sb.appendLine("$prefix$branch${child.name}${if (child.isDirectory) "/" else " (${formatBytes(child.length())})"}")
                if (child.isDirectory) {
                    walk(child, prefix + if (last) "    " else "|   ")
                }
            }
        }
        sb.appendLine("${relativeOf(target).ifEmpty { "workspace" }}/")
        walk(target, "")
        return sb.toString().trim()
    }

    private suspend fun buildSysInfoText(): String {
        val env = getEnvironmentSnapshot()
        return buildString {
            appendLine("Sistema: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Kernel: ${env.kernelRelease} · Arquitectura: ${env.architecture} · CPU: ${env.cpuCores} núcleos")
            appendLine("RAM: ${env.ramAvailableMb} MB libre / ${env.ramTotalMb} MB total")
            appendLine(String.format(Locale.US, "Almacenamiento interno: %.2f GB libre / %.2f GB total", env.diskFreeGb, env.diskTotalGb))
            appendLine("Workspace local: ${env.workspaceFilesCount} archivos (${formatBytes(env.workspaceBytes)})")
            appendLine("Shizuku: ${if (env.shizukuConnected) "CONECTADO (UID ${env.shizukuUid})" else "no conectado"}")
            appendLine("Termux/Ubuntu bridge: ${if (env.termuxInstalled) "Termux ${env.termuxVersion} detectado" else "Termux no instalado"}")
        }.trim()
    }

    private suspend fun buildEnvText(): String {
        val env = getEnvironmentSnapshot()
        return buildString {
            appendLine("CAPITAIN_WORKSPACE=${env.workspacePath}")
            appendLine("DEVICE_ARCH=${env.architecture}")
            appendLine("CPU_CORES=${env.cpuCores}")
            appendLine("ANDROID_SDK=${Build.VERSION.SDK_INT}")
            appendLine("SHIZUKU_UID=${if (env.shizukuConnected) env.shizukuUid else -1}")
            appendLine("TERMUX_INSTALLED=${env.termuxInstalled}")
            appendLine("UBUNTU_BRIDGE_SCRIPT=${env.ubuntuBridgeScriptReady}")
        }.trim()
    }

    private suspend fun buildUbuntuStatusReport(): String {
        val env = getEnvironmentSnapshot()
        return buildString {
            appendLine("Estado Linux / Ubuntu en C.A.P.I.T.A.I.N.:")
            appendLine("- Núcleo Android activo: Linux ${env.kernelRelease} (${env.architecture})")
            appendLine("- Consola de workspace integrada: ACTIVA (archivos, scripts, JSON, CSV, ZIP, hash, matemáticas y playbooks)")
            appendLine("- Shell real Android (Shizuku): ${if (env.shizukuConnected) "CONECTADO (UID ${env.shizukuUid})" else "desconectado"}")
            appendLine("- Termux (para Ubuntu PRoot completo): ${if (env.termuxInstalled) "DETECTADO (${env.termuxVersion})" else "no instalado"}")
            appendLine("- Script de bootstrap: ${if (env.ubuntuBridgeScriptReady) "listo en scripts/setup_ubuntu_termux.sh" else "usa 'ubuntu setup' para generarlo"}")
            appendLine()
            appendLine("Por qué no se empaqueta Ubuntu dentro del APK: un rootfs Ubuntu ARM64 pesa 150-500 MB y Android 13 (targetSdk 36) bloquea ejecutar binarios extraídos en el espacio privado de la app por seguridad W^X y políticas de Google Play. Con Shizuku + Workspace obtienes ejecución real ahora mismo, y con 'ubuntu setup' preparas Ubuntu completo vía Termux/PRoot sin root.")
        }.trim()
    }

    private fun queryJson(rawJson: String, dotPath: String): String {
        val trimmed = rawJson.trim()
        var current: Any? = if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
        if (dotPath.isBlank()) {
            return when (current) {
                is JSONObject -> current.toString(2)
                is JSONArray -> current.toString(2)
                else -> current.toString()
            }
        }
        val parts = dotPath.split(".").filter { it.isNotBlank() }
        for (part in parts) {
            current = when (current) {
                is JSONObject -> if (current.has(part)) current.get(part) else return "Clave no encontrada: $part"
                is JSONArray -> part.toIntOrNull()?.let { idx -> if (idx in 0 until current.length()) current.get(idx) else null }
                    ?: return "Índice inválido: $part"
                else -> return "No se puede navegar dentro de un valor escalar."
            }
        }
        return when (current) {
            is JSONObject -> current.toString(2)
            is JSONArray -> current.toString(2)
            else -> current.toString()
        }
    }

    private fun summarizeCsv(rawCsv: String): String {
        val lines = rawCsv.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return "CSV vacío."
        val headers = lines.first().split(",").map { it.trim() }
        val rows = lines.drop(1).map { it.split(",").map { c -> c.trim() } }
        val sb = StringBuilder()
        sb.appendLine("Filas de datos: ${rows.size} · Columnas: ${headers.size}")
        headers.forEachIndexed { idx, col ->
            val values = rows.mapNotNull { it.getOrNull(idx)?.toDoubleOrNull() }
            if (values.isNotEmpty()) {
                val sum = values.sum()
                val avg = sum / values.size
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "- %s (numérico, n=%d): min=%.2f max=%.2f prom=%.2f suma=%.2f",
                        col, values.size, values.min(), values.max(), avg, sum
                    )
                )
            } else {
                val distinct = rows.mapNotNull { it.getOrNull(idx) }.filter { it.isNotBlank() }.toSet().size
                sb.appendLine("- $col (texto): $distinct valores distintos")
            }
        }
        return sb.toString().trim()
    }

    private fun zipPath(destRel: String, srcRel: String): String {
        val src = ShellPolicyGuard.resolveConfinedPath(rootDir, srcRel) ?: throw SecurityException("Origen inválido.")
        val dest = ShellPolicyGuard.resolveConfinedPath(rootDir, destRel) ?: throw SecurityException("Destino inválido.")
        require(src.exists()) { "No existe: $srcRel" }
        dest.parentFile?.mkdirs()
        var count = 0
        ZipOutputStream(FileOutputStream(dest)).use { zos ->
            val files = if (src.isFile) listOf(src) else src.walkTopDown().filter { it.isFile && it != dest && it != historyFile }.toList()
            for (f in files) {
                val entryName = if (src.isFile) f.name else f.relativeTo(src).path
                zos.putNextEntry(ZipEntry(entryName))
                FileInputStream(f).use { it.copyTo(zos) }
                zos.closeEntry()
                count++
            }
        }
        return "ZIP creado: ${relativeOf(dest)} ($count archivos, ${formatBytes(dest.length())})."
    }

    private fun unzipPath(zipRel: String, destRel: String): String {
        val zipFile = requireExistingFile(zipRel) ?: throw IllegalArgumentException("ZIP no encontrado.")
        val destDir = ShellPolicyGuard.resolveConfinedPath(rootDir, destRel.ifBlank { zipFile.nameWithoutExtension })
            ?: throw SecurityException("Destino inválido.")
        destDir.mkdirs()
        val destCanonical = destDir.canonicalFile.path
        var extracted = 0
        var totalWritten = 0L
        ZipInputStream(FileInputStream(zipFile)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val outFile = File(destDir, entry.name).canonicalFile
                if (!outFile.path.startsWith(destCanonical + File.separator)) {
                    throw SecurityException("Entrada ZIP bloqueada por ruta insegura: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        val buf = ByteArray(4096)
                        while (true) {
                            val read = zis.read(buf)
                            if (read <= 0) break
                            totalWritten += read
                            if (totalWritten > 5_000_000L) {
                                throw IllegalStateException("ZIP supera el límite seguro de extracción (5 MB).")
                            }
                            out.write(buf, 0, read)
                        }
                    }
                    extracted++
                }
                zis.closeEntry()
            }
        }
        return "Extraídos $extracted archivos en ${relativeOf(destDir)}."
    }

    private fun buildHelpText(): String = buildString {
        appendLine("Comandos locales (Workspace sandbox):")
        appendLine("  ls [dir] | tree [dir] | find [texto] | du | stat <ruta>")
        appendLine("  cat <arch> | head [-n N] <arch> | tail [-n N] <arch> | wc <arch>")
        appendLine("  write <arch> <texto> | append <arch> <texto> | mkdir <dir>")
        appendLine("  cp <orig> <dest> | mv <orig> <dest> | rm <ruta> | grep <texto> [ruta]")
        appendLine("  calc <expr> | json <arch> [clave.ruta] | csv <arch>")
        appendLine("  zip <dest.zip> <orig> | unzip <arch.zip> [dest]")
        appendLine("  hash <arch|texto> | base64 enc|dec <texto>")
        appendLine("  sysinfo | env | uname | whoami | id | date | history | clear")
        appendLine("  ubuntu | ubuntu setup | playbooks")
        appendLine()
        appendLine("Consultas reales Android vía Shizuku (solo lectura segura):")
        appendLine("  df -h | free -m | ps | top | getprop [clave] | ip addr | ip route")
        appendLine("  dumpsys battery|meminfo|cpuinfo|thermalservice|wifi|connectivity")
        appendLine("  pm list packages -3 | settings get system|global|secure <clave>")
        appendLine("  logcat -d -t 40 | cat /proc/version|/proc/meminfo|/proc/cpuinfo")
    }.trim()

    private fun requireExistingFile(relativePath: String): File? {
        val target = ShellPolicyGuard.resolveConfinedPath(rootDir, relativePath) ?: return null
        return if (target.exists() && target.isFile) target else null
    }

    private fun relativeOf(file: File): String {
        val base = rootDir.canonicalPath
        val path = file.canonicalPath
        return when {
            path == base -> ""
            path.startsWith(base + File.separator) -> path.removePrefix(base + File.separator)
            else -> file.name
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }

    private fun truncate(text: String): String {
        return if (text.length <= maxOutputChars) text else text.take(maxOutputChars) + "\n... [salida truncada a $maxOutputChars caracteres]"
    }
}
