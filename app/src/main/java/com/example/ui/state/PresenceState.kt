package com.example.ui.state

import com.example.godseye.GodsEyeState

enum class PresenceMode {
    IDLE,
    LISTENING,
    SPEAKING,
    WORKING,
    ERROR,
    SLEEP
}

enum class AuraPhase {
    OFF,
    SEARCHING,
    LOADING,
    DONE,
    ERROR
}

enum class ReportDisplayMode {
    AMBIENT,
    CARD,
    THEATER
}

enum class ReportPanelKind {
    COVER,
    SUMMARY,
    SOURCE,
    METRIC,
    ACTIONS
}

data class ReportPanel(
    val id: String,
    val kind: ReportPanelKind,
    val eyebrow: String,
    val headline: String,
    val body: String,
    val referenceUrl: String = "",
    val metricValue: String = "",
    val imageUrl: String = ""
)

data class ReportSession(
    val id: String,
    val title: String,
    val subtitle: String,
    val generatedAt: Long,
    val modelUsed: String,
    val mode: ReportDisplayMode,
    val panels: List<ReportPanel>,
    val activeIndex: Int = 0,
    val isSensitive: Boolean = false,
    val isPlaying: Boolean = false,
    val plainTextMode: Boolean = false,
    val godsEyeState: GodsEyeState? = null
) {
    val activePanel: ReportPanel? get() = panels.getOrNull(activeIndex)
}

data class ConversationEntry(
    val id: Long,
    val userText: String,
    val assistantText: String,
    val modelUsed: String,
    val sources: List<Pair<String, String>> = emptyList(),
    val timestamp: Long
)

data class AuraState(
    val phase: AuraPhase = AuraPhase.OFF,
    val progress: Float = 0f,
    val statusText: String = "",
    val dimmed: Boolean = false
)

object ReportModeSelector {
    fun selectMode(panels: List<ReportPanel>): ReportDisplayMode {
        val meaningful = panels.count { it.kind != ReportPanelKind.COVER && it.kind != ReportPanelKind.ACTIONS }
        return when {
            meaningful <= 1 -> ReportDisplayMode.AMBIENT
            meaningful <= 3 -> ReportDisplayMode.CARD
            else -> ReportDisplayMode.THEATER
        }
    }
}
