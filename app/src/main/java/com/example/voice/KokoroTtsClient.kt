package com.example.voice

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
            // Official cloud providers like DeepInfra require a bearer key; self-hosted FastAPI endpoints may not.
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
        val httpCode: Int = 0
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

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun cancelActive() {
        activeCall.getAndSet(null)?.cancel()
    }

    suspend fun synthesize(
        text: String,
        config: KokoroConfig,
        speed: Float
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

        val url = config.resolveSpeechUrl()
        val resolvedVoice = config.voiceId.trim().ifBlank { KokoroConfig.DEFAULT_VOICE_ID }
        val langCode = KokoroVoiceCatalog.resolveLangCode(resolvedVoice)
        val payload = JSONObject()
            .put("model", config.modelId.trim().ifBlank { KokoroConfig.DEFAULT_MODEL })
            .put("input", cleanText)
            .put("voice", resolvedVoice)
            .put("lang_code", langCode)
            .put("speed", speed.coerceIn(0.65f, 1.55f).toDouble())
            .put("response_format", "mp3")
            .toString()

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("Accept", "audio/mpeg, audio/wav, application/octet-stream")
            .post(payload.toRequestBody(jsonMedia))

        if (config.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${config.apiKey.trim()}")
        }

        val startMs = System.currentTimeMillis()
        val call = client.newCall(reqBuilder.build())
        activeCall.getAndSet(call)?.cancel()

        return@withContext try {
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
                        voiceId = config.voiceId.trim().ifBlank { KokoroConfig.DEFAULT_VOICE_ID }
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
