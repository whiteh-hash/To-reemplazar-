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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.min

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
    val latencyMs: Long,
    val failoverAttempts: Int = 0
)

data class FreeModelEntry(
    val id: String,
    val supportsTools: Boolean,
    val supportsVision: Boolean,
    val contextLength: Int = 0
)

data class OpenRouterModelHealth(
    val modelId: String,
    val supportsTools: Boolean,
    val supportsVision: Boolean,
    val inCooldown: Boolean,
    val cooldownRemainingSec: Long,
    val avgLatencyMs: Long,
    val successCount: Int,
    val failureCount: Int,
    val lastError: String = ""
)

data class OpenRouterPoolSnapshot(
    val totalFreeModels: Int = 0,
    val availableNow: Int = 0,
    val inCooldown: Int = 0,
    val activeModel: String = "openrouter/free",
    val catalogUpdatedAtMs: Long = 0L,
    val models: List<OpenRouterModelHealth> = emptyList()
)

sealed interface OpenRouterOutcome {
    data class Success(val result: ChatCompletionResult) : OpenRouterOutcome
    data class Failure(
        val code: Int,
        val message: String,
        val isTokenInvalid: Boolean = false
    ) : OpenRouterOutcome
}

private class ModelHealthRecord {
    @Volatile var successCount: Int = 0
    @Volatile var failureCount: Int = 0
    @Volatile var consecutiveFailures: Int = 0
    @Volatile var avgLatencyMs: Long = 0L
    @Volatile var cooldownUntilMs: Long = 0L
    @Volatile var lastError: String = ""
    @Volatile var supportsToolsOverride: Boolean? = null

    fun recordSuccess(latencyMs: Long) {
        successCount++
        consecutiveFailures = 0
        cooldownUntilMs = 0L
        lastError = ""
        avgLatencyMs = if (avgLatencyMs == 0L) latencyMs else ((avgLatencyMs * 3L) + latencyMs) / 4L
    }

    fun recordFailure(cooldownMs: Long, reason: String) {
        failureCount++
        consecutiveFailures++
        lastError = reason.take(120)
        val until = System.currentTimeMillis() + cooldownMs
        if (until > cooldownUntilMs) cooldownUntilMs = until
    }
}

class OpenRouterClient {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val healthMap = ConcurrentHashMap<String, ModelHealthRecord>()
    @Volatile private var cachedCatalog: List<FreeModelEntry> = seedFallbackCatalog()
    @Volatile private var catalogLastFetchMs: Long = 0L
    @Volatile private var lastActiveModel: String = "openrouter/free"

    private fun healthOf(modelId: String): ModelHealthRecord =
        healthMap.getOrPut(modelId) { ModelHealthRecord() }

    private fun seedFallbackCatalog(): List<FreeModelEntry> = listOf(
        FreeModelEntry("openrouter/free", supportsTools = true, supportsVision = false),
        FreeModelEntry("meta-llama/llama-3.3-70b-instruct:free", supportsTools = true, supportsVision = false),
        FreeModelEntry("google/gemini-2.0-flash-exp:free", supportsTools = true, supportsVision = true),
        FreeModelEntry("mistralai/mistral-small-3.1-24b-instruct:free", supportsTools = true, supportsVision = false),
        FreeModelEntry("qwen/qwen-2.5-72b-instruct:free", supportsTools = true, supportsVision = false),
        FreeModelEntry("deepseek/deepseek-chat-v3-0324:free", supportsTools = true, supportsVision = false),
        FreeModelEntry("meta-llama/llama-3.2-11b-vision-instruct:free", supportsTools = false, supportsVision = true),
        FreeModelEntry("nvidia/llama-3.1-nemotron-70b-instruct:free", supportsTools = false, supportsVision = false)
    )

    suspend fun refreshFreeCatalogIfNeeded(token: String = "", force: Boolean = false): OpenRouterPoolSnapshot =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val stale = now - catalogLastFetchMs > CATALOG_TTL_MS
            if (force || stale) {
                val reqBuilder = Request.Builder()
                    .url(MODELS_URL)
                    .header("HTTP-Referer", APP_REFERER)
                    .header("X-Title", APP_TITLE)
                    .get()
                if (token.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer ${token.trim()}")
                }
                runCatching {
                    client.newCall(reqBuilder.build()).execute().use { response ->
                        if (response.isSuccessful) {
                            val body = response.body?.string().orEmpty()
                            val parsed = parseFreeModelsCatalog(body)
                            if (parsed.isNotEmpty()) {
                                cachedCatalog = parsed
                                catalogLastFetchMs = now
                                OpenJarvisEventBus.emit(
                                    subsystem = EventSubsystem.OPENROUTER,
                                    title = "Catálogo gratuito actualizado",
                                    detail = "${parsed.size} modelos :free detectados",
                                    severity = EventSeverity.NOMINAL
                                )
                            }
                        }
                    }
                }
            }
            val snap = getPoolSnapshot()
            OpenJarvisEventBus.updateOpenRouterPool(
                total = snap.totalFreeModels,
                available = snap.availableNow,
                cooldown = snap.inCooldown,
                activeModel = snap.activeModel
            )
            snap
        }

    private fun parseFreeModelsCatalog(body: String): List<FreeModelEntry> {
        val data = runCatching { JSONObject(body).optJSONArray("data") }.getOrNull() ?: return emptyList()
        val found = linkedMapOf<String, FreeModelEntry>()
        // Always keep OpenRouter's native auto-router at the top as a fast anchor.
        found["openrouter/free"] = FreeModelEntry("openrouter/free", supportsTools = true, supportsVision = false)
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optString("id").trim()
            if (id.isBlank()) continue
            val pricing = item.optJSONObject("pricing")
            val promptFree = pricing?.optString("prompt")?.toDoubleOrNull() == 0.0
            val compFree = pricing?.optString("completion")?.toDoubleOrNull() == 0.0
            val isFree = id.endsWith(":free", ignoreCase = true) || id == "openrouter/free" || (promptFree && compFree)
            if (!isFree) continue

            val paramsArr = item.optJSONArray("supported_parameters")
            var supportsTools = id == "openrouter/free"
            if (paramsArr != null) {
                for (j in 0 until paramsArr.length()) {
                    if (paramsArr.optString(j).equals("tools", ignoreCase = true)) {
                        supportsTools = true
                        break
                    }
                }
            }
            val arch = item.optJSONObject("architecture")
            val inputMods = arch?.optJSONArray("input_modalities")
            var supportsVision = false
            if (inputMods != null) {
                for (j in 0 until inputMods.length()) {
                    if (inputMods.optString(j).equals("image", ignoreCase = true)) {
                        supportsVision = true
                        break
                    }
                }
            }
            val ctxLen = item.optInt("context_length", 0)
            found[id] = FreeModelEntry(
                id = id,
                supportsTools = supportsTools,
                supportsVision = supportsVision,
                contextLength = ctxLen
            )
        }
        return found.values.toList()
    }

    fun getPoolSnapshot(): OpenRouterPoolSnapshot {
        val now = System.currentTimeMillis()
        val entries = cachedCatalog.map { entry ->
            val rec = healthOf(entry.id)
            val remainingMs = (rec.cooldownUntilMs - now).coerceAtLeast(0L)
            OpenRouterModelHealth(
                modelId = entry.id,
                supportsTools = rec.supportsToolsOverride ?: entry.supportsTools,
                supportsVision = entry.supportsVision,
                inCooldown = remainingMs > 0L,
                cooldownRemainingSec = remainingMs / 1000L,
                avgLatencyMs = rec.avgLatencyMs,
                successCount = rec.successCount,
                failureCount = rec.failureCount,
                lastError = rec.lastError
            )
        }.sortedWith(
            compareBy<OpenRouterModelHealth> { it.inCooldown }
                .thenBy { if (it.avgLatencyMs > 0L) it.avgLatencyMs else Long.MAX_VALUE }
                .thenByDescending { it.successCount }
        )
        val cooldownCount = entries.count { it.inCooldown }
        return OpenRouterPoolSnapshot(
            totalFreeModels = entries.size,
            availableNow = (entries.size - cooldownCount).coerceAtLeast(0),
            inCooldown = cooldownCount,
            activeModel = lastActiveModel,
            catalogUpdatedAtMs = catalogLastFetchMs,
            models = entries
        )
    }

    fun getDiscoveredFreeModelIds(): List<String> = cachedCatalog.map { it.id }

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
                    refreshFreeCatalogIfNeeded(trimmed, force = false)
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
            is OpenRouterOutcome.Success -> {
                val ms = System.currentTimeMillis() - start
                healthOf(model).recordSuccess(ms)
                lastActiveModel = outcome.result.modelUsed
                Result.success(ms)
            }
            is OpenRouterOutcome.Failure -> Result.failure(IllegalStateException("${outcome.message} (HTTP ${outcome.code})"))
        }
    }

    suspend fun analyzeImageWithVision(
        token: String,
        base64Jpeg: String,
        prompt: String
    ): OpenRouterOutcome = withContext(Dispatchers.IO) {
        refreshFreeCatalogIfNeeded(token, force = false)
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
                    .put("content", "Eres C.A.P.I.T.A.I.N. Analiza la imagen con precisión en español latinoamericano breve, sin emojis.")
            )
            .put(JSONObject().put("role", "user").put("content", contentArr))

        val candidates = buildRankedCandidates(requireTools = false, requireVision = true, preferredModel = "")
        executeFailoverChain(token, candidates, messages, tools = null, onStreamDelta = {})
    }

    suspend fun completeWithFailover(
        token: String,
        messages: JSONArray,
        tools: JSONArray?,
        preferredModel: String = "",
        onStreamDelta: (String) -> Unit = {}
    ): OpenRouterOutcome = withContext(Dispatchers.IO) {
        refreshFreeCatalogIfNeeded(token, force = false)
        val needsTools = tools != null && tools.length() > 0
        val candidates = buildRankedCandidates(
            requireTools = needsTools,
            requireVision = false,
            preferredModel = preferredModel
        )
        executeFailoverChain(token, candidates, messages, tools, onStreamDelta)
    }

    private fun buildRankedCandidates(
        requireTools: Boolean,
        requireVision: Boolean,
        preferredModel: String
    ): List<String> {
        val now = System.currentTimeMillis()
        val matching = cachedCatalog.filter { entry ->
            val toolsOk = !requireTools || (healthOf(entry.id).supportsToolsOverride ?: entry.supportsTools)
            val visionOk = !requireVision || entry.supportsVision
            toolsOk && visionOk
        }.ifEmpty {
            if (requireVision) VISION_MODEL_POOL.map { FreeModelEntry(it, false, true) }
            else cachedCatalog
        }

        val sorted = matching.sortedWith(
            compareBy<FreeModelEntry> { healthOf(it.id).cooldownUntilMs > now }
                .thenBy { if (healthOf(it.id).cooldownUntilMs > now) healthOf(it.id).cooldownUntilMs else 0L }
                .thenBy {
                    val lat = healthOf(it.id).avgLatencyMs
                    if (lat > 0L) lat else 99999L
                }
                .thenByDescending { healthOf(it.id).successCount }
        ).map { it.id }

        val fallbackList = when {
            requireVision -> VISION_MODEL_POOL
            requireTools -> TOOL_MODEL_FAILOVER_POOL
            else -> MODEL_FAILOVER_POOL
        }

        val combined = buildList {
            if (preferredModel.isNotBlank()) add(preferredModel.trim())
            addAll(sorted)
            addAll(fallbackList)
        }.distinct()

        // Cap attempts per request so a total outage returns quickly and honestly.
        return combined.take(MAX_FAILOVER_ATTEMPTS)
    }

    private fun executeFailoverChain(
        token: String,
        candidates: List<String>,
        messages: JSONArray,
        tools: JSONArray?,
        onStreamDelta: (String) -> Unit
    ): OpenRouterOutcome {
        var lastCode = 0
        var lastMessage = "Sin respuesta de modelos gratuitos en OpenRouter"
        var attempts = 0
        val needsTools = tools != null && tools.length() > 0

        for (i in candidates.indices) {
            val model = candidates[i]
            attempts++
            val outcome = executeStreamingCall(token, model, messages, tools, onStreamDelta)
            when (outcome) {
                is OpenRouterOutcome.Success -> {
                    val rec = healthOf(model)
                    rec.recordSuccess(outcome.result.latencyMs)
                    lastActiveModel = outcome.result.modelUsed
                    val snap = getPoolSnapshot()
                    OpenJarvisEventBus.updateOpenRouterPool(
                        total = snap.totalFreeModels,
                        available = snap.availableNow,
                        cooldown = snap.inCooldown,
                        activeModel = lastActiveModel
                    )
                    OpenJarvisEventBus.recordCloudCall(lastActiveModel, outcome.result.latencyMs)
                    if (i > 0) {
                        OpenJarvisEventBus.emit(
                            subsystem = EventSubsystem.OPENROUTER,
                            title = "Failover exitoso → ${lastActiveModel.substringAfterLast('/')}",
                            detail = "Tras $attempts intento(s) con el mismo token",
                            latencyMs = outcome.result.latencyMs,
                            severity = EventSeverity.NOMINAL
                        )
                    }
                    return OpenRouterOutcome.Success(outcome.result.copy(failoverAttempts = attempts - 1))
                }

                is OpenRouterOutcome.Failure -> {
                    lastCode = outcome.code
                    lastMessage = outcome.message
                    // ONLY HTTP 401/403 means the token itself is invalid/revoked!
                    if (outcome.code == 401) {
                        OpenJarvisEventBus.emit(
                            subsystem = EventSubsystem.OPENROUTER,
                            title = "Clave OpenRouter inválida (401)",
                            detail = outcome.message,
                            severity = EventSeverity.ERROR
                        )
                        return OpenRouterOutcome.Failure(
                            code = 401,
                            message = "Tu token de OpenRouter no es válido o fue revocado. Actualízalo en Ajustes.",
                            isTokenInvalid = true
                        )
                    }

                    // HTTP 400 when tools were sent often means this specific free model lacks tool-calling support.
                    if (outcome.code == 400 && needsTools &&
                        (outcome.message.contains("tool", ignoreCase = true) ||
                            outcome.message.contains("function", ignoreCase = true) ||
                            outcome.message.contains("support", ignoreCase = true))
                    ) {
                        healthOf(model).supportsToolsOverride = false
                        val nextName = candidates.getOrNull(i + 1)?.substringAfterLast('/') ?: "siguiente"
                        OpenJarvisEventBus.emit(
                            subsystem = EventSubsystem.OPENROUTER,
                            title = "${model.substringAfterLast('/')} sin tools → $nextName",
                            detail = "Rotando automáticamente",
                            severity = EventSeverity.WARNING
                        )
                        continue
                    }

                    val rec = healthOf(model)
                    val cooldownMs = computeCooldownMs(outcome.code, rec.consecutiveFailures, outcome.message)
                    rec.recordFailure(cooldownMs, outcome.message)
                    val nextModel = candidates.getOrNull(i + 1)
                    val reasonLabel = when (outcome.code) {
                        429 -> "Cuota/límite"
                        404, 410 -> "No disponible"
                        502, 503, 504, 529 -> "Saturado"
                        0 -> "Red/timeout"
                        else -> "HTTP ${outcome.code}"
                    }
                    OpenJarvisEventBus.emit(
                        subsystem = EventSubsystem.OPENROUTER,
                        title = if (nextModel != null) {
                            "$reasonLabel en ${model.substringAfterLast('/')} → ${nextModel.substringAfterLast('/')}"
                        } else {
                            "$reasonLabel en ${model.substringAfterLast('/')}"
                        },
                        detail = "Cooldown ${cooldownMs / 1000L}s · mismo token activo",
                        severity = EventSeverity.WARNING
                    )
                }
            }
        }

        val snap = getPoolSnapshot()
        OpenJarvisEventBus.updateOpenRouterPool(
            total = snap.totalFreeModels,
            available = snap.availableNow,
            cooldown = snap.inCooldown
        )

        val friendlyMessage = if (lastCode == 429) {
            "Todos los modelos gratuitos probados ($attempts) están en pausa temporal por cuota. Tu token sigue siendo válido; reintenta en breve o usa comandos locales."
        } else {
            "$lastMessage (probados $attempts modelos gratis; tu token sigue activo)"
        }
        return OpenRouterOutcome.Failure(lastCode, friendlyMessage, isTokenInvalid = false)
    }

    private fun computeCooldownMs(httpCode: Int, prevFailures: Int, message: String): Long {
        val retryAfterSec = Regex("""retry[- ]after[:\s]+(\d{1,4})""", RegexOption.IGNORE_CASE)
            .find(message)?.groupValues?.getOrNull(1)?.toLongOrNull()
        if (retryAfterSec != null && retryAfterSec > 0L) {
            return retryAfterSec.coerceIn(15L, 1800L) * 1000L
        }
        return when (httpCode) {
            429 -> {
                val backoff = when (prevFailures) {
                    0 -> 60_000L
                    1 -> 5 * 60_000L
                    else -> 15 * 60_000L
                }
                backoff
            }
            404, 410 -> 6 * 60 * 60_000L
            502, 503, 504, 529 -> min(180_000L, 45_000L * (prevFailures + 1))
            402 -> 30 * 60_000L
            0 -> 45_000L
            else -> 60_000L
        }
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
        var emittedAnyDelta = false
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val retryHdr = response.header("Retry-After")
                    val rawMsg = extractErrorMessage(body, response.code)
                    val enriched = if (!retryHdr.isNullOrBlank()) "$rawMsg (retry-after: $retryHdr)" else rawMsg
                    return OpenRouterOutcome.Failure(response.code, enriched)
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
                            emittedAnyDelta = true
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
            if (emittedAnyDelta) {
                OpenRouterOutcome.Failure(0, "Conexión interrumpida durante streaming: ${error.message}")
            } else {
                OpenRouterOutcome.Failure(0, error.message ?: "Error de conexión")
            }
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
        private const val MODELS_URL = "https://openrouter.ai/api/v1/models"
        private const val CHAT_COMPLETIONS_URL = "https://openrouter.ai/api/v1/chat/completions"
        private const val APP_REFERER = "https://capitain.local"
        private const val APP_TITLE = "C.A.P.I.T.A.I.N."
        private const val CATALOG_TTL_MS = 6 * 60 * 60_000L
        private const val MAX_FAILOVER_ATTEMPTS = 8
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        val MODEL_FAILOVER_POOL = listOf(
            "openrouter/free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "google/gemini-2.0-flash-exp:free",
            "mistralai/mistral-small-3.1-24b-instruct:free",
            "qwen/qwen-2.5-72b-instruct:free",
            "deepseek/deepseek-chat-v3-0324:free"
        )
        val TOOL_MODEL_FAILOVER_POOL = listOf(
            "openrouter/free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "google/gemini-2.0-flash-exp:free",
            "mistralai/mistral-small-3.1-24b-instruct:free",
            "qwen/qwen-2.5-72b-instruct:free"
        )
        val VISION_MODEL_POOL = listOf(
            "google/gemini-2.0-flash-exp:free",
            "meta-llama/llama-3.2-11b-vision-instruct:free",
            "openrouter/free"
        )
    }
}
