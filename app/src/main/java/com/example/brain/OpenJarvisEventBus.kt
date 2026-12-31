package com.example.brain

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class EventSubsystem(val tag: String) {
    VOICE("VOZ"),
    HOME_ASSIST("HOME"),
    OPENROUTER("OPENROUTER"),
    UBUNTU("UBUNTU"),
    GODSEYE("GODSEYE"),
    RESEARCH("RESEARCH"),
    BRIEFING("BRIEFING"),
    TOOL("TOOL")
}

enum class EventSeverity {
    INFO,
    NOMINAL,
    WARNING,
    ERROR
}

data class JarvEvent(
    val id: Long = System.nanoTime(),
    val timestampMs: Long = System.currentTimeMillis(),
    val subsystem: EventSubsystem,
    val title: String,
    val detail: String = "",
    val latencyMs: Long = 0L,
    val severity: EventSeverity = EventSeverity.INFO
) {
    val timeLabel: String
        get() = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))
}

data class OpenJarvisTelemetrySnapshot(
    val activeModel: String = "local-rules",
    val freeModelsTotal: Int = 0,
    val freeModelsAvailable: Int = 0,
    val freeModelsCooldown: Int = 0,
    val localCalls: Int = 0,
    val cloudCalls: Int = 0,
    val avgLatencyMs: Long = 0L,
    val lastRouteNote: String = "Listo",
    val recentEvents: List<JarvEvent> = emptyList(),
    val estimatedEnergyNote: String = "Eficiencia local"
)

object OpenJarvisEventBus {
    private const val MAX_RECENT = 60

    private val _stream = MutableSharedFlow<JarvEvent>(extraBufferCapacity = 64)
    val stream: SharedFlow<JarvEvent> = _stream.asSharedFlow()

    private val _telemetry = MutableStateFlow(OpenJarvisTelemetrySnapshot())
    val telemetry: StateFlow<OpenJarvisTelemetrySnapshot> = _telemetry.asStateFlow()

    private val latencySamples = ArrayDeque<Long>()

    fun emit(
        subsystem: EventSubsystem,
        title: String,
        detail: String = "",
        latencyMs: Long = 0L,
        severity: EventSeverity = EventSeverity.INFO
    ) {
        val event = JarvEvent(
            subsystem = subsystem,
            title = title,
            detail = detail,
            latencyMs = latencyMs,
            severity = severity
        )
        _stream.tryEmit(event)
        val current = _telemetry.value
        val nextEvents = (listOf(event) + current.recentEvents).take(MAX_RECENT)
        if (latencyMs > 0L) {
            synchronized(latencySamples) {
                if (latencySamples.size >= 24) latencySamples.removeFirst()
                latencySamples.addLast(latencyMs)
            }
        }
        val avg = synchronized(latencySamples) {
            if (latencySamples.isEmpty()) current.avgLatencyMs else latencySamples.average().toLong()
        }
        _telemetry.value = current.copy(
            recentEvents = nextEvents,
            avgLatencyMs = avg,
            lastRouteNote = "${subsystem.tag}: $title"
        )
    }

    fun recordLocalCall() {
        val cur = _telemetry.value
        val nextLocal = cur.localCalls + 1
        _telemetry.value = cur.copy(
            localCalls = nextLocal,
            estimatedEnergyNote = computeEfficiencyNote(nextLocal, cur.cloudCalls)
        )
    }

    fun recordCloudCall(modelUsed: String, latencyMs: Long) {
        val cur = _telemetry.value
        val nextCloud = cur.cloudCalls + 1
        synchronized(latencySamples) {
            if (latencySamples.size >= 24) latencySamples.removeFirst()
            if (latencyMs > 0L) latencySamples.addLast(latencyMs)
        }
        val avg = synchronized(latencySamples) {
            if (latencySamples.isEmpty()) latencyMs else latencySamples.average().toLong()
        }
        _telemetry.value = cur.copy(
            activeModel = modelUsed,
            cloudCalls = nextCloud,
            avgLatencyMs = avg,
            estimatedEnergyNote = computeEfficiencyNote(cur.localCalls, nextCloud)
        )
    }

    fun updateOpenRouterPool(
        total: Int,
        available: Int,
        cooldown: Int,
        activeModel: String? = null
    ) {
        val cur = _telemetry.value
        _telemetry.value = cur.copy(
            activeModel = activeModel?.takeIf { it.isNotBlank() } ?: cur.activeModel,
            freeModelsTotal = total,
            freeModelsAvailable = available,
            freeModelsCooldown = cooldown
        )
    }

    private fun computeEfficiencyNote(localCalls: Int, cloudCalls: Int): String {
        val total = (localCalls + cloudCalls).coerceAtLeast(1)
        val localPct = (localCalls * 100) / total
        return when {
            localPct >= 75 -> "Óptimo ($localPct% local)"
            localPct >= 40 -> "Híbrido ($localPct% local)"
            else -> "Cloud activo ($localPct% local)"
        }
    }
}
