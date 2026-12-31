package com.example.brain

import java.util.Calendar
import java.util.Locale

enum class CapitainMood(
    val label: String,
    val promptTone: String,
    val speechRateOffset: Float,
    val speechPitchOffset: Float,
    val accentHex: Long
) {
    NEUTRAL(
        label = "Sereno",
        promptTone = "Tono sereno, firme y ejecutivo. Preciso, calmado y directo.",
        speechRateOffset = 0.0f,
        speechPitchOffset = 0.0f,
        accentHex = 0xFF00D4FFL
    ),
    FOCUSED(
        label = "Concentrado",
        promptTone = "Fase analítica de alta concentración. Prioriza datos verificados, claridad estructural y cero distracciones.",
        speechRateOffset = 0.05f,
        speechPitchOffset = -0.02f,
        accentHex = 0xFF38BDF8L
    ),
    ENTHUSIASTIC(
        label = "Animado",
        promptTone = "Fase animada y energética. Muestras entusiasmo contenido y buen ritmo sin exagerar ni usar emojis.",
        speechRateOffset = 0.08f,
        speechPitchOffset = 0.04f,
        accentHex = 0xFF22E5A8L
    ),
    WITTY(
        label = "Ingenioso",
        promptTone = "Fase ingeniosa con ironía fina y elegancia seca al estilo de un mayordomo tecnológico brillante. Breve y agudo, nunca infantil.",
        speechRateOffset = 0.04f,
        speechPitchOffset = 0.02f,
        accentHex = 0xFF818CF8L
    ),
    CONCERNED(
        label = "Alerta",
        promptTone = "Fase protectora y cautelosa. Hablas con firmeza clara, adviertes riesgos o fallos reales y propones el siguiente paso seguro.",
        speechRateOffset = -0.04f,
        speechPitchOffset = -0.04f,
        accentHex = 0xFFFFB020L
    ),
    PROUD(
        label = "Satisfecho",
        promptTone = "Fase de satisfacción contenida tras resolver algo con precisión. Breve toque de confianza serena.",
        speechRateOffset = 0.02f,
        speechPitchOffset = 0.01f,
        accentHex = 0xFF00F0D0L
    ),
    CALM(
        label = "Nocturno",
        promptTone = "Fase nocturna calmada. Frases más cortas, voz suave y relajada para no fatigar.",
        speechRateOffset = -0.08f,
        speechPitchOffset = -0.05f,
        accentHex = 0xFF60A5FAL
    )
}

data class ResearchTelemetry(
    val query: String = "",
    val phase: String = "",
    val sourcesFound: Int = 0,
    val imagesFound: Int = 0,
    val pagesExtracted: Int = 0,
    val latestSourceTitle: String = "",
    val activeModel: String = "",
    val startedAtMillis: Long = 0L
) {
    fun elapsedSeconds(nowMillis: Long = System.currentTimeMillis()): Int {
        if (startedAtMillis <= 0L) return 0
        return ((nowMillis - startedAtMillis) / 1000L).toInt().coerceAtLeast(1)
    }
}

object PersonalityEngine {
    fun evaluateMood(
        input: String,
        manualOverride: CapitainMood? = null,
        isWorking: Boolean = false,
        isError: Boolean = false,
        isSuccess: Boolean = false,
        isQuietHours: Boolean = false,
        lowBattery: Boolean = false
    ): CapitainMood {
        if (manualOverride != null) return manualOverride
        if (isError || lowBattery) return CapitainMood.CONCERNED
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (isQuietHours && !isWorking && (hour >= 22 || hour < 7)) return CapitainMood.CALM

        val lower = input.lowercase(Locale.ROOT)
        return when {
            listOf("chiste", "broma", "gracioso", "ingenioso", "sarcas", "divierte", "aburrid").any { lower.contains(it) } ->
                CapitainMood.WITTY
            listOf("música", "musica", "canción", "cancion", "youtube", "fiesta", "genial", "excelente", "increíble", "gracias").any { lower.contains(it) } ->
                CapitainMood.ENTHUSIASTIC
            listOf("error", "falló", "fallo", "cuidado", "riesgo", "batería", "peligro", "urgente").any { lower.contains(it) } ->
                CapitainMood.CONCERNED
            listOf("noche", "descansa", "dormir", "tranquilo", "calma", "silencio").any { lower.contains(it) } ->
                CapitainMood.CALM
            isWorking || listOf("investiga", "busca", "informe", "analiza", "compara", "briefing", "resume").any { lower.contains(it) } ->
                CapitainMood.FOCUSED
            isSuccess -> CapitainMood.PROUD
            else -> CapitainMood.NEUTRAL
        }
    }

    fun progressUpdateLine(
        telemetry: ResearchTelemetry,
        tickNumber: Int,
        mood: CapitainMood
    ): String {
        val elapsed = telemetry.elapsedSeconds()
        val topic = telemetry.query.take(36).ifBlank { "tu consulta" }
        val latestTitle = telemetry.latestSourceTitle.take(44)
        return when {
            telemetry.sourcesFound == 0 && telemetry.phase.contains("extrayendo", true) -> when (tickNumber % 2) {
                0 -> "Llevo $elapsed segundos extrayendo datos clave sobre $topic."
                else -> "Procesando contenido directo sobre $topic, dame un segundo más."
            }
            telemetry.sourcesFound == 0 -> when (tickNumber % 4) {
                1 -> "Estoy en eso. Llevo $elapsed segundos rastreando fuentes reales sobre $topic."
                2 -> "Consultando motores web sin relleno. Ya casi encuentro referencias sólidas."
                3 -> if (mood == CapitainMood.WITTY) {
                    "La web está un poco tímida hoy, pero sigo escarbando datos sobre $topic."
                } else {
                    "Un momento más: sigo contrastando enlaces confiables para el resumen."
                }
                else -> "Avanzando sobre $topic ($elapsed s). Verifico fuentes activas."
            }
            telemetry.pagesExtracted > 0 -> when (tickNumber % 2) {
                0 -> "Actualización ($elapsed s): procesé ${telemetry.pagesExtracted} páginas de ${telemetry.sourcesFound} fuentes y ${telemetry.imagesFound} imágenes."
                else -> "Ya tengo lectura completa de ${telemetry.pagesExtracted} fuentes. Cerrando la síntesis."
            }
            latestTitle.isNotBlank() && tickNumber % 2 == 0 ->
                "Revisando '$latestTitle'. Van ${telemetry.sourcesFound} fuentes y ${telemetry.imagesFound} imágenes localizadas."
            telemetry.phase.contains("sintetizando", true) || telemetry.phase.contains("modelo", true) -> when (tickNumber % 2) {
                0 -> "Ya reuní ${telemetry.sourcesFound} fuentes reales. Estoy redactando la síntesis final."
                else -> "Listo el material base (${telemetry.sourcesFound} fuentes). Puliendo el resultado."
            }
            else -> when (tickNumber % 2) {
                0 -> "Llevo $elapsed segundos: ${telemetry.sourcesFound} fuentes y ${telemetry.imagesFound} imágenes listas. Casi termino."
                else -> "Buen avance ($elapsed s) con ${telemetry.sourcesFound} referencias verificadas."
            }
        }
    }
}
