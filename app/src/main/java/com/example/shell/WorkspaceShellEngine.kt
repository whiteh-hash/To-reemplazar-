package com.example.shell

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.util.Base64
import com.example.shizuku.ShizukuGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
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
    private val rcFile: File = File(rootDir, ".capitainrc")
    private val maxOutputChars = 8_000
    private val maxFileBytes = 512_000L
    private val maxHistoryLines = 120
    private val maxScriptDepth = 8
    private val defaultEnvKeys = setOf("USER", "HOSTNAME", "HOME", "PWD", "SHELL", "TERM", "UBUNTU_VERSION", "PATH", "STORAGE", "LANG", "?", "#", "@", "*", "1", "2", "3", "4", "5", "6", "7", "8", "9")
    private val defaultAliasKeys = setOf("ll", "la", "..", "cls", "u", "gs", "nf", "st")
    private val persistedEnvKeys = ConcurrentHashMap.newKeySet<String>()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val storageMount = SafStorageMount(context)

    @Volatile private var currentRelDir: String = ""
    @Volatile private var inMountedStorage: Boolean = false
    @Volatile private var storageRelDir: String = ""
    @Volatile private var lastExitCode: Int = 0
    private val envVars = ConcurrentHashMap<String, String>()
    private val aliases = ConcurrentHashMap<String, String>()
    private val executableScripts = ConcurrentHashMap.newKeySet<String>()

    init {
        UbuntuAssetsBootstrap.ensureExtracted(context, rootDir, scriptsDir)
        seedDefaultsIfNeeded()
        seedShellState()
        loadCapitainRc()
    }

    private fun seedShellState() {
        envVars["USER"] = "capitain"
        envVars["HOSTNAME"] = "ubuntu-s20"
        envVars["HOME"] = "/workspace"
        envVars["PWD"] = "/workspace"
        envVars["SHELL"] = "/bin/capitain-sh"
        envVars["TERM"] = "xterm-256color"
        envVars["UBUNTU_VERSION"] = UbuntuAssetsBootstrap.readUbuntuPrettyName(rootDir)
        envVars["PATH"] = "/workspace/scripts:/mnt/storage:/usr/local/bin:/usr/bin:/bin"
        envVars["STORAGE"] = "/mnt/storage"
        envVars["LANG"] = "es_419.UTF-8"
        envVars["?"] = "0"

        aliases["ll"] = "ls -la"
        aliases["la"] = "ls -a"
        aliases[".."] = "cd .."
        aliases["cls"] = "clear"
        aliases["u"] = "ubuntu"
        aliases["gs"] = "sysinfo"
        aliases["nf"] = "neofetch"
        aliases["st"] = "cd /mnt/storage"
    }

    private fun loadCapitainRc() {
        if (!rcFile.exists()) return
        runCatching {
            rcFile.readLines(Charsets.UTF_8).forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                when {
                    line.startsWith("export ") -> {
                        val body = line.removePrefix("export ").trim()
                        if (body.contains('=')) {
                            val k = body.substringBefore('=').trim()
                            val v = body.substringAfter('=').trim().trim('"', '\'')
                            if (k.matches(Regex("""^[A-Za-z_][A-Za-z0-9_]*$"""))) {
                                envVars[k] = v
                                persistedEnvKeys.add(k)
                            }
                        }
                    }
                    line.startsWith("alias ") -> {
                        val body = line.removePrefix("alias ").trim()
                        if (body.contains('=')) {
                            val k = body.substringBefore('=').trim()
                            val v = body.substringAfter('=').trim().trim('"', '\'')
                            if (k.isNotBlank()) aliases[k] = v
                        }
                    }
                }
            }
        }
    }

    private fun saveCapitainRc() {
        runCatching {
            val content = buildString {
                appendLine("# C.A.P.I.T.A.I.N. Ubuntu shell profile (.capitainrc)")
                persistedEnvKeys.sorted().forEach { k ->
                    envVars[k]?.let { v -> appendLine("export $k=\"${v.replace("\"", "\\\"")}\"") }
                }
                aliases.toSortedMap().forEach { (k, v) ->
                    if (k !in defaultAliasKeys || aliases[k] != defaultAliasValue(k)) {
                        appendLine("alias $k='${v.replace("'", "\\'")}'")
                    }
                }
            }
            rcFile.writeText(content, Charsets.UTF_8)
        }
    }

    private fun defaultAliasValue(key: String): String? = when (key) {
        "ll" -> "ls -la"
        "la" -> "ls -a"
        ".." -> "cd .."
        "cls" -> "clear"
        "u" -> "ubuntu"
        "gs" -> "sysinfo"
        "nf" -> "neofetch"
        "st" -> "cd /mnt/storage"
        else -> null
    }

    private fun seedDefaultsIfNeeded() {
        val readme = File(rootDir, "README.txt")
        if (!readme.exists()) {
            readme.writeText(
                buildString {
                    appendLine("C.A.P.I.T.A.I.N. · Ubuntu 24.04 Shell Layer")
                    appendLine("Directorios: .ubuntu/, scripts/, playbooks/, reportes/")
                    appendLine("Soporta: pipes (|), encadenamiento (&&, ||, ;), redirección (>, >>), \$VARS, alias y scripts .sh")
                    appendLine("Prueba: neofetch | cat .ubuntu/os-release | apt list | sh scripts/hello_pipeline.sh")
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
                        .put(JSONObject().put("kind", "shell").put("command", "neofetch"))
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

    fun mountDeviceStorage(uri: Uri): Result<SafMountInfo> {
        val result = storageMount.mountTree(uri)
        result.onSuccess { info ->
            envVars["MOUNTED_STORAGE"] = info.displayName
        }
        return result
    }

    fun unmountDeviceStorage(): String {
        if (inMountedStorage) {
            inMountedStorage = false
            storageRelDir = ""
            currentRelDir = ""
            envVars["PWD"] = "/workspace"
        }
        envVars.remove("MOUNTED_STORAGE")
        return storageMount.unmount()
    }

    fun getMountedStorageInfo(): SafMountInfo = storageMount.getMountInfo()

    fun listStorageBrowser(relativeDir: String = ""): List<WorkspaceFileItem> =
        storageMount.listChildren(relativeDir).map {
            WorkspaceFileItem(
                relativePath = it.relativePath,
                name = it.name,
                isDirectory = it.isDirectory,
                sizeBytes = it.sizeBytes,
                lastModified = it.lastModified
            )
        }

    fun readStorageFile(relativePath: String): Result<String> = storageMount.readText(relativePath)

    fun writeStorageFile(relativePath: String, content: String, append: Boolean = false): Result<String> =
        storageMount.writeText(relativePath, content, append)

    fun deleteStoragePath(relativePath: String): Result<String> = storageMount.delete(relativePath)

    private sealed class VPath {
        data class Local(val file: File) : VPath()
        data class Storage(val relPath: String) : VPath()
    }

    private fun resolveVirtualPath(rawPath: String): VPath? {
        val trimmed = rawPath.trim()
        // Explicit mount aliases
        when {
            trimmed == "/mnt/storage" || trimmed == "/mnt/storage/" || trimmed == "~/storage" || trimmed == "~/storage/" -> {
                return VPath.Storage("")
            }
            trimmed.startsWith("/mnt/storage/") -> {
                return VPath.Storage(storageMount.normalizeRelative(trimmed.removePrefix("/mnt/storage/")))
            }
            trimmed.startsWith("~/storage/") -> {
                return VPath.Storage(storageMount.normalizeRelative(trimmed.removePrefix("~/storage/")))
            }
            !inMountedStorage && (trimmed == "storage" || trimmed.startsWith("storage/")) && storageMount.getMountInfo().isMounted -> {
                return VPath.Storage(storageMount.normalizeRelative(trimmed.removePrefix("storage").trimStart('/')))
            }
        }
        if (inMountedStorage) {
            if (trimmed == "~" || trimmed == "/") return VPath.Local(rootDir.canonicalFile)
            if (trimmed.startsWith("~/")) {
                val target = File(rootDir, trimmed.removePrefix("~/")).canonicalFile
                return if (isInsideRoot(target)) VPath.Local(target) else null
            }
            if (trimmed.startsWith("/")) {
                val target = File(rootDir, trimmed.removePrefix("/")).canonicalFile
                return if (isInsideRoot(target)) VPath.Local(target) else null
            }
            val combined = if (trimmed.isEmpty() || trimmed == ".") storageRelDir else "$storageRelDir/$trimmed"
            return VPath.Storage(storageMount.normalizeRelative(combined))
        }
        return resolveFromCwd(trimmed)?.let { VPath.Local(it) }
    }

    private fun isInsideRoot(target: File): Boolean {
        val rootPath = rootDir.canonicalPath
        return target.path == rootPath || target.path.startsWith(rootPath + File.separator)
    }

    private fun formatVPath(vp: VPath): String = when (vp) {
        is VPath.Local -> relativeOf(vp.file).ifEmpty { "~" }
        is VPath.Storage -> if (vp.relPath.isEmpty()) "/mnt/storage" else "/mnt/storage/${vp.relPath}"
    }

    private fun sourceFor(vp: VPath?): String = when (vp) {
        is VPath.Storage -> "UBUNTU · STORAGE"
        else -> "UBUNTU"
    }

    fun getCurrentPromptDir(): String {
        return if (inMountedStorage) {
            if (storageRelDir.isEmpty()) "/mnt/storage" else "/mnt/storage/$storageRelDir"
        } else {
            if (currentRelDir.isEmpty()) "~" else "~/$currentRelDir"
        }
    }

    fun getAutocompleteSuggestions(prefix: String): List<String> {
        val trimmed = prefix.trimStart()
        val lastWord = trimmed.substringAfterLast(' ')
        if (trimmed.isEmpty() || !trimmed.contains(' ')) {
            val commands = (ShellPolicyGuard.allBuiltinNames() + aliases.keys).distinct().sorted()
            return if (lastWord.isEmpty()) listOf("neofetch", "mount", "ls -la", "find ", "mkscript ", "help")
            else commands.filter { it.startsWith(lastWord, ignoreCase = true) }.take(8)
        }
        val parentPart = if (lastWord.contains('/')) lastWord.substringBeforeLast('/') else ""
        val namePrefix = if (lastWord.contains('/')) lastWord.substringAfterLast('/') else lastWord
        val baseDirPrefix = if (lastWord.contains('/')) "$parentPart/" else ""
        val targetVp = resolveVirtualPath(parentPart) ?: return emptyList()
        return when (targetVp) {
            is VPath.Storage -> {
                if (!storageMount.getMountInfo().isMounted) return listOf("/mnt/storage")
                storageMount.listChildren(targetVp.relPath)
                    .filter { namePrefix.isEmpty() || it.name.startsWith(namePrefix, ignoreCase = true) }
                    .take(8)
                    .map { baseDirPrefix + it.name + if (it.isDirectory) "/" else "" }
            }
            is VPath.Local -> {
                val extra = if (storageMount.getMountInfo().isMounted && parentPart.isEmpty() && "/mnt/storage".startsWith(namePrefix, true)) {
                    listOf("/mnt/storage/")
                } else emptyList()
                val children = targetVp.file.listFiles()?.filter { it != historyFile }?.sortedBy { it.name.lowercase() }.orEmpty()
                (extra + children
                    .filter { namePrefix.isEmpty() || it.name.startsWith(namePrefix, ignoreCase = true) }
                    .take(8)
                    .map { baseDirPrefix + it.name + if (it.isDirectory) "/" else "" }).take(8)
            }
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
        val mountInfo = storageMount.getMountInfo()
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
            ubuntuBridgeScriptReady = bridgeScript.exists(),
            currentDir = getCurrentPromptDir(),
            ubuntuLayerVersion = UbuntuAssetsBootstrap.readUbuntuPrettyName(rootDir),
            aliasesCount = aliases.size,
            mountedStorageReady = mountInfo.isMounted,
            mountedStorageName = mountInfo.displayName,
            mountedStorageUri = mountInfo.treeUriString
        )
    }

    suspend fun executeCommand(
        rawCommand: String,
        allowShizuku: Boolean = true,
        recordHistory: Boolean = true,
        onLine: (String) -> Unit = {}
    ): TerminalEntry = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) {
            return@withContext TerminalEntry(
                id = startedAt,
                command = "",
                output = "Ubuntu 24.04 listo. Escribe 'help' para comandos o 'mount' para ver tu almacenamiento.",
                source = "UBUNTU",
                isError = false,
                durationMs = 0L
            )
        }
        if (recordHistory && !trimmed.equals("clear", ignoreCase = true) && !trimmed.equals("cls", ignoreCase = true)) {
            appendHistory(trimmed)
        }
        val (out, src, isErr) = executeChain(trimmed, allowShizuku, depth = 0, onLine = onLine)
        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        TerminalEntry(
            id = System.nanoTime(),
            command = trimmed,
            output = truncate(out),
            source = src,
            isError = isErr,
            durationMs = elapsed
        )
    }

    private suspend fun executeChain(
        rawLine: String,
        allowShizuku: Boolean,
        depth: Int = 0,
        onLine: (String) -> Unit = {}
    ): Triple<String, String, Boolean> {
        coroutineContext.ensureActive()
        if (depth > maxScriptDepth) {
            return Triple("shell: límite de recursión alcanzado ($maxScriptDepth).", "UBUNTU · POLICY", true)
        }
        val segments = AdvancedShellParser.splitChain(rawLine)
        if (segments.isEmpty()) return Triple("", "UBUNTU", false)
        val outputs = mutableListOf<String>()
        var lastFailed = false
        var lastSource = "UBUNTU"
        for (seg in segments) {
            coroutineContext.ensureActive()
            val shouldRun = when (seg.runCondition) {
                ChainOperator.NONE, ChainOperator.ALWAYS -> true
                ChainOperator.AND -> !lastFailed
                ChainOperator.OR -> lastFailed
            }
            if (!shouldRun) continue
            val res = executePipeline(seg.command, allowShizuku, depth, onLine)
            if (res.second == "CLEAR" || res.second == "EXIT" || res.second == "RETURN") return res
            if (res.first.isNotEmpty()) {
                outputs.add(res.first)
                if (depth == 0 && !seg.command.startsWith("sh ") && !seg.command.startsWith("bash ") && !seg.command.startsWith("source ")) {
                    res.first.lines().take(60).forEach { onLine(it) }
                }
            }
            lastSource = res.second
            lastFailed = res.third
            if (lastExitCode == 0 && lastFailed) lastExitCode = 1
            else if (!lastFailed) lastExitCode = 0
            envVars["?"] = lastExitCode.toString()
        }
        return Triple(outputs.joinToString("\n"), lastSource, lastFailed)
    }

    private suspend fun executePipeline(
        rawPipe: String,
        allowShizuku: Boolean,
        depth: Int = 0,
        onLine: (String) -> Unit = {}
    ): Triple<String, String, Boolean> {
        val stages = AdvancedShellParser.splitPipeline(rawPipe)
        if (stages.isEmpty()) return Triple("", "UBUNTU", false)
        var stdin: String? = null
        var lastOut = ""
        var lastSource = "UBUNTU"
        var lastErr = false
        for ((idx, stageRaw) in stages.withIndex()) {
            coroutineContext.ensureActive()
            val withCmdSubst = if (stageRaw.contains("$(") && depth < maxScriptDepth) {
                AdvancedShellParser.expandCommandSubstitutions(stageRaw) { inner ->
                    val sub = executeChain(inner, allowShizuku, depth + 1, onLine = {})
                    sub.first
                }
            } else {
                stageRaw
            }
            val expandedVars = AdvancedShellParser.expandVariables(withCmdSubst, envVars)
            val parsed = AdvancedShellParser.parseRedirection(expandedVars)
            val expandedCmd = AdvancedShellParser.expandAlias(parsed.rawCommand, aliases)

            var stageStdin = stdin
            if (parsed.inputFile != null) {
                val inVp = resolveVirtualPath(parsed.inputFile)
                    ?: return Triple("Ruta de entrada inválida: ${parsed.inputFile}", "UBUNTU · POLICY", true)
                stageStdin = readTextVirtual(inVp).getOrElse {
                    return Triple("No se pudo leer '${parsed.inputFile}': ${it.message ?: "no encontrado"}", sourceFor(inVp), true)
                }
            }

            val isLastStage = idx == stages.lastIndex
            val res = executeSingleStage(
                command = expandedCmd,
                stdin = stageStdin,
                allowShizuku = allowShizuku,
                depth = depth,
                onLine = if (isLastStage && parsed.redirectFile == null) onLine else ({})
            )
            if (res.second == "CLEAR" || res.second == "EXIT" || res.second == "RETURN") return res
            lastOut = res.first
            lastSource = res.second
            lastErr = res.third
            if (parsed.redirectFile != null && (!lastErr || parsed.mergeStderr)) {
                val targetVp = resolveVirtualPath(parsed.redirectFile)
                val payload = lastOut + if (lastOut.endsWith("\n") || lastOut.isEmpty()) "" else "\n"
                val writeRes = if (targetVp != null) writeTextVirtual(targetVp, payload, parsed.redirectAppend)
                else Result.failure(SecurityException("Ruta bloqueada o inválida: ${parsed.redirectFile}"))
                if (writeRes.isFailure) {
                    return Triple(writeRes.exceptionOrNull()?.message ?: "Error al redirigir salida.", "UBUNTU · POLICY", true)
                }
                lastOut = ""
                lastSource = sourceFor(targetVp)
            }
            if (parsed.mergeStderr && lastErr) {
                lastErr = false
            }
            stdin = lastOut
        }
        return Triple(lastOut, lastSource, lastErr)
    }

    private suspend fun executeSingleStage(
        command: String,
        stdin: String?,
        allowShizuku: Boolean,
        depth: Int = 0,
        onLine: (String) -> Unit = {}
    ): Triple<String, String, Boolean> {
        coroutineContext.ensureActive()
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return Triple("", "UBUNTU", false)
        val tokens = ShellPolicyGuard.tokenize(trimmed)
        val rawFirst = tokens.firstOrNull().orEmpty()
        val cmd = rawFirst.lowercase()
        val args = if (tokens.size > 1) tokens.drop(1) else emptyList()

        // Inline VAR=value assignment without export (supports uppercase & mixed-case!)
        if (tokens.size == 1 && rawFirst.contains('=') && rawFirst.substringBefore('=').matches(Regex("""^[A-Za-z_][A-Za-z0-9_]*$"""))) {
            val k = trimmed.substringBefore('=').trim()
            val v = trimmed.substringAfter('=').trim().trim('"', '\'')
            envVars[k] = v
            return Triple("", "UBUNTU", false)
        }

        val isSystemPathRead = cmd in setOf("ls", "cat") && stdin == null &&
            args.firstOrNull()?.let { it.startsWith("/proc") || it.startsWith("/system") || it.startsWith("/sdcard") || it.startsWith("/storage") } == true

        return when {
            isSystemPathRead -> executeShizukuRead(trimmed, allowShizuku)
            ShellPolicyGuard.isBuiltin(cmd) -> executeBuiltin(cmd, args, trimmed, stdin, allowShizuku, depth, onLine)
            else -> executeShizukuRead(trimmed, allowShizuku)
        }
    }

    private suspend fun executeShizukuRead(rawCommand: String, allowShizuku: Boolean): Triple<String, String, Boolean> {
        val decision = ShellPolicyGuard.classifyForShizuku(rawCommand)
        if (decision.tier == ShellCommandTier.BLOCKED) return Triple(decision.reason, "UBUNTU · POLICY", true)
        if (!allowShizuku) return Triple("Comando Android bloqueado: falta consentimiento de Diagnóstico.", "UBUNTU · POLICY", true)
        val snap = shizuku.refreshState()
        if (!snap.isConnected) {
            return Triple(
                "Comando '$rawCommand' no existe en el catálogo Ubuntu y Shizuku no está conectado. Usa 'help' o 'apt list'.",
                "UBUNTU",
                true
            )
        }
        return shizuku.execArgv(decision.argv.toTypedArray()).fold(
            onSuccess = { out -> Triple(out.ifBlank { "OK" }, "UBUNTU · ANDROID", false) },
            onFailure = { err -> Triple(err.message ?: "Error en puente Android.", "UBUNTU · ANDROID", true) }
        )
    }

    private suspend fun executeBuiltin(
        cmd: String,
        args: List<String>,
        raw: String,
        stdin: String?,
        allowShizuku: Boolean,
        depth: Int = 0,
        onLine: (String) -> Unit = {}
    ): Triple<String, String, Boolean> = runCatching {
        when (cmd) {
            "help" -> Triple(buildHelpText(), "UBUNTU", false)
            "motd" -> {
                val f = File(rootDir, ".ubuntu/motd")
                Triple(if (f.exists()) f.readText() else "Ubuntu 24.04 LTS listo.", "UBUNTU", false)
            }
            "neofetch", "screenfetch" -> Triple(buildNeofetch(), "UBUNTU", false)
            "mount" -> {
                val m = storageMount.getMountInfo()
                val out = buildString {
                    appendLine("/workspace  ->  Ubuntu 24.04 LTS Root (lectura/escritura)")
                    if (m.isMounted) {
                        appendLine("/mnt/storage ->  ${m.displayName} (SAF persistente, lectura/escritura)")
                    } else {
                        appendLine("/mnt/storage ->  (no montado · pulsa 'Montar carpeta' en la pestaña Workspace)")
                    }
                    val snap = shizuku.snapshot.value
                    appendLine("/android     ->  Shizuku UID 2000 (${if (snap.isConnected) "conectado" else "desconectado"})")
                }.trim()
                Triple(out, if (m.isMounted) "UBUNTU · STORAGE" else "UBUNTU", false)
            }
            "umount" -> Triple(unmountDeviceStorage(), "UBUNTU", false)
            "pwd" -> Triple(if (inMountedStorage) {
                if (storageRelDir.isEmpty()) "/mnt/storage" else "/mnt/storage/$storageRelDir"
            } else {
                if (currentRelDir.isEmpty()) "/workspace" else "/workspace/$currentRelDir"
            }, if (inMountedStorage) "UBUNTU · STORAGE" else "UBUNTU", false)
            "cd" -> {
                val targetArg = args.firstOrNull().orEmpty().ifBlank { "~" }
                val vp = resolveVirtualPath(targetArg)
                    ?: return@runCatching Triple("cd: ruta fuera del entorno Ubuntu.", "UBUNTU · POLICY", true)
                when (vp) {
                    is VPath.Storage -> {
                        if (!storageMount.getMountInfo().isMounted) {
                            return@runCatching Triple("cd: /mnt/storage no está montado. Pulsa 'Montar carpeta' en la pestaña Workspace.", "UBUNTU · STORAGE", true)
                        }
                        val entry = storageMount.resolveEntry(vp.relPath)
                            ?: return@runCatching Triple("cd: no existe el directorio '/mnt/storage/${vp.relPath}'", "UBUNTU · STORAGE", true)
                        if (!entry.isDirectory) return@runCatching Triple("cd: no es un directorio: '$targetArg'", "UBUNTU · STORAGE", true)
                        inMountedStorage = true
                        storageRelDir = vp.relPath
                        envVars["PWD"] = if (vp.relPath.isEmpty()) "/mnt/storage" else "/mnt/storage/${vp.relPath}"
                        Triple("", "UBUNTU · STORAGE", false)
                    }
                    is VPath.Local -> {
                        if (!vp.file.exists() || !vp.file.isDirectory) {
                            return@runCatching Triple("cd: no existe el directorio '$targetArg'", "UBUNTU", true)
                        }
                        inMountedStorage = false
                        storageRelDir = ""
                        currentRelDir = relativeOf(vp.file)
                        envVars["PWD"] = if (currentRelDir.isEmpty()) "/workspace" else "/workspace/$currentRelDir"
                        Triple("", "UBUNTU", false)
                    }
                }
            }
            "whoami" -> {
                val snap = shizuku.snapshot.value
                Triple(if (snap.isConnected) "capitain (android uid=${snap.uid})" else "capitain", "UBUNTU", false)
            }
            "id" -> {
                val snap = shizuku.snapshot.value
                val uid = android.os.Process.myUid()
                Triple("uid=$uid(capitain) gid=$uid(capitain) shizuku=${if (snap.isConnected) snap.uid else "off"}", "UBUNTU", false)
            }
            "uname" -> {
                val env = getEnvironmentSnapshot()
                if (args.contains("-r")) Triple(env.kernelRelease, "UBUNTU", false)
                else Triple("Linux ubuntu-s20 ${env.kernelRelease} #1 SMP ${env.architecture} Android/${Build.VERSION.RELEASE} Ubuntu/${env.ubuntuLayerVersion}", "UBUNTU", false)
            }
            "date" -> Triple(SimpleDateFormat("EEE MMM d HH:mm:ss z yyyy", Locale.forLanguageTag("es-419")).format(Date()), "UBUNTU", false)
            "echo" -> {
                val noNewline = args.firstOrNull() == "-n"
                val txt = (if (noNewline) args.drop(1) else args).joinToString(" ")
                    .replace("\\n", "\n").replace("\\t", "\t")
                Triple(txt, "UBUNTU", false)
            }
            "true" -> Triple("", "UBUNTU", false)
            "false" -> Triple("", "UBUNTU", true)
            "sleep" -> {
                val secs = args.firstOrNull()?.toDoubleOrNull()?.coerceIn(0.0, 3.0) ?: 0.5
                delay((secs * 1000).toLong())
                Triple("", "UBUNTU", false)
            }
            "which", "type" -> {
                val q = args.firstOrNull()?.lowercase() ?: return@runCatching Triple("Uso: which <comando>", "UBUNTU", true)
                val out = when {
                    aliases.containsKey(q) -> "$q: alias '${aliases[q]}'"
                    ShellPolicyGuard.isBuiltin(q) -> "/bin/ubuntu:$q (compilado en Ubuntu 24.04)"
                    else -> "which: $q no encontrado (usa 'ubuntu setup' para binarios ARM64 en Termux/PRoot)."
                }
                Triple(out, "UBUNTU", !aliases.containsKey(q) && !ShellPolicyGuard.isBuiltin(q))
            }
            "dirname" -> {
                val p = args.firstOrNull() ?: return@runCatching Triple("Uso: dirname <ruta>", "UBUNTU", true)
                Triple(p.trimEnd('/').substringBeforeLast('/', "."), "UBUNTU", false)
            }
            "basename" -> {
                val p = args.firstOrNull() ?: return@runCatching Triple("Uso: basename <ruta>", "UBUNTU", true)
                Triple(p.trimEnd('/').substringAfterLast('/'), "UBUNTU", false)
            }
            "chmod" -> {
                val mode = args.getOrNull(0).orEmpty()
                val path = args.getOrNull(1).orEmpty()
                if (mode.isBlank() || path.isBlank()) return@runCatching Triple("Uso: chmod +x <script.sh>", "UBUNTU", true)
                val vp = resolveVirtualPath(path) ?: return@runCatching Triple("Ruta inválida: $path", "UBUNTU · POLICY", true)
                executableScripts.add(formatVPath(vp))
                Triple("chmod: $mode aplicado a ${formatVPath(vp)} (ejecuta con 'sh $path')", sourceFor(vp), false)
            }
            "export" -> {
                val joined = args.joinToString(" ")
                if (!joined.contains('=')) return@runCatching Triple(buildEnvText(), "UBUNTU", false)
                val k = joined.substringBefore('=').trim()
                val v = joined.substringAfter('=').trim().trim('"', '\'')
                if (k.matches(Regex("""^[A-Za-z_][A-Za-z0-9_]*$"""))) {
                    envVars[k] = v
                    if (k !in defaultEnvKeys) {
                        persistedEnvKeys.add(k)
                        saveCapitainRc()
                    }
                    Triple("export $k=$v", "UBUNTU", false)
                } else Triple("export: identificador inválido '$k'", "UBUNTU", true)
            }
            "unset" -> {
                args.forEach {
                    envVars.remove(it)
                    persistedEnvKeys.remove(it)
                }
                saveCapitainRc()
                Triple("", "UBUNTU", false)
            }
            "env", "printenv" -> {
                val filterKey = args.firstOrNull()
                if (filterKey != null) Triple(envVars[filterKey].orEmpty(), "UBUNTU", !envVars.containsKey(filterKey))
                else Triple(buildEnvText(), "UBUNTU", false)
            }
            "alias" -> {
                val joined = args.joinToString(" ")
                if (joined.isBlank()) {
                    Triple(aliases.toSortedMap().entries.joinToString("\n") { "alias ${it.key}='${it.value}'" }, "UBUNTU", false)
                } else if (joined.contains('=')) {
                    val k = joined.substringBefore('=').trim()
                    val v = joined.substringAfter('=').trim().trim('"', '\'')
                    aliases[k] = v
                    saveCapitainRc()
                    Triple("alias $k='$v'", "UBUNTU", false)
                } else {
                    val v = aliases[joined]
                    if (v != null) Triple("alias $joined='$v'", "UBUNTU", false)
                    else Triple("alias: $joined no encontrado", "UBUNTU", true)
                }
            }
            "unalias" -> {
                args.forEach { aliases.remove(it) }
                saveCapitainRc()
                Triple("", "UBUNTU", false)
            }
            "ls", "ll", "la" -> {
                val flags = args.filter { it.startsWith("-") }.joinToString("") +
                    when (cmd) { "ll" -> "la"; "la" -> "a"; else -> "" }
                val target = args.firstOrNull { !it.startsWith("-") }.orEmpty()
                val vp = resolveVirtualPath(target) ?: return@runCatching Triple("Ruta inválida: $target", "UBUNTU · POLICY", true)
                Triple(listDirectoryVirtual(vp, showHidden = flags.contains('a'), longFormat = flags.contains('l')), sourceFor(vp), false)
            }
            "tree" -> {
                val target = args.firstOrNull().orEmpty()
                val vp = resolveVirtualPath(target) ?: return@runCatching Triple("Ruta inválida: $target", "UBUNTU · POLICY", true)
                Triple(buildTreeVirtual(vp), sourceFor(vp), false)
            }
            "touch" -> {
                val path = args.firstOrNull() ?: return@runCatching Triple("Uso: touch <archivo>", "UBUNTU", true)
                val vp = resolveVirtualPath(path) ?: return@runCatching Triple("Ruta fuera del entorno Ubuntu.", "UBUNTU · POLICY", true)
                when (vp) {
                    is VPath.Storage -> {
                        val existing = storageMount.resolveEntry(vp.relPath)
                        if (existing == null) {
                            storageMount.writeText(vp.relPath, "", append = false).getOrElse {
                                return@runCatching Triple(it.message ?: "Error al crear archivo.", "UBUNTU · STORAGE", true)
                            }
                        }
                        Triple("OK: ${formatVPath(vp)}", "UBUNTU · STORAGE", false)
                    }
                    is VPath.Local -> {
                        vp.file.parentFile?.mkdirs()
                        if (!vp.file.exists()) vp.file.writeText("") else vp.file.setLastModified(System.currentTimeMillis())
                        Triple("OK: ${formatVPath(vp)}", "UBUNTU", false)
                    }
                }
            }
            "cat" -> {
                val fileArgs = args.filterNot { it == "-" }
                if (fileArgs.isEmpty() && stdin != null) Triple(stdin, "UBUNTU", false)
                else if (fileArgs.isEmpty()) Triple("Uso: cat <archivo>", "UBUNTU", true)
                else {
                    var srcTag = "UBUNTU"
                    val parts = fileArgs.map { p ->
                        val vp = resolveVirtualPath(p) ?: return@runCatching Triple("cat: ruta inválida: $p", "UBUNTU · POLICY", true)
                        if (vp is VPath.Storage) srcTag = "UBUNTU · STORAGE"
                        readTextVirtual(vp).getOrElse { return@runCatching Triple("cat: $p: ${it.message ?: "no encontrado"}", srcTag, true) }
                    }
                    Triple(parts.joinToString("\n"), srcTag, false)
                }
            }
            "head" -> {
                val (count, rest) = parseLineCountFlag(args, 10)
                val text = readTextFromArgOrStdin(rest.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: head [-n N] <archivo>", "UBUNTU", true)
                Triple(text.lines().take(count.coerceIn(1, 300)).joinToString("\n"), "UBUNTU", false)
            }
            "tail" -> {
                val (count, rest) = parseLineCountFlag(args, 10)
                val text = readTextFromArgOrStdin(rest.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: tail [-n N] <archivo>", "UBUNTU", true)
                Triple(text.lines().takeLast(count.coerceIn(1, 300)).joinToString("\n"), "UBUNTU", false)
            }
            "wc" -> {
                val flag = args.firstOrNull { it.startsWith("-") }
                val fileArg = args.firstOrNull { !it.startsWith("-") }
                val text = readTextFromArgOrStdin(fileArg, stdin) ?: return@runCatching Triple("Uso: wc [-l|-w|-c] <archivo>", "UBUNTU", true)
                val lines = if (text.isEmpty()) 0 else text.trimEnd('\n').lines().size
                val words = if (text.isBlank()) 0 else text.trim().split(Regex("""\s+""")).size
                val bytes = text.toByteArray(Charsets.UTF_8).size
                val out = when (flag) {
                    "-l" -> "$lines"
                    "-w" -> "$words"
                    "-c" -> "$bytes"
                    else -> "$lines líneas · $words palabras · $bytes bytes"
                }
                Triple(out, "UBUNTU", false)
            }
            "sort" -> {
                val flags = args.filter { it.startsWith("-") }.joinToString("")
                val fileArg = args.firstOrNull { !it.startsWith("-") }
                val text = readTextFromArgOrStdin(fileArg, stdin) ?: return@runCatching Triple("Uso: sort [-r] [-n] [-u] <archivo>", "UBUNTU", true)
                var lines = text.lines().filter { it.isNotEmpty() }
                lines = if (flags.contains('n')) lines.sortedBy { it.trim().toDoubleOrNull() ?: Double.MAX_VALUE } else lines.sorted()
                if (flags.contains('r')) lines = lines.reversed()
                if (flags.contains('u')) lines = lines.distinct()
                Triple(lines.joinToString("\n"), "UBUNTU", false)
            }
            "uniq" -> {
                val countMode = args.contains("-c")
                val fileArg = args.firstOrNull { !it.startsWith("-") }
                val text = readTextFromArgOrStdin(fileArg, stdin) ?: return@runCatching Triple("Uso: uniq [-c] <archivo>", "UBUNTU", true)
                val lines = text.lines().filter { it.isNotEmpty() }
                if (!countMode) {
                    val dedup = mutableListOf<String>()
                    lines.forEach { if (dedup.lastOrNull() != it) dedup.add(it) }
                    Triple(dedup.joinToString("\n"), "UBUNTU", false)
                } else {
                    val counts = lines.groupingBy { it }.eachCount()
                    Triple(counts.entries.joinToString("\n") { "${it.value.toString().padStart(4)} ${it.key}" }, "UBUNTU", false)
                }
            }
            "rev" -> {
                val text = readTextFromArgOrStdin(args.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: rev <archivo>", "UBUNTU", true)
                Triple(text.lines().joinToString("\n") { it.reversed() }, "UBUNTU", false)
            }
            "nl" -> {
                val text = readTextFromArgOrStdin(args.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: nl <archivo>", "UBUNTU", true)
                Triple(text.lines().mapIndexed { i, l -> "${(i + 1).toString().padStart(4)}  $l" }.joinToString("\n"), "UBUNTU", false)
            }
            "seq" -> {
                val start = if (args.size >= 2) args[0].toIntOrNull() ?: 1 else 1
                val end = (if (args.size >= 2) args[1] else args.getOrNull(0))?.toIntOrNull() ?: 10
                val safeRange = if (start <= end) (start..minOf(end, start + 200)).toList() else (start downTo maxOf(end, start - 200)).toList()
                Triple(safeRange.joinToString("\n"), "UBUNTU", false)
            }
            "tr" -> {
                val from = args.getOrNull(0) ?: return@runCatching Triple("Uso: tr <de> <a>", "UBUNTU", true)
                val to = args.getOrNull(1).orEmpty()
                val text = stdin ?: return@runCatching Triple("tr requiere entrada por pipe (|).", "UBUNTU", true)
                Triple(text.replace(from, to), "UBUNTU", false)
            }
            "cut" -> {
                val dIdx = args.indexOf("-d")
                val fIdx = args.indexOf("-f")
                val delim = if (dIdx >= 0) args.getOrNull(dIdx + 1) ?: "," else "\t"
                val fieldNum = (if (fIdx >= 0) args.getOrNull(fIdx + 1)?.toIntOrNull() else 1) ?: 1
                val fileArg = args.filterIndexed { idx, s ->
                    !s.startsWith("-") && idx != dIdx + 1 && idx != fIdx + 1
                }.firstOrNull()
                val text = readTextFromArgOrStdin(fileArg, stdin) ?: return@runCatching Triple("Uso: cut -d , -f 1 [archivo]", "UBUNTU", true)
                val out = text.lines().joinToString("\n") { line ->
                    line.split(delim).getOrNull((fieldNum - 1).coerceAtLeast(0)).orEmpty()
                }
                Triple(out, "UBUNTU", false)
            }
            "sed" -> {
                val inPlace = args.firstOrNull() == "-i"
                val sedArgs = if (inPlace) args.drop(1) else args
                val expr = sedArgs.firstOrNull() ?: return@runCatching Triple("Uso: sed [-i] 's/viejo/nuevo/g' [archivo]", "UBUNTU", true)
                val m = Regex("""^s/([^/]*)/([^/]*)/([g]?)$""").find(expr)
                    ?: return@runCatching Triple("sed soporta: sed [-i] 's/viejo/nuevo/[g]' archivo", "UBUNTU", true)
                val oldVal = m.groupValues[1]
                val newVal = m.groupValues[2]
                val global = m.groupValues[3] == "g"
                val fileArg = sedArgs.getOrNull(1)
                if (inPlace) {
                    if (fileArg == null) return@runCatching Triple("sed -i requiere un archivo.", "UBUNTU", true)
                    val vp = resolveVirtualPath(fileArg) ?: return@runCatching Triple("Ruta inválida: $fileArg", "UBUNTU · POLICY", true)
                    val original = readTextVirtual(vp).getOrElse { return@runCatching Triple(it.message ?: "No encontrado.", sourceFor(vp), true) }
                    val updated = original.lines().joinToString("\n") { line ->
                        if (global) line.replace(oldVal, newVal) else line.replaceFirst(oldVal, newVal)
                    }
                    val msg = writeTextVirtual(vp, updated, append = false).getOrElse { return@runCatching Triple(it.message ?: "Error al guardar.", sourceFor(vp), true) }
                    Triple("sed -i OK · $msg", sourceFor(vp), false)
                } else {
                    val text = readTextFromArgOrStdin(fileArg, stdin) ?: return@runCatching Triple("Falta archivo o pipe.", "UBUNTU", true)
                    val out = text.lines().joinToString("\n") { line ->
                        if (global) line.replace(oldVal, newVal) else line.replaceFirst(oldVal, newVal)
                    }
                    Triple(out, "UBUNTU", false)
                }
            }
            "grep" -> {
                var ignoreCase = false
                var invert = false
                var countOnly = false
                var showLineNum = false
                val positional = mutableListOf<String>()
                for (a in args) {
                    if (a.startsWith("-") && a.length > 1) {
                        if ('i' in a) ignoreCase = true
                        if ('v' in a) invert = true
                        if ('c' in a) countOnly = true
                        if ('n' in a) showLineNum = true
                    } else positional.add(a)
                }
                val term = positional.firstOrNull() ?: return@runCatching Triple("Uso: grep [-rnivc] <texto> [ruta]", "UBUNTU", true)
                val targetPath = positional.getOrNull(1)
                if (targetPath == null && stdin != null) {
                    val matched = stdin.lines().mapIndexedNotNull { idx, line ->
                        val hit = line.contains(term, ignoreCase = ignoreCase)
                        val keep = if (invert) !hit else hit
                        if (keep) if (showLineNum) "${idx + 1}: $line" else line else null
                    }
                    val out = if (countOnly) "${matched.size}" else if (matched.isEmpty()) "(sin coincidencias)" else matched.joinToString("\n")
                    Triple(out, "UBUNTU", false)
                } else {
                    val vp = resolveVirtualPath(targetPath.orEmpty()) ?: return@runCatching Triple("Ruta inválida.", "UBUNTU · POLICY", true)
                    Triple(searchFilesVirtual(term, vp, ignoreCase = ignoreCase || true), sourceFor(vp), false)
                }
            }
            "write" -> {
                val path = args.firstOrNull() ?: return@runCatching Triple("Uso: write <archivo> <contenido>", "UBUNTU", true)
                val content = raw.substringAfter(path).trimStart()
                if (content.isEmpty()) return@runCatching Triple("Contenido vacío.", "UBUNTU", true)
                val vp = resolveVirtualPath(path) ?: return@runCatching Triple("Ruta fuera del entorno Ubuntu.", "UBUNTU · POLICY", true)
                val msg = writeTextVirtual(vp, content, append = false).getOrElse { return@runCatching Triple(it.message ?: "Error", sourceFor(vp), true) }
                Triple(msg, sourceFor(vp), false)
            }
            "append" -> {
                val path = args.firstOrNull() ?: return@runCatching Triple("Uso: append <archivo> <texto>", "UBUNTU", true)
                val content = raw.substringAfter(path).trimStart()
                val vp = resolveVirtualPath(path) ?: return@runCatching Triple("Ruta fuera del entorno Ubuntu.", "UBUNTU · POLICY", true)
                val msg = writeTextVirtual(vp, content + "\n", append = true).getOrElse { return@runCatching Triple(it.message ?: "Error", sourceFor(vp), true) }
                Triple(msg, sourceFor(vp), false)
            }
            "mkscript" -> {
                val path = args.firstOrNull() ?: return@runCatching Triple("Uso: mkscript <nombre.sh> <cmd1; cmd2; ...>", "UBUNTU", true)
                val scriptName = if (path.endsWith(".sh", true)) path else "$path.sh"
                val rawBody = raw.substringAfter(path).trim()
                if (rawBody.isEmpty()) return@runCatching Triple("Indica los comandos del script. Ej: mkscript demo.sh echo hola; ls -la", "UBUNTU", true)
                val lines = buildString {
                    appendLine("#!/usr/bin/env bash")
                    appendLine("# Script creado por C.A.P.I.T.A.I.N. Ubuntu 24.04")
                    rawBody.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach { appendLine(it) }
                }
                val vp = resolveVirtualPath(scriptName) ?: return@runCatching Triple("Ruta inválida.", "UBUNTU · POLICY", true)
                val msg = writeTextVirtual(vp, lines, append = false).getOrElse { return@runCatching Triple(it.message ?: "Error al crear script.", sourceFor(vp), true) }
                executableScripts.add(formatVPath(vp))
                Triple("Script listo: $msg\nEjecútalo con: sh $scriptName", sourceFor(vp), false)
            }
            "mkdir" -> {
                val path = args.firstOrNull { !it.startsWith("-") } ?: return@runCatching Triple("Uso: mkdir <carpeta>", "UBUNTU", true)
                val vp = resolveVirtualPath(path) ?: return@runCatching Triple("Ruta fuera del entorno Ubuntu.", "UBUNTU · POLICY", true)
                when (vp) {
                    is VPath.Storage -> {
                        val msg = storageMount.createDirectory(vp.relPath).getOrElse { return@runCatching Triple(it.message ?: "Error", "UBUNTU · STORAGE", true) }
                        Triple(msg, "UBUNTU · STORAGE", false)
                    }
                    is VPath.Local -> {
                        vp.file.mkdirs()
                        Triple("Carpeta lista: ${relativeOf(vp.file)}", "UBUNTU", false)
                    }
                }
            }
            "cp" -> {
                val srcPath = args.getOrNull(0)
                val dstPath = args.getOrNull(1)
                if (srcPath == null || dstPath == null) return@runCatching Triple("Uso: cp <origen> <destino>", "UBUNTU", true)
                val srcVp = resolveVirtualPath(srcPath) ?: return@runCatching Triple("Origen inválido.", "UBUNTU · POLICY", true)
                val dstVp = resolveVirtualPath(dstPath) ?: return@runCatching Triple("Destino inválido.", "UBUNTU · POLICY", true)
                val text = readTextVirtual(srcVp).getOrElse { return@runCatching Triple("Origen no legible: ${it.message}", sourceFor(srcVp), true) }
                val msg = writeTextVirtual(dstVp, text, append = false).getOrElse { return@runCatching Triple(it.message ?: "Error al copiar.", sourceFor(dstVp), true) }
                Triple("Copiado -> $msg", sourceFor(dstVp), false)
            }
            "mv" -> {
                val srcPath = args.getOrNull(0)
                val dstPath = args.getOrNull(1)
                if (srcPath == null || dstPath == null) return@runCatching Triple("Uso: mv <origen> <destino>", "UBUNTU", true)
                val srcVp = resolveVirtualPath(srcPath) ?: return@runCatching Triple("Origen inválido.", "UBUNTU · POLICY", true)
                val dstVp = resolveVirtualPath(dstPath) ?: return@runCatching Triple("Destino inválido.", "UBUNTU · POLICY", true)
                when {
                    srcVp is VPath.Local && dstVp is VPath.Local -> {
                        if (!srcVp.file.exists() || srcVp.file == rootDir.canonicalFile) {
                            return@runCatching Triple("Origen no encontrado o protegido.", "UBUNTU", true)
                        }
                        dstVp.file.parentFile?.mkdirs()
                        srcVp.file.copyRecursively(dstVp.file, overwrite = true)
                        srcVp.file.deleteRecursively()
                        Triple("Movido a ${relativeOf(dstVp.file)}.", "UBUNTU", false)
                    }
                    srcVp is VPath.Storage && dstVp is VPath.Storage &&
                        srcVp.relPath.substringBeforeLast('/', "") == dstVp.relPath.substringBeforeLast('/', "") -> {
                        val msg = storageMount.rename(srcVp.relPath, dstVp.relPath.substringAfterLast('/'))
                            .getOrElse { return@runCatching Triple(it.message ?: "Error al mover.", "UBUNTU · STORAGE", true) }
                        Triple(msg, "UBUNTU · STORAGE", false)
                    }
                    else -> {
                        val text = readTextVirtual(srcVp).getOrElse { return@runCatching Triple("Origen no legible.", sourceFor(srcVp), true) }
                        writeTextVirtual(dstVp, text, append = false).getOrElse { return@runCatching Triple(it.message ?: "Error al escribir destino.", sourceFor(dstVp), true) }
                        deleteVirtual(srcVp)
                        Triple("Movido a ${formatVPath(dstVp)}.", sourceFor(dstVp), false)
                    }
                }
            }
            "rm" -> {
                val path = args.firstOrNull { !it.startsWith("-") } ?: return@runCatching Triple("Uso: rm <archivo_o_carpeta>", "UBUNTU", true)
                val vp = resolveVirtualPath(path) ?: return@runCatching Triple("Ruta fuera del entorno Ubuntu.", "UBUNTU · POLICY", true)
                val msg = deleteVirtual(vp).getOrElse { return@runCatching Triple(it.message ?: "No se pudo eliminar.", sourceFor(vp), true) }
                Triple(msg, sourceFor(vp), false)
            }
            "find" -> {
                val firstArg = args.getOrNull(0).orEmpty()
                val secondArg = args.getOrNull(1)
                val (targetVp, pattern) = if (firstArg.startsWith("/") || firstArg.startsWith("~/") || firstArg == "." || firstArg == "storage") {
                    (resolveVirtualPath(firstArg) ?: return@runCatching Triple("Ruta inválida.", "UBUNTU · POLICY", true)) to secondArg.orEmpty().lowercase()
                } else {
                    (resolveVirtualPath("") ?: VPath.Local(rootDir.canonicalFile)) to firstArg.lowercase()
                }
                Triple(findVirtual(targetVp, pattern), sourceFor(targetVp), false)
            }
            "stat" -> {
                val path = args.firstOrNull() ?: return@runCatching Triple("Uso: stat <ruta>", "UBUNTU", true)
                val vp = resolveVirtualPath(path) ?: return@runCatching Triple("Ruta inválida.", "UBUNTU · POLICY", true)
                val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
                when (vp) {
                    is VPath.Storage -> {
                        val e = storageMount.resolveEntry(vp.relPath) ?: return@runCatching Triple("No existe: $path", "UBUNTU · STORAGE", true)
                        Triple("Ruta: ${formatVPath(vp)}\nTipo: ${if (e.isDirectory) "directorio" else "archivo"}\nMIME: ${e.mimeType}\nTamaño: ${e.sizeBytes} bytes\nModificado: ${fmt.format(Date(e.lastModified))}", "UBUNTU · STORAGE", false)
                    }
                    is VPath.Local -> {
                        if (!vp.file.exists()) return@runCatching Triple("No existe: $path", "UBUNTU", true)
                        Triple("Ruta: ${relativeOf(vp.file)}\nTipo: ${if (vp.file.isDirectory) "directorio" else "archivo"}\nTamaño: ${vp.file.length()} bytes\nModificado: ${fmt.format(Date(vp.file.lastModified()))}", "UBUNTU", false)
                    }
                }
            }
            "du" -> {
                val files = rootDir.walkTopDown().filter { it.isFile && it != historyFile }.toList()
                val total = files.sumOf { it.length() }
                val biggest = files.sortedByDescending { it.length() }.take(6)
                    .joinToString("\n") { "  ${formatBytes(it.length()).padStart(9)}  ${relativeOf(it)}" }
                Triple("Ubuntu Workspace: ${files.size} archivos · ${formatBytes(total)}\n$biggest", "UBUNTU", false)
            }
            "tee" -> {
                val append = args.contains("-a")
                val targetArg = args.firstOrNull { !it.startsWith("-") }
                    ?: return@runCatching Triple("Uso: cmd | tee [-a] <archivo>", "UBUNTU", true)
                val payload = stdin.orEmpty()
                val vp = resolveVirtualPath(targetArg)
                    ?: return@runCatching Triple("Ruta inválida: $targetArg", "UBUNTU · POLICY", true)
                val toWrite = payload + if (payload.isEmpty() || payload.endsWith("\n")) "" else "\n"
                writeTextVirtual(vp, toWrite, append = append).getOrElse {
                    return@runCatching Triple(it.message ?: "Error en tee.", sourceFor(vp), true)
                }
                Triple(payload, sourceFor(vp), false)
            }
            "diff" -> {
                val f1 = args.getOrNull(0)
                val f2 = args.getOrNull(1)
                if (f1 == null || f2 == null) return@runCatching Triple("Uso: diff <archivo1> <archivo2>", "UBUNTU", true)
                val vp1 = resolveVirtualPath(f1) ?: return@runCatching Triple("Ruta inválida: $f1", "UBUNTU · POLICY", true)
                val vp2 = resolveVirtualPath(f2) ?: return@runCatching Triple("Ruta inválida: $f2", "UBUNTU · POLICY", true)
                val lines1 = readTextVirtual(vp1).getOrElse { return@runCatching Triple("diff: $f1: ${it.message}", sourceFor(vp1), true) }.lines()
                val lines2 = readTextVirtual(vp2).getOrElse { return@runCatching Triple("diff: $f2: ${it.message}", sourceFor(vp2), true) }.lines()
                val diffs = mutableListOf<String>()
                val maxLen = maxOf(lines1.size, lines2.size)
                for (i in 0 until maxLen) {
                    val a = lines1.getOrNull(i)
                    val b = lines2.getOrNull(i)
                    if (a != b) {
                        if (a != null) diffs.add("- ${i + 1}: $a")
                        if (b != null) diffs.add("+ ${i + 1}: $b")
                    }
                    if (diffs.size >= 160) break
                }
                if (diffs.isEmpty()) Triple("Sin diferencias.", "UBUNTU", false)
                else Triple(diffs.joinToString("\n"), "UBUNTU", true)
            }
            "xargs" -> {
                val input = stdin.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.take(30)
                if (input.isEmpty()) return@runCatching Triple("", "UBUNTU", false)
                val baseCmd = args.joinToString(" ").ifBlank { "echo" }
                val outLines = mutableListOf<String>()
                var anyErr = false
                for (item in input) {
                    coroutineContext.ensureActive()
                    val full = if (baseCmd.contains("{}")) baseCmd.replace("{}", item) else "$baseCmd $item"
                    val res = executeSingleStage(full, stdin = null, allowShizuku = allowShizuku, depth = depth + 1, onLine = onLine)
                    if (res.first.isNotBlank()) outLines.add(res.first)
                    if (res.third) anyErr = true
                }
                Triple(outLines.joinToString("\n"), "UBUNTU", anyErr)
            }
            "exit" -> {
                val code = args.firstOrNull()?.toIntOrNull() ?: 0
                lastExitCode = code
                envVars["?"] = code.toString()
                Triple(if (code != 0) "exit $code" else "", "EXIT", code != 0)
            }
            "return" -> {
                val code = args.firstOrNull()?.toIntOrNull() ?: 0
                lastExitCode = code
                envVars["?"] = code.toString()
                Triple("", "RETURN", code != 0)
            }
            "sh", "bash", "source" -> {
                val scriptPath = args.firstOrNull() ?: return@runCatching Triple("Uso: sh <script.sh> [args...]", "UBUNTU", true)
                val scriptArgs = args.drop(1)
                val vp = resolveVirtualPath(scriptPath) ?: return@runCatching Triple("Ruta inválida: $scriptPath", "UBUNTU · POLICY", true)
                val content = readTextVirtual(vp).getOrElse { return@runCatching Triple("Script no encontrado: $scriptPath", sourceFor(vp), true) }
                runShellScript(content.lines(), allowShizuku, sourceFor(vp), scriptArgs, depth + 1, onLine)
            }
            "curl" -> executeCurl(args)
            "apt" -> handleAptCommand(args)
            "sha256", "hash" -> {
                val arg = args.joinToString(" ")
                val text = if (arg.isBlank() && stdin != null) stdin else arg
                if (text.isBlank()) return@runCatching Triple("Uso: hash <archivo_o_texto>", "UBUNTU", true)
                val vp = resolveVirtualPath(text)
                val bytes = when {
                    vp is VPath.Storage -> storageMount.readBytes(vp.relPath).getOrNull()
                    vp is VPath.Local && vp.file.isFile -> vp.file.readBytes()
                    else -> null
                } ?: text.toByteArray(Charsets.UTF_8)
                Triple("SHA-256:\n${sha256Hex(bytes)}", "UBUNTU", false)
            }
            "base64" -> {
                val mode = args.firstOrNull()?.lowercase()
                val payload = args.drop(1).joinToString(" ").ifBlank { stdin.orEmpty() }
                when (mode) {
                    "enc", "-e" -> Triple(Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.NO_WRAP), "UBUNTU", false)
                    "dec", "-d" -> Triple(String(Base64.decode(payload.trim(), Base64.DEFAULT), Charsets.UTF_8), "UBUNTU", false)
                    else -> Triple("Uso: base64 enc|dec <texto>", "UBUNTU", true)
                }
            }
            "calc" -> {
                val expr = args.joinToString(" ")
                SafeMathEvaluator.evaluate(expr).fold(
                    onSuccess = { v ->
                        val formatted = if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(Locale.US, "%.6f", v).trimEnd('0').trimEnd('.')
                        Triple("$expr = $formatted", "UBUNTU", false)
                    },
                    onFailure = { e -> Triple(e.message ?: "Error de cálculo.", "UBUNTU", true) }
                )
            }
            "json" -> {
                val text = readTextFromArgOrStdin(args.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: json <archivo.json> [ruta.clave]", "UBUNTU", true)
                val keyPath = if (args.firstOrNull() != null && stdin == null) args.getOrNull(1).orEmpty() else args.firstOrNull().orEmpty()
                Triple(queryJson(text, keyPath), "UBUNTU", false)
            }
            "csv" -> {
                val text = readTextFromArgOrStdin(args.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: csv <archivo.csv>", "UBUNTU", true)
                Triple(summarizeCsv(text), "UBUNTU", false)
            }
            "zip" -> {
                val outPath = args.getOrNull(0)
                val srcPath = args.getOrNull(1)
                if (outPath == null || srcPath == null) return@runCatching Triple("Uso: zip <destino.zip> <origen>", "UBUNTU", true)
                Triple(zipPath(outPath, srcPath), "UBUNTU", false)
            }
            "unzip" -> {
                val zipPath = args.getOrNull(0) ?: return@runCatching Triple("Uso: unzip <archivo.zip> [destino]", "UBUNTU", true)
                Triple(unzipPath(zipPath, args.getOrNull(1).orEmpty()), "UBUNTU", false)
            }
            "sysinfo" -> Triple(buildSysInfoText(), "UBUNTU", false)
            "ubuntu", "termux" -> {
                if (args.firstOrNull()?.lowercase() == "setup") Triple(generateUbuntuBridgeScript(), "UBUNTU", false)
                else Triple(buildUbuntuStatusReport(), "UBUNTU", false)
            }
            "playbooks" -> {
                val list = listPlaybooks()
                if (list.isEmpty()) Triple("Sin playbooks guardados.", "UBUNTU", false)
                else Triple(list.joinToString("\n") { "- ${it.id}: ${it.name} (${it.stepsCount} pasos) — ${it.description}" }, "UBUNTU", false)
            }
            "history" -> {
                val hist = getHistory()
                if (hist.isEmpty()) Triple("Historial vacío.", "UBUNTU", false)
                else Triple(hist.mapIndexed { idx, line -> "${idx + 1}. $line" }.joinToString("\n"), "UBUNTU", false)
            }
            "clear" -> Triple("", "CLEAR", false)
            "run" -> Triple("Usa la pestaña Playbooks o pide por voz 'ejecuta playbook <id>'.", "UBUNTU", false)
            else -> Triple("Comando no reconocido en Ubuntu. Escribe 'help'.", "UBUNTU", true)
        }
    }.getOrElse { err -> Triple(err.message ?: "Error al ejecutar $cmd.", "UBUNTU", true) }

    private suspend fun runShellScript(
        lines: List<String>,
        allowShizuku: Boolean,
        sourceTag: String = "UBUNTU",
        scriptArgs: List<String> = emptyList(),
        depth: Int = 1,
        onLine: (String) -> Unit = {}
    ): Triple<String, String, Boolean> {
        if (depth > maxScriptDepth) {
            return Triple("sh: recursión máxima excedida ($maxScriptDepth).", sourceTag, true)
        }
        val savedArgs = (1..9).associate { "$it" to envVars["$it"] } +
            mapOf("@" to envVars["@"], "*" to envVars["*"], "#" to envVars["#"])
        scriptArgs.take(9).forEachIndexed { i, v -> envVars["${i + 1}"] = v }
        for (i in (scriptArgs.size + 1)..9) envVars.remove("$i")
        envVars["@"] = scriptArgs.joinToString(" ")
        envVars["*"] = scriptArgs.joinToString(" ")
        envVars["#"] = scriptArgs.size.toString()

        val output = mutableListOf<String>()
        var anyError = false
        try {
            val cleanLines = lines.take(240)
            var idx = 0
            while (idx < cleanLines.size) {
                coroutineContext.ensureActive()
                val line = cleanLines[idx].trim()
                idx++
                if (line.isEmpty() || line.startsWith("#")) continue

                // Support: for VAR in item1 item2 ...; do ... done
                if (line.startsWith("for ") && line.contains(" in ")) {
                    val varName = line.removePrefix("for ").substringBefore(" in ").trim()
                    val listPartRaw = line.substringAfter(" in ").substringBefore(";").substringBefore(" do").trim()
                    val expandedList = AdvancedShellParser.expandVariables(listPartRaw, envVars)
                    val items = ShellPolicyGuard.tokenize(expandedList).take(40)
                    val body = mutableListOf<String>()
                    val inlineAfterDo = if (line.contains(" do ")) line.substringAfter(" do ").trim() else ""
                    if (inlineAfterDo.isNotEmpty() && !inlineAfterDo.endsWith("done")) {
                        body.add(inlineAfterDo)
                    } else if (inlineAfterDo.endsWith("done")) {
                        body.add(inlineAfterDo.removeSuffix("done").trim())
                    } else {
                        while (idx < cleanLines.size) {
                            val bl = cleanLines[idx].trim()
                            idx++
                            if (bl == "done") break
                            if (bl == "do") continue
                            body.add(bl)
                        }
                    }
                    for (item in items) {
                        coroutineContext.ensureActive()
                        envVars[varName] = item
                        val loopRes = runShellScript(body, allowShizuku, sourceTag, emptyList(), depth + 1, onLine)
                        if (loopRes.first.isNotBlank()) output.add(loopRes.first)
                        if (loopRes.second == "EXIT" || loopRes.second == "RETURN") return loopRes
                        if (loopRes.third) anyError = true
                    }
                    continue
                }

                // Support: if <cond>; then ... [else ...] fi
                if (line.startsWith("if ")) {
                    val condPart = line.removePrefix("if ").substringBefore(";").substringBefore(" then").trim()
                    val thenLines = mutableListOf<String>()
                    val elseLines = mutableListOf<String>()
                    var inElse = false
                    var nesting = 1
                    while (idx < cleanLines.size && nesting > 0) {
                        val bl = cleanLines[idx].trim()
                        idx++
                        when {
                            bl == "then" -> {}
                            bl.startsWith("if ") -> {
                                nesting++
                                if (inElse) elseLines.add(bl) else thenLines.add(bl)
                            }
                            bl == "fi" -> {
                                nesting--
                                if (nesting > 0) {
                                    if (inElse) elseLines.add(bl) else thenLines.add(bl)
                                }
                            }
                            bl == "else" && nesting == 1 -> inElse = true
                            else -> if (inElse) elseLines.add(bl) else thenLines.add(bl)
                        }
                    }
                    val condOk = evaluateShellCondition(condPart, allowShizuku, depth + 1)
                    val branch = if (condOk) thenLines else elseLines
                    if (branch.isNotEmpty()) {
                        val brRes = runShellScript(branch, allowShizuku, sourceTag, emptyList(), depth + 1, onLine)
                        if (brRes.first.isNotBlank()) output.add(brRes.first)
                        if (brRes.second == "EXIT" || brRes.second == "RETURN") return brRes
                        if (brRes.third) anyError = true
                    }
                    continue
                }

                val res = executeChain(line, allowShizuku, depth, onLine)
                if (res.first.isNotBlank()) {
                    output.add(res.first)
                    res.first.lines().take(60).forEach { onLine(it) }
                }
                if (res.second == "EXIT" || res.second == "RETURN") {
                    anyError = res.third
                    break
                }
                if (res.third) {
                    anyError = true
                    break
                }
            }
        } finally {
            savedArgs.forEach { (k, v) -> if (v == null) envVars.remove(k) else envVars[k] = v }
        }
        return Triple(output.joinToString("\n"), sourceTag, anyError)
    }

    private suspend fun evaluateShellCondition(rawCond: String, allowShizuku: Boolean, depth: Int): Boolean {
        val expanded = AdvancedShellParser.expandVariables(rawCond, envVars).trim()
        val bracketed = when {
            expanded.startsWith("[[") && expanded.endsWith("]]") -> expanded.removePrefix("[[").removeSuffix("]]").trim()
            expanded.startsWith("[") && expanded.endsWith("]") -> expanded.removePrefix("[").removeSuffix("]").trim()
            expanded.startsWith("test ") -> expanded.removePrefix("test ").trim()
            else -> null
        }
        if (bracketed != null) {
            val tokens = ShellPolicyGuard.tokenize(bracketed)
            return when {
                tokens.size == 2 && tokens[0] in setOf("-f", "-d", "-e") -> {
                    val vp = resolveVirtualPath(tokens[1]) ?: return false
                    when (vp) {
                        is VPath.Local -> when (tokens[0]) {
                            "-f" -> vp.file.isFile
                            "-d" -> vp.file.isDirectory
                            else -> vp.file.exists()
                        }
                        is VPath.Storage -> {
                            val entry = storageMount.resolveEntry(vp.relPath) ?: return false
                            when (tokens[0]) {
                                "-f" -> !entry.isDirectory
                                "-d" -> entry.isDirectory
                                else -> true
                            }
                        }
                    }
                }
                tokens.size == 2 && tokens[0] == "-n" -> tokens[1].isNotEmpty()
                tokens.size == 2 && tokens[0] == "-z" -> tokens[1].isEmpty()
                tokens.size == 3 -> {
                    val (l, op, r) = Triple(tokens[0], tokens[1], tokens[2])
                    val ln = l.toLongOrNull()
                    val rn = r.toLongOrNull()
                    when (op) {
                        "=", "==" -> l == r
                        "!=" -> l != r
                        "-eq" -> ln != null && rn != null && ln == rn
                        "-ne" -> ln != null && rn != null && ln != rn
                        "-gt" -> ln != null && rn != null && ln > rn
                        "-lt" -> ln != null && rn != null && ln < rn
                        "-ge" -> ln != null && rn != null && ln >= rn
                        "-le" -> ln != null && rn != null && ln <= rn
                        else -> false
                    }
                }
                tokens.size == 1 -> tokens[0].isNotEmpty()
                else -> false
            }
        }
        val res = executeChain(expanded, allowShizuku, depth, onLine = {})
        return !res.third
    }

    private suspend fun executeCurl(args: List<String>): Triple<String, String, Boolean> {
        var method = "GET"
        var bodyData: String? = null
        var outputFile: String? = null
        var silent = false
        val headers = mutableListOf<Pair<String, String>>()
        var url: String? = null

        var i = 0
        while (i < args.size) {
            val a = args[i]
            when (a) {
                "-X", "--request" -> {
                    method = args.getOrNull(i + 1)?.uppercase(Locale.ROOT) ?: "GET"
                    i += 2
                }
                "-d", "--data" -> {
                    bodyData = args.getOrNull(i + 1).orEmpty()
                    if (method == "GET") method = "POST"
                    i += 2
                }
                "-H", "--header" -> {
                    val rawH = args.getOrNull(i + 1).orEmpty()
                    if (rawH.contains(':')) {
                        headers.add(rawH.substringBefore(':').trim() to rawH.substringAfter(':').trim())
                    }
                    i += 2
                }
                "-o", "--output" -> {
                    outputFile = args.getOrNull(i + 1)
                    i += 2
                }
                "-s", "--silent" -> {
                    silent = true
                    i++
                }
                else -> {
                    if (!a.startsWith("-") && url == null) url = a
                    i++
                }
            }
        }

        val targetUrl = url ?: return Triple("Uso: curl [-X POST] [-H 'K: V'] [-d 'json'] [-o file] [-s] https://...", "UBUNTU", true)
        if (!targetUrl.startsWith("https://", ignoreCase = true)) {
            return Triple("curl: solo se permiten URLs https:// por seguridad.", "UBUNTU · POLICY", true)
        }
        return runCatching {
            val builder = Request.Builder().url(targetUrl).header("User-Agent", "CAPITAIN-UbuntuShell/2.4")
            headers.forEach { (k, v) -> builder.header(k, v) }
            val mediaType = headers.firstOrNull { it.first.equals("Content-Type", true) }?.second?.toMediaTypeOrNull()
                ?: "application/json; charset=utf-8".toMediaTypeOrNull()
            val req = when (method) {
                "POST", "PUT", "PATCH" -> builder.method(method, (bodyData ?: "").toRequestBody(mediaType)).build()
                "DELETE" -> builder.delete(bodyData?.toRequestBody(mediaType)).build()
                else -> builder.get().build()
            }
            val call = httpClient.newCall(req)
            val (code, ok, body) = executeCallCancellable(call)
            if (outputFile != null) {
                val vp = resolveVirtualPath(outputFile)
                    ?: return@runCatching Triple("curl: ruta -o inválida: $outputFile", "UBUNTU · POLICY", true)
                writeTextVirtual(vp, body.take(256_000), append = false).getOrElse {
                    return@runCatching Triple("curl: no se pudo guardar '$outputFile': ${it.message}", sourceFor(vp), true)
                }
                val msg = if (silent) "" else "HTTP $code -> guardado en $outputFile (${body.length} chars)"
                Triple(msg, sourceFor(vp), !ok)
            } else {
                val header = if (silent) "" else "HTTP $code\n"
                Triple("${header}${body.take(64_000)}", "UBUNTU", !ok)
            }
        }.getOrElse { err -> Triple("curl: ${err.message ?: "error de red"}", "UBUNTU", true) }
    }

    private suspend fun executeCallCancellable(call: Call): Triple<Int, Boolean, String> =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        if (cont.isActive) cont.resume(Triple(resp.code, resp.isSuccessful, body))
                    }
                }
            })
        }

    private fun handleAptCommand(args: List<String>): Triple<String, String, Boolean> {
        val sub = args.firstOrNull()?.lowercase().orEmpty()
        val manifestFile = File(rootDir, ".ubuntu/manifest.json")
        val manifest = runCatching { JSONObject(manifestFile.readText()) }.getOrNull()
        return when (sub) {
            "update" -> Triple("Índice local Ubuntu 24.04 (compilado en APK) sincronizado. Todos los paquetes integrados están al día.", "UBUNTU", false)
            "list", "" -> {
                val sb = StringBuilder("Paquetes compilados en el APK (Ubuntu 24.04 LTS):\n")
                val builtins = manifest?.optJSONArray("builtin_packages") ?: JSONArray()
                for (i in 0 until builtins.length()) {
                    val obj = builtins.optJSONObject(i) ?: continue
                    sb.appendLine("  [✓] ${obj.optString("name")} (${obj.optString("version")}) — ${obj.optString("commands")}")
                }
                sb.appendLine("\nPaquetes binarios ARM64 nativos (requieren Termux + PRoot vía 'ubuntu setup'):")
                val ext = manifest?.optJSONArray("termux_proot_packages") ?: JSONArray()
                for (i in 0 until ext.length()) {
                    val obj = ext.optJSONObject(i) ?: continue
                    sb.appendLine("  [ ] ${obj.optString("name")} — ${obj.optString("note")}")
                }
                Triple(sb.toString().trim(), "UBUNTU", false)
            }
            "install" -> {
                val pkg = args.getOrNull(1)?.lowercase() ?: return Triple("Uso: apt install <paquete>", "UBUNTU", true)
                Triple(
                    "Android W^X prohíbe descargar y ejecutar binarios ELF externos dentro del APK.\nPara instalar '$pkg' nativo en Ubuntu ARM64:\n1) Ejecuta 'ubuntu setup'\n2) En Termux corre: proot-distro login ubuntu && apt install -y $pkg",
                    "UBUNTU",
                    false
                )
            }
            else -> Triple("Uso: apt list | apt update | apt install <paquete>", "UBUNTU", true)
        }
    }

    private suspend fun buildNeofetch(): String {
        val env = getEnvironmentSnapshot()
        return buildString {
            appendLine("            .-/+oossssoo+/-.               capitain@ubuntu")
            appendLine("        `:+ssssssssssssssssss+:`           ---------------")
            appendLine("      -+ssssssssssssssssssyyssss+-         OS: Ubuntu ${env.ubuntuLayerVersion} (fuente única)")
            appendLine("    .ossssssssssssssssssdMMMNysssso.       Host: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("   /ssssssssssshdmmNNmmyNMMMMhssssss/      Kernel: Linux ${env.kernelRelease} (${env.architecture})")
            appendLine("  +ssssssssshmydMMMMMMMNddddyssssssss+     Shell: ubuntu-sh (${ShellPolicyGuard.allBuiltinNames().size} cmds)")
            appendLine(" /sssssssshNMMMyhhyyyyhmNMMMNhssssssss/    CPU: ${env.cpuCores} cores · CWD: ${env.currentDir}")
            appendLine(".ssssssssdMMMNhsssssssssshNMMMdssssssss.   RAM: ${env.ramAvailableMb} MB libre / ${env.ramTotalMb} MB")
            appendLine("+sssshhhyNMMNyssssssssssssyNMMMysssssss+   Storage: ${if (env.mountedStorageReady) "/mnt/storage (${env.mountedStorageName})" else "sin montar"}")
            appendLine("ossyNMMMNyMMhsssssssssssssshmmmhssssssso   Android bridge: ${if (env.shizukuConnected) "UID ${env.shizukuUid}" else "off"} · Termux: ${if (env.termuxInstalled) env.termuxVersion else "no"}")
        }.trimEnd()
    }

    private fun parseLineCountFlag(args: List<String>, default: Int): Pair<Int, List<String>> {
        val idx = args.indexOf("-n")
        if (idx >= 0 && idx + 1 < args.size) {
            val n = args[idx + 1].toIntOrNull() ?: default
            val rest = args.filterIndexed { i, _ -> i != idx && i != idx + 1 }
            return n to rest
        }
        return default to args
    }

    private fun readTextFromArgOrStdin(fileArg: String?, stdin: String?): String? {
        if (fileArg != null && fileArg != "-") {
            val vp = resolveVirtualPath(fileArg) ?: return null
            return readTextVirtual(vp).getOrNull()
        }
        return stdin
    }

    private fun readTextVirtual(vp: VPath): Result<String> = when (vp) {
        is VPath.Storage -> storageMount.readText(vp.relPath)
        is VPath.Local -> runCatching {
            require(vp.file.exists() && vp.file.isFile) { "no encontrado" }
            require(vp.file.length() <= maxFileBytes) { "supera 500 KB" }
            vp.file.readText(Charsets.UTF_8)
        }
    }

    private fun writeTextVirtual(vp: VPath, content: String, append: Boolean): Result<String> = when (vp) {
        is VPath.Storage -> storageMount.writeText(vp.relPath, content, append)
        is VPath.Local -> writeFileFromCwd(relativeOf(vp.file), content, append)
    }

    private fun deleteVirtual(vp: VPath): Result<String> = when (vp) {
        is VPath.Storage -> storageMount.delete(vp.relPath)
        is VPath.Local -> runCatching {
            if (vp.file == rootDir.canonicalFile || !vp.file.exists()) {
                throw IllegalArgumentException("No existe o está protegido: ${relativeOf(vp.file)}")
            }
            vp.file.deleteRecursively()
            "Eliminado: ${relativeOf(vp.file)}"
        }
    }

    private fun listDirectoryVirtual(vp: VPath, showHidden: Boolean, longFormat: Boolean): String = when (vp) {
        is VPath.Storage -> {
            if (!storageMount.getMountInfo().isMounted) return "/mnt/storage no está montado. Pulsa 'Montar carpeta' en la pestaña Workspace."
            val fmt = SimpleDateFormat("MMM dd HH:mm", Locale.ROOT)
            val items = storageMount.listChildren(vp.relPath).filter { showHidden || !it.name.startsWith(".") }
            if (items.isEmpty()) return "(directorio vacío)"
            items.joinToString("\n") { e ->
                if (longFormat) {
                    val perms = if (e.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
                    "$perms  ${formatBytes(if (e.isDirectory) 0 else e.sizeBytes).padStart(8)}  ${fmt.format(Date(e.lastModified))}  ${e.name}${if (e.isDirectory) "/" else ""}"
                } else {
                    val kind = if (e.isDirectory) "DIR " else "FILE"
                    "$kind  ${formatBytes(if (e.isDirectory) 0 else e.sizeBytes).padStart(8)}  ${e.name}${if (e.isDirectory) "/" else ""}"
                }
            }
        }
        is VPath.Local -> listDirectory(relativeOf(vp.file), showHidden, longFormat)
    }

    private fun buildTreeVirtual(vp: VPath): String = when (vp) {
        is VPath.Storage -> {
            if (!storageMount.getMountInfo().isMounted) return "/mnt/storage no está montado."
            val entries = storageMount.walkEntries(vp.relPath, maxItems = 120)
            if (entries.isEmpty()) return "${formatVPath(vp)}/ (vacío)"
            buildString {
                appendLine("${formatVPath(vp)}/")
                entries.forEach { e ->
                    val depth = e.relativePath.removePrefix(vp.relPath).trim('/').count { it == '/' }
                    val indent = "  ".repeat(depth)
                    appendLine("$indent|-- ${e.name}${if (e.isDirectory) "/" else " (${formatBytes(e.sizeBytes)})"}")
                }
            }.trim()
        }
        is VPath.Local -> buildTree(relativeOf(vp.file))
    }

    private fun findVirtual(vp: VPath, pattern: String): String = when (vp) {
        is VPath.Storage -> {
            if (!storageMount.getMountInfo().isMounted) return "/mnt/storage no está montado."
            val matches = storageMount.walkEntries(vp.relPath, maxItems = 200)
                .filter { pattern.isEmpty() || it.name.lowercase().contains(pattern) }
                .take(80)
                .map { "/mnt/storage/${it.relativePath}" + if (it.isDirectory) "/" else "" }
            if (matches.isEmpty()) "Sin coincidencias en /mnt/storage." else matches.joinToString("\n")
        }
        is VPath.Local -> {
            val matches = vp.file.walkTopDown()
                .filter { it != rootDir && it != historyFile && (pattern.isEmpty() || it.name.lowercase().contains(pattern)) }
                .take(80)
                .map { relativeOf(it) + if (it.isDirectory) "/" else "" }
                .toList()
            if (matches.isEmpty()) "Sin coincidencias." else matches.joinToString("\n")
        }
    }

    private fun searchFilesVirtual(term: String, vp: VPath, ignoreCase: Boolean): String = when (vp) {
        is VPath.Storage -> {
            if (!storageMount.getMountInfo().isMounted) return "/mnt/storage no está montado."
            val hits = storageMount.searchText(term, vp.relPath, ignoreCase = ignoreCase)
            if (hits.isEmpty()) "Sin coincidencias para '$term' en /mnt/storage." else hits.joinToString("\n")
        }
        is VPath.Local -> searchFiles(term, relativeOf(vp.file))
    }

    private fun resolveFromCwd(relativePath: String): File? {
        val baseDir = if (currentRelDir.isEmpty()) rootDir.canonicalFile else File(rootDir, currentRelDir).canonicalFile
        val trimmed = relativePath.trim()
        val combined = when {
            trimmed.isEmpty() || trimmed == "." -> baseDir
            trimmed.startsWith("~/") -> File(rootDir, trimmed.removePrefix("~/"))
            trimmed.startsWith("/") -> File(rootDir, trimmed.removePrefix("/"))
            else -> File(baseDir, trimmed)
        }.canonicalFile
        val rootPath = rootDir.canonicalPath
        return if (combined.path == rootPath || combined.path.startsWith(rootPath + File.separator)) combined else null
    }

    private fun requireExistingFileCwd(relativePath: String): File? {
        val target = resolveFromCwd(relativePath) ?: return null
        return if (target.exists() && target.isFile) target else null
    }

    private fun writeFileFromCwd(relativePath: String, content: String, append: Boolean): Result<String> = runCatching {
        val target = resolveFromCwd(relativePath) ?: throw SecurityException("Ruta bloqueada fuera del workspace.")
        require(target != rootDir.canonicalFile) { "Especifica un archivo válido." }
        val bytes = content.toByteArray(Charsets.UTF_8)
        val cur = if (append && target.exists()) target.length() else 0L
        require(cur + bytes.size <= maxFileBytes) { "Límite de tamaño (500 KB)." }
        target.parentFile?.mkdirs()
        if (append) target.appendText(content, Charsets.UTF_8) else target.writeText(content, Charsets.UTF_8)
        "${if (append) "Anexado en" else "Guardado"} ${relativeOf(target)} (${target.length()} bytes)."
    }

    fun writeFile(relativePath: String, content: String, append: Boolean = false): Result<String> =
        writeFileFromCwd(relativePath, content, append)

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
        val start = resolveFromCwd(relativePath) ?: return "Ruta fuera del workspace."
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

    fun savePlaybook(rawId: String, name: String, description: String, steps: List<PlaybookStep>): Result<PlaybookSummary> = runCatching {
        val safeId = rawId.trim().lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9_-]"""), "_").trim('_').take(40)
        require(safeId.isNotBlank()) { "ID de playbook inválido." }
        require(steps.isNotEmpty() && steps.size <= 12) { "Un playbook debe tener entre 1 y 12 pasos." }
        val stepsArr = JSONArray()
        steps.forEach { step ->
            stepsArr.put(JSONObject().put("kind", step.kind).put("command", step.command).put("args_json", step.argsJson))
        }
        val obj = JSONObject().put("id", safeId).put("name", name.ifBlank { safeId })
            .put("description", description.ifBlank { "Rutina automatizada" }).put("steps", stepsArr)
        val file = File(playbooksDir, "$safeId.json")
        file.writeText(obj.toString(2), Charsets.UTF_8)
        PlaybookSummary(safeId, obj.getString("name"), obj.getString("description"), steps.size, relativeOf(file))
    }

    fun loadPlaybookSteps(idOrName: String): Pair<PlaybookSummary, List<PlaybookStep>>? {
        val needle = idOrName.trim().lowercase(Locale.ROOT)
        for (file in playbooksDir.listFiles { f -> f.isFile && f.extension.equals("json", true) }.orEmpty()) {
            val parsed = runCatching {
                val obj = JSONObject(file.readText())
                val id = obj.optString("id", file.nameWithoutExtension)
                val name = obj.optString("name", id)
                if (id.lowercase(Locale.ROOT) == needle || name.lowercase(Locale.ROOT).contains(needle)) {
                    val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                    val steps = buildList {
                        for (i in 0 until stepsArr.length()) {
                            val s = stepsArr.optJSONObject(i) ?: continue
                            add(PlaybookStep(s.optString("kind", "shell"), s.optString("command"), s.optString("args_json", "{}")))
                        }
                    }
                    PlaybookSummary(id, name, obj.optString("description"), steps.size, relativeOf(file)) to steps
                } else null
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    fun generateUbuntuBridgeScript(): String {
        val file = File(scriptsDir, "setup_ubuntu_termux.sh")
        if (!file.exists()) {
            UbuntuAssetsBootstrap.ensureExtracted(context, rootDir, scriptsDir)
        }
        return buildString {
            appendLine("Script Ubuntu 24.04 compilado en APK y extraído en ${relativeOf(file)}.")
            appendLine("Pasos para Ubuntu ARM64 completo en Termux (sin root):")
            appendLine("1. Instala Termux (F-Droid o GitHub oficial).")
            appendLine("2. Ejecuta: pkg install -y proot-distro && proot-distro install ubuntu")
            appendLine("3. Entra con: proot-distro login ubuntu")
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
                historyFile.writeText(existing.takeLast(maxHistoryLines).joinToString("\n") + "\n", Charsets.UTF_8)
            }
        }
    }

    private fun checkTermux(): Pair<Boolean, String> = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo("com.termux", PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo("com.termux", 0)
        }
        true to (info.versionName ?: "instalado")
    }.getOrDefault(false to "")

    private fun listDirectory(relativePath: String, showHidden: Boolean, longFormat: Boolean): String {
        val target = resolveFromCwd(relativePath) ?: return "Ruta inválida."
        if (!target.exists() || !target.isDirectory) return "(directorio no encontrado)"
        val fmt = SimpleDateFormat("MMM dd HH:mm", Locale.ROOT)
        val items = target.listFiles()
            ?.filter { it != historyFile && (showHidden || !it.name.startsWith(".")) }
            ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
            .orEmpty()
        if (items.isEmpty()) return "(directorio vacío)"
        return items.joinToString("\n") { f ->
            if (longFormat) {
                val perms = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
                "$perms  ${formatBytes(if (f.isDirectory) 0 else f.length()).padStart(8)}  ${fmt.format(Date(f.lastModified()))}  ${f.name}${if (f.isDirectory) "/" else ""}"
            } else {
                val kind = if (f.isDirectory) "DIR " else "FILE"
                "$kind  ${formatBytes(if (f.isDirectory) 0 else f.length()).padStart(8)}  ${f.name}${if (f.isDirectory) "/" else ""}"
            }
        }
    }

    private fun buildTree(relativePath: String): String {
        val target = resolveFromCwd(relativePath) ?: return "Ruta inválida."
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
                if (child.isDirectory) walk(child, prefix + if (last) "    " else "|   ")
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
            appendLine("Ubuntu Userland Layer: ${env.ubuntuLayerVersion} (compilado en APK)")
            appendLine("Kernel: ${env.kernelRelease} · Arquitectura: ${env.architecture} · CPU: ${env.cpuCores} núcleos")
            appendLine("RAM: ${env.ramAvailableMb} MB libre / ${env.ramTotalMb} MB total")
            appendLine(String.format(Locale.US, "Disco: %.2f GB libre / %.2f GB total", env.diskFreeGb, env.diskTotalGb))
            appendLine("CWD: ${env.currentDir} · Workspace: ${env.workspaceFilesCount} archivos (${formatBytes(env.workspaceBytes)})")
            appendLine("Shizuku: ${if (env.shizukuConnected) "CONECTADO (UID ${env.shizukuUid})" else "no conectado"}")
        }.trim()
    }

    private fun buildEnvText(): String = envVars.toSortedMap().entries.joinToString("\n") { "${it.key}=${it.value}" }

    private suspend fun buildUbuntuStatusReport(): String {
        val env = getEnvironmentSnapshot()
        return buildString {
            appendLine("Ubuntu ${env.ubuntuLayerVersion} — Fuente única de terminal en C.A.P.I.T.A.I.N.:")
            appendLine("- Capa compilada en APK (.ubuntu/): ACTIVA (${ShellPolicyGuard.allBuiltinNames().size} comandos)")
            appendLine("- Almacenamiento real (/mnt/storage): ${if (env.mountedStorageReady) "MONTADO (${env.mountedStorageName})" else "sin montar (pulsa 'Montar carpeta')"}")
            appendLine("- Shell avanzada: pipes (|), cadenas (&&, ||, ;), redirección (>, >>), \$VARS, alias, sed -i, mkscript, sh/bash/source y curl HTTPS")
            appendLine("- Directorio actual: ${env.currentDir}")
            appendLine("- Puente Android (Shizuku): ${if (env.shizukuConnected) "CONECTADO (UID ${env.shizukuUid})" else "desconectado"}")
            appendLine("- Termux (Ubuntu ARM64 nativo PRoot): ${if (env.termuxInstalled) "DETECTADO (${env.termuxVersion})" else "no instalado"}")
            appendLine()
            appendLine("Verificación real: Esta compilación empaqueta el entorno Ubuntu/GNU en Kotlin + assets/ubuntu/ y monta tu almacenamiento real vía SAF (sin permisos invasivos). Por seguridad W^X de Android, los binarios ELF nativos (python3, git, gcc) requieren Termux + PRoot ('ubuntu setup').")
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
        for (part in dotPath.split(".").filter { it.isNotBlank() }) {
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
        val sb = StringBuilder("Filas de datos: ${rows.size} · Columnas: ${headers.size}\n")
        headers.forEachIndexed { idx, col ->
            val values = rows.mapNotNull { it.getOrNull(idx)?.toDoubleOrNull() }
            if (values.isNotEmpty()) {
                sb.appendLine(String.format(Locale.US, "- %s: min=%.2f max=%.2f prom=%.2f suma=%.2f", col, values.min(), values.max(), values.average(), values.sum()))
            } else {
                sb.appendLine("- $col: ${rows.mapNotNull { it.getOrNull(idx) }.filter { it.isNotBlank() }.toSet().size} distintos")
            }
        }
        return sb.toString().trim()
    }

    private fun zipPath(destRel: String, srcRel: String): String {
        val src = resolveFromCwd(srcRel) ?: throw SecurityException("Origen inválido.")
        val dest = resolveFromCwd(destRel) ?: throw SecurityException("Destino inválido.")
        require(src.exists()) { "No existe: $srcRel" }
        dest.parentFile?.mkdirs()
        var count = 0
        ZipOutputStream(FileOutputStream(dest)).use { zos ->
            val files = if (src.isFile) listOf(src) else src.walkTopDown().filter { it.isFile && it != dest && it != historyFile }.toList()
            for (f in files) {
                zos.putNextEntry(ZipEntry(if (src.isFile) f.name else f.relativeTo(src).path))
                FileInputStream(f).use { it.copyTo(zos) }
                zos.closeEntry()
                count++
            }
        }
        return "ZIP creado: ${relativeOf(dest)} ($count archivos, ${formatBytes(dest.length())})."
    }

    private fun unzipPath(zipRel: String, destRel: String): String {
        val zipFile = requireExistingFileCwd(zipRel) ?: throw IllegalArgumentException("ZIP no encontrado.")
        val destDir = resolveFromCwd(destRel.ifBlank { zipFile.nameWithoutExtension }) ?: throw SecurityException("Destino inválido.")
        destDir.mkdirs()
        val destCanonical = destDir.canonicalFile.path
        var extracted = 0
        var totalWritten = 0L
        ZipInputStream(FileInputStream(zipFile)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val outFile = File(destDir, entry.name).canonicalFile
                if (!outFile.path.startsWith(destCanonical + File.separator)) throw SecurityException("Entrada ZIP insegura.")
                if (entry.isDirectory) outFile.mkdirs()
                else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { out ->
                        val buf = ByteArray(4096)
                        while (true) {
                            val r = zis.read(buf)
                            if (r <= 0) break
                            totalWritten += r
                            if (totalWritten > 5_000_000L) throw IllegalStateException("ZIP supera límite de 5 MB.")
                            out.write(buf, 0, r)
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
        appendLine("Ubuntu 24.04 LTS — Fuente única de terminal:")
        appendLine("  Sintaxis:  |  &&  ||  ;  >  >>  <  2>&1  \$VAR  \$?  \$(cmd)  alias (.capitainrc)")
        appendLine("  Storage:   mount | umount | cd /mnt/storage | find /mnt/storage <txt> | grep <txt> /mnt/storage")
        appendLine("  Archivos:  cd | pwd | ls [-la] | ll | la | tree | touch | mkdir | cp | mv | rm | stat | du")
        appendLine("  Scripts:   mkscript | chmod +x | sh <arch.sh> [args] | if/else/fi | for/in/do/done | exit")
        appendLine("  Edición:   write | append | tee [-a] | diff | xargs | sed [-i] | cat | head | tail | wc | sort | uniq | cut | tr | rev | nl | seq")
        appendLine("  Red/Sys:   curl [-X|-d|-H|-o|-s] https://... | neofetch | ubuntu | apt list | sysinfo | motd")
        appendLine("  Datos:     calc | json | csv | hash | base64 enc|dec | zip | unzip | playbooks | history")
        appendLine("  Android:   df -h | free -m | ps | dumpsys battery | getprop | ip addr | logcat -d -t 25 (vía Shizuku)")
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

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }

    private fun truncate(text: String): String =
        if (text.length <= maxOutputChars) text else text.take(maxOutputChars) + "\n... [salida truncada]"
}
