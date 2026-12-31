package com.example.shell

import java.io.File

enum class ShellCommandTier {
    WORKSPACE_BUILTIN,
    SHIZUKU_READ,
    BLOCKED
}

data class ShellPolicyDecision(
    val tier: ShellCommandTier,
    val argv: List<String> = emptyList(),
    val reason: String = ""
)

object ShellPolicyGuard {
    private val readOnlyExecutables = setOf(
        "uname", "id", "whoami", "pwd", "date", "uptime", "df", "free",
        "ps", "top", "getprop", "dumpsys", "pm", "settings", "ip",
        "ls", "stat", "which", "toybox", "echo", "logcat", "cat"
    )

    private val blockedSubstrings = listOf(
        "/data/user/", "/data/data/", "rm -rf", "mkfs", "dd ",
        "reboot", "shutdown", "fastboot", "flash", "insmod", "rmmod",
        "setenforce", "iptables", "mount ", "umount", "chown ", "chmod ",
        "pm clear", "pm uninstall", "su ", "sudo ", "passwd", "shadow",
        "sqlite3", "content query", "am startservice", "kill -9 1"
    )

    private val sensitiveAppKeywords = listOf(
        "bank", "banco", "wallet", "pay", "paypal", "binance", "coinbase",
        "bitwarden", "1password", "keepass", "lastpass", "authenticator", "authy"
    )

    private val allowedDumpsysServices = setOf(
        "battery", "meminfo", "cpuinfo", "thermalservice", "diskstats",
        "connectivity", "wifi", "power", "display", "activity", "deviceidle",
        "notification", "package", "surfaceflinger", "audio", "bluetooth_manager"
    )

    private val allowedCatPrefixes = listOf(
        "/proc/version", "/proc/cpuinfo", "/proc/meminfo", "/proc/loadavg",
        "/proc/uptime", "/proc/stat", "/system/build.prop"
    )

    private val allowedLsPrefixes = listOf(
        "/sdcard", "/storage/emulated/0", "/system/bin", "/proc"
    )

    private val allowedGetpropSafeRegex = Regex("""^[a-zA-Z0-9._-]{1,80}$""")
    private val allowedSettingKeyRegex = Regex("""^[a-zA-Z0-9._-]{1,80}$""")
    private val allowedNamespaces = setOf("system", "global", "secure")

    private val builtinCommands = setOf(
        "help", "ls", "ll", "la", "tree", "cat", "write", "append", "mkdir", "touch",
        "cp", "mv", "rm", "find", "grep", "head", "tail", "wc", "stat", "du",
        "sort", "uniq", "cut", "tr", "rev", "sed", "seq", "nl", "dirname", "basename",
        "tee", "diff", "xargs", "exit", "return",
        "sha256", "hash", "base64", "calc", "json", "csv", "zip", "unzip",
        "sysinfo", "neofetch", "screenfetch", "env", "printenv", "export", "unset",
        "alias", "unalias", "cd", "pwd", "which", "type", "sleep", "true", "false",
        "sh", "bash", "source", "mkscript", "chmod", "mount", "umount",
        "curl", "apt", "ubuntu", "termux", "playbooks",
        "run", "history", "clear", "echo", "date", "whoami", "id", "uname", "motd"
    )

    fun isBuiltin(firstToken: String): Boolean = firstToken.lowercase() in builtinCommands

    fun allBuiltinNames(): List<String> = builtinCommands.sorted()

    fun classifyForShizuku(rawCommand: String): ShellPolicyDecision {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) {
            return ShellPolicyDecision(ShellCommandTier.BLOCKED, reason = "Comando vacío.")
        }
        val lower = trimmed.lowercase()
        if (lower.contains("|") || lower.contains("&&") || lower.contains("||") ||
            lower.contains(";") || lower.contains("`") || lower.contains("$(") ||
            lower.contains(">") || lower.contains("<")
        ) {
            return ShellPolicyDecision(
                ShellCommandTier.BLOCKED,
                reason = "Por seguridad no se permiten encadenamientos ni redirecciones libres (|, ;, &&, >, <, \$(...)). Usa comandos directos o playbooks."
            )
        }
        if (blockedSubstrings.any { lower.contains(it) }) {
            return ShellPolicyDecision(
                ShellCommandTier.BLOCKED,
                reason = "Comando bloqueado por política de integridad y privacidad del dispositivo."
            )
        }
        if (sensitiveAppKeywords.any { lower.contains(it) }) {
            return ShellPolicyDecision(
                ShellCommandTier.BLOCKED,
                reason = "Acceso bloqueado a datos de aplicaciones financieras o gestores de credenciales."
            )
        }
        val argv = tokenize(trimmed)
        if (argv.isEmpty()) {
            return ShellPolicyDecision(ShellCommandTier.BLOCKED, reason = "No se pudo interpretar el comando.")
        }
        val exe = argv.first().lowercase()
        if (exe !in readOnlyExecutables) {
            return ShellPolicyDecision(
                ShellCommandTier.BLOCKED,
                reason = "Ejecutable '$exe' no permitido en la consola directa. Usa 'help' para comandos de espacio de trabajo o herramientas tipadas de C.A.P.I.T.A.I.N."
            )
        }
        return when (exe) {
            "dumpsys" -> {
                val svc = argv.getOrNull(1)?.lowercase().orEmpty()
                if (svc !in allowedDumpsysServices) {
                    ShellPolicyDecision(
                        ShellCommandTier.BLOCKED,
                        reason = "Servicio dumpsys '$svc' no incluido en la lista segura."
                    )
                } else {
                    ShellPolicyDecision(ShellCommandTier.SHIZUKU_READ, argv = argv)
                }
            }
            "pm" -> {
                val sub = argv.getOrNull(1)?.lowercase().orEmpty()
                if (sub != "list" && sub != "path") {
                    ShellPolicyDecision(
                        ShellCommandTier.BLOCKED,
                        reason = "En consola solo se permite 'pm list' o 'pm path'."
                    )
                } else {
                    ShellPolicyDecision(ShellCommandTier.SHIZUKU_READ, argv = argv)
                }
            }
            "settings" -> {
                val sub = argv.getOrNull(1)?.lowercase().orEmpty()
                val ns = argv.getOrNull(2)?.lowercase().orEmpty()
                val key = argv.getOrNull(3).orEmpty()
                if (sub != "get" || ns !in allowedNamespaces || !allowedSettingKeyRegex.matches(key)) {
                    ShellPolicyDecision(
                        ShellCommandTier.BLOCKED,
                        reason = "En consola solo se permite lectura segura: settings get <system|global|secure> <clave>."
                    )
                } else {
                    ShellPolicyDecision(ShellCommandTier.SHIZUKU_READ, argv = argv)
                }
            }
            "cat" -> {
                val path = argv.getOrNull(1).orEmpty()
                if (allowedCatPrefixes.none { path == it }) {
                    ShellPolicyDecision(
                        ShellCommandTier.BLOCKED,
                        reason = "En Shizuku 'cat' solo permite archivos de diagnóstico del sistema (/proc/*, /system/build.prop). Para archivos propios usa el workspace local."
                    )
                } else {
                    ShellPolicyDecision(ShellCommandTier.SHIZUKU_READ, argv = argv)
                }
            }
            "ls" -> {
                val path = argv.getOrNull(1).orEmpty()
                if (path.isNotBlank() && allowedLsPrefixes.none { path.startsWith(it) }) {
                    ShellPolicyDecision(
                        ShellCommandTier.BLOCKED,
                        reason = "Ruta fuera de directorios permitidos."
                    )
                } else {
                    ShellPolicyDecision(ShellCommandTier.SHIZUKU_READ, argv = argv)
                }
            }
            "getprop" -> {
                val key = argv.getOrNull(1)
                if (key != null && !allowedGetpropSafeRegex.matches(key)) {
                    ShellPolicyDecision(ShellCommandTier.BLOCKED, reason = "Nombre de propiedad inválido.")
                } else {
                    ShellPolicyDecision(ShellCommandTier.SHIZUKU_READ, argv = argv)
                }
            }
            "ip" -> {
                val sub = argv.getOrNull(1)?.lowercase().orEmpty()
                if (sub !in setOf("addr", "address", "route", "link")) {
                    ShellPolicyDecision(ShellCommandTier.BLOCKED, reason = "En 'ip' solo se permite addr, route o link.")
                } else {
                    ShellPolicyDecision(ShellCommandTier.SHIZUKU_READ, argv = argv)
                }
            }
            "top" -> {
                ShellPolicyDecision(ShellCommandTier.SHIZUKU_READ, argv = listOf("top", "-b", "-n", "1"))
            }
            "logcat" -> {
                val count = argv.indexOf("-t").takeIf { it >= 0 }?.let { argv.getOrNull(it + 1)?.toIntOrNull() } ?: 40
                val safeCount = count.coerceIn(5, 120)
                ShellPolicyDecision(
                    ShellCommandTier.SHIZUKU_READ,
                    argv = listOf("logcat", "-d", "-t", safeCount.toString())
                )
            }
            else -> ShellPolicyDecision(ShellCommandTier.SHIZUKU_READ, argv = argv)
        }
    }

    fun resolveConfinedPath(rootDir: File, relativePath: String): File? {
        val clean = relativePath.trim().removePrefix("/")
        val base = rootDir.canonicalFile
        val target = if (clean.isEmpty() || clean == ".") base else File(base, clean).canonicalFile
        val basePath = base.path
        val targetPath = target.path
        return if (targetPath == basePath || targetPath.startsWith(basePath + File.separator)) {
            target
        } else {
            null
        }
    }

    fun tokenize(input: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var quoteChar = '\u0000'
        var escaped = false
        for (ch in input) {
            when {
                escaped -> {
                    current.append(ch)
                    escaped = false
                }
                ch == '\\' -> escaped = true
                inQuotes && ch == quoteChar -> inQuotes = false
                !inQuotes && (ch == '"' || ch == '\'') -> {
                    inQuotes = true
                    quoteChar = ch
                }
                !inQuotes && ch.isWhitespace() -> {
                    if (current.isNotEmpty()) {
                        result.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) {
            result.add(current.toString())
        }
        return result
    }
}
