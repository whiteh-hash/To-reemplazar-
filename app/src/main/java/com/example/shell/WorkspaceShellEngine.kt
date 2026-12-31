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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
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
    private val maxOutputChars = 8_000
    private val maxFileBytes = 512_000L
    private val maxHistoryLines = 120

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile private var currentRelDir: String = ""
    private val envVars = ConcurrentHashMap<String, String>()
    private val aliases = ConcurrentHashMap<String, String>()

    init {
        UbuntuAssetsBootstrap.ensureExtracted(context, rootDir, scriptsDir)
        seedDefaultsIfNeeded()
        seedShellState()
    }

    private fun seedShellState() {
        envVars["USER"] = "capitain"
        envVars["HOSTNAME"] = "ubuntu-s20"
        envVars["HOME"] = "/workspace"
        envVars["PWD"] = "/workspace"
        envVars["SHELL"] = "/bin/capitain-sh"
        envVars["TERM"] = "xterm-256color"
        envVars["UBUNTU_VERSION"] = UbuntuAssetsBootstrap.readUbuntuPrettyName(rootDir)
        envVars["PATH"] = "/workspace/scripts:/usr/local/bin:/usr/bin:/bin"
        envVars["LANG"] = "es_419.UTF-8"

        aliases["ll"] = "ls -la"
        aliases["la"] = "ls -a"
        aliases[".."] = "cd .."
        aliases["cls"] = "clear"
        aliases["u"] = "ubuntu"
        aliases["gs"] = "sysinfo"
        aliases["nf"] = "neofetch"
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

    fun getCurrentPromptDir(): String = if (currentRelDir.isEmpty()) "~" else "~/$currentRelDir"

    fun getAutocompleteSuggestions(prefix: String): List<String> {
        val trimmed = prefix.trimStart()
        val lastWord = trimmed.substringAfterLast(' ')
        if (trimmed.isEmpty() || !trimmed.contains(' ')) {
            val commands = (ShellPolicyGuard.allBuiltinNames() + aliases.keys).distinct().sorted()
            return if (lastWord.isEmpty()) listOf("neofetch", "ls -la", "apt list", "ubuntu", "tree", "help")
            else commands.filter { it.startsWith(lastWord, ignoreCase = true) }.take(8)
        }
        val dirFile = resolveFromCwd(lastWord.substringBeforeLast('/', "")) ?: return emptyList()
        val namePrefix = if (lastWord.contains('/')) lastWord.substringAfterLast('/') else lastWord
        val baseDirPrefix = if (lastWord.contains('/')) lastWord.substringBeforeLast('/') + "/" else ""
        val children = dirFile.listFiles()?.filter { it != historyFile }?.sortedBy { it.name.lowercase() }.orEmpty()
        return children
            .filter { namePrefix.isEmpty() || it.name.startsWith(namePrefix, ignoreCase = true) }
            .take(8)
            .map { baseDirPrefix + it.name + if (it.isDirectory) "/" else "" }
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
            ubuntuBridgeScriptReady = bridgeScript.exists(),
            currentDir = getCurrentPromptDir(),
            ubuntuLayerVersion = UbuntuAssetsBootstrap.readUbuntuPrettyName(rootDir),
            aliasesCount = aliases.size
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
                output = "Escribe 'help' para comandos Ubuntu/GNU o 'neofetch' para ver el entorno.",
                source = "UBUNTU-SH",
                isError = false,
                durationMs = 0L
            )
        }
        if (recordHistory && !trimmed.equals("clear", ignoreCase = true) && !trimmed.equals("cls", ignoreCase = true)) {
            appendHistory(trimmed)
        }
        val (out, src, isErr) = executeChain(trimmed, allowShizuku)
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

    private suspend fun executeChain(rawLine: String, allowShizuku: Boolean): Triple<String, String, Boolean> {
        val segments = AdvancedShellParser.splitChain(rawLine)
        if (segments.isEmpty()) return Triple("", "UBUNTU-SH", false)
        val outputs = mutableListOf<String>()
        var lastFailed = false
        var lastSource = "UBUNTU-SH"
        for (seg in segments) {
            val shouldRun = when (seg.runCondition) {
                ChainOperator.NONE, ChainOperator.ALWAYS -> true
                ChainOperator.AND -> !lastFailed
                ChainOperator.OR -> lastFailed
            }
            if (!shouldRun) continue
            val res = executePipeline(seg.command, allowShizuku)
            if (res.second == "CLEAR") return res
            if (res.first.isNotEmpty()) outputs.add(res.first)
            lastSource = res.second
            lastFailed = res.third
        }
        val sourceTag = if (segments.size > 1) "UBUNTU-CHAIN" else lastSource
        return Triple(outputs.joinToString("\n"), sourceTag, lastFailed)
    }

    private suspend fun executePipeline(rawPipe: String, allowShizuku: Boolean): Triple<String, String, Boolean> {
        val stages = AdvancedShellParser.splitPipeline(rawPipe)
        if (stages.isEmpty()) return Triple("", "UBUNTU-SH", false)
        var stdin: String? = null
        var lastOut = ""
        var lastSource = "UBUNTU-SH"
        var lastErr = false
        for (stageRaw in stages) {
            val expandedVars = AdvancedShellParser.expandVariables(stageRaw, envVars)
            val parsed = AdvancedShellParser.parseRedirection(expandedVars)
            val expandedCmd = AdvancedShellParser.expandAlias(parsed.rawCommand, aliases)
            val res = executeSingleStage(expandedCmd, stdin, allowShizuku)
            if (res.second == "CLEAR") return res
            lastOut = res.first
            lastSource = res.second
            lastErr = res.third
            if (parsed.redirectFile != null && !lastErr) {
                val writeRes = writeFileFromCwd(parsed.redirectFile, lastOut + if (lastOut.endsWith("\n") || lastOut.isEmpty()) "" else "\n", parsed.redirectAppend)
                if (writeRes.isFailure) {
                    return Triple(writeRes.exceptionOrNull()?.message ?: "Error al redirigir salida.", "POLICY", true)
                }
                lastOut = ""
                lastSource = "REDIRECT"
            }
            stdin = lastOut
        }
        val finalSource = if (stages.size > 1 && !lastErr) "PIPELINE" else lastSource
        return Triple(lastOut, finalSource, lastErr)
    }

    private suspend fun executeSingleStage(
        command: String,
        stdin: String?,
        allowShizuku: Boolean
    ): Triple<String, String, Boolean> {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return Triple("", "UBUNTU-SH", false)
        val tokens = ShellPolicyGuard.tokenize(trimmed)
        val cmd = tokens.firstOrNull()?.lowercase().orEmpty()
        val args = if (tokens.size > 1) tokens.drop(1) else emptyList()

        // Inline VAR=value assignment without export
        if (tokens.size == 1 && cmd.contains('=') && cmd.substringBefore('=').matches(Regex("""^[a-z_][a-z0-9_]*$"""))) {
            val k = trimmed.substringBefore('=').trim()
            val v = trimmed.substringAfter('=').trim().trim('"', '\'')
            envVars[k] = v
            return Triple("", "UBUNTU-SH", false)
        }

        val isSystemPathRead = cmd in setOf("ls", "cat") && stdin == null &&
            args.firstOrNull()?.let { it.startsWith("/proc") || it.startsWith("/system") || it.startsWith("/sdcard") || it.startsWith("/storage") } == true

        return when {
            isSystemPathRead -> executeShizukuRead(trimmed, allowShizuku)
            ShellPolicyGuard.isBuiltin(cmd) -> executeBuiltin(cmd, args, trimmed, stdin, allowShizuku)
            else -> executeShizukuRead(trimmed, allowShizuku)
        }
    }

    private suspend fun executeShizukuRead(rawCommand: String, allowShizuku: Boolean): Triple<String, String, Boolean> {
        val decision = ShellPolicyGuard.classifyForShizuku(rawCommand)
        if (decision.tier == ShellCommandTier.BLOCKED) return Triple(decision.reason, "POLICY", true)
        if (!allowShizuku) return Triple("Comando del sistema bloqueado: falta consentimiento de Diagnóstico.", "POLICY", true)
        val snap = shizuku.refreshState()
        if (!snap.isConnected) {
            return Triple(
                "Comando '$rawCommand' no es built-in y Shizuku no está conectado. Usa 'help' o 'apt list'.",
                "UBUNTU-SH",
                true
            )
        }
        return shizuku.execArgv(decision.argv.toTypedArray()).fold(
            onSuccess = { out -> Triple(out.ifBlank { "OK" }, "SHIZUKU · UID ${snap.uid}", false) },
            onFailure = { err -> Triple(err.message ?: "Error Shizuku.", "SHIZUKU", true) }
        )
    }

    private suspend fun executeBuiltin(
        cmd: String,
        args: List<String>,
        raw: String,
        stdin: String?,
        allowShizuku: Boolean
    ): Triple<String, String, Boolean> = runCatching {
        when (cmd) {
            "help" -> Triple(buildHelpText(), "UBUNTU-SH", false)
            "motd" -> {
                val f = File(rootDir, ".ubuntu/motd")
                Triple(if (f.exists()) f.readText() else "Ubuntu 24.04 Userland Shell listo.", "UBUNTU-SH", false)
            }
            "neofetch", "screenfetch" -> Triple(buildNeofetch(), "UBUNTU-24.04", false)
            "pwd" -> Triple(if (currentRelDir.isEmpty()) "/workspace" else "/workspace/$currentRelDir", "UBUNTU-SH", false)
            "cd" -> {
                val targetArg = args.firstOrNull().orEmpty().ifBlank { "~" }
                val next = when {
                    targetArg == "~" || targetArg == "/" -> rootDir.canonicalFile
                    targetArg == ".." -> (resolveFromCwd("..") ?: rootDir.canonicalFile)
                    else -> resolveFromCwd(targetArg)
                } ?: return@runCatching Triple("cd: ruta fuera del workspace.", "POLICY", true)
                if (!next.exists() || !next.isDirectory) return@runCatching Triple("cd: no existe el directorio '$targetArg'", "UBUNTU-SH", true)
                currentRelDir = relativeOf(next)
                envVars["PWD"] = if (currentRelDir.isEmpty()) "/workspace" else "/workspace/$currentRelDir"
                Triple("", "UBUNTU-SH", false)
            }
            "whoami" -> {
                val snap = shizuku.snapshot.value
                Triple(if (snap.isConnected) "capitain (shizuku uid=${snap.uid})" else "capitain", "UBUNTU-SH", false)
            }
            "id" -> {
                val snap = shizuku.snapshot.value
                val uid = android.os.Process.myUid()
                Triple("uid=$uid(capitain) gid=$uid(capitain) shizuku=${if (snap.isConnected) snap.uid else "off"}", "UBUNTU-SH", false)
            }
            "uname" -> {
                val env = getEnvironmentSnapshot()
                if (args.contains("-r")) Triple(env.kernelRelease, "UBUNTU-SH", false)
                else Triple("Linux ubuntu-s20 ${env.kernelRelease} #1 SMP ${env.architecture} Android/${Build.VERSION.RELEASE} GNU/Linux-compat", "UBUNTU-SH", false)
            }
            "date" -> Triple(SimpleDateFormat("EEE MMM d HH:mm:ss z yyyy", Locale.forLanguageTag("es-419")).format(Date()), "UBUNTU-SH", false)
            "echo" -> {
                val noNewline = args.firstOrNull() == "-n"
                val txt = (if (noNewline) args.drop(1) else args).joinToString(" ")
                    .replace("\\n", "\n").replace("\\t", "\t")
                Triple(txt, "UBUNTU-SH", false)
            }
            "true" -> Triple("", "UBUNTU-SH", false)
            "false" -> Triple("", "UBUNTU-SH", true)
            "sleep" -> {
                val secs = args.firstOrNull()?.toDoubleOrNull()?.coerceIn(0.0, 3.0) ?: 0.5
                delay((secs * 1000).toLong())
                Triple("", "UBUNTU-SH", false)
            }
            "which", "type" -> {
                val q = args.firstOrNull()?.lowercase() ?: return@runCatching Triple("Uso: which <comando>", "UBUNTU-SH", true)
                val out = when {
                    aliases.containsKey(q) -> "$q: alias '${aliases[q]}'"
                    ShellPolicyGuard.isBuiltin(q) -> "/bin/capitain-sh:$q (built-in Ubuntu/GNU)"
                    else -> "which: $q no encontrado en el shell integrado (requiere Termux/PRoot o Shizuku)."
                }
                Triple(out, "UBUNTU-SH", !aliases.containsKey(q) && !ShellPolicyGuard.isBuiltin(q))
            }
            "dirname" -> {
                val p = args.firstOrNull() ?: return@runCatching Triple("Uso: dirname <ruta>", "UBUNTU-SH", true)
                Triple(p.trimEnd('/').substringBeforeLast('/', "."), "UBUNTU-SH", false)
            }
            "basename" -> {
                val p = args.firstOrNull() ?: return@runCatching Triple("Uso: basename <ruta>", "UBUNTU-SH", true)
                Triple(p.trimEnd('/').substringAfterLast('/'), "UBUNTU-SH", false)
            }
            "export" -> {
                val joined = args.joinToString(" ")
                if (!joined.contains('=')) return@runCatching Triple(buildEnvText(), "UBUNTU-SH", false)
                val k = joined.substringBefore('=').trim()
                val v = joined.substringAfter('=').trim().trim('"', '\'')
                if (k.matches(Regex("""^[A-Za-z_][A-Za-z0-9_]*$"""))) {
                    envVars[k] = v
                    Triple("export $k=$v", "UBUNTU-SH", false)
                } else Triple("export: identificador inválido '$k'", "UBUNTU-SH", true)
            }
            "unset" -> {
                args.forEach { envVars.remove(it) }
                Triple("", "UBUNTU-SH", false)
            }
            "env", "printenv" -> {
                val filterKey = args.firstOrNull()
                if (filterKey != null) Triple(envVars[filterKey].orEmpty(), "UBUNTU-SH", !envVars.containsKey(filterKey))
                else Triple(buildEnvText(), "UBUNTU-SH", false)
            }
            "alias" -> {
                val joined = args.joinToString(" ")
                if (joined.isBlank()) {
                    Triple(aliases.toSortedMap().entries.joinToString("\n") { "alias ${it.key}='${it.value}'" }, "UBUNTU-SH", false)
                } else if (joined.contains('=')) {
                    val k = joined.substringBefore('=').trim()
                    val v = joined.substringAfter('=').trim().trim('"', '\'')
                    aliases[k] = v
                    Triple("alias $k='$v'", "UBUNTU-SH", false)
                } else {
                    val v = aliases[joined]
                    if (v != null) Triple("alias $joined='$v'", "UBUNTU-SH", false)
                    else Triple("alias: $joined no encontrado", "UBUNTU-SH", true)
                }
            }
            "unalias" -> {
                args.forEach { aliases.remove(it) }
                Triple("", "UBUNTU-SH", false)
            }
            "ls", "ll", "la" -> {
                val flags = args.filter { it.startsWith("-") }.joinToString("") +
                    when (cmd) { "ll" -> "la"; "la" -> "a"; else -> "" }
                val target = args.firstOrNull { !it.startsWith("-") }.orEmpty()
                Triple(listDirectory(target, showHidden = flags.contains('a'), longFormat = flags.contains('l')), "WORKSPACE", false)
            }
            "tree" -> Triple(buildTree(args.firstOrNull().orEmpty()), "WORKSPACE", false)
            "touch" -> {
                val path = args.firstOrNull() ?: return@runCatching Triple("Uso: touch <archivo>", "WORKSPACE", true)
                val target = resolveFromCwd(path) ?: return@runCatching Triple("Ruta fuera del workspace.", "POLICY", true)
                target.parentFile?.mkdirs()
                if (!target.exists()) target.writeText("")
                else target.setLastModified(System.currentTimeMillis())
                Triple("OK: ${relativeOf(target)}", "WORKSPACE", false)
            }
            "cat" -> {
                val fileArgs = args.filterNot { it == "-" }
                if (fileArgs.isEmpty() && stdin != null) Triple(stdin, "WORKSPACE", false)
                else if (fileArgs.isEmpty()) Triple("Uso: cat <archivo>", "WORKSPACE", true)
                else {
                    val parts = fileArgs.map { p ->
                        val f = requireExistingFileCwd(p) ?: return@runCatching Triple("cat: $p: no encontrado", "WORKSPACE", true)
                        f.readText()
                    }
                    Triple(parts.joinToString("\n"), "WORKSPACE", false)
                }
            }
            "head" -> {
                val (count, rest) = parseLineCountFlag(args, 10)
                val text = readTextFromArgOrStdin(rest.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: head [-n N] <archivo>", "WORKSPACE", true)
                Triple(text.lines().take(count.coerceIn(1, 300)).joinToString("\n"), "WORKSPACE", false)
            }
            "tail" -> {
                val (count, rest) = parseLineCountFlag(args, 10)
                val text = readTextFromArgOrStdin(rest.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: tail [-n N] <archivo>", "WORKSPACE", true)
                Triple(text.lines().takeLast(count.coerceIn(1, 300)).joinToString("\n"), "WORKSPACE", false)
            }
            "wc" -> {
                val flag = args.firstOrNull { it.startsWith("-") }
                val fileArg = args.firstOrNull { !it.startsWith("-") }
                val text = readTextFromArgOrStdin(fileArg, stdin) ?: return@runCatching Triple("Uso: wc [-l|-w|-c] <archivo>", "WORKSPACE", true)
                val lines = if (text.isEmpty()) 0 else text.trimEnd('\n').lines().size
                val words = if (text.isBlank()) 0 else text.trim().split(Regex("""\s+""")).size
                val bytes = text.toByteArray(Charsets.UTF_8).size
                val out = when (flag) {
                    "-l" -> "$lines"
                    "-w" -> "$words"
                    "-c" -> "$bytes"
                    else -> "$lines líneas · $words palabras · $bytes bytes"
                }
                Triple(out, "WORKSPACE", false)
            }
            "sort" -> {
                val flags = args.filter { it.startsWith("-") }.joinToString("")
                val fileArg = args.firstOrNull { !it.startsWith("-") }
                val text = readTextFromArgOrStdin(fileArg, stdin) ?: return@runCatching Triple("Uso: sort [-r] [-n] [-u] <archivo>", "WORKSPACE", true)
                var lines = text.lines().filter { it.isNotEmpty() }
                lines = if (flags.contains('n')) lines.sortedBy { it.trim().toDoubleOrNull() ?: Double.MAX_VALUE } else lines.sorted()
                if (flags.contains('r')) lines = lines.reversed()
                if (flags.contains('u')) lines = lines.distinct()
                Triple(lines.joinToString("\n"), "UBUNTU-SH", false)
            }
            "uniq" -> {
                val countMode = args.contains("-c")
                val fileArg = args.firstOrNull { !it.startsWith("-") }
                val text = readTextFromArgOrStdin(fileArg, stdin) ?: return@runCatching Triple("Uso: uniq [-c] <archivo>", "WORKSPACE", true)
                val lines = text.lines().filter { it.isNotEmpty() }
                if (!countMode) {
                    val dedup = mutableListOf<String>()
                    lines.forEach { if (dedup.lastOrNull() != it) dedup.add(it) }
                    Triple(dedup.joinToString("\n"), "UBUNTU-SH", false)
                } else {
                    val counts = lines.groupingBy { it }.eachCount()
                    Triple(counts.entries.joinToString("\n") { "${it.value.toString().padStart(4)} ${it.key}" }, "UBUNTU-SH", false)
                }
            }
            "rev" -> {
                val text = readTextFromArgOrStdin(args.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: rev <archivo>", "UBUNTU-SH", true)
                Triple(text.lines().joinToString("\n") { it.reversed() }, "UBUNTU-SH", false)
            }
            "nl" -> {
                val text = readTextFromArgOrStdin(args.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: nl <archivo>", "UBUNTU-SH", true)
                Triple(text.lines().mapIndexed { i, l -> "${(i + 1).toString().padStart(4)}  $l" }.joinToString("\n"), "UBUNTU-SH", false)
            }
            "seq" -> {
                val start = if (args.size >= 2) args[0].toIntOrNull() ?: 1 else 1
                val end = (if (args.size >= 2) args[1] else args.getOrNull(0))?.toIntOrNull() ?: 10
                val safeRange = if (start <= end) (start..minOf(end, start + 200)).toList() else (start downTo maxOf(end, start - 200)).toList()
                Triple(safeRange.joinToString("\n"), "UBUNTU-SH", false)
            }
            "tr" -> {
                val from = args.getOrNull(0) ?: return@runCatching Triple("Uso: tr <de> <a>", "UBUNTU-SH", true)
                val to = args.getOrNull(1).orEmpty()
                val text = stdin ?: return@runCatching Triple("tr requiere entrada por pipe (|).", "UBUNTU-SH", true)
                Triple(text.replace(from, to), "UBUNTU-SH", false)
            }
            "cut" -> {
                val dIdx = args.indexOf("-d")
                val fIdx = args.indexOf("-f")
                val delim = if (dIdx >= 0) args.getOrNull(dIdx + 1) ?: "," else "\t"
                val fieldNum = (if (fIdx >= 0) args.getOrNull(fIdx + 1)?.toIntOrNull() else 1) ?: 1
                val fileArg = args.filterIndexed { idx, s ->
                    !s.startsWith("-") && idx != dIdx + 1 && idx != fIdx + 1
                }.firstOrNull()
                val text = readTextFromArgOrStdin(fileArg, stdin) ?: return@runCatching Triple("Uso: cut -d , -f 1 [archivo]", "UBUNTU-SH", true)
                val out = text.lines().joinToString("\n") { line ->
                    line.split(delim).getOrNull((fieldNum - 1).coerceAtLeast(0)).orEmpty()
                }
                Triple(out, "UBUNTU-SH", false)
            }
            "sed" -> {
                val expr = args.firstOrNull() ?: return@runCatching Triple("Uso: sed 's/viejo/nuevo/g' [archivo]", "UBUNTU-SH", true)
                val m = Regex("""^s/([^/]*)/([^/]*)/([g]?)$""").find(expr)
                    ?: return@runCatching Triple("sed soporta: s/viejo/nuevo/[g]", "UBUNTU-SH", true)
                val oldVal = m.groupValues[1]
                val newVal = m.groupValues[2]
                val global = m.groupValues[3] == "g"
                val text = readTextFromArgOrStdin(args.getOrNull(1), stdin) ?: return@runCatching Triple("Falta archivo o pipe.", "UBUNTU-SH", true)
                val out = text.lines().joinToString("\n") { line ->
                    if (global) line.replace(oldVal, newVal) else line.replaceFirst(oldVal, newVal)
                }
                Triple(out, "UBUNTU-SH", false)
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
                val term = positional.firstOrNull() ?: return@runCatching Triple("Uso: grep [-ivcn] <texto> [archivo]", "UBUNTU-SH", true)
                val targetPath = positional.getOrNull(1)
                if (targetPath == null && stdin != null) {
                    val matched = stdin.lines().mapIndexedNotNull { idx, line ->
                        val hit = line.contains(term, ignoreCase = ignoreCase)
                        val keep = if (invert) !hit else hit
                        if (keep) if (showLineNum) "${idx + 1}: $line" else line else null
                    }
                    val out = if (countOnly) "${matched.size}" else if (matched.isEmpty()) "(sin coincidencias)" else matched.joinToString("\n")
                    Triple(out, "UBUNTU-SH", false)
                } else {
                    Triple(searchFiles(term, targetPath.orEmpty()), "WORKSPACE", false)
                }
            }
            "write" -> {
                val path = args.firstOrNull() ?: return@runCatching Triple("Uso: write <archivo> <contenido>", "WORKSPACE", true)
                val content = raw.substringAfter(path).trimStart()
                if (content.isEmpty()) return@runCatching Triple("Contenido vacío.", "WORKSPACE", true)
                val msg = writeFileFromCwd(path, content, append = false).getOrElse { return@runCatching Triple(it.message ?: "Error", "WORKSPACE", true) }
                Triple(msg, "WORKSPACE", false)
            }
            "append" -> {
                val path = args.firstOrNull() ?: return@runCatching Triple("Uso: append <archivo> <texto>", "WORKSPACE", true)
                val content = raw.substringAfter(path).trimStart()
                val msg = writeFileFromCwd(path, content + "\n", append = true).getOrElse { return@runCatching Triple(it.message ?: "Error", "WORKSPACE", true) }
                Triple(msg, "WORKSPACE", false)
            }
            "mkdir" -> {
                val path = args.firstOrNull { !it.startsWith("-") } ?: return@runCatching Triple("Uso: mkdir <carpeta>", "WORKSPACE", true)
                val target = resolveFromCwd(path) ?: return@runCatching Triple("Ruta fuera del workspace.", "POLICY", true)
                target.mkdirs()
                Triple("Carpeta lista: ${relativeOf(target)}", "WORKSPACE", false)
            }
            "cp" -> {
                val srcPath = args.getOrNull(0)
                val dstPath = args.getOrNull(1)
                if (srcPath == null || dstPath == null) return@runCatching Triple("Uso: cp <origen> <destino>", "WORKSPACE", true)
                val src = requireExistingFileCwd(srcPath) ?: return@runCatching Triple("Origen no encontrado.", "WORKSPACE", true)
                val dst = resolveFromCwd(dstPath) ?: return@runCatching Triple("Destino inválido.", "POLICY", true)
                dst.parentFile?.mkdirs()
                src.copyTo(dst, overwrite = true)
                Triple("Copiado a ${relativeOf(dst)} (${dst.length()} bytes).", "WORKSPACE", false)
            }
            "mv" -> {
                val srcPath = args.getOrNull(0)
                val dstPath = args.getOrNull(1)
                if (srcPath == null || dstPath == null) return@runCatching Triple("Uso: mv <origen> <destino>", "WORKSPACE", true)
                val src = resolveFromCwd(srcPath) ?: return@runCatching Triple("Origen inválido.", "POLICY", true)
                val dst = resolveFromCwd(dstPath) ?: return@runCatching Triple("Destino inválido.", "POLICY", true)
                if (!src.exists() || src == rootDir.canonicalFile) return@runCatching Triple("Origen no encontrado o protegido.", "WORKSPACE", true)
                dst.parentFile?.mkdirs()
                src.copyRecursively(dst, overwrite = true)
                src.deleteRecursively()
                Triple("Movido a ${relativeOf(dst)}.", "WORKSPACE", false)
            }
            "rm" -> {
                val path = args.firstOrNull { !it.startsWith("-") } ?: return@runCatching Triple("Uso: rm <archivo_o_carpeta>", "WORKSPACE", true)
                val target = resolveFromCwd(path) ?: return@runCatching Triple("Ruta fuera del workspace.", "POLICY", true)
                if (target == rootDir.canonicalFile || !target.exists()) return@runCatching Triple("No existe o está protegido: $path", "WORKSPACE", true)
                target.deleteRecursively()
                Triple("Eliminado: ${relativeOf(target)}", "WORKSPACE", false)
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
            "stat" -> {
                val path = args.firstOrNull() ?: return@runCatching Triple("Uso: stat <ruta>", "WORKSPACE", true)
                val target = resolveFromCwd(path) ?: return@runCatching Triple("Ruta inválida.", "POLICY", true)
                if (!target.exists()) return@runCatching Triple("No existe: $path", "WORKSPACE", true)
                val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
                Triple("Ruta: ${relativeOf(target)}\nTipo: ${if (target.isDirectory) "directorio" else "archivo"}\nTamaño: ${target.length()} bytes\nModificado: ${fmt.format(Date(target.lastModified()))}", "WORKSPACE", false)
            }
            "du" -> {
                val files = rootDir.walkTopDown().filter { it.isFile && it != historyFile }.toList()
                val total = files.sumOf { it.length() }
                val biggest = files.sortedByDescending { it.length() }.take(6)
                    .joinToString("\n") { "  ${formatBytes(it.length()).padStart(9)}  ${relativeOf(it)}" }
                Triple("Workspace: ${files.size} archivos · ${formatBytes(total)}\n$biggest", "WORKSPACE", false)
            }
            "sh", "bash", "source" -> {
                val scriptPath = args.firstOrNull() ?: return@runCatching Triple("Uso: sh <script.sh>", "SCRIPT", true)
                val file = requireExistingFileCwd(scriptPath) ?: return@runCatching Triple("Script no encontrado: $scriptPath", "SCRIPT", true)
                runShellScript(file.readLines(), allowShizuku)
            }
            "curl" -> executeCurl(args)
            "apt" -> handleAptCommand(args)
            "sha256", "hash" -> {
                val arg = args.joinToString(" ")
                val text = if (arg.isBlank() && stdin != null) stdin else arg
                if (text.isBlank()) return@runCatching Triple("Uso: hash <archivo_o_texto>", "LOCAL", true)
                val maybeFile = resolveFromCwd(text)?.takeIf { it.isFile }
                val bytes = maybeFile?.readBytes() ?: text.toByteArray(Charsets.UTF_8)
                Triple("SHA-256:\n${sha256Hex(bytes)}", "UBUNTU-SH", false)
            }
            "base64" -> {
                val mode = args.firstOrNull()?.lowercase()
                val payload = args.drop(1).joinToString(" ").ifBlank { stdin.orEmpty() }
                when (mode) {
                    "enc", "-e" -> Triple(Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.NO_WRAP), "UBUNTU-SH", false)
                    "dec", "-d" -> Triple(String(Base64.decode(payload.trim(), Base64.DEFAULT), Charsets.UTF_8), "UBUNTU-SH", false)
                    else -> Triple("Uso: base64 enc|dec <texto>", "UBUNTU-SH", true)
                }
            }
            "calc" -> {
                val expr = args.joinToString(" ")
                SafeMathEvaluator.evaluate(expr).fold(
                    onSuccess = { v ->
                        val formatted = if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(Locale.US, "%.6f", v).trimEnd('0').trimEnd('.')
                        Triple("$expr = $formatted", "UBUNTU-SH", false)
                    },
                    onFailure = { e -> Triple(e.message ?: "Error de cálculo.", "UBUNTU-SH", true) }
                )
            }
            "json" -> {
                val text = readTextFromArgOrStdin(args.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: json <archivo.json> [ruta.clave]", "WORKSPACE", true)
                val keyPath = if (args.firstOrNull() != null && stdin == null) args.getOrNull(1).orEmpty() else args.firstOrNull().orEmpty()
                Triple(queryJson(text, keyPath), "WORKSPACE", false)
            }
            "csv" -> {
                val text = readTextFromArgOrStdin(args.firstOrNull(), stdin) ?: return@runCatching Triple("Uso: csv <archivo.csv>", "WORKSPACE", true)
                Triple(summarizeCsv(text), "WORKSPACE", false)
            }
            "zip" -> {
                val outPath = args.getOrNull(0)
                val srcPath = args.getOrNull(1)
                if (outPath == null || srcPath == null) return@runCatching Triple("Uso: zip <destino.zip> <origen>", "WORKSPACE", true)
                Triple(zipPath(outPath, srcPath), "WORKSPACE", false)
            }
            "unzip" -> {
                val zipPath = args.getOrNull(0) ?: return@runCatching Triple("Uso: unzip <archivo.zip> [destino]", "WORKSPACE", true)
                Triple(unzipPath(zipPath, args.getOrNull(1).orEmpty()), "WORKSPACE", false)
            }
            "sysinfo" -> Triple(buildSysInfoText(), "UBUNTU-24.04", false)
            "ubuntu", "termux" -> {
                if (args.firstOrNull()?.lowercase() == "setup") Triple(generateUbuntuBridgeScript(), "UBUNTU-BRIDGE", false)
                else Triple(buildUbuntuStatusReport(), "UBUNTU-BRIDGE", false)
            }
            "playbooks" -> {
                val list = listPlaybooks()
                if (list.isEmpty()) Triple("Sin playbooks guardados.", "PLAYBOOK", false)
                else Triple(list.joinToString("\n") { "- ${it.id}: ${it.name} (${it.stepsCount} pasos) — ${it.description}" }, "PLAYBOOK", false)
            }
            "history" -> {
                val hist = getHistory()
                if (hist.isEmpty()) Triple("Historial vacío.", "UBUNTU-SH", false)
                else Triple(hist.mapIndexed { idx, line -> "${idx + 1}. $line" }.joinToString("\n"), "UBUNTU-SH", false)
            }
            "clear" -> Triple("", "CLEAR", false)
            "run" -> Triple("Usa la pestaña Playbooks o pide por voz 'ejecuta playbook <id>'.", "PLAYBOOK", false)
            else -> Triple("Comando no reconocido. Escribe 'help'.", "UBUNTU-SH", true)
        }
    }.getOrElse { err -> Triple(err.message ?: "Error al ejecutar $cmd.", "UBUNTU-SH", true) }

    private suspend fun runShellScript(lines: List<String>, allowShizuku: Boolean): Triple<String, String, Boolean> {
        val output = mutableListOf<String>()
        var anyError = false
        for (rawLine in lines.take(80)) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val res = executeChain(line, allowShizuku)
            if (res.first.isNotBlank()) output.add(res.first)
            if (res.third) {
                anyError = true
                break
            }
        }
        return Triple(output.joinToString("\n"), "SCRIPT", anyError)
    }

    private fun executeCurl(args: List<String>): Triple<String, String, Boolean> {
        val url = args.firstOrNull { !it.startsWith("-") } ?: return Triple("Uso: curl https://ejemplo.com", "CURL", true)
        if (!url.startsWith("https://", ignoreCase = true)) {
            return Triple("curl: solo se permiten URLs https:// por seguridad.", "POLICY", true)
        }
        return runCatching {
            val req = Request.Builder().url(url).header("User-Agent", "CAPITAIN-UbuntuShell/2.0").get().build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                Triple("HTTP ${resp.code}\n${body.take(4000)}", "CURL", !resp.isSuccessful)
            }
        }.getOrElse { err -> Triple("curl: ${err.message ?: "error de red"}", "CURL", true) }
    }

    private fun handleAptCommand(args: List<String>): Triple<String, String, Boolean> {
        val sub = args.firstOrNull()?.lowercase().orEmpty()
        val manifestFile = File(rootDir, ".ubuntu/manifest.json")
        val manifest = runCatching { JSONObject(manifestFile.readText()) }.getOrNull()
        return when (sub) {
            "update" -> Triple("Índice local Ubuntu 24.04 (compilado en APK) sincronizado. Todos los paquetes built-in están al día.", "APT", false)
            "list", "" -> {
                val sb = StringBuilder("Paquetes compilados en el APK (Ubuntu 24.04 Userland):\n")
                val builtins = manifest?.optJSONArray("builtin_packages") ?: JSONArray()
                for (i in 0 until builtins.length()) {
                    val obj = builtins.optJSONObject(i) ?: continue
                    sb.appendLine("  [✓] ${obj.optString("name")} (${obj.optString("version")}) — ${obj.optString("commands")}")
                }
                sb.appendLine("\nPaquetes ARM64 nativos (requieren Termux + PRoot via 'ubuntu setup'):")
                val ext = manifest?.optJSONArray("termux_proot_packages") ?: JSONArray()
                for (i in 0 until ext.length()) {
                    val obj = ext.optJSONObject(i) ?: continue
                    sb.appendLine("  [ ] ${obj.optString("name")} — ${obj.optString("note")}")
                }
                Triple(sb.toString().trim(), "APT", false)
            }
            "install" -> {
                val pkg = args.getOrNull(1)?.lowercase() ?: return Triple("Uso: apt install <paquete>", "APT", true)
                Triple(
                    "Android W^X no permite descargar ni ejecutar binarios ELF externos dentro del APK.\nPara instalar '$pkg' nativo en Ubuntu 24.04 real:\n1) Ejecuta 'ubuntu setup'\n2) En Termux corre: proot-distro login ubuntu && apt install -y $pkg",
                    "APT",
                    false
                )
            }
            else -> Triple("Uso: apt list | apt update | apt install <paquete>", "APT", true)
        }
    }

    private suspend fun buildNeofetch(): String {
        val env = getEnvironmentSnapshot()
        return buildString {
            appendLine("            .-/+oossssoo+/-.               capitain@ubuntu-s20")
            appendLine("        `:+ssssssssssssssssss+:`           -------------------")
            appendLine("      -+ssssssssssssssssssyyssss+-         OS: Ubuntu ${env.ubuntuLayerVersion} (Compiled Layer)")
            appendLine("    .ossssssssssssssssssdMMMNysssso.       Host: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("   /ssssssssssshdmmNNmmyNMMMMhssssss/      Kernel: Linux ${env.kernelRelease} (${env.architecture})")
            appendLine("  +ssssssssshmydMMMMMMMNddddyssssssss+     Shell: capitain-sh 2.0 (${ShellPolicyGuard.allBuiltinNames().size} cmds)")
            appendLine(" /sssssssshNMMMyhhyyyyhmNMMMNhssssssss/    CPU: ${env.cpuCores} cores")
            appendLine(".ssssssssdMMMNhsssssssssshNMMMdssssssss.   RAM: ${env.ramAvailableMb} MB libre / ${env.ramTotalMb} MB")
            appendLine("+sssshhhyNMMNyssssssssssssyNMMMysssssss+   Disk: ${String.format(Locale.US, "%.1f GB libre", env.diskFreeGb)}")
            appendLine("ossyNMMMNyMMhsssssssssssssshmmmhssssssso   Shizuku: ${if (env.shizukuConnected) "UID ${env.shizukuUid}" else "off"} · Termux: ${if (env.termuxInstalled) env.termuxVersion else "no"}")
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
            return requireExistingFileCwd(fileArg)?.readText()
        }
        return stdin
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
            appendLine("Ubuntu ${env.ubuntuLayerVersion} en C.A.P.I.T.A.I.N.:")
            appendLine("- Capa compilada en APK (.ubuntu/): ACTIVA (${ShellPolicyGuard.allBuiltinNames().size} comandos GNU/Ubuntu)")
            appendLine("- Shell avanzada: pipes (|), encadenamiento (&&, ||, ;), redirección (>, >>), \$VARS, alias, scripts .sh y HTTPS curl")
            appendLine("- Directorio actual: ${env.currentDir}")
            appendLine("- Shizuku real Android: ${if (env.shizukuConnected) "CONECTADO (UID ${env.shizukuUid})" else "desconectado"}")
            appendLine("- Termux (Ubuntu ARM64 nativo PRoot): ${if (env.termuxInstalled) "DETECTADO (${env.termuxVersion})" else "no instalado"}")
            appendLine("- Bootstrap compilado: scripts/setup_ubuntu_termux.sh listo offline")
            appendLine()
            appendLine("Nota técnica: Por seguridad W^X de Android, los binarios ELF de Linux completos se ejecutan vía Termux+PRoot ('ubuntu setup'), mientras que toda la capa de shell Ubuntu/GNU de C.A.P.I.T.A.I.N. ya viene compilada e integrada en este APK.")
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
        appendLine("Ubuntu 24.04 Shell Avanzado (compilado en APK):")
        appendLine("  Sintaxis: cmd1 | cmd2   cmd1 && cmd2   cmd1 || cmd2   cmd1 ; cmd2")
        appendLine("            cmd > archivo   cmd >> archivo   \$VAR   export K=V   alias")
        appendLine("  Sistema:  neofetch | ubuntu | apt list | apt install <pkg> | sysinfo | motd")
        appendLine("  Archivos: cd | pwd | ls [-la] | ll | la | tree | touch | mkdir | cp | mv | rm | find | stat | du")
        appendLine("  Texto:    cat | head [-n N] | tail [-n N] | grep [-ivcn] | wc [-lwc] | sort [-rnu] | uniq [-c] | cut | tr | sed | rev | nl | seq")
        appendLine("  Scripts:  sh scripts/hello_pipeline.sh | source <arch.sh> | curl https://...")
        appendLine("  Datos:    calc <expr> | json <arch> [clave] | csv <arch> | hash | base64 enc|dec | zip | unzip")
        appendLine("  Android (Shizuku): df -h | free -m | ps | dumpsys battery | getprop | ip addr | logcat -d -t 25")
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
