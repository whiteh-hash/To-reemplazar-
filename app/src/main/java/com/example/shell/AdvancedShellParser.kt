package com.example.shell

enum class ChainOperator {
    NONE,
    ALWAYS,
    AND,
    OR
}

data class ShellChainSegment(
    val command: String,
    val runCondition: ChainOperator
)

data class ParsedStage(
    val rawCommand: String,
    val redirectFile: String? = null,
    val redirectAppend: Boolean = false,
    val inputFile: String? = null,
    val mergeStderr: Boolean = false
)

object AdvancedShellParser {
    fun splitChain(input: String): List<ShellChainSegment> {
        val result = mutableListOf<ShellChainSegment>()
        val buf = StringBuilder()
        var inSingle = false
        var inDouble = false
        var escaped = false
        var nextOp = ChainOperator.NONE
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                escaped -> {
                    buf.append(ch)
                    escaped = false
                    i++
                }
                ch == '\\' && !inSingle -> {
                    escaped = true
                    buf.append(ch)
                    i++
                }
                ch == '\'' && !inDouble -> {
                    inSingle = !inSingle
                    buf.append(ch)
                    i++
                }
                ch == '"' && !inSingle -> {
                    inDouble = !inDouble
                    buf.append(ch)
                    i++
                }
                !inSingle && !inDouble && ch == '&' && i + 1 < input.length && input[i + 1] == '&' -> {
                    val seg = buf.toString().trim()
                    if (seg.isNotEmpty()) result.add(ShellChainSegment(seg, nextOp))
                    buf.clear()
                    nextOp = ChainOperator.AND
                    i += 2
                }
                !inSingle && !inDouble && ch == '|' && i + 1 < input.length && input[i + 1] == '|' -> {
                    val seg = buf.toString().trim()
                    if (seg.isNotEmpty()) result.add(ShellChainSegment(seg, nextOp))
                    buf.clear()
                    nextOp = ChainOperator.OR
                    i += 2
                }
                !inSingle && !inDouble && ch == ';' -> {
                    val seg = buf.toString().trim()
                    if (seg.isNotEmpty()) result.add(ShellChainSegment(seg, nextOp))
                    buf.clear()
                    nextOp = ChainOperator.ALWAYS
                    i++
                }
                else -> {
                    buf.append(ch)
                    i++
                }
            }
        }
        val tail = buf.toString().trim()
        if (tail.isNotEmpty()) result.add(ShellChainSegment(tail, nextOp))
        return result
    }

    fun splitPipeline(command: String): List<String> {
        val parts = mutableListOf<String>()
        val buf = StringBuilder()
        var inSingle = false
        var inDouble = false
        var escaped = false
        var i = 0
        while (i < command.length) {
            val ch = command[i]
            when {
                escaped -> {
                    buf.append(ch)
                    escaped = false
                    i++
                }
                ch == '\\' && !inSingle -> {
                    escaped = true
                    buf.append(ch)
                    i++
                }
                ch == '\'' && !inDouble -> {
                    inSingle = !inSingle
                    buf.append(ch)
                    i++
                }
                ch == '"' && !inSingle -> {
                    inDouble = !inDouble
                    buf.append(ch)
                    i++
                }
                !inSingle && !inDouble && ch == '|' -> {
                    val seg = buf.toString().trim()
                    if (seg.isNotEmpty()) parts.add(seg)
                    buf.clear()
                    i++
                }
                else -> {
                    buf.append(ch)
                    i++
                }
            }
        }
        val tail = buf.toString().trim()
        if (tail.isNotEmpty()) parts.add(tail)
        return parts
    }

    fun parseRedirection(stage: String): ParsedStage {
        var working = stage.trim()
        var mergeStderr = false
        val stderrMergeRegex = Regex("""(?<!\S)2>&1(?!\S)""")
        if (stderrMergeRegex.containsMatchIn(working)) {
            mergeStderr = true
            working = working.replace(stderrMergeRegex, "").trim()
        }

        var inSingle = false
        var inDouble = false
        var escaped = false
        var outRedirectIdx = -1
        var outAppend = false
        var inRedirectIdx = -1
        var i = 0
        while (i < working.length) {
            val ch = working[i]
            when {
                escaped -> {
                    escaped = false
                    i++
                }
                ch == '\\' && !inSingle -> {
                    escaped = true
                    i++
                }
                ch == '\'' && !inDouble -> {
                    inSingle = !inSingle
                    i++
                }
                ch == '"' && !inSingle -> {
                    inDouble = !inDouble
                    i++
                }
                !inSingle && !inDouble && ch == '>' && outRedirectIdx < 0 -> {
                    outRedirectIdx = i
                    outAppend = (i + 1 < working.length && working[i + 1] == '>')
                    i += if (outAppend) 2 else 1
                }
                !inSingle && !inDouble && ch == '<' && inRedirectIdx < 0 && (i + 1 >= working.length || working[i + 1] != '<') -> {
                    inRedirectIdx = i
                    i++
                }
                else -> i++
            }
        }

        var cmdPart = working
        var redirectFile: String? = null
        var inputFile: String? = null

        if (outRedirectIdx >= 0 && (inRedirectIdx < 0 || outRedirectIdx > inRedirectIdx)) {
            val targetStart = if (outAppend) outRedirectIdx + 2 else outRedirectIdx + 1
            redirectFile = working.substring(targetStart).trim().trim('"', '\'').ifBlank { null }
            cmdPart = working.substring(0, outRedirectIdx).trim()
            if (inRedirectIdx >= 0) {
                val inPart = cmdPart.substring(inRedirectIdx + 1).trim().trim('"', '\'')
                inputFile = inPart.ifBlank { null }
                cmdPart = cmdPart.substring(0, inRedirectIdx).trim()
            }
        } else if (inRedirectIdx >= 0) {
            val inTarget = working.substring(inRedirectIdx + 1).trim()
            if (outRedirectIdx >= 0) {
                val outInRemainder = outRedirectIdx - (inRedirectIdx + 1)
                if (outInRemainder > 0) {
                    inputFile = inTarget.substring(0, outInRemainder).trim().trim('"', '\'').ifBlank { null }
                    val targetStart = if (outAppend) outRedirectIdx + 2 else outRedirectIdx + 1
                    redirectFile = working.substring(targetStart).trim().trim('"', '\'').ifBlank { null }
                    cmdPart = working.substring(0, inRedirectIdx).trim()
                }
            } else {
                inputFile = inTarget.trim('"', '\'').ifBlank { null }
                cmdPart = working.substring(0, inRedirectIdx).trim()
            }
        }

        return ParsedStage(
            rawCommand = cmdPart,
            redirectFile = redirectFile,
            redirectAppend = outAppend,
            inputFile = inputFile,
            mergeStderr = mergeStderr
        )
    }

    fun expandVariables(raw: String, envVars: Map<String, String>): String {
        val out = StringBuilder()
        var inSingle = false
        var escaped = false
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            when {
                escaped -> {
                    out.append(ch)
                    escaped = false
                    i++
                }
                ch == '\\' && !inSingle -> {
                    out.append(ch)
                    escaped = true
                    i++
                }
                ch == '\'' -> {
                    inSingle = !inSingle
                    out.append(ch)
                    i++
                }
                !inSingle && ch == '$' -> {
                    if (i + 1 < raw.length && raw[i + 1] == '{') {
                        val end = raw.indexOf('}', i + 2)
                        if (end > i + 2) {
                            val key = raw.substring(i + 2, end)
                            out.append(envVars[key].orEmpty())
                            i = end + 1
                        } else {
                            out.append(ch)
                            i++
                        }
                    } else if (i + 1 < raw.length && raw[i + 1] in setOf('?', '#', '@', '*')) {
                        val special = raw[i + 1].toString()
                        out.append(envVars[special].orEmpty())
                        i += 2
                    } else {
                        var j = i + 1
                        while (j < raw.length && (raw[j].isLetterOrDigit() || raw[j] == '_')) j++
                        if (j > i + 1) {
                            val key = raw.substring(i + 1, j)
                            out.append(envVars[key].orEmpty())
                            i = j
                        } else {
                            out.append(ch)
                            i++
                        }
                    }
                }
                else -> {
                    out.append(ch)
                    i++
                }
            }
        }
        return out.toString()
    }

    suspend fun expandCommandSubstitutions(
        raw: String,
        evaluator: suspend (String) -> String
    ): String {
        if (!raw.contains("$(")) return raw
        val out = StringBuilder()
        var inSingle = false
        var escaped = false
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            when {
                escaped -> {
                    out.append(ch)
                    escaped = false
                    i++
                }
                ch == '\\' && !inSingle -> {
                    out.append(ch)
                    escaped = true
                    i++
                }
                ch == '\'' -> {
                    inSingle = !inSingle
                    out.append(ch)
                    i++
                }
                !inSingle && ch == '$' && i + 1 < raw.length && raw[i + 1] == '(' -> {
                    var depth = 1
                    var j = i + 2
                    while (j < raw.length && depth > 0) {
                        when (raw[j]) {
                            '(' -> depth++
                            ')' -> depth--
                        }
                        if (depth > 0) j++
                    }
                    if (depth == 0) {
                        val inner = raw.substring(i + 2, j).trim()
                        val evaluated = evaluator(inner).trimEnd('\n', '\r')
                        out.append(evaluated)
                        i = j + 1
                    } else {
                        out.append(ch)
                        i++
                    }
                }
                else -> {
                    out.append(ch)
                    i++
                }
            }
        }
        return out.toString()
    }

    fun expandAlias(command: String, aliases: Map<String, String>): String {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return trimmed
        val firstSpace = trimmed.indexOfFirst { it.isWhitespace() }
        val head = if (firstSpace < 0) trimmed else trimmed.substring(0, firstSpace)
        val rest = if (firstSpace < 0) "" else trimmed.substring(firstSpace)
        val mapped = aliases[head] ?: return trimmed
        return "$mapped$rest"
    }
}
