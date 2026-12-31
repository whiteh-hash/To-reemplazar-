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
    val redirectAppend: Boolean = false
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
        var inSingle = false
        var inDouble = false
        var escaped = false
        var redirectIdx = -1
        var append = false
        var i = 0
        while (i < stage.length) {
            val ch = stage[i]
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
                !inSingle && !inDouble && ch == '>' -> {
                    redirectIdx = i
                    append = (i + 1 < stage.length && stage[i + 1] == '>')
                    break
                }
                else -> i++
            }
        }
        if (redirectIdx < 0) return ParsedStage(stage.trim())
        val cmdPart = stage.substring(0, redirectIdx).trim()
        val targetStart = if (append) redirectIdx + 2 else redirectIdx + 1
        val targetPart = stage.substring(targetStart).trim().trim('"', '\'')
        return ParsedStage(
            rawCommand = cmdPart,
            redirectFile = targetPart.ifBlank { null },
            redirectAppend = append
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
