package com.example.voice

import java.util.Locale

data class ProsodyBeat(
    val displayText: String,
    val spokenText: String,
    val rateMultiplier: Float = 1.0f,
    val pitchMultiplier: Float = 1.0f,
    val pauseAfterMs: Long = 180L,
    val emotionTag: String = "CALM"
)

object SpeechProsodyEngine {
    private val urlRegex = Regex("""https?://\S+""")
    private val mdLinkRegex = Regex("""\[([^\]]+)]\((https?://[^)]+)\)""")
    private val mdSymbolsRegex = Regex("""[*_`#~^\\|]+""")
    private val bulletRegex = Regex("""^\s*[-•·▸▹►▪]+[\s]+""", RegexOption.MULTILINE)
    private val extraSpacesRegex = Regex("""[ \t]+""")
    private val multiNewlineRegex = Regex("""\n{2,}""")
    private val bracketNoiseRegex = Regex("""[(){}\[\]<>]""")
    private val slashDateSafeRegex = Regex("""(?<!\d)/(?!\d)""")
    private val repeatedPunctRegex = Regex("""([.!?¿¡,;:])\1+""")
    private val brandRegex = Regex("""\bC\.?A\.?P\.?I\.?T\.?A\.?I\.?N\.?\b""", RegexOption.IGNORE_CASE)
    private val vocativeStartRegex = Regex("""^(jefe|mi jefe|señor|capitán)[,:\s]+(.+)$""", RegexOption.IGNORE_CASE)
    private val vocativeEndRegex = Regex("""^(.+?)[,\s]+(jefe|mi jefe)[.!]*$""", RegexOption.IGNORE_CASE)

    private val alertWords = listOf(
        "error", "falló", "fallo", "bloqueado", "peligro", "cuidado",
        "atención", "atencion", "denegado", "imposible", "faltan permisos",
        "no disponible", "sin conexión", "sin conexion", "advertencia"
    )
    private val proudWords = listOf(
        "excelente", "perfecto", "listo", "completado", "logrado", "encontré",
        "encontre", "reproduciendo", "preparado", "conectado", "guardado", "verificado"
    )
    private val wittyWords = listOf(
        "por supuesto", "curioso", "sin problema", "eso fue rápido", "buena elección", "buena eleccion"
    )

    fun buildBeats(raw: String): List<ProsodyBeat> {
        val displayClean = cleanForDisplay(raw)
        if (displayClean.isBlank()) return emptyList()

        val rawSentences = splitIntoNaturalClauses(displayClean)
        val beats = mutableListOf<ProsodyBeat>()
        for (sentence in rawSentences) {
            val trimmed = sentence.trim()
            if (trimmed.isBlank()) continue
            val spoken = normalizeForNaturalSpeech(trimmed)
            if (spoken.isBlank()) continue

            val startVoc = vocativeStartRegex.find(trimmed)
            if (startVoc != null && trimmed.length > 28) {
                val voc = startVoc.groupValues[1].replaceFirstChar { it.titlecase(Locale.ROOT) }
                val rest = startVoc.groupValues[2].trim()
                val restSpoken = normalizeForNaturalSpeech(rest)
                if (restSpoken.isNotBlank()) {
                    beats.add(
                        ProsodyBeat(
                            displayText = trimmed,
                            spokenText = "$voc.",
                            rateMultiplier = 0.94f,
                            pitchMultiplier = 0.985f,
                            pauseAfterMs = 150L,
                            emotionTag = "WARM"
                        )
                    )
                    beats.add(classifyBeat(trimmed, restSpoken))
                    continue
                }
            }

            val endVoc = vocativeEndRegex.find(trimmed)
            if (endVoc != null && trimmed.length > 28) {
                val body = endVoc.groupValues[1].trim()
                val voc = endVoc.groupValues[2].trim().lowercase(Locale.ROOT)
                val bodySpoken = normalizeForNaturalSpeech(body)
                if (bodySpoken.isNotBlank()) {
                    val bodyBeat = classifyBeat(trimmed, bodySpoken).copy(pauseAfterMs = 110L)
                    beats.add(bodyBeat)
                    val endPunct = if (trimmed.endsWith("?")) "?" else if (trimmed.endsWith("!")) "!" else "."
                    beats.add(
                        ProsodyBeat(
                            displayText = trimmed,
                            spokenText = "$voc$endPunct",
                            rateMultiplier = 0.95f,
                            pitchMultiplier = if (endPunct == "?") 1.045f else 0.98f,
                            pauseAfterMs = 240L,
                            emotionTag = "WARM"
                        )
                    )
                    continue
                }
            }

            beats.add(classifyBeat(trimmed, spoken))
        }
        return beats
    }

    fun cleanForDisplay(raw: String): String {
        return raw
            .replace(mdLinkRegex, "$1")
            .replace(urlRegex, "")
            .replace(mdSymbolsRegex, "")
            .replace(bulletRegex, "")
            .replace(Regex("""[·•]+"""), ", ")
            .replace(Regex("""[—–]+"""), ", ")
            .replace(multiNewlineRegex, "\n")
            .replace(extraSpacesRegex, " ")
            .trim()
    }

    fun normalizeForNaturalSpeech(text: String): String {
        return text
            .replace(brandRegex, "Capitán")
            .replace(mdLinkRegex, "$1")
            .replace(urlRegex, "fuente adjunta")
            .replace(Regex("""24/7"""), "todo el día")
            .replace(Regex("""(\d+)\s*°\s*C\b""", RegexOption.IGNORE_CASE), "$1 grados")
            .replace(Regex("""(\d+)\s*°"""), "$1 grados")
            .replace(Regex("""(\d+)\s*%"""), "$1 por ciento")
            .replace(Regex("""(\d+)\s*km/h\b""", RegexOption.IGNORE_CASE), "$1 kilómetros por hora")
            .replace(Regex("""(\d+(?:[.,]\d+)?)\s*GB\b""", RegexOption.IGNORE_CASE), "$1 gigabytes")
            .replace(Regex("""(\d+(?:[.,]\d+)?)\s*MB\b""", RegexOption.IGNORE_CASE), "$1 megabytes")
            .replace(Regex("""(\d+(?:[.,]\d+)?)\s*KB\b""", RegexOption.IGNORE_CASE), "$1 kilobytes")
            .replace(Regex("""\bUID\b"""), "identificador")
            .replace(Regex("""\bRAM\b"""), "memoria RAM")
            .replace(Regex("""\bAPI\b"""), "interfaz")
            .replace(Regex("""\bURL\b"""), "enlace")
            .replace(Regex("""\bms\b"""), "milisegundos")
            .replace(mdSymbolsRegex, "")
            .replace(bracketNoiseRegex, " ")
            .replace(slashDateSafeRegex, ", ")
            .replace(Regex("""[_=]+"""), " ")
            .replace(Regex("""[«»"“”‘’]+"""), "")
            .replace(repeatedPunctRegex, "$1")
            .replace(Regex("""\s+([.,!?;:])"""), "$1")
            .replace(extraSpacesRegex, " ")
            .trim()
    }

    private fun classifyBeat(displayText: String, spokenText: String): ProsodyBeat {
        val lower = displayText.lowercase(Locale.ROOT)
        val isQuestion = displayText.contains('?') || displayText.startsWith("¿")
        val isExclamation = displayText.contains('!') || displayText.startsWith("¡")
        val hasAlert = alertWords.any { lower.contains(it) }
        val hasProud = proudWords.any { lower.contains(it) }
        val hasWitty = wittyWords.any { lower.contains(it) }

        return when {
            hasAlert -> ProsodyBeat(
                displayText = displayText,
                spokenText = spokenText,
                rateMultiplier = 0.93f,
                pitchMultiplier = 0.95f,
                pauseAfterMs = 280L,
                emotionTag = "CONCERNED"
            )
            isQuestion -> ProsodyBeat(
                displayText = displayText,
                spokenText = spokenText,
                rateMultiplier = 0.97f,
                pitchMultiplier = 1.055f,
                pauseAfterMs = 300L,
                emotionTag = "CURIOUS"
            )
            hasWitty -> ProsodyBeat(
                displayText = displayText,
                spokenText = spokenText,
                rateMultiplier = 1.03f,
                pitchMultiplier = 1.03f,
                pauseAfterMs = 210L,
                emotionTag = "WITTY"
            )
            isExclamation || hasProud -> ProsodyBeat(
                displayText = displayText,
                spokenText = spokenText,
                rateMultiplier = 1.03f,
                pitchMultiplier = 1.04f,
                pauseAfterMs = 230L,
                emotionTag = "PROUD"
            )
            else -> ProsodyBeat(
                displayText = displayText,
                spokenText = spokenText,
                rateMultiplier = 1.0f,
                pitchMultiplier = 1.0f,
                pauseAfterMs = 210L,
                emotionTag = "CALM"
            )
        }
    }

    private fun splitIntoNaturalClauses(clean: String): List<String> {
        val out = mutableListOf<String>()
        val paragraphs = clean.split(Regex("""\n+""")).map { it.trim() }.filter { it.isNotBlank() }
        for (paragraph in paragraphs) {
            val sentences = paragraph
                .split(Regex("""(?<=[.!?:;])\s+"""))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            for (sentence in sentences) {
                if (sentence.length <= 150) {
                    out.add(sentence)
                } else {
                    chunkLongClause(sentence, 135, out)
                }
            }
        }
        return out
    }

    private fun chunkLongClause(sentence: String, maxChars: Int, out: MutableList<String>) {
        var remaining = sentence
        while (remaining.length > maxChars) {
            val commaSplit = remaining.lastIndexOf(',', maxChars).takeIf { it > 35 }
            val spaceSplit = remaining.lastIndexOf(' ', maxChars).takeIf { it > 35 }
            val splitAt = commaSplit?.plus(1) ?: spaceSplit ?: maxChars
            out.add(remaining.substring(0, splitAt).trim())
            remaining = remaining.substring(splitAt).trim()
        }
        if (remaining.isNotBlank()) out.add(remaining)
    }
}
