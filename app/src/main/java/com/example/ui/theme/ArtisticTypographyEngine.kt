package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

enum class VoiceFontPreset(
    val id: String,
    val label: String,
    val shortTag: String
) {
    MIXED_ARTISTIC("mixed_artistic", "Mixto artístico", "MIXTO"),
    EDITORIAL_SERIF("editorial_serif", "Editorial", "EDITORIAL"),
    CYBER_HUD("cyber_hud", "Cyber HUD", "CYBER"),
    CALLIGRAPHIC("calligraphic", "Manuscrito", "SCRIPT"),
    MONUMENTAL("monumental", "Monumental", "CINZEL"),
    CLEAN("clean", "Clásico", "CLÁSICO");

    fun next(): VoiceFontPreset {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun fromId(raw: String?): VoiceFontPreset {
            return entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: MIXED_ARTISTIC
        }
    }
}

private data class FontSlot(
    val family: FontFamily,
    val label: String,
    val sizeEm: Float = 1.0f,
    val weight: FontWeight = FontWeight.Medium,
    val letterSpacingSp: Float = 0.0f
)

data class ArtisticTextComposition(
    val annotatedText: AnnotatedString,
    val baseFontFamily: FontFamily,
    val activeFontLabel: String
)

object ArtisticTypographyEngine {

    private val slotPlayfair = FontSlot(PlayfairDisplayFamily, "Playfair", sizeEm = 1.06f, weight = FontWeight.SemiBold, letterSpacingSp = 0.2f)
    private val slotSyne = FontSlot(SyneFamily, "Syne", sizeEm = 0.96f, weight = FontWeight.SemiBold, letterSpacingSp = 0.4f)
    private val slotCormorant = FontSlot(CormorantGaramondFamily, "Cormorant", sizeEm = 1.18f, weight = FontWeight.SemiBold, letterSpacingSp = 0.1f)
    private val slotCinzel = FontSlot(CinzelFamily, "Cinzel", sizeEm = 0.96f, weight = FontWeight.SemiBold, letterSpacingSp = 1.0f)
    private val slotCaveat = FontSlot(CaveatFamily, "Caveat", sizeEm = 1.28f, weight = FontWeight.Bold, letterSpacingSp = 0.2f)
    private val slotOrbitron = FontSlot(OrbitronFamily, "Orbitron", sizeEm = 0.86f, weight = FontWeight.SemiBold, letterSpacingSp = 0.9f)
    private val slotSpace = FontSlot(SpaceGroteskFamily, "Space Grotesk", sizeEm = 0.98f, weight = FontWeight.Medium, letterSpacingSp = 0.15f)
    private val slotMono = FontSlot(JetBrainsMonoFamily, "Mono", sizeEm = 0.88f, weight = FontWeight.Medium, letterSpacingSp = 0.4f)
    private val slotInter = FontSlot(InterFamily, "Inter", sizeEm = 0.98f, weight = FontWeight.Normal, letterSpacingSp = 0.0f)

    private val mixedRotation = listOf(
        slotPlayfair,
        slotSyne,
        slotCormorant,
        slotSpace,
        slotCinzel
    )

    private val metricRegex = Regex(
        """\b\d+(?:[.,:/]\d+)*(?:\s?(?:°C|°|%|km/h|ms|GB|MB|KB|Hz|s|min|h|UID))?\b""",
        RegexOption.IGNORE_CASE
    )
    private val quotedRegex = Regex("""["“«]([^"”»]{2,48})["”»]""")
    private val vocativeOrAccentRegex = Regex(
        """\b(jefe|capit[aá]n|c\.a\.p\.i\.t\.a\.i\.n\.?|excelente|perfecto|listo|enseguida|completado|atenci[oó]n|error|alerta|reproduciendo|abriendo|descubierto|importante|ahora)\b""",
        RegexOption.IGNORE_CASE
    )
    private val clauseSplitRegex = Regex("""(?<=[,.;:!?\n—])\s+""")

    fun composeLiveText(
        text: String,
        preset: VoiceFontPreset,
        accentColor: Color,
        baseColor: Color,
        emotionHint: String = "",
        segmentSeed: Int = 0,
        showLiveCursor: Boolean = false
    ): ArtisticTextComposition {
        if (text.isBlank()) {
            return ArtisticTextComposition(AnnotatedString(""), SpaceGroteskFamily, preset.shortTag)
        }

        if (preset == VoiceFontPreset.CLEAN) {
            val annotated = buildAnnotatedString {
                append(text)
                if (showLiveCursor) {
                    pushStyle(SpanStyle(color = accentColor, fontFamily = JetBrainsMonoFamily))
                    append(" ▍")
                    pop()
                }
            }
            return ArtisticTextComposition(annotated, SpaceGroteskFamily, "Space Grotesk")
        }

        val palette = paletteFor(preset, text, emotionHint, segmentSeed)
        val primarySlot = palette.first()
        val labelParts = linkedSetOf<String>()

        val annotated = buildAnnotatedString {
            // Split into rhythmic clauses so different parts of a single live sentence vary organically.
            val clauses = splitPreservingWhitespace(text)
            clauses.forEachIndexed { idx, chunk ->
                val isDelimiterSpace = chunk.isBlank()
                if (isDelimiterSpace) {
                    append(chunk)
                    return@forEachIndexed
                }
                val slot = when (preset) {
                    VoiceFontPreset.MIXED_ARTISTIC -> selectMixedClauseSlot(chunk, idx, palette, emotionHint)
                    else -> palette[(idx + abs(segmentSeed)) % palette.size]
                }
                labelParts.add(slot.label)

                val chunkStart = length
                append(chunk)
                addStyle(
                    style = SpanStyle(
                        fontFamily = slot.family,
                        fontWeight = slot.weight,
                        fontSize = slot.sizeEm.em,
                        letterSpacing = slot.letterSpacingSp.sp,
                        color = if (idx == 0 && preset == VoiceFontPreset.MIXED_ARTISTIC && chunk.length <= 18) {
                            Color.White
                        } else {
                            baseColor
                        }
                    ),
                    start = chunkStart,
                    end = length
                )

                // Elevate quoted titles / phrases with a distinct calligraphic or editorial voice.
                quotedRegex.findAll(chunk).forEach { m ->
                    val qSlot = when (preset) {
                        VoiceFontPreset.CYBER_HUD -> slotSyne
                        VoiceFontPreset.CALLIGRAPHIC -> slotCaveat
                        else -> slotPlayfair
                    }
                    labelParts.add(qSlot.label)
                    addStyle(
                        style = SpanStyle(
                            fontFamily = qSlot.family,
                            fontWeight = FontWeight.Bold,
                            fontSize = qSlot.sizeEm.em,
                            letterSpacing = qSlot.letterSpacingSp.sp,
                            color = accentColor.copy(alpha = 0.96f)
                        ),
                        start = chunkStart + m.range.first,
                        end = chunkStart + m.range.last + 1
                    )
                }

                // Style personal vocatives and expressive cue words in handwritten Caveat or sculptural Cinzel.
                vocativeOrAccentRegex.findAll(chunk).forEach { m ->
                    val word = m.value.lowercase(Locale.ROOT)
                    val isAlert = word.contains("error") || word.contains("alerta") || word.contains("atenci")
                    val wordSlot = when {
                        isAlert -> slotOrbitron
                        preset == VoiceFontPreset.CYBER_HUD -> slotOrbitron
                        preset == VoiceFontPreset.MONUMENTAL -> slotCinzel
                        word.startsWith("jefe") || word.startsWith("enseguida") || word.startsWith("listo") || word.startsWith("perfecto") -> slotCaveat
                        else -> slotCinzel
                    }
                    labelParts.add(wordSlot.label)
                    addStyle(
                        style = SpanStyle(
                            fontFamily = wordSlot.family,
                            fontWeight = wordSlot.weight,
                            fontSize = (wordSlot.sizeEm * if (wordSlot == slotCaveat) 1.04f else 1.0f).em,
                            letterSpacing = wordSlot.letterSpacingSp.sp,
                            color = if (isAlert) accentColor else accentColor.copy(alpha = 0.94f)
                        ),
                        start = chunkStart + m.range.first,
                        end = chunkStart + m.range.last + 1
                    )
                }

                // Style numbers, times, percentages, and technical measurements in Orbitron / Mono.
                metricRegex.findAll(chunk).forEach { m ->
                    val mSlot = if (preset == VoiceFontPreset.EDITORIAL_SERIF) slotMono else slotOrbitron
                    labelParts.add(mSlot.label)
                    addStyle(
                        style = SpanStyle(
                            fontFamily = mSlot.family,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = mSlot.sizeEm.em,
                            letterSpacing = 0.6.sp,
                            color = accentColor
                        ),
                        start = chunkStart + m.range.first,
                        end = chunkStart + m.range.last + 1
                    )
                }
            }

            if (showLiveCursor) {
                pushStyle(
                    SpanStyle(
                        color = accentColor,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    )
                )
                append(" ▍")
                pop()
            }
        }

        val badge = labelParts.take(2).joinToString(" · ").ifBlank { primarySlot.label }
        return ArtisticTextComposition(
            annotatedText = annotated,
            baseFontFamily = primarySlot.family,
            activeFontLabel = badge
        )
    }

    private fun paletteFor(
        preset: VoiceFontPreset,
        text: String,
        emotionHint: String,
        segmentSeed: Int
    ): List<FontSlot> {
        return when (preset) {
            VoiceFontPreset.MIXED_ARTISTIC -> {
                val lower = text.lowercase(Locale.ROOT)
                val emotion = emotionHint.uppercase(Locale.ROOT)
                val lead = when {
                    emotion == "CONCERNED" || lower.contains("error") || lower.contains("atención") || lower.contains("atencion") -> slotOrbitron
                    emotion == "WITTY" || lower.contains("jefe") -> slotPlayfair
                    emotion == "PROUD" || lower.contains("!") -> slotSyne
                    emotion == "CURIOUS" || lower.contains("?") -> slotCormorant
                    else -> mixedRotation[abs(text.hashCode() + segmentSeed) % mixedRotation.size]
                }
                buildList {
                    add(lead)
                    mixedRotation.forEach { if (it != lead) add(it) }
                }
            }
            VoiceFontPreset.EDITORIAL_SERIF -> listOf(slotPlayfair, slotCormorant, slotInter)
            VoiceFontPreset.CYBER_HUD -> listOf(slotOrbitron, slotSyne, slotMono)
            VoiceFontPreset.CALLIGRAPHIC -> listOf(slotCaveat, slotCormorant, slotSpace)
            VoiceFontPreset.MONUMENTAL -> listOf(slotCinzel, slotPlayfair, slotSpace)
            VoiceFontPreset.CLEAN -> listOf(slotSpace, slotInter)
        }
    }

    private fun selectMixedClauseSlot(
        chunk: String,
        index: Int,
        palette: List<FontSlot>,
        emotionHint: String
    ): FontSlot {
        val trimmed = chunk.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        return when {
            trimmed.endsWith("?") || trimmed.startsWith("¿") -> slotCormorant
            trimmed.endsWith("!") || trimmed.startsWith("¡") -> slotSyne
            lower.contains("error") || lower.contains("falló") || lower.contains("fallo") -> slotOrbitron
            emotionHint.equals("WARM", ignoreCase = true) && trimmed.length <= 26 -> slotCaveat
            index == 0 && trimmed.length <= 20 -> slotCinzel
            index % 3 == 1 -> slotPlayfair
            index % 3 == 2 -> slotCormorant
            else -> palette[index % palette.size]
        }
    }

    private fun splitPreservingWhitespace(text: String): List<String> {
        val parts = clauseSplitRegex.split(text)
        if (parts.size <= 1) {
            // Even for a single short sentence without punctuation, split into 2 halves if it has >= 5 words
            // so the font variation is immediately visible in real time.
            val words = text.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (words.size >= 5) {
                val pivot = (words.size / 2).coerceAtLeast(2)
                return listOf(
                    words.subList(0, pivot).joinToString(" "),
                    " ",
                    words.subList(pivot, words.size).joinToString(" ")
                )
            }
            return listOf(text)
        }
        val result = mutableListOf<String>()
        parts.forEachIndexed { idx, part ->
            if (part.isNotEmpty()) result.add(part)
            if (idx < parts.lastIndex) result.add(" ")
        }
        return result
    }
}
