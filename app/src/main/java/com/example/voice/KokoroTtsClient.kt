package com.example.voice

import com.example.brain.EventSeverity
import com.example.brain.EventSubsystem
import com.example.brain.OpenJarvisEventBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class KokoroVoiceProfile(
    val id: String,
    val label: String,
    val localeLabel: String,
    val genderTag: String
)

data class KokoroConfig(
    val enabled: Boolean = true,
    val endpointBaseUrl: String = DEFAULT_ENDPOINT,
    val modelId: String = DEFAULT_MODEL,
    val voiceId: String = DEFAULT_VOICE_ID,
    val apiKey: String = ""
) {
    val isRemoteReady: Boolean
        get() {
            val clean = endpointBaseUrl.trim()
            if (!clean.startsWith("https://", ignoreCase = true)) return false
            val requiresKey = clean.contains("deepinfra.com", ignoreCase = true) ||
                clean.contains("openai.com", ignoreCase = true) ||
                clean.contains("huggingface.co", ignoreCase = true)
            return !requiresKey || apiKey.isNotBlank()
        }

    fun resolveSpeechUrl(): String {
        val base = endpointBaseUrl.trim().trimEnd('/')
        return when {
            base.endsWith("/audio/speech", ignoreCase = true) -> base
            base.endsWith("/v1", ignoreCase = true) -> "$base/audio/speech"
            base.endsWith("/v1/openai", ignoreCase = true) -> "$base/audio/speech"
            else -> "$base/v1/audio/speech"
        }
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://api.deepinfra.com/v1/openai"
        const val DEFAULT_MODEL = "hexgrad/Kokoro-82M"
        const val DEFAULT_VOICE_ID = "ef_dora"
    }
}

sealed interface KokoroSynthesisResult {
    data class Success(
        val audioFile: File,
        val latencyMs: Long,
        val voiceId: String
    ) : KokoroSynthesisResult

    data class Failure(
        val message: String,
        val httpCode: Int = 0,
        val skippedByCooldown: Boolean = false
    ) : KokoroSynthesisResult
}

object KokoroVoiceCatalog {
    val voices: List<KokoroVoiceProfile> = listOf(
        KokoroVoiceProfile("ef_dora", "Dora", "ES", "F"),
        KokoroVoiceProfile("em_alex", "Alex", "ES", "M"),
        KokoroVoiceProfile("em_santa", "Santa", "ES", "M"),
        KokoroVoiceProfile("af_heart", "Heart", "EN-US", "F"),
        KokoroVoiceProfile("af_bella", "Bella", "EN-US", "F"),
        KokoroVoiceProfile("am_adam", "Adam", "EN-US", "M"),
        KokoroVoiceProfile("am_michael", "Michael", "EN-US", "M"),
        KokoroVoiceProfile("ff_siwis", "Siwis", "FR", "F"),
        KokoroVoiceProfile("bm_george", "George", "EN-GB", "M")
    )

    fun find(voiceId: String): KokoroVoiceProfile {
        return voices.firstOrNull { it.id.equals(voiceId, ignoreCase = true) } ?: voices.first()
    }

    fun isSpanishVoice(voiceId: String): Boolean {
        val id = voiceId.trim().lowercase()
        return id.startsWith("ef_") || id.startsWith("em_")
    }

    fun resolveLangCode(voiceId: String): String {
        val id = voiceId.trim().lowercase()
        return when {
            id.startsWith("ef_") || id.startsWith("em_") -> "e"
            id.startsWith("ff_") || id.startsWith("fm_") -> "f"
            id.startsWith("bf_") || id.startsWith("bm_") -> "b"
            id.startsWith("if_") || id.startsWith("im_") -> "i"
            id.startsWith("pf_") || id.startsWith("pm_") -> "p"
            id.startsWith("jf_") || id.startsWith("jm_") -> "j"
            id.startsWith("zf_") || id.startsWith("zm_") -> "z"
            else -> "a"
        }
    }
}

class KokoroTtsClient(private val cacheDir: File) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val activeCall = AtomicReference<Call?>(null)

    @Volatile private var cooldownUntilMs: Long = 0L
    @Volatile private var lastErrorMessage: String = ""
    @Volatile private var lastLatencyMs: Long = 0L
    @Volatile private var lastEndpointKey: String = ""

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun cancelActive() {
        activeCall.getAndSet(null)?.cancel()
    }

    fun resetCircuit() {
        cooldownUntilMs = 0L
        lastErrorMessage = ""
    }

    fun cooldownRemainingSec(): Long {
        val rem = cooldownUntilMs - System.currentTimeMillis()
        return if (rem > 0L) (rem + 999L) / 1000L else 0L
    }

    fun isCircuitOpen(config: KokoroConfig): Boolean {
        val key = "${config.endpointBaseUrl.trim()}|${config.apiKey.hashCode()}"
        if (key != lastEndpointKey) return false
        return System.currentTimeMillis() < cooldownUntilMs
    }

    fun lastError(): String = lastErrorMessage

    fun lastLatencyMs(): Long = lastLatencyMs

    suspend fun synthesize(
        text: String,
        config: KokoroConfig,
        speed: Float,
        bypassCooldown: Boolean = false
    ): KokoroSynthesisResult = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext KokoroSynthesisResult.Failure("Texto vacío para Kokoro.")
        }
        val endpoint = config.endpointBaseUrl.trim()
        if (!endpoint.startsWith("https://", ignoreCase = true)) {
            return@withContext KokoroSynthesisResult.Failure("El endpoint de Kokoro debe usar https://")
        }
        if (!config.isRemoteReady) {
            return@withContext KokoroSynthesisResult.Failure("Falta API Key de Kokoro para este proveedor.")
        }

        val endpointKey = "$endpoint|${config.apiKey.hashCode()}"
        if (endpointKey != lastEndpointKey) {
            lastEndpointKey = endpointKey
            cooldownUntilMs = 0L
            lastErrorMessage = ""
        }
        if (!bypassCooldown && System.currentTimeMillis() < cooldownUntilMs) {
            val rem = cooldownRemainingSec()
            return@withContext KokoroSynthesisResult.Failure(
                message = "Kokoro en pausa (${rem}s): ${lastErrorMessage.ifBlank { "fallback local" }}",
                skippedByCooldown = true
            )
        }

        val url = config.resolveSpeechUrl()
        val resolvedVoice = config.voiceId.trim().ifBlank { KokoroConfig.DEFAULT_VOICE_ID }
        val langCode = KokoroVoiceCatalog.resolveLangCode(resolvedVoice)

        val firstAttempt = executeRequest(
            url = url,
            config = config,
            text = cleanText,
            voiceId = resolvedVoice,
            langCode = langCode,
            speed = speed,
            includeLangCode = true
        )

        // OpenAI-compatible servers (e.g., DeepInfra) can return 400/422 if extra field lang_code is rejected.
        val finalResult = if (firstAttempt is KokoroSynthesisResult.Failure &&
            (firstAttempt.httpCode == 400 || firstAttempt.httpCode == 422)
        ) {
            executeRequest(
                url = url,
                config = config,
                text = cleanText,
                voiceId = resolvedVoice,
                langCode = langCode,
                speed = speed,
                includeLangCode = false
            )
        } else {
            firstAttempt
        }

        when (finalResult) {
            is KokoroSynthesisResult.Success -> {
                cooldownUntilMs = 0L
                lastErrorMessage = ""
                lastLatencyMs = finalResult.latencyMs
            }
            is KokoroSynthesisResult.Failure -> {
                lastErrorMessage = finalResult.message
                val cooldownMs = when (finalResult.httpCode) {
                    401, 403, 404 -> 10 * 60_000L
                    429 -> 90_000L
                    else -> 45_000L
                }
                cooldownUntilMs = System.currentTimeMillis() + cooldownMs
                OpenJarvisEventBus.emit(
                    subsystem = EventSubsystem.VOICE,
                    title = "Kokoro fallback local (${cooldownMs / 1000L}s)",
                    detail = finalResult.message.take(120),
                    severity = EventSeverity.WARNING
                )
            }
        }
        return@withContext finalResult
    }

    private fun executeRequest(
        url: String,
        config: KokoroConfig,
        text: String,
        voiceId: String,
        langCode: String,
        speed: Float,
        includeLangCode: Boolean
    ): KokoroSynthesisResult {
        val payloadObj = JSONObject()
            .put("model", config.modelId.trim().ifBlank { KokoroConfig.DEFAULT_MODEL })
            .put("input", text)
            .put("voice", voiceId)
            .put("speed", speed.coerceIn(0.65f, 1.55f).toDouble())
            .put("response_format", "mp3")
        if (includeLangCode) {
            payloadObj.put("lang_code", langCode)
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("Accept", "audio/mpeg, audio/wav, application/octet-stream")
            .post(payloadObj.toString().toRequestBody(jsonMedia))

        if (config.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${config.apiKey.trim()}")
        }

        val startMs = System.currentTimeMillis()
        val call = client.newCall(reqBuilder.build())
        activeCall.getAndSet(call)?.cancel()

        return try {
            call.execute().use { response ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                if (!response.isSuccessful) {
                    val errSnippet = runCatching { response.body?.string()?.take(140) }.getOrNull().orEmpty()
                    val msg = when (response.code) {
                        401, 403 -> "Clave de Kokoro inválida o sin permiso."
                        404 -> "Endpoint Kokoro no encontrado ($url)."
                        429 -> "Límite de peticiones Kokoro alcanzado."
                        else -> "Kokoro HTTP ${response.code}${if (errSnippet.isNotBlank()) ": $errSnippet" else ""}"
                    }
                    KokoroSynthesisResult.Failure(msg, response.code)
                } else {
                    val body = response.body ?: return@use KokoroSynthesisResult.Failure("Respuesta de audio vacía.")
                    val bytes = body.bytes()
                    if (bytes.size < 256) {
                        return@use KokoroSynthesisResult.Failure("Audio Kokoro demasiado corto o vacío.")
                    }
                    val ext = if (response.header("Content-Type").orEmpty().contains("wav", ignoreCase = true)) "wav" else "mp3"
                    val outFile = File(cacheDir, "kokoro_utt_${System.nanoTime()}.$ext")
                    outFile.writeBytes(bytes)
                    KokoroSynthesisResult.Success(
                        audioFile = outFile,
                        latencyMs = latency,
                        voiceId = voiceId
                    )
                }
            }
        } catch (e: Exception) {
            KokoroSynthesisResult.Failure(e.message ?: "Error de red al conectar con Kokoro.")
        } finally {
            activeCall.compareAndSet(call, null)
        }
    }

    fun cleanupOldCache() {
        runCatching {
            val files = cacheDir.listFiles { f -> f.name.startsWith("kokoro_utt_") } ?: return
            val cutoff = System.currentTimeMillis() - 120_000L
            files.filter { it.lastModified() < cutoff }.forEach { runCatching { it.delete() } }
        }
    }
}
