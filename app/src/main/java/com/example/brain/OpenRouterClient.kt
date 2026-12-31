package com.example.brain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class TokenValidationResult(
    val valid: Boolean,
    val label: String,
    val latencyMs: Long,
    val error: String? = null
)

data class KeyUsageInfo(
    val label: String,
    val usageUsd: Double,
    val limitUsd: Double,
    val isFreeTier: Boolean,
    val latencyMs: Long
)

data class ToolCallSpec(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class ChatCompletionResult(
    val text: String,
    val toolCalls: List<ToolCallSpec>,
    val modelUsed: String,
    val latencyMs: Long
)

sealed interface OpenRouterOutcome {
    data class Success(val result: ChatCompletionResult) : OpenRouterOutcome
    data class Failure(val code: Int, val message: String) : OpenRouterOutcome
}

class OpenRouterClient {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun validateToken(token: String): TokenValidationResult = withContext(Dispatchers.IO) {
        val trimmed = token.trim()
        if (trimmed.length < 16) {
            return@withContext TokenValidationResult(false, "", 0L, "Token demasiado corto")
        }
        val start = System.currentTimeMillis()
        val request = Request.Builder()
            .url(AUTH_KEY_URL)
            .header("Authorization", "Bearer $trimmed")
            .header("HTTP-Referer", APP_REFERER)
            .header("X-Title", APP_TITLE)
            .get()
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val label = runCatching {
                        JSONObject(body).optJSONObject("data")?.optString("label").orEmpty()
                    }.getOrDefault("")
                    return@withContext TokenValidationResult(
                        valid = true,
                        label = label.ifBlank { "OpenRouter conectado" },
                        latencyMs = latency
                    )
                }
                val message = extractErrorMessage(body, response.code)
                TokenValidationResult(false, "", latency, message)
            }
        }.getOrElse { error ->
            TokenValidationResult(false, "", System.currentTimeMillis() - start, error.message ?: "Error de red")
        }
    }

    suspend fun fetchKeyUsage(token: String): Result<KeyUsageInfo> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val request = Request.Builder()
            .url(AUTH_KEY_URL)
            .header("Authorization", "Bearer ${token.trim()}")
            .header("HTTP-Referer", APP_REFERER)
            .header("X-Title", APP_TITLE)
            .get()
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) error(extractErrorMessage(body, response.code))
                val data = JSONObject(body).optJSONObject("data") ?: JSONObject()
                KeyUsageInfo(
                    label = data.optString("label").ifBlank { "OpenRouter" },
                    usageUsd = data.optDouble("usage", 0.0),
                    limitUsd = if (data.isNull("limit")) -1.0 else data.optDouble("limit", -1.0),
                    isFreeTier = data.optBoolean("is_free_tier", true),
                    latencyMs = latency
                )
            }
        }
    }

    suspend fun probeModelLatency(token: String, model: String): Result<Long> = withContext(Dispatchers.IO) {
        val messages = JSONArray().put(JSONObject().put("role", "user").put("content", "Responde solo: ok"))
        val start = System.currentTimeMillis()
        when (val outcome = executeStreamingCall(token, model, messages, null) {}) {
            is OpenRouterOutcome.Success -> Result.success(System.currentTimeMillis() - start)
            is OpenRouterOutcome.Failure -> Result.failure(IllegalStateException("${outcome.message} (HTTP ${outcome.code})"))
        }
    }

    suspend fun analyzeImageWithVision(
        token: String,
        base64Jpeg: String,
        prompt: String
    ): OpenRouterOutcome = withContext(Dispatchers.IO) {
        val contentArr = JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(
                JSONObject()
                    .put("type", "image_url")
                    .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$base64Jpeg"))
            )
        val messages = JSONArray()
            .put(
                JSONObject()
                    .put("role", "system")
                    .put("content", "Eres C.A.P.I.T.A.I.N. Analiza la imagen con precisión en español latinoamericano breve, llama al usuario Jefe y no uses emojis.")
            )
            .put(JSONObject().put("role", "user").put("content", contentArr))

        var lastCode = 0
        var lastMessage = "Sin respuesta de visión"
        for (model in VISION_MODEL_POOL) {
            val outcome = executeStreamingCall(token, model, messages, null) {}
            when (outcome) {
                is OpenRouterOutcome.Success -> return@withContext outcome
                is OpenRouterOutcome.Failure -> {
                    lastCode = outcome.code
                    lastMessage = outcome.message
                    if (outcome.code == 401 || outcome.code == 403) return@withContext outcome
                }
            }
        }
        OpenRouterOutcome.Failure(lastCode, lastMessage)
    }

    suspend fun completeWithFailover(
        token: String,
        messages: JSONArray,
        tools: JSONArray?,
        preferredModel: String = "",
        onStreamDelta: (String) -> Unit = {}
    ): OpenRouterOutcome = withContext(Dispatchers.IO) {
        var lastCode = 0
        var lastMessage = "Sin respuesta de OpenRouter"
        val basePool = if (tools != null && tools.length() > 0) TOOL_MODEL_FAILOVER_POOL else MODEL_FAILOVER_POOL
        val pool = if (preferredModel.isNotBlank()) {
            (listOf(preferredModel.trim()) + basePool).distinct()
        } else {
            basePool
        }
        for (model in pool) {
            val outcome = executeStreamingCall(token, model, messages, tools, onStreamDelta)
            when (outcome) {
                is OpenRouterOutcome.Success -> return@withContext outcome
                is OpenRouterOutcome.Failure -> {
                    lastCode = outcome.code
                    lastMessage = outcome.message
                    if (outcome.code == 401 || outcome.code == 403) {
                        return@withContext outcome
                    }
                }
            }
        }
        OpenRouterOutcome.Failure(lastCode, lastMessage)
    }

    private fun executeStreamingCall(
        token: String,
        model: String,
        messages: JSONArray,
        tools: JSONArray?,
        onStreamDelta: (String) -> Unit
    ): OpenRouterOutcome {
        val payload = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("stream", true)
            .put("temperature", 0.35)
        if (tools != null && tools.length() > 0) {
            payload.put("tools", tools)
            payload.put("tool_choice", "auto")
        }

        val request = Request.Builder()
            .url(CHAT_COMPLETIONS_URL)
            .header("Authorization", "Bearer ${token.trim()}")
            .header("Content-Type", "application/json")
            .header("HTTP-Referer", APP_REFERER)
            .header("X-Title", APP_TITLE)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val start = System.currentTimeMillis()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    return OpenRouterOutcome.Failure(
                        response.code,
                        extractErrorMessage(body, response.code)
                    )
                }
                val stream = response.body?.byteStream()
                    ?: return OpenRouterOutcome.Failure(500, "Flujo de respuesta vacío")
                val textBuilder = StringBuilder()
                val toolBuilders = linkedMapOf<Int, MutableToolBuilder>()
                var actualModel = model

                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                    for (line in lines) {
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data == "[DONE]" || data.isBlank()) continue
                        val json = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        val reportedModel = json.optString("model")
                        if (reportedModel.isNotBlank()) actualModel = reportedModel
                        val choice = json.optJSONArray("choices")?.optJSONObject(0) ?: continue
                        val delta = choice.optJSONObject("delta") ?: continue
                        val contentChunk = delta.optString("content", "")
                        if (contentChunk.isNotEmpty() && contentChunk != "null") {
                            textBuilder.append(contentChunk)
                            onStreamDelta(contentChunk)
                        }
                        val toolChunks = delta.optJSONArray("tool_calls") ?: continue
                        for (i in 0 until toolChunks.length()) {
                            val chunk = toolChunks.optJSONObject(i) ?: continue
                            val idx = chunk.optInt("index", i)
                            val builder = toolBuilders.getOrPut(idx) { MutableToolBuilder() }
                            chunk.optString("id").takeIf { it.isNotBlank() && it != "null" }?.let {
                                builder.id = it
                            }
                            val fn = chunk.optJSONObject("function")
                            fn?.optString("name")?.takeIf { it.isNotBlank() && it != "null" }?.let {
                                builder.name = it
                            }
                            fn?.optString("arguments")?.takeIf { it.isNotEmpty() && it != "null" }?.let {
                                builder.args.append(it)
                            }
                        }
                    }
                }

                val toolCalls = toolBuilders.values.mapNotNull { builder ->
                    if (builder.name.isBlank()) null
                    else ToolCallSpec(
                        id = builder.id.ifBlank { "call_${System.nanoTime()}" },
                        name = builder.name,
                        argumentsJson = builder.args.toString().ifBlank { "{}" }
                    )
                }

                OpenRouterOutcome.Success(
                    ChatCompletionResult(
                        text = textBuilder.toString().trim(),
                        toolCalls = toolCalls,
                        modelUsed = actualModel,
                        latencyMs = System.currentTimeMillis() - start
                    )
                )
            }
        }.getOrElse { error ->
            OpenRouterOutcome.Failure(0, error.message ?: "Error de conexión")
        }
    }

    private fun extractErrorMessage(body: String, code: Int): String {
        val parsed = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        return parsed.ifBlank { "HTTP $code en OpenRouter" }
    }

    private class MutableToolBuilder(
        var id: String = "",
        var name: String = "",
        val args: StringBuilder = StringBuilder()
    )

    companion object {
        private const val AUTH_KEY_URL = "https://openrouter.ai/api/v1/auth/key"
        private const val CHAT_COMPLETIONS_URL = "https://openrouter.ai/api/v1/chat/completions"
        private const val APP_REFERER = "https://capitain.local"
        private const val APP_TITLE = "C.A.P.I.T.A.I.N."
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val MODEL_FAILOVER_POOL = listOf(
            "openrouter/free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "google/gemini-2.0-flash-exp:free",
            "mistralai/mistral-small-3.1-24b-instruct:free"
        )
        val TOOL_MODEL_FAILOVER_POOL = listOf(
            "meta-llama/llama-3.3-70b-instruct:free",
            "google/gemini-2.0-flash-exp:free",
            "mistralai/mistral-small-3.1-24b-instruct:free",
            "openrouter/free"
        )
        val VISION_MODEL_POOL = listOf(
            "google/gemini-2.0-flash-exp:free",
            "meta-llama/llama-3.2-11b-vision-instruct:free",
            "openrouter/free"
        )
    }
}
