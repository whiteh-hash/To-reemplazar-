package com.example.ui

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.CapitainApp
import com.example.brain.CapitainMood
import com.example.brain.DeterministicMatch
import com.example.brain.DeterministicRouter
import com.example.brain.EventSeverity
import com.example.brain.EventSubsystem
import com.example.brain.InteractionMode
import com.example.brain.KeyUsageInfo
import com.example.brain.OpenJarvisEventBus
import com.example.brain.OpenJarvisTelemetrySnapshot
import com.example.brain.OpenRouterOutcome
import com.example.brain.OpenRouterPoolSnapshot
import com.example.brain.PersonaContract
import com.example.brain.PersonalityEngine
import com.example.brain.ResearchTelemetry
import com.example.godseye.GeoCatalog
import com.example.godseye.GeoRegion
import com.example.godseye.GodsEyeEntity
import com.example.godseye.GodsEyeLayer
import com.example.godseye.GodsEyeShaderMode
import com.example.godseye.GodsEyeState
import com.example.data.AuditEntryEntity
import com.example.data.BookmarkEntity
import com.example.data.ConsentRecordEntity
import com.example.data.EpisodeEntity
import com.example.data.FactEntity
import com.example.data.MediaQueueEntity
import com.example.data.NoteEntity
import com.example.data.NotificationLogEntity
import com.example.data.RoutineEntity
import com.example.data.TaskEntity
import com.example.data.UndoAction
import com.example.scraper.YouTubeResolver
import com.example.shell.PlaybookStep
import com.example.shell.PlaybookSummary
import com.example.shell.ShellCommandTier
import com.example.shell.ShellEnvironmentSnapshot
import com.example.shell.ShellPolicyGuard
import com.example.shell.TerminalEntry
import com.example.shell.WorkspaceFileItem
import com.example.shizuku.ShizukuSnapshot
import java.text.Normalizer
import java.util.Locale
import com.example.system.CalendarContactsEngine
import com.example.system.CalendarEventItem
import com.example.system.CapitainNotificationService
import com.example.system.ContactMatch
import com.example.system.DiagnosticCheckItem
import com.example.system.DiagnosticsEngine
import com.example.system.HumanTypingEngine
import com.example.system.PodcastEpisode
import com.example.system.ReminderScheduler
import com.example.system.SensorSnapshot
import com.example.system.UpdateCheckResult
import com.example.system.WeatherReport
import com.example.tools.ConsentCategory
import com.example.tools.PendingConfirmation
import com.example.tools.ToolExecutionResult
import com.example.ui.screens.FocusMode
import com.example.ui.screens.FocusTimerState
import com.example.ui.screens.SystemSettingsSnapshot
import com.example.ui.state.AuraPhase
import com.example.ui.state.AuraState
import com.example.ui.state.ConversationEntry
import com.example.ui.state.PresenceMode
import com.example.ui.state.ReportDisplayMode
import com.example.ui.state.ReportModeSelector
import com.example.ui.state.ReportPanel
import com.example.ui.state.ReportPanelKind
import com.example.ui.state.ReportSession
import com.example.ui.theater.AgentExecStatus
import com.example.ui.theater.AgentExecutionWindowState
import com.example.ui.theater.ExecutionLayerStep
import com.example.ui.theme.VoiceFontPreset
import com.example.ui.windows.FloatingWindowState
import com.example.ui.windows.InAppUrlResolver
import com.example.ui.windows.InAppWindowKind
import com.example.voice.CapitainVoiceService
import com.example.voice.KokoroConfig
import com.example.voice.VoiceOption
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

enum class AppDestination {
    COMMAND,
    TERMINAL,
    AGENDA,
    MEMORY,
    PRIVILEGES,
    AUDIT,
    SETTINGS
}

data class CapitainUiState(
    val onboarded: Boolean = false,
    val hasToken: Boolean = false,
    val maskedToken: String = "",
    val activeModel: String = "openrouter/free",
    val lastLatencyMs: Long = 0L,
    val callCount: Long = 0L,
    val validatingToken: Boolean = false,
    val tokenError: String? = null,
    val showTokenModal: Boolean = false,
    val destination: AppDestination = AppDestination.COMMAND,
    val presenceMode: PresenceMode = PresenceMode.IDLE,
    val aura: AuraState = AuraState(),
    val statusMessage: String = "",
    val streamingDraft: String = "",
    val reducedMotion: Boolean = false,
    val lowBatteryDisabled: Boolean = false,
    val activeReport: ReportSession? = null,
    val pendingConfirmation: PendingConfirmation? = null,
    val agentExecutionWindow: AgentExecutionWindowState? = null,
    val exportedAuditJson: String? = null,
    val exportedBackupPayload: String? = null,
    val diagnosticJson: String? = null,
    val voiceServiceRunning: Boolean = false,
    val floatingWindows: List<FloatingWindowState> = emptyList(),
    val tiledWindowsMode: Boolean = false,
    val tileSplitX: Float = 0.5f,
    val tileSplitY: Float = 0.5f,
    val settings: SystemSettingsSnapshot = SystemSettingsSnapshot(),
    val weather: WeatherReport? = null,
    val weatherLoading: Boolean = false,
    val calendarEvents: List<CalendarEventItem> = emptyList(),
    val contacts: List<ContactMatch> = emptyList(),
    val podcasts: List<PodcastEpisode> = emptyList(),
    val diagnostics: List<DiagnosticCheckItem> = emptyList(),
    val keyUsage: KeyUsageInfo? = null,
    val modelLatencyText: String = "",
    val updateResult: UpdateCheckResult? = null,
    val mood: CapitainMood = CapitainMood.NEUTRAL,
    val manualMoodOverride: CapitainMood? = null,
    val terminalEntries: List<TerminalEntry> = emptyList(),
    val shellEnv: ShellEnvironmentSnapshot? = null,
    val workspaceDir: String = "",
    val workspaceFiles: List<WorkspaceFileItem> = emptyList(),
    val playbooks: List<PlaybookSummary> = emptyList(),
    val previewFileTitle: String? = null,
    val previewFileContent: String? = null,
    val focusTimer: FocusTimerState = FocusTimerState(),
    val openRouterPool: OpenRouterPoolSnapshot = OpenRouterPoolSnapshot(),
    val jarvTelemetry: OpenJarvisTelemetrySnapshot = OpenJarvisTelemetrySnapshot()
)

class CapitainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as CapitainApp
    private val tokenStore = app.tokenStore
    private val repository = app.repository
    private val undoManager = app.undoManager
    private val shizuku = app.shizukuGateway
    private val shell = app.shellEngine
    private val scraper = app.scraperEngine
    private val openRouter = app.openRouterClient
    private val godsEyeEngine = app.godsEyeEngine
    private val sensorsEngine = app.sensorsEngine
    private val weatherEngine = app.weatherEngine
    private val mediaEngine = app.mediaEngine
    private val environmentEngine = app.environmentEngine
    private val toolBus = app.toolBus
    private val voice = app.voiceEngine

    private val _uiState = MutableStateFlow(
        CapitainUiState(
            onboarded = tokenStore.isOnboardingCompleted(),
            hasToken = tokenStore.hasToken(),
            maskedToken = tokenStore.maskedTokenPreview(),
            activeModel = tokenStore.getActiveModel(),
            lastLatencyMs = tokenStore.getLastLatencyMs(),
            callCount = tokenStore.getCallCount(),
            reducedMotion = tokenStore.isReducedMotion(),
            lowBatteryDisabled = isBatteryConstrained(),
            settings = loadSettings()
        )
    )
    val uiState: StateFlow<CapitainUiState> = _uiState.asStateFlow()

    val amplitude: StateFlow<Float> = voice.amplitude
    val activeSpokenSegment: StateFlow<String> = voice.activeSpokenSegment
    val activeEmotionTag: StateFlow<String> = voice.activeEmotionTag
    val isMediaSilenced: StateFlow<Boolean> = voice.isMediaSilenced
    val activeVoiceBackend: StateFlow<String> = voice.activeVoiceBackend
    val kokoroStatus: StateFlow<String> = voice.kokoroStatus
    val spanishVoiceMissing: StateFlow<Boolean> = voice.spanishVoiceMissing
    val availableVoices: StateFlow<List<VoiceOption>> = voice.availableVoices
    val shizukuSnapshot: StateFlow<ShizukuSnapshot> = shizuku.snapshot
    val sensors: StateFlow<SensorSnapshot> = sensorsEngine.state
    val latestUndo: StateFlow<UndoAction?> = undoManager.latestUndo

    val rawEpisodes: StateFlow<List<EpisodeEntity>> = repository.recentEpisodes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val facts: StateFlow<List<FactEntity>> = repository.facts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tasks: StateFlow<List<TaskEntity>> = repository.tasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notes: StateFlow<List<NoteEntity>> = repository.notes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val routines: StateFlow<List<RoutineEntity>> = repository.routines
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val mediaQueue: StateFlow<List<MediaQueueEntity>> = repository.mediaQueue
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notifications: StateFlow<List<NotificationLogEntity>> = repository.notifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val conversation: StateFlow<List<ConversationEntry>> = repository.recentEpisodes
        .map { list ->
            list.reversed().map { ep ->
                ConversationEntry(
                    id = ep.id,
                    userText = ep.userInput,
                    assistantText = ep.assistantOutput,
                    modelUsed = ep.modelUsed,
                    sources = CapitainHelpers.parseSourcesJson(ep.sourcesJson),
                    timestamp = ep.timestamp
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val consents: StateFlow<Map<String, ConsentRecordEntity>> = repository.consents
        .map { list -> list.associateBy { it.category } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val auditLogs: StateFlow<List<AuditEntryEntity>> = repository.auditLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var activeJob: Job? = null
    private var auraFadeJob: Job? = null
    private var progressSpeechJob: Job? = null
    private var focusJob: Job? = null
    private var stopwatchJob: Job? = null
    private var researchTelemetry = ResearchTelemetry()
    private var windowZCounter = 1
    private var pendingAgentCommand: String? = null
    private var pendingAgentScriptPath: String? = null
    private var pendingAgentActor: String = "UI"
    var onExternalVoiceTrigger: (() -> Unit)? = null

    init {
        CapitainNotificationService.onLiveNotificationSpeak = { phrase ->
            voice.speakQuickStatus(phrase)
        }
        syncShakeListener(_uiState.value.settings.shakeToTalk)
        refreshDiagnostics()

        viewModelScope.launch {
            voice.isListening.collect { listening ->
                if (listening) {
                    _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.LISTENING)
                } else if (_uiState.value.presenceMode == PresenceMode.LISTENING) {
                    _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.IDLE)
                }
            }
        }
        viewModelScope.launch {
            voice.isSpeaking.collect { speaking ->
                if (speaking) {
                    _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.SPEAKING)
                } else if (_uiState.value.presenceMode == PresenceMode.SPEAKING) {
                    _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.IDLE)
                }
            }
        }
        viewModelScope.launch {
            OpenJarvisEventBus.telemetry.collect { snap ->
                _uiState.value = _uiState.value.copy(
                    jarvTelemetry = snap,
                    openRouterPool = openRouter.getPoolSnapshot()
                )
            }
        }
        viewModelScope.launch {
            val savedToken = tokenStore.getToken().orEmpty()
            val pool = openRouter.refreshFreeCatalogIfNeeded(savedToken, force = false)
            _uiState.value = _uiState.value.copy(openRouterPool = pool)
        }
    }

    private fun loadSettings(): SystemSettingsSnapshot = SystemSettingsSnapshot(
        selectedVoiceName = tokenStore.getSelectedVoiceName(),
        speechRate = tokenStore.getSpeechRate(),
        speechPitch = tokenStore.getSpeechPitch(),
        preferOfflineStt = tokenStore.isPreferOfflineStt(),
        continuousLoop = tokenStore.isContinuousLoop(),
        carMode = tokenStore.isCarMode(),
        quietHoursEnabled = tokenStore.isQuietHoursEnabled(),
        shakeToTalk = tokenStore.isShakeToTalkEnabled(),
        strictLocalOnly = tokenStore.isStrictLocalOnly(),
        accentTheme = tokenStore.getAccentTheme(),
        highContrast = tokenStore.isHighContrast(),
        fontScaleBoost = tokenStore.getFontScaleBoost(),
        reducedMotion = tokenStore.isReducedMotion(),
        adBlockEnabled = tokenStore.isAdBlockEnabled(),
        readNotificationsAloud = tokenStore.isReadNotificationsAloud(),
        defaultCity = tokenStore.getDefaultCity(),
        githubRepo = tokenStore.getGithubRepo(),
        preferredModel = tokenStore.getPreferredModelOverride(),
        voiceFontPreset = VoiceFontPreset.fromId(tokenStore.getVoiceFontPreset()),
        kokoroEnabled = tokenStore.isKokoroEnabled(),
        kokoroVoiceId = tokenStore.getKokoroVoiceId(),
        kokoroEndpoint = tokenStore.getKokoroEndpoint(),
        kokoroModel = tokenStore.getKokoroModel(),
        kokoroKeyMasked = tokenStore.maskedKokoroKeyPreview()
    )

    fun updateSettings(updated: SystemSettingsSnapshot) {
        tokenStore.setSelectedVoiceName(updated.selectedVoiceName)
        tokenStore.setSpeechRate(updated.speechRate)
        tokenStore.setSpeechPitch(updated.speechPitch)
        tokenStore.setPreferOfflineStt(updated.preferOfflineStt)
        tokenStore.setContinuousLoop(updated.continuousLoop)
        tokenStore.setCarMode(updated.carMode)
        tokenStore.setQuietHoursEnabled(updated.quietHoursEnabled)
        tokenStore.setShakeToTalkEnabled(updated.shakeToTalk)
        tokenStore.setStrictLocalOnly(updated.strictLocalOnly)
        tokenStore.setAccentTheme(updated.accentTheme)
        tokenStore.setHighContrast(updated.highContrast)
        tokenStore.setFontScaleBoost(updated.fontScaleBoost)
        tokenStore.setReducedMotion(updated.reducedMotion)
        tokenStore.setAdBlockEnabled(updated.adBlockEnabled)
        tokenStore.setReadNotificationsAloud(updated.readNotificationsAloud)
        tokenStore.setDefaultCity(updated.defaultCity)
        tokenStore.setGithubRepo(updated.githubRepo)
        tokenStore.setPreferredModelOverride(updated.preferredModel)
        tokenStore.setVoiceFontPreset(updated.voiceFontPreset.id)
        tokenStore.setKokoroEnabled(updated.kokoroEnabled)
        tokenStore.setKokoroVoiceId(updated.kokoroVoiceId)
        tokenStore.setKokoroEndpoint(updated.kokoroEndpoint)
        tokenStore.setKokoroModel(updated.kokoroModel)

        val kokoroCfg = KokoroConfig(
            enabled = updated.kokoroEnabled,
            endpointBaseUrl = updated.kokoroEndpoint,
            modelId = updated.kokoroModel,
            voiceId = updated.kokoroVoiceId,
            apiKey = tokenStore.getKokoroApiKey()
        )
        voice.applyPreferences(
            voiceName = updated.selectedVoiceName,
            rate = updated.speechRate,
            pitch = updated.speechPitch,
            preferOfflineStt = updated.preferOfflineStt,
            kokoro = kokoroCfg
        )
        syncShakeListener(updated.shakeToTalk)
        _uiState.value = _uiState.value.copy(
            settings = updated.copy(kokoroKeyMasked = tokenStore.maskedKokoroKeyPreview()),
            reducedMotion = updated.reducedMotion
        )
    }

    fun saveKokoroApiKey(rawKey: String) {
        tokenStore.saveKokoroApiKey(rawKey)
        val current = _uiState.value.settings
        val masked = tokenStore.maskedKokoroKeyPreview()
        val updated = current.copy(kokoroKeyMasked = masked)
        voice.applyPreferences(
            voiceName = updated.selectedVoiceName,
            rate = updated.speechRate,
            pitch = updated.speechPitch,
            preferOfflineStt = updated.preferOfflineStt,
            kokoro = KokoroConfig(
                enabled = updated.kokoroEnabled,
                endpointBaseUrl = updated.kokoroEndpoint,
                modelId = updated.kokoroModel,
                voiceId = updated.kokoroVoiceId,
                apiKey = tokenStore.getKokoroApiKey()
            )
        )
        _uiState.value = _uiState.value.copy(
            settings = updated,
            statusMessage = if (masked.isNotBlank()) "Clave Kokoro guardada en Keystore." else "Clave Kokoro eliminada."
        )
    }

    fun testKokoroVoice() {
        val current = _uiState.value.settings
        val cfg = KokoroConfig(
            enabled = true,
            endpointBaseUrl = current.kokoroEndpoint,
            modelId = current.kokoroModel,
            voiceId = current.kokoroVoiceId,
            apiKey = tokenStore.getKokoroApiKey()
        )
        voice.testKokoroVoice(cfg) { msg ->
            _uiState.value = _uiState.value.copy(statusMessage = msg)
        }
    }

    fun testLocalSpanishVoice() {
        voice.testLocalSpanishVoice { msg ->
            _uiState.value = _uiState.value.copy(statusMessage = msg)
        }
    }

    fun openInstallTtsData() {
        val ok = runCatching { app.startActivity(voice.buildInstallTtsDataIntent()) }.isSuccess
        if (!ok) {
            _uiState.value = _uiState.value.copy(
                statusMessage = "Abre Ajustes de Android → Sistema → Texto a voz para instalar Español."
            )
        }
    }

    fun cycleVoiceFontPreset() {
        val current = _uiState.value.settings
        val next = current.voiceFontPreset.next()
        updateSettings(current.copy(voiceFontPreset = next))
        _uiState.value = _uiState.value.copy(statusMessage = "Tipografía en vivo: ${next.label}")
    }

    fun silenceAllVoiceForLaunchOrPlayback() {
        cancelProgressNarration()
        voice.silenceForMediaOrAppLaunch()
        if (_uiState.value.voiceServiceRunning) {
            stopVoiceService()
        }
        if (_uiState.value.presenceMode == PresenceMode.SPEAKING || _uiState.value.presenceMode == PresenceMode.LISTENING) {
            _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.IDLE)
        }
    }

    fun onMediaPlaybackStarted() {
        silenceAllVoiceForLaunchOrPlayback()
    }

    private fun syncShakeListener(enabled: Boolean) {
        if (enabled) {
            sensorsEngine.enableShakeDetection { onExternalVoiceTrigger?.invoke() }
        } else {
            sensorsEngine.disableShakeDetection()
        }
    }

    fun navigate(destination: AppDestination) {
        val current = _uiState.value
        val dimAura = destination == AppDestination.COMMAND && current.activeReport != null && current.aura.phase != AuraPhase.OFF
        _uiState.value = current.copy(destination = destination, aura = current.aura.copy(dimmed = dimAura))
        if (destination == AppDestination.SETTINGS) {
            voice.refreshVoices()
            refreshDiagnostics()
        }
        if (destination == AppDestination.TERMINAL) {
            refreshShellWorkspace(_uiState.value.workspaceDir)
        }
    }

    fun openTokenModal(show: Boolean) {
        _uiState.value = _uiState.value.copy(showTokenModal = show, tokenError = null)
    }

    fun validateAndSaveToken(rawToken: String) {
        val clean = rawToken.trim()
        if (clean.length < 16) {
            _uiState.value = _uiState.value.copy(tokenError = "El token debe contener al menos 16 caracteres.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(validatingToken = true, tokenError = null)
            val result = openRouter.validateToken(clean)
            if (result.valid) {
                tokenStore.saveToken(clean)
                tokenStore.saveValidationMeta(tokenStore.getActiveModel(), result.latencyMs)
                tokenStore.setOnboardingCompleted(true)
                repository.appendAudit("UI", "token_validate", "provider=openrouter", tokenStore.getActiveModel(), "HTTPS", "OK", "${result.label} (${result.latencyMs} ms)")
                _uiState.value = _uiState.value.copy(
                    validatingToken = false,
                    onboarded = true,
                    hasToken = true,
                    maskedToken = tokenStore.maskedTokenPreview(),
                    lastLatencyMs = result.latencyMs,
                    callCount = tokenStore.getCallCount(),
                    showTokenModal = false,
                    tokenError = null,
                    statusMessage = "OpenRouter validado (${result.latencyMs} ms)"
                )
            } else {
                _uiState.value = _uiState.value.copy(validatingToken = false, tokenError = result.error ?: "No se pudo validar el token.")
            }
        }
    }

    fun skipOnboardingWithoutToken() {
        tokenStore.setOnboardingCompleted(true)
        _uiState.value = _uiState.value.copy(
            onboarded = true,
            statusMessage = "Modo local activo. Configura el token de OpenRouter para razonamiento cloud."
        )
    }

    fun clearToken() {
        tokenStore.clearToken()
        viewModelScope.launch {
            repository.appendAudit("UI", "token_clear", "provider=openrouter", "local", "KEYSTORE", "OK", "Token eliminado")
        }
        _uiState.value = _uiState.value.copy(
            hasToken = false,
            maskedToken = "",
            lastLatencyMs = 0L,
            callCount = 0L,
            showTokenModal = false,
            statusMessage = "Token eliminado del dispositivo."
        )
    }

    fun toggleReducedMotion(enabled: Boolean) {
        updateSettings(_uiState.value.settings.copy(reducedMotion = enabled))
    }

    fun toggleVoiceSession(hasRecordPermission: Boolean) {
        if (!hasRecordPermission) {
            _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.ERROR, statusMessage = "Permiso de micrófono requerido para escuchar.")
            return
        }
        if (voice.isListening.value) {
            voice.stopListening()
            stopVoiceService()
            _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.IDLE)
            return
        }
        cancelProgressNarration()
        if (voice.isSpeaking.value) voice.stopSpeaking()
        startVoiceService()
        voice.startListening(
            onResult = { transcript -> submitPrompt(transcript, actor = "VOICE") },
            onError = { errorMsg ->
                _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.ERROR, statusMessage = errorMsg)
            }
        )
    }

    fun submitPrompt(rawInput: String, actor: String = "UI") {
        val input = rawInput.trim()
        if (input.isEmpty()) return

        // Voice/text authorization intercept ("acceso autorizado" / "acceso denegado")
        val hasPendingAgent = _uiState.value.agentExecutionWindow?.status == AgentExecStatus.AWAITING_AUTH
        val hasPendingConfirm = _uiState.value.pendingConfirmation != null
        if (hasPendingAgent || hasPendingConfirm) {
            val authDecision = parseVoiceAuthDecision(input)
            if (authDecision != null) {
                activeJob?.cancel()
                cancelProgressNarration()
                voice.stopSpeaking()
                voice.clearMediaSilence()
                if (authDecision) {
                    if (hasPendingAgent) {
                        authorizePendingExecution(actor)
                    } else {
                        confirmPendingAction()
                        speakReply("Acceso autorizado, jefe.", actor)
                    }
                } else {
                    if (hasPendingAgent) {
                        denyPendingExecution(actor)
                    } else {
                        dismissPendingAction()
                        speakReply("Acceso denegado, jefe. Acción cancelada.", actor)
                    }
                }
                return
            }
        }

        activeJob?.cancel()
        cancelProgressNarration()
        voice.stopSpeaking()
        _uiState.value = _uiState.value.copy(lowBatteryDisabled = isBatteryConstrained(), streamingDraft = "", statusMessage = "")

        activeJob = viewModelScope.launch {
            CapitainHelpers.extractImplicitFacts(input).forEach { (k, v) ->
                repository.upsertFact(k, v)
            }
            applyDynamicMood(input = input)

            val localMatch = DeterministicRouter.tryMatch(input)
            if (localMatch !is DeterministicMatch.InAppWindowRequest) {
                voice.clearMediaSilence()
            }
            when (localMatch) {
                is DeterministicMatch.LocalAnswer -> {
                    repository.addEpisode(input, localMatch.text, "local-rules")
                    speakReply(localMatch.text, actor)
                    return@launch
                }
                is DeterministicMatch.MoodSwitch -> {
                    val override = if (localMatch.moodName == "AUTO") null else runCatching { CapitainMood.valueOf(localMatch.moodName) }.getOrNull()
                    _uiState.value = _uiState.value.copy(manualMoodOverride = override)
                    val chosen = applyDynamicMood(input = input, manualOverride = override)
                    val msg = if (override == null) {
                        "Ánimo en modo automático, jefe. Ahora estoy ${chosen.label.lowercase()}."
                    } else {
                        "Fase emocional cambiada a ${chosen.label}, jefe."
                    }
                    repository.addEpisode(input, msg, "personality")
                    speakReply(msg, actor)
                    return@launch
                }
                is DeterministicMatch.UndoRequest -> {
                    undoLastAction()
                    return@launch
                }
                is DeterministicMatch.FocusCommand -> {
                    val reply = handleFocusCommand(localMatch.action, localMatch.minutes)
                    repository.addEpisode(input, reply, "local-focus")
                    speakReply(reply, actor)
                    return@launch
                }
                is DeterministicMatch.ClearAllOverlaysRequest -> {
                    clearAllOverlays(actor)
                    return@launch
                }
                is DeterministicMatch.WindowCommand -> {
                    handleWindowCommand(localMatch.action, localMatch.targetHint)
                    return@launch
                }
                is DeterministicMatch.RoutineTrigger -> {
                    val found = routines.value.firstOrNull { it.name.equals(localMatch.name, ignoreCase = true) }
                        ?: repository.getAllRoutines().firstOrNull { it.name.equals(localMatch.name, ignoreCase = true) }
                    if (found != null) runRoutine(found) else speakReply("No encontré la rutina ${localMatch.name}, jefe.", actor)
                    return@launch
                }
                is DeterministicMatch.OpenTerminal -> {
                    navigate(AppDestination.TERMINAL)
                    speakReply("Consola abierta, jefe.", actor)
                    return@launch
                }
                is DeterministicMatch.PlaybookTrigger -> {
                    runPlaybook(localMatch.idOrName, actor)
                    return@launch
                }
                is DeterministicMatch.AgentUbuntuCreateScript -> {
                    voice.clearMediaSilence()
                    handleAgentCreateScriptAndRequestAuth(input, localMatch.scriptNameHint, actor)
                    return@launch
                }
                is DeterministicMatch.AgentUbuntuRunCommand -> {
                    voice.clearMediaSilence()
                    handleAgentUbuntuCommand(localMatch.command, actor)
                    return@launch
                }
                is DeterministicMatch.GodsEyeReportRequest -> {
                    voice.clearMediaSilence()
                    val region = GeoCatalog.REGIONS.firstOrNull { it.code == localMatch.regionCode } ?: GeoCatalog.GLOBAL
                    val layers = localMatch.layers.ifEmpty {
                        setOf(GodsEyeLayer.QUAKES, GodsEyeLayer.FLIGHTS, GodsEyeLayer.HAZARDS, GodsEyeLayer.SATELLITES)
                    }
                    runGodsEyeGeoReport(localMatch.query, region, layers, actor)
                    return@launch
                }
                is DeterministicMatch.MorningBriefRequest -> {
                    voice.clearMediaSilence()
                    runMorningBrief(actor)
                    return@launch
                }
                is DeterministicMatch.EnvironmentReportRequest -> {
                    voice.clearMediaSilence()
                    runEnvironmentReport(actor)
                    return@launch
                }
                is DeterministicMatch.VoiceTestRequest -> {
                    voice.clearMediaSilence()
                    val diag = voice.getDiagnostics()
                    val summary = "Motor activo: ${diag.activeBackend}, voz ${diag.activeVoiceName} (${diag.activeLocaleTag}), ${diag.spanishVoicesCount} voces en español detectadas."
                    repository.addEpisode(input, summary, "voice-diag")
                    _uiState.value = _uiState.value.copy(statusMessage = summary)
                    testLocalSpanishVoice()
                    return@launch
                }
                is DeterministicMatch.DeepResearchRequest -> {
                    voice.clearMediaSilence()
                    runDeepResearch(localMatch.query, actor)
                    return@launch
                }
                is DeterministicMatch.InAppWindowRequest -> {
                    silenceAllVoiceForLaunchOrPlayback()
                    applyDynamicMood(input = input, isSuccess = true)
                    openInAppWindow(localMatch.urlOrQuery, localMatch.title, localMatch.kind, localMatch.autoPlay)
                    val reply = if (localMatch.autoPlay) {
                        "Buscando y reproduciendo ${localMatch.urlOrQuery} dentro de C.A.P.I.T.A.I.N., jefe."
                    } else {
                        "Listo, jefe. Abriendo ${localMatch.title} aquí mismo dentro de la ventana."
                    }
                    repository.addEpisode(input, reply, "local-window")
                    _uiState.value = _uiState.value.copy(
                        presenceMode = PresenceMode.IDLE,
                        statusMessage = "Abriendo ${localMatch.title} aquí dentro · voz silenciada"
                    )
                    return@launch
                }
                is DeterministicMatch.ToolRequest -> {
                    val isLaunchOrMedia = localMatch.name in setOf("open_in_app_window", "launch_app", "media_control")
                    if (isLaunchOrMedia) silenceAllVoiceForLaunchOrPlayback()
                    val res = toolBus.execute(localMatch.name, localMatch.argsJson, actor, "local-rules")
                    handleStandaloneToolResult(input, res, actor, suppressSpeech = isLaunchOrMedia)
                    return@launch
                }
                null -> {}
            }

            if (_uiState.value.settings.strictLocalOnly) {
                val msg = "Modo estricto solo local activo. Solo ejecuto órdenes locales o desactívalo en Ajustes."
                repository.addEpisode(input, msg, "local-only")
                _uiState.value = _uiState.value.copy(statusMessage = msg)
                speakReply(msg, actor)
                return@launch
            }

            val token = tokenStore.getToken()
            if (token.isNullOrBlank()) {
                if (CapitainHelpers.looksLikeWebSearch(input)) {
                    runDirectScrapeBriefing(input)
                } else {
                    _uiState.value = _uiState.value.copy(
                        presenceMode = PresenceMode.ERROR,
                        statusMessage = "Configura el token de OpenRouter para razonar en la nube."
                    )
                }
                return@launch
            }

            val needsAura = CapitainHelpers.looksLikeWebSearch(input) || input.contains("informe", ignoreCase = true) || input.contains("briefing", ignoreCase = true)
            applyDynamicMood(input = input, isWorking = needsAura)
            researchTelemetry = ResearchTelemetry(
                query = input.take(60),
                phase = if (needsAura) "buscando" else "razonando",
                startedAtMillis = System.currentTimeMillis()
            )
            _uiState.value = _uiState.value.copy(
                presenceMode = PresenceMode.WORKING,
                aura = if (needsAura) AuraState(AuraPhase.SEARCHING, 0.14f, "Jefe, estoy en eso...") else AuraState()
            )
            if (needsAura) startProgressNarration()

            val snap = shizuku.refreshState()
            val consentedIds = repository.getAcceptedConsentIds()
            val toolsSchema = toolBus.buildOpenRouterToolsSchema(consentedIds)
            val interactionMode = when {
                actor == "HOME_ASSIST" -> InteractionMode.HOME_ASSIST
                input.contains("investiga", ignoreCase = true) -> InteractionMode.DEEP_RESEARCH
                needsAura -> InteractionMode.REPORT_NO_MAP
                else -> InteractionMode.CHAT
            }
            val messages = buildConversationMessages(input, snap, consentedIds, interactionMode)
            val collectedSources = mutableListOf<Pair<String, String>>()
            val reportPanels = mutableListOf<ReportPanel>()
            var activeModel = tokenStore.getActiveModel()
            var finalText = ""
            var silenceVoiceAfterTool = false
            val allowStreamVoice = !needsAura && actor != "SILENT"
            val sentenceBuf = StringBuilder()
            var streamVoiceStarted = false
            var streamSentencesEmitted = 0

            fun flushCompletedSentences(forceAll: Boolean = false) {
                if (!allowStreamVoice || silenceVoiceAfterTool) return
                while (true) {
                    val textNow = sentenceBuf.toString()
                    val boundaryIdx = if (forceAll) {
                        if (textNow.isNotBlank()) textNow.length - 1 else -1
                    } else {
                        var found = -1
                        for (i in textNow.indices) {
                            val ch = textNow[i]
                            if ((ch == '.' || ch == '!' || ch == '?' || ch == '\n') && i >= 18) {
                                val nextOk = i == textNow.lastIndex || textNow[i + 1].isWhitespace()
                                if (nextOk) {
                                    found = i
                                    break
                                }
                            }
                        }
                        found
                    }
                    if (boundaryIdx < 0) break
                    val sentence = textNow.substring(0, boundaryIdx + 1).trim()
                    sentenceBuf.delete(0, boundaryIdx + 1)
                    if (sentence.length >= 6 && !sentence.startsWith("{") && !sentence.startsWith("```")) {
                        if (!streamVoiceStarted) {
                            streamVoiceStarted = true
                            val continuous = actor == "VOICE" && _uiState.value.settings.continuousLoop
                            voice.beginStreamSpeech {
                                if (continuous && _uiState.value.activeReport == null && _uiState.value.pendingConfirmation == null) {
                                    onExternalVoiceTrigger?.invoke()
                                }
                            }
                        }
                        streamSentencesEmitted++
                        voice.enqueueStreamSentence(sentence)
                    }
                }
            }

            for (round in 0 until 5) {
                sentenceBuf.clear()
                val outcome = openRouter.completeWithFailover(
                    token = token,
                    messages = messages,
                    tools = toolsSchema,
                    preferredModel = _uiState.value.settings.preferredModel,
                    onStreamDelta = { delta ->
                        _uiState.value = _uiState.value.copy(streamingDraft = _uiState.value.streamingDraft + delta)
                        if (allowStreamVoice && round == 0 && !silenceVoiceAfterTool) {
                            sentenceBuf.append(delta)
                            flushCompletedSentences(forceAll = false)
                        }
                    }
                )
                when (outcome) {
                    is OpenRouterOutcome.Failure -> {
                        if (streamVoiceStarted) voice.stopSpeaking()
                        cancelProgressNarration()
                        applyDynamicMood(input = input, isError = true)
                        finishAura(AuraPhase.ERROR, if (outcome.isTokenInvalid) "Token inválido" else "Pool en pausa")
                        val status = if (outcome.isTokenInvalid) {
                            outcome.message
                        } else {
                            "${outcome.message}"
                        }
                        _uiState.value = _uiState.value.copy(
                            presenceMode = PresenceMode.ERROR,
                            streamingDraft = "",
                            statusMessage = status,
                            openRouterPool = openRouter.getPoolSnapshot()
                        )
                        return@launch
                    }
                    is OpenRouterOutcome.Success -> {
                        val completion = outcome.result
                        activeModel = completion.modelUsed
                        tokenStore.saveValidationMeta(activeModel, completion.latencyMs)
                        _uiState.value = _uiState.value.copy(
                            activeModel = activeModel,
                            lastLatencyMs = completion.latencyMs,
                            callCount = tokenStore.getCallCount()
                        )
                        if (completion.toolCalls.isEmpty()) {
                            finalText = completion.text
                            if (streamVoiceStarted) {
                                flushCompletedSentences(forceAll = true)
                                voice.endStreamSpeech()
                            }
                            break
                        }
                        if (streamVoiceStarted) {
                            voice.stopSpeaking()
                            streamVoiceStarted = false
                            streamSentencesEmitted = 0
                        }
                        val assistantMsg = JSONObject()
                            .put("role", "assistant")
                            .put("content", if (completion.text.isBlank()) JSONObject.NULL else completion.text)
                            .put(
                                "tool_calls",
                                JSONArray().apply {
                                    completion.toolCalls.forEach { call ->
                                        put(
                                            JSONObject()
                                                .put("id", call.id)
                                                .put("type", "function")
                                                .put("function", JSONObject().put("name", call.name).put("arguments", call.argumentsJson))
                                        )
                                    }
                                }
                            )
                        messages.put(assistantMsg)

                        var haltedForConfirmation = false
                        for (call in completion.toolCalls) {
                            val isWebOp = call.name == "web_search" || call.name == "web_extract"
                            if (call.name in setOf("open_in_app_window", "launch_app", "media_control")) {
                                silenceVoiceAfterTool = true
                                silenceAllVoiceForLaunchOrPlayback()
                            }
                            _uiState.value = _uiState.value.copy(
                                aura = if (isWebOp) AuraState(AuraPhase.SEARCHING, 0.2f, "Consultando fuentes web")
                                else AuraState(AuraPhase.LOADING, 0.5f, "Ejecutando ${call.name}")
                            )
                            val result = toolBus.execute(
                                toolName = call.name,
                                argsJson = call.argumentsJson,
                                actor = actor,
                                modelUsed = activeModel,
                                onProgress = { progress, label ->
                                    if (isWebOp) {
                                        _uiState.value = _uiState.value.copy(aura = AuraState(AuraPhase.LOADING, progress, label))
                                    }
                                },
                                onOpenWindow = { target, title, kind, autoPlay ->
                                    openInAppWindow(target, title, kind, autoPlay)
                                }
                            )
                            val toolContent = when (result) {
                                is ToolExecutionResult.Completed -> {
                                    if (call.name == "web_search") {
                                        val found = CapitainHelpers.extractSourcesFromPayload(result.payloadJson)
                                        found.forEach { src ->
                                            collectedSources.add(src.title to src.url)
                                            reportPanels.add(
                                                ReportPanel(
                                                    id = "src_${src.url.hashCode()}",
                                                    kind = ReportPanelKind.SOURCE,
                                                    eyebrow = src.engine,
                                                    headline = src.title,
                                                    body = src.snippet.ifBlank { "Fuente localizada para verificación." },
                                                    referenceUrl = src.url,
                                                    imageUrl = src.imageUrl
                                                )
                                            )
                                        }
                                        researchTelemetry = researchTelemetry.copy(
                                            phase = "sintetizando",
                                            sourcesFound = collectedSources.distinctBy { it.second }.size,
                                            imagesFound = reportPanels.count { it.imageUrl.startsWith("https://") },
                                            latestSourceTitle = found.firstOrNull()?.title ?: researchTelemetry.latestSourceTitle,
                                            activeModel = activeModel
                                        )
                                    } else if (call.name == "web_extract") {
                                        val obj = runCatching { JSONObject(result.payloadJson) }.getOrNull()
                                        if (obj != null) {
                                            val url = obj.optString("url")
                                            if (url.startsWith("https://")) {
                                                val title = obj.optString("title")
                                                collectedSources.add(title to url)
                                                reportPanels.add(
                                                    ReportPanel(
                                                        id = "ext_${url.hashCode()}",
                                                        kind = ReportPanelKind.SUMMARY,
                                                        eyebrow = obj.optString("engine", "extract"),
                                                        headline = title.ifBlank { url },
                                                        body = obj.optString("content").take(600),
                                                        referenceUrl = url,
                                                        imageUrl = obj.optString("image_url")
                                                    )
                                                )
                                                researchTelemetry = researchTelemetry.copy(
                                                    phase = "extrayendo",
                                                    sourcesFound = collectedSources.distinctBy { it.second }.size,
                                                    pagesExtracted = researchTelemetry.pagesExtracted + 1,
                                                    imagesFound = reportPanels.count { it.imageUrl.startsWith("https://") },
                                                    latestSourceTitle = title.ifBlank { url }
                                                )
                                            }
                                        }
                                    }
                                    result.payloadJson
                                }
                                is ToolExecutionResult.Denied -> JSONObject().put("error", result.reason).toString()
                                is ToolExecutionResult.NeedsConfirmation -> {
                                    haltedForConfirmation = true
                                    _uiState.value = _uiState.value.copy(
                                        pendingConfirmation = result.request,
                                        presenceMode = PresenceMode.ERROR,
                                        streamingDraft = ""
                                    )
                                    JSONObject().put("pending_confirmation", result.request.title).toString()
                                }
                            }
                            messages.put(JSONObject().put("role", "tool").put("tool_call_id", call.id).put("content", toolContent))
                        }
                        if (haltedForConfirmation) {
                            finishAura(AuraPhase.OFF, "")
                            return@launch
                        }
                        _uiState.value = _uiState.value.copy(streamingDraft = "")
                    }
                }
            }

            cancelProgressNarration()
            if (finalText.isBlank()) finalText = "Listo, jefe."
            applyDynamicMood(input = input, isSuccess = true)
            repository.addEpisode(input, finalText, activeModel, collectedSources.distinctBy { it.second }.take(6))

            val openedReport = reportPanels.isNotEmpty() || input.contains("informe", ignoreCase = true) || input.contains("briefing", ignoreCase = true)
            if (openedReport) {
                openGeneratedReport(input.take(46), "Síntesis estructurada con fuentes en vivo", finalText, activeModel, reportPanels)
            } else if (_uiState.value.streamingDraft.isBlank()) {
                HumanTypingEngine.streamFastHuman(finalText) { draft ->
                    _uiState.value = _uiState.value.copy(streamingDraft = draft)
                }
            }
            finishAura(AuraPhase.DONE, "Completado")
            _uiState.value = _uiState.value.copy(streamingDraft = "", presenceMode = PresenceMode.IDLE)
            if (silenceVoiceAfterTool) {
                silenceAllVoiceForLaunchOrPlayback()
            } else if (!openedReport && streamSentencesEmitted == 0) {
                speakReply(finalText, actor)
            }
        }
    }

    private suspend fun runDirectScrapeBriefing(query: String) {
        applyDynamicMood(input = query, isWorking = true)
        researchTelemetry = ResearchTelemetry(
            query = query.take(60),
            phase = "buscando",
            startedAtMillis = System.currentTimeMillis()
        )
        _uiState.value = _uiState.value.copy(
            presenceMode = PresenceMode.WORKING,
            aura = AuraState(AuraPhase.SEARCHING, 0.15f, "Jefe, buscando fuentes...")
        )
        startProgressNarration()
        val res = scraper.search(query, maxResults = 6) { p, label ->
            researchTelemetry = researchTelemetry.copy(phase = label)
            _uiState.value = _uiState.value.copy(aura = AuraState(AuraPhase.LOADING, p, label))
        }
        researchTelemetry = researchTelemetry.copy(
            sourcesFound = res.results.size,
            imagesFound = res.results.count { it.imageUrl.startsWith("https://") },
            latestSourceTitle = res.results.firstOrNull()?.title.orEmpty()
        )
        if (res.results.isEmpty()) {
            cancelProgressNarration()
            applyDynamicMood(input = query, isError = true)
            finishAura(AuraPhase.ERROR, "Sin resultados")
            _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.ERROR, statusMessage = res.warning ?: "No se obtuvieron resultados web.")
            return
        }
        val panels = res.results.mapIndexed { idx, item ->
            ReportPanel("direct_$idx", ReportPanelKind.SOURCE, item.engine, item.title, item.snippet.ifBlank { "Enlace recuperado." }, referenceUrl = item.url, imageUrl = item.imageUrl)
        }
        val summary = "Recuperé ${res.results.size} fuentes reales mediante ${res.engineUsed}."
        repository.addEpisode(query, summary, res.engineUsed, res.results.map { it.title to it.url })
        cancelProgressNarration()
        applyDynamicMood(input = query, isSuccess = true)
        openGeneratedReport(query.take(46), "Motor nativo: ${res.engineUsed}", summary, res.engineUsed, panels)
        finishAura(AuraPhase.DONE, "Fuentes listas")
    }

    private suspend fun handleStandaloneToolResult(
        input: String,
        result: ToolExecutionResult,
        actor: String = "UI",
        suppressSpeech: Boolean = false
    ) {
        when (result) {
            is ToolExecutionResult.Completed -> {
                repository.addEpisode(input, result.summary, "local-rules")
                _uiState.value = _uiState.value.copy(
                    presenceMode = PresenceMode.IDLE,
                    statusMessage = if (suppressSpeech) result.summary.take(120) else _uiState.value.statusMessage
                )
                if (!suppressSpeech) speakReply(result.summary, actor)
            }
            is ToolExecutionResult.Denied -> {
                repository.addEpisode(input, result.reason, "policy-guard")
                _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.ERROR, statusMessage = result.reason)
            }
            is ToolExecutionResult.NeedsConfirmation -> {
                _uiState.value = _uiState.value.copy(pendingConfirmation = result.request, presenceMode = PresenceMode.ERROR)
            }
        }
    }

    fun undoLastAction() {
        val action = undoManager.pop() ?: run {
            _uiState.value = _uiState.value.copy(statusMessage = "No hay acciones recientes para deshacer.")
            return
        }
        viewModelScope.launch {
            val res = toolBus.execute(action.revertTool, action.revertArgsJson, "UNDO", "local-rules", confirmed = true)
            handleStandaloneToolResult("Deshacer: ${action.label}", res)
        }
    }

    fun handleWindowCommand(action: String, targetHint: String = "") {
        val list = _uiState.value.floatingWindows
        if (list.isEmpty()) {
            speakReply("No hay ventanas abiertas, jefe.")
            return
        }
        when (action) {
            "close_all" -> {
                _uiState.value = _uiState.value.copy(
                    floatingWindows = emptyList(),
                    tiledWindowsMode = false
                )
                voice.clearMediaSilence()
                speakReply("Ventanas cerradas.")
            }
            "tile" -> {
                val tiled = list.mapIndexed { idx, w ->
                    w.copy(isMinimized = idx >= 4, isMaximized = false)
                }
                _uiState.value = _uiState.value.copy(
                    floatingWindows = tiled,
                    tiledWindowsMode = true,
                    tileSplitX = 0.5f,
                    tileSplitY = 0.5f
                )
                val shown = tiled.count { !it.isMinimized }
                speakReply("Organizado en mosaico de $shown ${if (shown == 1) "pantalla" else "pantallas"} sin solapes.")
            }
            else -> {
                val hint = targetHint.trim()
                val target = if (hint.isBlank()) {
                    list.maxByOrNull { it.zIndex }
                } else {
                    list.firstOrNull { w ->
                        w.appKey.equals(hint, ignoreCase = true) ||
                            w.title.contains(hint, ignoreCase = true) ||
                            w.kind.name.equals(hint, ignoreCase = true)
                    } ?: list.maxByOrNull { it.zIndex }
                }
                if (target == null) {
                    speakReply("No encontré esa ventana, jefe.")
                    return
                }
                when (action) {
                    "close" -> closeWindow(target.id)
                    "minimize" -> if (!target.isMinimized) toggleMinimizeWindow(target.id)
                    "maximize" -> if (!target.isMaximized) toggleMaximizeWindow(target.id)
                    "size_large" -> {
                        windowZCounter += 1
                        _uiState.value = _uiState.value.copy(
                            floatingWindows = list.map {
                                if (it.id == target.id) {
                                    it.copy(isMinimized = false, isMaximized = false, widthDp = 368f, heightDp = 500f, xDp = 12f, yDp = 40f, zIndex = windowZCounter)
                                } else it
                            }
                        )
                        speakReply("Ventana ampliada, jefe.")
                    }
                    "size_medium" -> {
                        windowZCounter += 1
                        _uiState.value = _uiState.value.copy(
                            floatingWindows = list.map {
                                if (it.id == target.id) {
                                    it.copy(isMinimized = false, isMaximized = false, widthDp = 340f, heightDp = 310f, zIndex = windowZCounter)
                                } else it
                            }
                        )
                        speakReply("Ventana en tamaño medio, jefe.")
                    }
                    "size_small" -> {
                        windowZCounter += 1
                        _uiState.value = _uiState.value.copy(
                            floatingWindows = list.map {
                                if (it.id == target.id) {
                                    it.copy(isMinimized = false, isMaximized = false, widthDp = 248f, heightDp = 186f, zIndex = windowZCounter)
                                } else it
                            }
                        )
                        speakReply("Ventana reducida, jefe.")
                    }
                }
            }
        }
    }

    fun refreshWeather() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(weatherLoading = true)
            weatherEngine.fetchWeather(_uiState.value.settings.defaultCity).fold(
                onSuccess = { w -> _uiState.value = _uiState.value.copy(weather = w, weatherLoading = false) },
                onFailure = { e -> _uiState.value = _uiState.value.copy(weatherLoading = false, statusMessage = e.message ?: "Error al leer clima.") }
            )
        }
    }

    fun toggleTorch() {
        sensorsEngine.toggleTorch().onFailure {
            _uiState.value = _uiState.value.copy(statusMessage = it.message ?: "Error con linterna.")
        }
    }

    fun mediaAction(action: String) {
        if (action == "next" || action == "previous" || action == "toggle") {
            silenceAllVoiceForLaunchOrPlayback()
        } else if (action == "stop") {
            voice.stopSpeaking()
            voice.clearMediaSilence()
        }
        val key = when (action) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> {
                mediaEngine.stopLocalAudio()
                KeyEvent.KEYCODE_MEDIA_STOP
            }
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        mediaEngine.sendMediaKey(key)
    }

    fun playLocalAudioUri(uri: Uri) {
        silenceAllVoiceForLaunchOrPlayback()
        mediaEngine.playAudioUri(uri).fold(
            onSuccess = { _uiState.value = _uiState.value.copy(statusMessage = it) },
            onFailure = { _uiState.value = _uiState.value.copy(statusMessage = it.message ?: "No se pudo reproducir.") }
        )
    }

    fun analyzeVisionImageUri(uri: Uri) {
        val token = tokenStore.getToken()
        if (_uiState.value.settings.strictLocalOnly || token.isNullOrBlank()) {
            _uiState.value = _uiState.value.copy(statusMessage = "Configura tu token de OpenRouter y desactiva el modo solo local para analizar fotos.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.WORKING, aura = AuraState(AuraPhase.LOADING, 0.35f, "Analizando imagen..."))
            val b64 = CapitainHelpers.encodeImageUriToBase64Jpeg(app, uri).getOrElse { err ->
                finishAura(AuraPhase.ERROR, "Error imagen")
                _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.ERROR, statusMessage = err.message ?: "Imagen inválida.")
                return@launch
            }
            when (val outcome = openRouter.analyzeImageWithVision(token, b64, "Describe con claridad qué ves en esta imagen, extrae texto visible si existe y resume lo importante.")) {
                is OpenRouterOutcome.Success -> {
                    val text = outcome.result.text.ifBlank { "No pude describir la imagen." }
                    repository.addEpisode("Análisis de imagen", text, outcome.result.modelUsed)
                    openGeneratedReport("Análisis visual", outcome.result.modelUsed, text, outcome.result.modelUsed, emptyList())
                    finishAura(AuraPhase.DONE, "Imagen analizada")
                }
                is OpenRouterOutcome.Failure -> {
                    finishAura(AuraPhase.ERROR, "Error visión")
                    _uiState.value = _uiState.value.copy(presenceMode = PresenceMode.ERROR, statusMessage = outcome.message)
                }
            }
        }
    }

    fun startUiSensors() = sensorsEngine.startUiSensors()
    fun stopUiSensors() = sensorsEngine.stopUiSensors()

    fun addTask(title: String, inMinutes: Int) {
        viewModelScope.launch {
            val due = if (inMinutes > 0) System.currentTimeMillis() + inMinutes * 60_000L else 0L
            val code = if (due > 0L) (System.currentTimeMillis() % 1_000_000L).toInt() + 2000 else 0
            repository.addTask(title, due, code)
            if (due > 0L) ReminderScheduler.schedule(app, title, due, code)
        }
    }

    fun toggleTaskDone(id: Long, done: Boolean) {
        viewModelScope.launch { repository.setTaskDone(id, done) }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch {
            val t = tasks.value.firstOrNull { it.id == id }
            if (t != null) ReminderScheduler.cancel(app, t.reminderCode)
            repository.deleteTask(id)
        }
    }

    fun runRoutine(routine: RoutineEntity) {
        viewModelScope.launch {
            val arr = runCatching { JSONArray(routine.commandsJson) }.getOrNull() ?: return@launch
            var openedWindow = false
            for (i in 0 until arr.length()) {
                val cmd = arr.optString(i)
                if (cmd.isNotBlank()) {
                    val m = DeterministicRouter.tryMatch(cmd)
                    if (m is DeterministicMatch.ToolRequest) {
                        if (m.name in setOf("open_in_app_window", "launch_app", "media_control")) {
                            openedWindow = true
                            silenceAllVoiceForLaunchOrPlayback()
                        }
                        toolBus.execute(m.name, m.argsJson, "ROUTINE", "local-rules", confirmed = true)
                    } else if (m is DeterministicMatch.InAppWindowRequest) {
                        openedWindow = true
                        openInAppWindow(m.urlOrQuery, m.title, m.kind, m.autoPlay)
                    }
                }
            }
            if (!openedWindow) {
                speakReply("Rutina ${routine.name} completada, jefe.")
            }
        }
    }

    private val storageBrowserPrefix = "__storage__"

    fun refreshShellWorkspace(dir: String = _uiState.value.workspaceDir) {
        viewModelScope.launch {
            val env = shell.getEnvironmentSnapshot()
            val files = if (dir.startsWith(storageBrowserPrefix) && env.mountedStorageReady) {
                val rel = dir.removePrefix(storageBrowserPrefix).trimStart('/')
                shell.listStorageBrowser(rel).map {
                    it.copy(relativePath = if (it.relativePath.isBlank()) storageBrowserPrefix else "$storageBrowserPrefix/${it.relativePath}")
                }
            } else {
                shell.listFiles(dir.removePrefix(storageBrowserPrefix).trimStart('/'))
            }
            val safeDir = if (dir.startsWith(storageBrowserPrefix) && !env.mountedStorageReady) "" else dir
            val playbooks = shell.listPlaybooks()
            _uiState.value = _uiState.value.copy(
                shellEnv = env,
                workspaceDir = safeDir,
                workspaceFiles = files,
                playbooks = playbooks
            )
        }
    }

    fun runShellCommand(rawCommand: String) {
        val clean = rawCommand.trim()
        if (clean.equals("clear", ignoreCase = true)) {
            clearTerminal()
            return
        }
        val firstToken = ShellPolicyGuard.tokenize(clean).firstOrNull().orEmpty().lowercase(Locale.ROOT)
        val isBuiltin = ShellPolicyGuard.isBuiltin(firstToken)
        val shizukuTier = ShellPolicyGuard.classifyForShizuku(clean).tier
        // No Settings detour: if it's a system/Shizuku command, prompt inline via the cinematic authorization window!
        if (!isBuiltin && shizukuTier == ShellCommandTier.SHIZUKU_READ) {
            openAgentAuthWindow(
                title = "Ejecutar comando del sistema",
                subtitle = "Jefe, autorízame a ejecutarlo.",
                command = clean,
                scriptPath = null,
                scriptContent = null,
                riskLabel = "SISTEMA",
                sourceTag = "UBUNTU · ANDROID",
                actor = "TERMINAL"
            )
            return
        }
        viewModelScope.launch {
            val entry = shell.executeCommand(clean, allowShizuku = false, recordHistory = true)
            if (entry.source == "CLEAR") {
                clearTerminal()
                return@launch
            }
            val next = (_uiState.value.terminalEntries + entry).takeLast(80)
            _uiState.value = _uiState.value.copy(terminalEntries = next)
            repository.appendAudit("TERMINAL", "shell_exec", clean, "shell", entry.source, if (entry.isError) "ERROR" else "OK", entry.output.take(160))
            refreshShellWorkspace(_uiState.value.workspaceDir)
        }
    }

    private fun parseVoiceAuthDecision(raw: String): Boolean? {
        val stripped = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .trim()
        val denyPhrases = listOf(
            "acceso denegado", "denegado", "denegar", "no lo ejecutes",
            "no autorizo", "no ejecutar", "cancela", "cancelar", "rechazar", "detente"
        )
        if (denyPhrases.any { stripped == it || stripped.contains(it) }) return false
        val approvePhrases = listOf(
            "acceso autorizado", "autorizado", "autorizo", "autorizalo",
            "permiso concedido", "si ejecuta", "ejecutalo", "adelante", "procede", "confirmo"
        )
        if (approvePhrases.any { stripped == it || stripped.contains(it) }) return true
        return null
    }

    private fun isRiskyAgentCommand(cmd: String): Boolean {
        val lower = cmd.lowercase(Locale.ROOT).trim()
        val first = ShellPolicyGuard.tokenize(cmd).firstOrNull().orEmpty().lowercase(Locale.ROOT)
        if (!ShellPolicyGuard.isBuiltin(first)) return true
        val riskyTokens = setOf("rm", "mv", "write", "append", "curl", "sh", "bash", "source", "chmod", "mount", "umount")
        if (first in riskyTokens) return true
        return lower.contains("sed -i") || lower.contains(" >") || lower.contains(">>") || lower.contains("mkscript")
    }

    private suspend fun handleAgentCreateScriptAndRequestAuth(prompt: String, nameHint: String, actor: String) {
        val slug = if (nameHint.isNotBlank()) {
            nameHint.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_-]"), "_").take(24)
        } else {
            val words = Normalizer.normalize(prompt.lowercase(Locale.ROOT), Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .replace(Regex("[^a-z0-9 ]"), " ")
                .split(Regex("\\s+"))
                .filter { it.length >= 4 && it !in setOf("crea", "creame", "hazme", "escribe", "genera", "programa", "script", "para", "ubuntu", "bash", "archivo", "ejecutar", "ejecuta") }
                .take(2)
            (words.joinToString("_").ifBlank { "tarea_agente" }).take(24)
        }
        val scriptPath = "scripts/${slug}.sh"
        val lowerPrompt = Normalizer.normalize(prompt.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")

        val aiGeneratedScript = tryGenerateScriptWithAi(prompt)
        val scriptBody = if (!aiGeneratedScript.isNullOrBlank()) {
            aiGeneratedScript
        } else {
            buildString {
                appendLine("#!/usr/bin/env bash")
                appendLine("# Generado por C.A.P.I.T.A.I.N. · Ubuntu 24.04 (plantilla local)")
                appendLine("# Solicitud: ${prompt.take(90)}")
                appendLine("echo \"=== C.A.P.I.T.A.I.N. · EJECUCION INICIADA ===\"")
                appendLine("date")
                when {
                    lowerPrompt.contains("almacen") || lowerPrompt.contains("storage") || lowerPrompt.contains("archivo") || lowerPrompt.contains("busca") -> {
                        appendLine("echo \"--- Inspeccionando workspace y storage ---\"")
                        appendLine("ls -la")
                        appendLine("tree")
                        appendLine("du")
                    }
                    lowerPrompt.contains("sistema") || lowerPrompt.contains("memoria") || lowerPrompt.contains("ram") || lowerPrompt.contains("info") -> {
                        appendLine("echo \"--- Diagnostico del sistema ---\"")
                        appendLine("neofetch")
                        appendLine("sysinfo")
                        appendLine("du")
                    }
                    else -> {
                        appendLine("echo \"--- Entorno Ubuntu 24.04 ---\"")
                        appendLine("pwd")
                        appendLine("ls -la")
                        appendLine("sysinfo")
                    }
                }
                appendLine("echo \"[OK] Script finalizado correctamente.\"")
            }
        }

        val writeRes = shell.writeFile(scriptPath, scriptBody, append = false)
        if (writeRes.isFailure) {
            val errMsg = writeRes.exceptionOrNull()?.message ?: "No se pudo crear el script."
            _uiState.value = _uiState.value.copy(
                agentExecutionWindow = AgentExecutionWindowState(
                    id = "exec_${System.currentTimeMillis()}",
                    title = "Error al crear script",
                    subtitle = errMsg,
                    commandPreview = "mkscript $scriptPath",
                    scriptPath = scriptPath,
                    outputLines = listOf("[!] $errMsg"),
                    status = AgentExecStatus.ERROR,
                    riskLabel = "SCRIPT",
                    sourceTag = "UBUNTU",
                    layers = listOf(ExecutionLayerStep("Crear", failed = true))
                )
            )
            speakReply("No pude crear el script, jefe. $errMsg", actor)
            return
        }

        refreshShellWorkspace(_uiState.value.workspaceDir)
        repository.addEpisode(prompt, "Script creado en $scriptPath. Esperando autorización para ejecutar.", "ubuntu-agent")
        openAgentAuthWindow(
            title = "Script listo: $scriptPath",
            subtitle = "Script creado, jefe. Autorízame a ejecutarlo.",
            command = "sh $scriptPath",
            scriptPath = scriptPath,
            scriptContent = scriptBody,
            riskLabel = "EJECUCIÓN",
            sourceTag = "UBUNTU",
            actor = actor
        )
        speakReply("Script creado, jefe. Autorízame a ejecutarlo.", actor)
    }

    private suspend fun handleAgentUbuntuCommand(command: String, actor: String) {
        val clean = command.trim()
        if (clean.isEmpty()) return
        if (isRiskyAgentCommand(clean)) {
            openAgentAuthWindow(
                title = "Autorizar ejecución Ubuntu",
                subtitle = "Jefe, autorízame a ejecutarlo.",
                command = clean,
                scriptPath = null,
                scriptContent = null,
                riskLabel = if (clean.lowercase(Locale.ROOT).contains("rm")) "ALTO" else "MEDIO",
                sourceTag = if (ShellPolicyGuard.isBuiltin(ShellPolicyGuard.tokenize(clean).firstOrNull().orEmpty().lowercase(Locale.ROOT))) "UBUNTU" else "UBUNTU · ANDROID",
                actor = actor
            )
            speakReply("Jefe, autorízame a ejecutarlo.", actor)
        } else {
            executeInCinematicWindow(clean, scriptPath = null, scriptContent = null, actor = actor)
        }
    }

    private fun openAgentAuthWindow(
        title: String,
        subtitle: String,
        command: String,
        scriptPath: String?,
        scriptContent: String?,
        riskLabel: String,
        sourceTag: String,
        actor: String
    ) {
        pendingAgentCommand = command
        pendingAgentScriptPath = scriptPath
        pendingAgentActor = actor
        val layers = buildList {
            if (scriptPath != null) add(ExecutionLayerStep("Script", done = true))
            add(ExecutionLayerStep("Autorizar", active = true))
            add(ExecutionLayerStep("Ejecutar"))
            add(ExecutionLayerStep("Salida"))
        }
        _uiState.value = _uiState.value.copy(
            agentExecutionWindow = AgentExecutionWindowState(
                id = "exec_${System.currentTimeMillis()}",
                title = title,
                subtitle = subtitle,
                commandPreview = command,
                scriptPath = scriptPath,
                scriptContent = scriptContent,
                outputLines = emptyList(),
                status = AgentExecStatus.AWAITING_AUTH,
                riskLabel = riskLabel,
                sourceTag = sourceTag,
                layers = layers
            )
        )
    }

    private var agentExecJob: Job? = null

    private suspend fun tryGenerateScriptWithAi(prompt: String): String? {
        if (_uiState.value.settings.strictLocalOnly) return null
        val token = tokenStore.getToken() ?: return null
        if (token.isBlank()) return null
        val sysMsg = """
            Eres el generador de scripts bash de C.A.P.I.T.A.I.N. (Ubuntu 24.04 userland integrado en Android).
            Comandos disponibles: echo, date, pwd, ls, ll, tree, cat, write, append, mkdir, touch, cp, mv, rm, find, grep, head, tail, wc, stat, du, sort, uniq, cut, tr, rev, sed, seq, nl, tee, diff, xargs, curl (solo https://, soporta -X -d -H -o -s), calc, json, csv, hash, base64, zip, unzip, sysinfo, neofetch, ubuntu, playbooks, if/else/fi, for/in/do/done, export, exit, variables ${'$'}VAR y ${'$'}(cmd).
            Devuelve SOLO el código del script bash ejecutable (sin bloques markdown ``` ni explicaciones). Comienza con #!/usr/bin/env bash.
            Prohibido usar sudo, su, rm -rf /, mkfs, dd, reboot, shutdown, chmod fuera del workspace.
        """.trimIndent()
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", sysMsg))
            .put(JSONObject().put("role", "user").put("content", prompt))
        val outcome = openRouter.completeWithFailover(
            token = token,
            messages = messages,
            tools = null,
            preferredModel = _uiState.value.settings.preferredModel
        )
        if (outcome !is OpenRouterOutcome.Success) return null
        var cleaned = outcome.result.text.trim()
            .removePrefix("```bash").removePrefix("```sh").removePrefix("```")
            .removeSuffix("```").trim()
        if (cleaned.isBlank()) return null
        val lower = cleaned.lowercase(Locale.ROOT)
        val forbidden = listOf("rm -rf /", "mkfs", "dd if=", "reboot", "shutdown", "sudo ", "su -")
        if (forbidden.any { lower.contains(it) }) return null
        if (!cleaned.startsWith("#!")) cleaned = "#!/usr/bin/env bash\n$cleaned"
        return "$cleaned\n"
    }

    fun authorizePendingExecution(actor: String = "UI") {
        val cmd = pendingAgentCommand ?: return
        val scriptPath = pendingAgentScriptPath
        val scriptContent = _uiState.value.agentExecutionWindow?.scriptContent
        val effectiveActor = if (actor == "UI") pendingAgentActor else actor
        pendingAgentCommand = null
        pendingAgentScriptPath = null
        agentExecJob?.cancel()
        agentExecJob = viewModelScope.launch {
            executeInCinematicWindow(cmd, scriptPath, scriptContent, effectiveActor)
        }
    }

    fun cancelPendingOrRunningExecution() {
        val job = agentExecJob
        agentExecJob = null
        if (job != null && job.isActive) {
            job.cancel()
        }
        val current = _uiState.value.agentExecutionWindow ?: return
        if (current.status == AgentExecStatus.RUNNING) {
            _uiState.value = _uiState.value.copy(
                agentExecutionWindow = current.copy(
                    title = "Ejecución detenida",
                    subtitle = "Proceso cancelado en vivo.",
                    outputLines = (current.outputLines + "[!] Detenido por el usuario.").takeLast(160),
                    status = AgentExecStatus.DENIED,
                    riskLabel = "DETENIDO"
                )
            )
            speakReply("Ejecución detenida.")
        } else if (current.status == AgentExecStatus.AWAITING_AUTH) {
            denyPendingExecution("UI")
        }
    }

    private suspend fun executeInCinematicWindow(
        command: String,
        scriptPath: String?,
        scriptContent: String?,
        actor: String
    ) {
        val execId = _uiState.value.agentExecutionWindow?.id ?: "exec_${System.currentTimeMillis()}"
        val runLayers = buildList {
            if (scriptPath != null) add(ExecutionLayerStep("Script", done = true))
            add(ExecutionLayerStep("Autorizar", done = true))
            add(ExecutionLayerStep("Ejecutar", active = true))
            add(ExecutionLayerStep("Salida"))
        }
        val liveLines = mutableListOf("[OK] Acceso autorizado.", "Iniciando: $command")
        _uiState.value = _uiState.value.copy(
            agentExecutionWindow = AgentExecutionWindowState(
                id = execId,
                title = if (scriptPath != null) "Ejecutando $scriptPath" else "Ejecutando comando Ubuntu",
                subtitle = "Acceso autorizado. Corriendo en vivo...",
                commandPreview = command,
                scriptPath = scriptPath,
                scriptContent = scriptContent,
                outputLines = liveLines.toList(),
                status = AgentExecStatus.RUNNING,
                riskLabel = "AUTORIZADO",
                sourceTag = _uiState.value.agentExecutionWindow?.sourceTag ?: "UBUNTU",
                layers = runLayers
            )
        )
        // Execute directly with allowShizuku = true and live streaming lines
        val entry = shell.executeCommand(
            rawCommand = command,
            allowShizuku = true,
            recordHistory = true,
            onLine = { line ->
                synchronized(liveLines) {
                    liveLines.add(line)
                    if (liveLines.size > 160) liveLines.removeAt(0)
                    val snapshot = liveLines.toList()
                    val cur = _uiState.value.agentExecutionWindow
                    if (cur != null && cur.id == execId && cur.status == AgentExecStatus.RUNNING) {
                        _uiState.value = _uiState.value.copy(
                            agentExecutionWindow = cur.copy(outputLines = snapshot)
                        )
                    }
                }
            }
        )
        val mergedTerminal = (_uiState.value.terminalEntries + entry).takeLast(80)
        val rawLines = entry.output.lines().ifEmpty { listOf("(Sin salida)") }
        val finalLayers = buildList {
            if (scriptPath != null) add(ExecutionLayerStep("Script", done = true))
            add(ExecutionLayerStep("Autorizar", done = true))
            add(ExecutionLayerStep("Ejecutar", done = !entry.isError, failed = entry.isError))
            add(ExecutionLayerStep("Salida", done = !entry.isError, failed = entry.isError))
        }
        _uiState.value = _uiState.value.copy(
            terminalEntries = mergedTerminal,
            agentExecutionWindow = AgentExecutionWindowState(
                id = execId,
                title = if (entry.isError) "Ejecución con error" else if (scriptPath != null) "Completado: $scriptPath" else "Ejecución completada",
                subtitle = if (entry.isError) "Revisa la salida para más detalles." else "Salida recibida en ${entry.durationMs} ms.",
                commandPreview = command,
                scriptPath = scriptPath,
                scriptContent = scriptContent,
                outputLines = rawLines,
                status = if (entry.isError) AgentExecStatus.ERROR else AgentExecStatus.COMPLETED,
                riskLabel = if (entry.isError) "ERROR" else "LISTO",
                sourceTag = entry.source,
                durationMs = entry.durationMs,
                layers = finalLayers
            )
        )
        repository.appendAudit(actor, "agent_ubuntu_exec", command, "ubuntu-agent", entry.source, if (entry.isError) "ERROR" else "OK", entry.output.take(180))
        refreshShellWorkspace(_uiState.value.workspaceDir)
        val voiceSummary = if (entry.isError) {
            "Hubo un error al ejecutarlo."
        } else {
            "Listo, ejecución completada."
        }
        speakReply(voiceSummary, actor)
    }

    fun denyPendingExecution(actor: String = "UI") {
        val current = _uiState.value.agentExecutionWindow ?: return
        val cmd = pendingAgentCommand ?: current.commandPreview
        pendingAgentCommand = null
        pendingAgentScriptPath = null
        val deniedLayers = buildList {
            if (current.scriptPath != null) add(ExecutionLayerStep("Script", done = true))
            add(ExecutionLayerStep("Autorizar", failed = true))
            add(ExecutionLayerStep("Ejecutar"))
            add(ExecutionLayerStep("Salida"))
        }
        _uiState.value = _uiState.value.copy(
            agentExecutionWindow = current.copy(
                title = "Acceso denegado",
                subtitle = "Ejecución cancelada por orden del jefe.",
                outputLines = listOf("[!] Acceso denegado. No se ejecutó: $cmd"),
                status = AgentExecStatus.DENIED,
                riskLabel = "CANCELADO",
                layers = deniedLayers
            )
        )
        viewModelScope.launch {
            repository.appendAudit(actor, "agent_ubuntu_exec", cmd, "ubuntu-agent", "POLICY", "DENIED", "Acceso denegado por el usuario")
        }
        speakReply("Acceso denegado. Ejecución cancelada.", actor)
    }

    fun dismissAgentExecutionWindow() {
        agentExecJob?.cancel()
        agentExecJob = null
        if (_uiState.value.agentExecutionWindow?.status == AgentExecStatus.AWAITING_AUTH) {
            pendingAgentCommand = null
            pendingAgentScriptPath = null
        }
        _uiState.value = _uiState.value.copy(agentExecutionWindow = null)
    }

    fun clearTerminal() {
        _uiState.value = _uiState.value.copy(terminalEntries = emptyList())
    }

    fun getShellHistory(): List<String> = shell.getHistory()

    fun getShellSuggestions(prefix: String): List<String> = shell.getAutocompleteSuggestions(prefix)

    fun mountDeviceStorage(uri: android.net.Uri) {
        viewModelScope.launch {
            shell.mountDeviceStorage(uri).fold(
                onSuccess = { info ->
                    val entry = TerminalEntry(
                        id = System.nanoTime(),
                        command = "mount /mnt/storage",
                        output = "Almacenamiento montado en /mnt/storage (${info.displayName}).\nYa puedes usar: cd /mnt/storage, ls -la, find, grep, sed -i, mkscript y sh.",
                        source = "UBUNTU · STORAGE",
                        isError = false,
                        durationMs = 1L
                    )
                    _uiState.value = _uiState.value.copy(
                        terminalEntries = (_uiState.value.terminalEntries + entry).takeLast(80),
                        statusMessage = "Ubuntu montó /mnt/storage (${info.displayName})."
                    )
                    refreshShellWorkspace(storageBrowserPrefix)
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(statusMessage = err.message ?: "No se pudo montar la carpeta.")
                }
            )
        }
    }

    fun unmountDeviceStorage() {
        viewModelScope.launch {
            val msg = shell.unmountDeviceStorage()
            val entry = TerminalEntry(
                id = System.nanoTime(),
                command = "umount /mnt/storage",
                output = msg,
                source = "UBUNTU",
                isError = false,
                durationMs = 1L
            )
            _uiState.value = _uiState.value.copy(
                terminalEntries = (_uiState.value.terminalEntries + entry).takeLast(80),
                statusMessage = msg
            )
            refreshShellWorkspace("")
        }
    }

    fun openWorkspaceFilePreview(relativePath: String) {
        viewModelScope.launch {
            val isStorage = relativePath.startsWith(storageBrowserPrefix)
            val result = if (isStorage) {
                shell.readStorageFile(relativePath.removePrefix(storageBrowserPrefix).trimStart('/'))
            } else {
                shell.readFile(relativePath)
            }
            val displayTitle = if (isStorage) {
                "/mnt/storage/" + relativePath.removePrefix(storageBrowserPrefix).trimStart('/')
            } else relativePath
            result.fold(
                onSuccess = { content ->
                    _uiState.value = _uiState.value.copy(previewFileTitle = displayTitle, previewFileContent = content)
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(statusMessage = err.message ?: "No se pudo abrir archivo.")
                }
            )
        }
    }

    fun dismissWorkspaceFilePreview() {
        _uiState.value = _uiState.value.copy(previewFileTitle = null, previewFileContent = null)
    }

    fun createWorkspaceFile(relativePath: String, content: String) {
        viewModelScope.launch {
            val curDir = _uiState.value.workspaceDir
            val result = when {
                relativePath.startsWith("/mnt/storage/") ->
                    shell.writeStorageFile(relativePath.removePrefix("/mnt/storage/"), content, append = false)
                curDir.startsWith(storageBrowserPrefix) -> {
                    val base = curDir.removePrefix(storageBrowserPrefix).trim('/')
                    val joined = if (base.isEmpty()) relativePath.trimStart('/') else "$base/${relativePath.trimStart('/')}"
                    shell.writeStorageFile(joined, content, append = false)
                }
                else -> shell.writeFile(relativePath, content, append = false)
            }
            result.fold(
                onSuccess = {
                    refreshShellWorkspace(_uiState.value.workspaceDir)
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(statusMessage = err.message ?: "No se pudo crear el archivo.")
                }
            )
        }
    }

    fun deleteWorkspaceFile(relativePath: String) {
        viewModelScope.launch {
            val result = if (relativePath.startsWith(storageBrowserPrefix)) {
                shell.deleteStoragePath(relativePath.removePrefix(storageBrowserPrefix).trimStart('/'))
            } else {
                shell.deletePath(relativePath)
            }
            result.fold(
                onSuccess = {
                    refreshShellWorkspace(_uiState.value.workspaceDir)
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(statusMessage = err.message ?: "No se pudo eliminar.")
                }
            )
        }
    }

    fun generateUbuntuSetupScript() {
        runShellCommand("ubuntu setup")
    }

    fun openTermuxCompanion() {
        shell.openTermuxIfInstalled().onFailure { err ->
            _uiState.value = _uiState.value.copy(statusMessage = err.message ?: "Termux no está instalado.")
        }
    }

    fun createPlaybook(id: String, name: String, description: String, commandsText: String) {
        val lines = commandsText.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(12)
        val steps = lines.map { PlaybookStep(kind = "shell", command = it) }
        viewModelScope.launch {
            shell.savePlaybook(id, name, description, steps).fold(
                onSuccess = {
                    refreshShellWorkspace(_uiState.value.workspaceDir)
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(statusMessage = err.message ?: "No se pudo guardar el playbook.")
                }
            )
        }
    }

    fun runPlaybook(idOrName: String, actor: String = "PLAYBOOK") {
        viewModelScope.launch {
            val loaded = shell.loadPlaybookSteps(idOrName)
            if (loaded == null) {
                val msg = "No encontré el playbook '$idOrName'."
                _uiState.value = _uiState.value.copy(statusMessage = msg)
                if (actor == "VOICE") speakReply(msg, actor)
                return@launch
            }
            val (meta, steps) = loaded
            val allowShizuku = repository.isConsentAccepted(ConsentCategory.DIAGNOSTICS_CAPTURE.id)
            val newEntries = mutableListOf<TerminalEntry>()
            for (step in steps) {
                if (step.kind.equals("tool", ignoreCase = true)) {
                    val res = toolBus.execute(step.command, step.argsJson, actor, "playbook", confirmed = false)
                    val (out, isErr) = when (res) {
                        is ToolExecutionResult.Completed -> res.summary to false
                        is ToolExecutionResult.Denied -> res.reason to true
                        is ToolExecutionResult.NeedsConfirmation -> "Requiere confirmación: ${res.request.title}" to false
                    }
                    newEntries.add(TerminalEntry(System.nanoTime(), "${meta.id} > ${step.command}", out, "PLAYBOOK", isErr, 1L))
                } else {
                    val entry = shell.executeCommand(step.command, allowShizuku = allowShizuku, recordHistory = false)
                    newEntries.add(entry.copy(command = "${meta.id} > ${entry.command}"))
                }
            }
            val merged = (_uiState.value.terminalEntries + newEntries).takeLast(80)
            _uiState.value = _uiState.value.copy(terminalEntries = merged)
            refreshShellWorkspace(_uiState.value.workspaceDir)
            if (actor == "VOICE") speakReply("Playbook ${meta.name} completado con ${steps.size} pasos, jefe.", actor)
        }
    }

    fun refreshCalendar() {
        CalendarContactsEngine.getUpcomingEvents(app).fold(
            onSuccess = { list -> _uiState.value = _uiState.value.copy(calendarEvents = list) },
            onFailure = { err -> _uiState.value = _uiState.value.copy(statusMessage = err.message ?: "Error calendario.") }
        )
    }

    fun searchContacts(query: String) {
        CalendarContactsEngine.searchContacts(app, query).fold(
            onSuccess = { list -> _uiState.value = _uiState.value.copy(contacts = list) },
            onFailure = { err -> _uiState.value = _uiState.value.copy(statusMessage = err.message ?: "Error contactos.") }
        )
    }

    fun dialContact(phone: String) {
        CalendarContactsEngine.openDialer(app, phone).onFailure {
            _uiState.value = _uiState.value.copy(statusMessage = it.message ?: "No se pudo abrir marcador.")
        }
    }

    fun openNotificationSettings() = CapitainNotificationService.openNotificationAccessSettings(app)
    fun isNotificationListenerEnabled(): Boolean = CapitainNotificationService.isListenerEnabled(app)

    fun replyNotification(key: String, message: String) {
        viewModelScope.launch {
            val res = CapitainNotificationService.sendReply(app, key, message)
            _uiState.value = _uiState.value.copy(statusMessage = res.getOrElse { it.message ?: "Error al responder." })
        }
    }

    fun clearNotifications() {
        viewModelScope.launch { repository.clearNotifications() }
    }

    fun loadPodcastFeed(feedUrl: String) {
        viewModelScope.launch {
            mediaEngine.fetchPodcastRss(feedUrl).fold(
                onSuccess = { eps -> _uiState.value = _uiState.value.copy(podcasts = eps, statusMessage = "${eps.size} episodios cargados.") },
                onFailure = { e -> _uiState.value = _uiState.value.copy(statusMessage = e.message ?: "Error al cargar RSS.") }
            )
        }
    }

    fun playPodcastEpisode(ep: PodcastEpisode) {
        silenceAllVoiceForLaunchOrPlayback()
        mediaEngine.playAudioUri(Uri.parse(ep.audioUrl)).fold(
            onSuccess = { _uiState.value = _uiState.value.copy(statusMessage = "Reproduciendo: ${ep.title.take(36)}") },
            onFailure = { _uiState.value = _uiState.value.copy(statusMessage = it.message ?: "Error al reproducir episodio.") }
        )
    }

    fun addFact(key: String, value: String) {
        viewModelScope.launch { repository.upsertFact(key, value) }
    }

    fun deleteFact(key: String) {
        viewModelScope.launch { repository.forgetFact(key) }
    }

    fun addNote(title: String, content: String) {
        viewModelScope.launch { repository.addNote(title, content) }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch { repository.deleteNote(id) }
    }

    fun deleteEpisode(id: Long) {
        viewModelScope.launch { repository.deleteEpisode(id) }
    }

    fun saveBookmark(title: String, url: String, kind: String) {
        viewModelScope.launch {
            repository.addBookmark(title, url, kind)
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { repository.deleteBookmark(id) }
    }

    fun addToMediaQueue(title: String, url: String) {
        viewModelScope.launch {
            repository.addToMediaQueue(title, url)
        }
    }

    fun removeFromMediaQueue(id: Long) {
        viewModelScope.launch { repository.removeFromMediaQueue(id) }
    }

    fun exportEncryptedBackup(passphrase: String) {
        viewModelScope.launch {
            val rawJson = repository.exportMemoryBundleJson()
            val encrypted = tokenStore.encryptWithPassphrase(rawJson, passphrase)
            _uiState.value = _uiState.value.copy(exportedBackupPayload = encrypted)
        }
    }

    fun dismissBackupExport() {
        _uiState.value = _uiState.value.copy(exportedBackupPayload = null)
    }

    fun importEncryptedBackup(payload: String, passphrase: String) {
        viewModelScope.launch {
            val decrypted = tokenStore.decryptWithPassphrase(payload, passphrase)
            val json = decrypted.getOrElse {
                _uiState.value = _uiState.value.copy(statusMessage = "No se pudo descifrar el respaldo.")
                return@launch
            }
            val res = repository.importMemoryBundleJson(json)
            _uiState.value = _uiState.value.copy(statusMessage = res.getOrElse { it.message ?: "Error al importar." })
        }
    }

    fun probeModelLatency(model: String) {
        val token = tokenStore.getToken() ?: run {
            _uiState.value = _uiState.value.copy(modelLatencyText = "Sin token de OpenRouter.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(modelLatencyText = "Probando $model...")
            openRouter.probeModelLatency(token, model).fold(
                onSuccess = { ms -> _uiState.value = _uiState.value.copy(modelLatencyText = "$model respondió en $ms ms") },
                onFailure = { e -> _uiState.value = _uiState.value.copy(modelLatencyText = "Fallo: ${e.message}") }
            )
        }
    }

    fun fetchKeyUsage() {
        val token = tokenStore.getToken() ?: run {
            _uiState.value = _uiState.value.copy(statusMessage = "Sin token de OpenRouter.")
            return
        }
        viewModelScope.launch {
            openRouter.fetchKeyUsage(token).fold(
                onSuccess = { info -> _uiState.value = _uiState.value.copy(keyUsage = info) },
                onFailure = { e -> _uiState.value = _uiState.value.copy(statusMessage = e.message ?: "Error al consultar cuota.") }
            )
        }
    }

    fun refreshDiagnostics() {
        _uiState.value = _uiState.value.copy(
            diagnostics = DiagnosticsEngine.runChecks(app, shizuku.snapshot.value)
        )
    }

    fun openBatterySettings() = DiagnosticsEngine.openBatteryOptimizationSettings(app)

    fun selfWhitelistBattery() {
        viewModelScope.launch {
            val args = JSONObject().put("package", app.packageName).toString()
            val res = toolBus.execute("battery_whitelist", args, "UI", "local-rules", confirmed = true)
            handleStandaloneToolResult("Excluir batería de C.A.P.I.T.A.I.N.", res)
            refreshDiagnostics()
        }
    }

    fun exportDiagnosticBundle() {
        viewModelScope.launch {
            val ids = repository.getAcceptedConsentIds()
            val json = DiagnosticsEngine.exportDiagnosticBundleJson(
                context = app,
                shizukuSnapshot = shizuku.snapshot.value,
                consentedIds = ids,
                activeModel = _uiState.value.activeModel,
                callCount = _uiState.value.callCount
            )
            _uiState.value = _uiState.value.copy(diagnosticJson = json, statusMessage = "Diagnóstico generado.")
        }
    }

    fun checkGitHubUpdate(repoSlug: String) {
        viewModelScope.launch {
            DiagnosticsEngine.checkGitHubRelease(repoSlug).fold(
                onSuccess = { res -> _uiState.value = _uiState.value.copy(updateResult = res) },
                onFailure = { e -> _uiState.value = _uiState.value.copy(statusMessage = e.message ?: "Error al consultar GitHub.") }
            )
        }
    }

    fun confirmPendingAction() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.value = _uiState.value.copy(pendingConfirmation = null)
        viewModelScope.launch {
            val res = toolBus.execute(pending.toolName, pending.argsJson, "UI_CONFIRMED", _uiState.value.activeModel, confirmed = true)
            handleStandaloneToolResult(pending.title, res)
        }
    }

    fun dismissPendingAction() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.value = _uiState.value.copy(pendingConfirmation = null, presenceMode = PresenceMode.IDLE)
        viewModelScope.launch {
            repository.appendAudit("UI", pending.toolName, pending.argsJson, _uiState.value.activeModel, "POLICY", "CANCELLED", "Cancelado por el usuario")
        }
    }

    fun grantOrRevokeConsent(category: ConsentCategory, accepted: Boolean) {
        viewModelScope.launch {
            repository.recordConsent(category.id, ConsentCategory.DISCLOSURE_VERSION, accepted)
            _uiState.value = _uiState.value.copy(
                statusMessage = if (accepted) "Consentimiento otorgado: ${category.title}" else "Consentimiento revocado: ${category.title}"
            )
        }
    }

    fun refreshShizuku() {
        val snap = shizuku.refreshState()
        refreshDiagnostics()
        _uiState.value = _uiState.value.copy(statusMessage = snap.detail)
    }

    fun requestShizukuPermission() {
        val launched = shizuku.requestPermission()
        if (!launched) _uiState.value = _uiState.value.copy(statusMessage = shizuku.snapshot.value.detail)
    }

    fun killSwitchAll() {
        activeJob?.cancel()
        cancelProgressNarration()
        voice.stopListening()
        voice.stopSpeaking()
        mediaEngine.stopLocalAudio()
        stopVoiceService()
        shizuku.killAndUnbind()
        undoManager.clear()
        viewModelScope.launch { repository.revokeAllConsents() }
        _uiState.value = _uiState.value.copy(
            presenceMode = PresenceMode.IDLE,
            aura = AuraState(),
            pendingConfirmation = null,
            floatingWindows = emptyList(),
            statusMessage = "Servicios detenidos y consentimientos revocados."
        )
    }

    fun openSystemBriefingReport() {
        val snap = shizuku.refreshState()
        val consentedIds = consents.value.values.filter { it.accepted }.map { it.category }.toSet()
        val activeToolsCount = toolBus.getActiveToolNames(consentedIds, snap.isConnected).size
        val panels = listOf(
            ReportPanel("sys_model", ReportPanelKind.METRIC, "Cerebro cloud", "Enrutamiento OpenRouter", if (tokenStore.hasToken()) "Credencial cifrada activa en Android Keystore." else "Sin token configurado; operando en modo local.", metricValue = if (tokenStore.hasToken()) "${tokenStore.getLastLatencyMs()} ms" else "LOCAL"),
            ReportPanel("sys_shizuku", ReportPanelKind.METRIC, "Privilegios UID 2000", "Estado del puente Shizuku", snap.detail, metricValue = snap.transportLabel),
            ReportPanel("sys_consent", ReportPanelKind.METRIC, "Consentimiento granular", "Categorías y herramientas activas", "$activeToolsCount herramientas listas para ejecución directa por voz o texto.", metricValue = "${consentedIds.size} / ${ConsentCategory.entries.size}"),
            ReportPanel("sys_scraper", ReportPanelKind.SUMMARY, "Extracción web", "Motor sin API keys", "Fallback automático entre DuckDuckGo HTML, feeds RSS, Wikipedia REST, Readability4J y WebView headless bajo demanda.")
        )
        openGeneratedReport("Estado operativo", "${Build.MANUFACTURER} ${Build.MODEL} · SDK ${Build.VERSION.SDK_INT}", "Resumen de conectividad, privilegios Shizuku y motor web local.", _uiState.value.activeModel, panels)
    }

    fun selectReportPanel(index: Int) {
        val report = _uiState.value.activeReport ?: return
        val updated = report.copy(activeIndex = index.coerceIn(0, report.panels.lastIndex))
        _uiState.value = _uiState.value.copy(activeReport = updated)
        if (updated.isPlaying) speakActivePanel(updated)
    }

    fun repeatReportPanel() {
        val report = _uiState.value.activeReport ?: return
        speakActivePanel(report.copy(isPlaying = true))
    }

    fun toggleReportPlainText() {
        val report = _uiState.value.activeReport ?: return
        _uiState.value = _uiState.value.copy(activeReport = report.copy(plainTextMode = !report.plainTextMode))
    }

    fun changeReportMode(mode: ReportDisplayMode) {
        val report = _uiState.value.activeReport ?: return
        _uiState.value = _uiState.value.copy(activeReport = report.copy(mode = mode))
    }

    fun saveActiveReportToMemory() {
        val report = _uiState.value.activeReport ?: return
        viewModelScope.launch {
            val body = report.panels.joinToString("\n\n") { "${it.headline}: ${it.body}" }
            val sources = report.panels.filter { it.referenceUrl.isNotBlank() }.map { it.headline to it.referenceUrl }
            repository.addEpisode("Informe guardado: ${report.title}", body, report.modelUsed, sources)
        }
    }

    fun closeReport() {
        voice.stopSpeaking()
        _uiState.value = _uiState.value.copy(activeReport = null, destination = AppDestination.COMMAND)
    }

    fun clearScraperCache() {
        viewModelScope.launch {
            repository.clearScraperCache()
            _uiState.value = _uiState.value.copy(statusMessage = "Caché web limpiada.")
        }
    }

    fun wipeMemory() {
        viewModelScope.launch {
            repository.clearMemory()
            _uiState.value = _uiState.value.copy(statusMessage = "Memoria conversacional borrada.")
        }
    }

    fun exportAudit() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(exportedAuditJson = repository.exportAuditJson())
        }
    }

    fun dismissExportedAudit() {
        _uiState.value = _uiState.value.copy(exportedAuditJson = null)
    }

    fun clearStatusMessage() {
        _uiState.value = _uiState.value.copy(statusMessage = "")
    }

    private fun openGeneratedReport(
        title: String,
        subtitle: String,
        summary: String,
        modelUsed: String,
        extraPanels: List<ReportPanel>,
        godsEyeState: GodsEyeState? = null
    ) {
        val leadImage = extraPanels.firstOrNull { it.imageUrl.startsWith("https://") }?.imageUrl.orEmpty()
        val cover = ReportPanel("cover_${System.currentTimeMillis()}", ReportPanelKind.COVER, if (godsEyeState != null) "Informe 16:9" else "Informe Cine", title, summary, imageUrl = leadImage)
        val panels = listOf(cover) + extraPanels
        val sensitiveHint = listOf("banco", "cuenta", "saldo", "tarjeta", "contraseña").any { title.lowercase().contains(it) || summary.lowercase().contains(it) }
        val session = ReportSession(
            id = "rep_${System.currentTimeMillis()}",
            title = title,
            subtitle = subtitle,
            generatedAt = System.currentTimeMillis(),
            modelUsed = modelUsed,
            mode = ReportModeSelector.selectMode(panels),
            panels = panels,
            isSensitive = sensitiveHint,
            isPlaying = true,
            godsEyeState = godsEyeState
        )
        _uiState.value = _uiState.value.copy(
            activeReport = session,
            streamingDraft = "",
            destination = AppDestination.COMMAND,
            aura = _uiState.value.aura.copy(dimmed = _uiState.value.aura.phase != AuraPhase.OFF)
        )
        speakActivePanel(session)
    }

    fun handleAssistIntentPrompt(prompt: String) {
        if (prompt.isBlank()) return
        OpenJarvisEventBus.emit(
            subsystem = EventSubsystem.HOME_ASSIST,
            title = "Orden recibida desde Home",
            detail = prompt.take(64),
            severity = EventSeverity.NOMINAL
        )
        submitPrompt(prompt, actor = "HOME_ASSIST")
    }

    fun refreshOpenRouterFreeModels() {
        viewModelScope.launch {
            val token = tokenStore.getToken().orEmpty()
            val pool = openRouter.refreshFreeCatalogIfNeeded(token, force = true)
            _uiState.value = _uiState.value.copy(
                openRouterPool = pool,
                statusMessage = "${pool.availableNow}/${pool.totalFreeModels} modelos gratuitos listos (${pool.inCooldown} en cooldown)"
            )
        }
    }

    private fun openGodsEye(
        region: GeoRegion = GeoCatalog.GLOBAL,
        layers: Set<GodsEyeLayer> = setOf(GodsEyeLayer.QUAKES, GodsEyeLayer.FLIGHTS, GodsEyeLayer.HAZARDS, GodsEyeLayer.SATELLITES),
        styleUrlName: String = "normal"
    ) {
        val initial = GodsEyeState(
            active = true,
            region = region,
            activeLayers = layers,
            isLoading = true,
            use3DGlobe = true,
            styleUrlName = styleUrlName,
            statusBanner = "Cargando God's Eye View oficial…"
        )
        val currentReport = _uiState.value.activeReport ?: return
        _uiState.value = _uiState.value.copy(activeReport = currentReport.copy(godsEyeState = initial))
        viewModelScope.launch {
            val bundle = godsEyeEngine.fetchLayers(region, layers, forceRefresh = false)
            val updated = initial.copy(
                entities = bundle.entities,
                layerStatuses = bundle.statuses,
                isLoading = false,
                lastUpdatedMs = System.currentTimeMillis(),
                statusBanner = "${bundle.entities.size} señales en vivo"
            )
            val latestReport = _uiState.value.activeReport ?: return@launch
            _uiState.value = _uiState.value.copy(activeReport = latestReport.copy(godsEyeState = updated))
        }
    }

    private suspend fun runGodsEyeGeoReport(
        query: String,
        region: GeoRegion,
        layers: Set<GodsEyeLayer>,
        actor: String
    ) {
        val styleUrlName = GeoCatalog.inferStyleUrlName(query)
        _uiState.value = _uiState.value.copy(
            presenceMode = PresenceMode.WORKING,
            aura = AuraState(AuraPhase.SEARCHING, 0.18f, "Iniciando protocolo God's Eye · ${region.name}")
        )
        val seedState = GodsEyeState(
            active = true,
            region = region,
            activeLayers = layers,
            isLoading = true,
            use3DGlobe = true,
            styleUrlName = styleUrlName
        )
        openGeneratedReport(
            title = region.name,
            subtitle = "God's Eye 16:9 · feeds públicos en tiempo real",
            summary = "Encuadrando ${region.name} en formato 16:9 y cargando señales reales (${layers.joinToString(", ") { it.label }}).",
            modelUsed = "godseye-live",
            extraPanels = listOf(
                ReportPanel(
                    id = "geo_loading",
                    kind = ReportPanelKind.METRIC,
                    eyebrow = "Cobertura",
                    headline = region.name,
                    body = "Consultando USGS, adsb.lol/OpenSky, CelesTrak y NASA EONET.",
                    metricValue = "16:9"
                )
            ),
            godsEyeState = seedState
        )
        val searchQuery = if (region.code == "WORLD") {
            "noticias mundiales de hoy panorama global"
        } else {
            "noticias ${region.name} hoy"
        }
        // Fetch live God's Eye telemetry and news sources in parallel to cut report latency in half.
        val (bundle, searchRes) = coroutineScope {
            val bundleDef = async { godsEyeEngine.fetchLayers(region, layers, forceRefresh = false) }
            val searchDef = async { runCatching { scraper.search(searchQuery, maxResults = 4) }.getOrNull() }
            bundleDef.await() to searchDef.await()
        }
        val liveState = seedState.copy(
            entities = bundle.entities,
            layerStatuses = bundle.statuses,
            isLoading = false,
            lastUpdatedMs = System.currentTimeMillis()
        )
        val extraPanels = mutableListOf<ReportPanel>()
        bundle.statuses.values.forEach { st ->
            extraPanels += ReportPanel(
                id = "geo_layer_${st.layer.name}",
                kind = ReportPanelKind.METRIC,
                eyebrow = st.layer.sourceLabel,
                headline = st.layer.label,
                body = if (st.ok) st.note else "Sin datos ahora: ${st.note}",
                metricValue = if (st.ok) "${st.count}" else "—"
            )
        }
        searchRes?.results?.take(3)?.forEachIndexed { idx, src ->
            extraPanels += ReportPanel(
                id = "geo_web_$idx",
                kind = ReportPanelKind.SOURCE,
                eyebrow = src.engine,
                headline = src.title,
                body = src.snippet.ifBlank { "Fuente web verificada." },
                referenceUrl = src.url,
                imageUrl = src.imageUrl
            )
        }
        val summary = "${region.name}: ${bundle.entities.size} señales en vivo detectadas en ${bundle.statuses.values.count { it.ok }}/${bundle.statuses.size} fuentes públicas."
        repository.addEpisode(query, summary, "godseye-live", searchRes?.results?.take(3)?.map { it.title to it.url }.orEmpty())
        val current = _uiState.value.activeReport
        if (current != null) {
            _uiState.value = _uiState.value.copy(
                presenceMode = PresenceMode.IDLE,
                activeReport = current.copy(
                    panels = listOf(current.panels.first().copy(body = summary)) + extraPanels,
                    godsEyeState = liveState
                )
            )
        }
        finishAura(AuraPhase.DONE, "God's Eye listo")
    }

    fun toggleGodsEyeLayer(layer: GodsEyeLayer) {
        updateCurrentGodsEye { state ->
            val nextLayers = if (layer in state.activeLayers && state.activeLayers.size > 1) {
                state.activeLayers - layer
            } else {
                state.activeLayers + layer
            }
            val needsFetch = layer in nextLayers && state.layerStatuses[layer] == null
            if (needsFetch) {
                refreshGodsEyeLayers(state.region, nextLayers)
            }
            state.copy(activeLayers = nextLayers, isLoading = needsFetch || state.isLoading)
        }
    }

    fun setGodsEyeShader(mode: GodsEyeShaderMode) {
        updateCurrentGodsEye { it.copy(shaderMode = mode) }
    }

    fun selectGodsEyeEntity(entity: GodsEyeEntity?) {
        updateCurrentGodsEye { it.copy(selectedEntity = entity) }
    }

    fun toggleGodsEyeExpanded() {
        updateCurrentGodsEye { it.copy(isExpanded = !it.isExpanded) }
    }

    fun toggleGodsEye3D() {
        updateCurrentGodsEye { it.copy(use3DGlobe = !it.use3DGlobe) }
    }

    fun refreshGodsEyeCurrent() {
        val state = currentGodsEyeState() ?: return
        updateCurrentGodsEye { it.copy(isLoading = true) }
        refreshGodsEyeLayers(state.region, state.activeLayers, forceRefresh = true)
    }

    fun analyzeGodsEyeEntityInUbuntu(entity: GodsEyeEntity) {
        val safeLabel = entity.label.replace("'", "")
        val cmd = "mkdir -p reportes && echo '${entity.layer.label}: $safeLabel | ${"%.3f".format(entity.lat)}, ${"%.3f".format(entity.lon)} | ${entity.magnitudeOrSpeed} | Fuente: ${entity.sourceName}' > reportes/godseye_ultimo.txt && cat reportes/godseye_ultimo.txt"
        viewModelScope.launch {
            handleAgentUbuntuCommand(cmd, "GODSEYE")
        }
    }

    private fun currentGodsEyeState(): GodsEyeState? =
        _uiState.value.activeReport?.godsEyeState

    private fun updateCurrentGodsEye(transform: (GodsEyeState) -> GodsEyeState) {
        val report = _uiState.value.activeReport ?: return
        val existing = report.godsEyeState ?: return
        _uiState.value = _uiState.value.copy(
            activeReport = report.copy(godsEyeState = transform(existing))
        )
    }

    private fun refreshGodsEyeLayers(
        region: GeoRegion,
        layers: Set<GodsEyeLayer>,
        forceRefresh: Boolean = false
    ) {
        viewModelScope.launch {
            val bundle = godsEyeEngine.fetchLayers(region, layers, forceRefresh)
            updateCurrentGodsEye { st ->
                st.copy(
                    entities = bundle.entities,
                    layerStatuses = bundle.statuses,
                    isLoading = false,
                    lastUpdatedMs = System.currentTimeMillis()
                )
            }
        }
    }

    fun runMorningBrief(actor: String = "UI") {
        viewModelScope.launch {
            OpenJarvisEventBus.emit(
                subsystem = EventSubsystem.BRIEFING,
                title = "Morning Brief iniciado",
                severity = EventSeverity.INFO
            )
            val pendingTasks = tasks.value.count { !it.done }
            val recentNotifs = notifications.value.size
            val pool = openRouter.getPoolSnapshot()
            val weatherTxt = _uiState.value.weather?.let { "${it.place}: ${it.tempC.toInt()}°C, ${it.condition}" }
                ?: "Toca 'Actualizar clima' en Agenda para cargar el clima local."
            val panels = listOf(
                ReportPanel("mb_weather", ReportPanelKind.METRIC, "Clima", "Panorama actual", weatherTxt, metricValue = _uiState.value.weather?.let { "${it.tempC.toInt()}°" } ?: "—"),
                ReportPanel("mb_tasks", ReportPanelKind.METRIC, "Pendientes", "Agenda y tareas", if (pendingTasks == 0) "No tienes tareas pendientes." else "Tienes $pendingTasks tarea(s) por completar.", metricValue = "$pendingTasks"),
                ReportPanel("mb_notifs", ReportPanelKind.METRIC, "Notificaciones", "Actividad reciente", "$recentNotifs evento(s) registrado(s) en el historial.", metricValue = "$recentNotifs"),
                ReportPanel("mb_brain", ReportPanelKind.SUMMARY, "OpenRouter", "Pool gratuito activo", "${pool.availableNow} de ${pool.totalFreeModels} modelos gratis listos (${pool.inCooldown} en cooldown). ${_uiState.value.jarvTelemetry.estimatedEnergyNote}.")
            )
            openGeneratedReport(
                title = "Morning Brief",
                subtitle = "Resumen ejecutivo local (sin mapa)",
                summary = "Aquí tienes tu panorama rápido del día, jefe.",
                modelUsed = "openjarvis-brief",
                extraPanels = panels,
                godsEyeState = null
            )
        }
    }

    fun runEnvironmentReport(actor: String = "UI") {
        viewModelScope.launch {
            val started = System.currentTimeMillis()
            val snap = shizuku.refreshState()
            val consents = repository.getAcceptedConsentIds()
            val activeTools = toolBus.getActiveToolNames(consents, snap.isConnected).size
            val env = environmentEngine.collect(
                shizukuSnapshot = snap,
                voiceDiagnostics = voice.getDiagnostics(),
                openRouterPool = openRouter.getPoolSnapshot(),
                consentedCount = consents.size,
                activeToolsCount = activeTools,
                forceRefresh = true
            )
            val latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            OpenJarvisEventBus.emit(
                subsystem = EventSubsystem.BRIEFING,
                title = "Reporte de entorno listo",
                detail = "${env.healthWarnings.size} aviso(s) · voz ${env.voice.activeBackend}",
                latencyMs = latencyMs,
                severity = if (env.healthWarnings.isEmpty()) EventSeverity.NOMINAL else EventSeverity.WARNING
            )
            val spoken = environmentEngine.toSpokenSummary(env)
            val panels = environmentEngine.toReportPanels(env)
            repository.addEpisode("Reporte de entorno", spoken, "native-env-report")
            openGeneratedReport(
                title = "Reporte de entorno",
                subtitle = "Hardware, voz española, Ubuntu, Shizuku y comunicación (${latencyMs} ms)",
                summary = spoken,
                modelUsed = "native-env-report",
                extraPanels = panels,
                godsEyeState = null
            )
        }
    }

    private suspend fun runDeepResearch(query: String, actor: String) {
        OpenJarvisEventBus.emit(
            subsystem = EventSubsystem.RESEARCH,
            title = "Deep Research iniciado",
            detail = query.take(64),
            severity = EventSeverity.INFO
        )
        runDirectScrapeBriefing(query)
        val region = GeoCatalog.findRegionInText(query)
        if (region != null) {
            openGodsEye(region, GeoCatalog.inferLayersFromText(query), GeoCatalog.inferStyleUrlName(query))
        }
    }

    private fun speakActivePanel(report: ReportSession) {
        val panel = report.activePanel ?: return
        voice.speak("${panel.headline}. ${panel.body}") {
            val latest = _uiState.value.activeReport ?: return@speak
            if (!latest.isPlaying) return@speak
            if (latest.activeIndex < latest.panels.lastIndex) {
                val next = latest.copy(activeIndex = latest.activeIndex + 1)
                _uiState.value = _uiState.value.copy(activeReport = next)
                speakActivePanel(next)
            } else {
                _uiState.value = _uiState.value.copy(activeReport = latest.copy(isPlaying = false))
            }
        }
    }

    private fun speakReply(text: String, actor: String = "UI") {
        val awaitingAuth = _uiState.value.agentExecutionWindow?.status == AgentExecStatus.AWAITING_AUTH
        val continuous = (actor == "VOICE" && _uiState.value.settings.continuousLoop) || awaitingAuth
        voice.speak(text.take(900)) {
            if (continuous && _uiState.value.activeReport == null && _uiState.value.pendingConfirmation == null) {
                onExternalVoiceTrigger?.invoke()
            }
        }
    }

    private fun startProgressNarration() {
        cancelProgressNarration()
        progressSpeechJob = viewModelScope.launch {
            var tick = 1
            voice.speakQuickStatus("Jefe, estoy en eso. Te reporto cada cinco segundos.")
            while (true) {
                delay(5000L)
                if (_uiState.value.presenceMode != PresenceMode.WORKING || _uiState.value.activeReport != null) {
                    break
                }
                val line = PersonalityEngine.progressUpdateLine(
                    telemetry = researchTelemetry,
                    tickNumber = tick,
                    mood = _uiState.value.mood
                )
                tick++
                _uiState.value = _uiState.value.copy(
                    aura = _uiState.value.aura.copy(statusText = line)
                )
                voice.speakQuickStatus(line)
            }
        }
    }

    private fun applyDynamicMood(
        input: String,
        manualOverride: CapitainMood? = _uiState.value.manualMoodOverride,
        isWorking: Boolean = false,
        isError: Boolean = false,
        isSuccess: Boolean = false
    ): CapitainMood {
        val mood = PersonalityEngine.evaluateMood(
            input = input,
            manualOverride = manualOverride,
            isWorking = isWorking,
            isError = isError,
            isSuccess = isSuccess,
            isQuietHours = _uiState.value.settings.quietHoursEnabled,
            lowBattery = _uiState.value.lowBatteryDisabled
        )
        _uiState.value = _uiState.value.copy(mood = mood)
        voice.setMoodOffsets(mood.speechRateOffset, mood.speechPitchOffset)
        return mood
    }

    private fun cancelProgressNarration() {
        progressSpeechJob?.cancel()
        progressSpeechJob = null
    }

    fun openInAppWindow(urlOrQuery: String, title: String, kindHint: String = "web", autoPlay: Boolean = false) {
        // Universal rule: cancel ALL voice/TTS/STT and abandon audio focus before opening any app or starting playback.
        silenceAllVoiceForLaunchOrPlayback()

        val cleanQuery = urlOrQuery.trim()
        val isYouTubeHint = kindHint.equals("youtube", ignoreCase = true) || kindHint.equals("yt", ignoreCase = true)
        val needsYouTubeLookup = isYouTubeHint &&
            autoPlay &&
            !cleanQuery.startsWith("https://", ignoreCase = true) &&
            !cleanQuery.startsWith("http://", ignoreCase = true) &&
            !cleanQuery.equals("youtube", ignoreCase = true)

        if (needsYouTubeLookup) {
            _uiState.value = _uiState.value.copy(
                aura = AuraState(AuraPhase.SEARCHING, 0.35f, "Buscando $cleanQuery en YouTube · voz silenciada")
            )
            viewModelScope.launch {
                val match = YouTubeResolver.resolveTopVideo(cleanQuery)
                silenceAllVoiceForLaunchOrPlayback()
                if (match != null) {
                    showOrReuseFloatingWindow(match.watchUrl, match.title, InAppWindowKind.YOUTUBE, true, "youtube")
                    finishAura(AuraPhase.DONE, "Reproduciendo")
                } else {
                    val fallback = InAppUrlResolver.resolveDetailed(cleanQuery, "youtube", title)
                    showOrReuseFloatingWindow(fallback.url, fallback.title, fallback.kind, true, fallback.appKey)
                    finishAura(AuraPhase.DONE, "YouTube listo")
                }
            }
            return
        }

        val resolved = InAppUrlResolver.resolveDetailed(cleanQuery, kindHint, title)
        showOrReuseFloatingWindow(resolved.url, resolved.title, resolved.kind, autoPlay, resolved.appKey)
    }

    private fun showOrReuseFloatingWindow(
        resolvedUrl: String,
        resolvedTitle: String,
        resolvedKind: InAppWindowKind,
        autoPlay: Boolean,
        appKey: String
    ) {
        silenceAllVoiceForLaunchOrPlayback()
        val current = _uiState.value.floatingWindows
        val existing = when (resolvedKind) {
            InAppWindowKind.YOUTUBE -> current.firstOrNull { it.appKey == appKey || it.kind == InAppWindowKind.YOUTUBE }
            InAppWindowKind.APP -> current.firstOrNull { it.appKey == appKey }
            InAppWindowKind.WEB -> current.firstOrNull { it.url == resolvedUrl }
        }
        if (existing != null) {
            windowZCounter += 1
            val urlChanged = existing.url != resolvedUrl
            val shouldAutoExpand = autoPlay && existing.heightDp in 1f..379f
            _uiState.value = _uiState.value.copy(
                floatingWindows = current.map {
                    if (it.id == existing.id) {
                        it.copy(
                            title = resolvedTitle,
                            url = resolvedUrl,
                            kind = resolvedKind,
                            appKey = appKey,
                            isMinimized = false,
                            widthDp = if (shouldAutoExpand) 0f else it.widthDp,
                            heightDp = if (shouldAutoExpand) 0f else it.heightDp,
                            autoPlay = autoPlay,
                            zIndex = windowZCounter,
                            loadSeq = if (urlChanged) it.loadSeq + 1 else it.loadSeq
                        )
                    } else it
                }
            )
            return
        }
        val cascadeOffset = (current.size % 4) * 14f
        windowZCounter += 1
        // 0f/0f triggers responsive auto-sizing in FloatingDesktopWindow based on actual viewport dimensions!
        val newWin = FloatingWindowState(
            id = "win_${System.currentTimeMillis()}",
            title = resolvedTitle,
            url = resolvedUrl,
            kind = resolvedKind,
            appKey = appKey,
            xDp = 6f + cascadeOffset,
            yDp = 54f + cascadeOffset,
            widthDp = 0f,
            heightDp = 0f,
            zIndex = windowZCounter,
            autoPlay = autoPlay,
            loadSeq = 1
        )
        val updated = current + newWin
        val shouldAutoTile = _uiState.value.tiledWindowsMode || updated.count { !it.isMinimized } >= 3
        _uiState.value = _uiState.value.copy(
            floatingWindows = updated,
            tiledWindowsMode = shouldAutoTile
        )
    }

    fun toggleTiledMode() {
        val next = !_uiState.value.tiledWindowsMode
        val updated = if (next) {
            _uiState.value.floatingWindows.mapIndexed { idx, w ->
                w.copy(isMinimized = idx >= 4, isMaximized = false)
            }
        } else {
            _uiState.value.floatingWindows
        }
        _uiState.value = _uiState.value.copy(
            floatingWindows = updated,
            tiledWindowsMode = next
        )
    }

    fun updateTileSplit(splitX: Float, splitY: Float) {
        _uiState.value = _uiState.value.copy(
            tileSplitX = splitX.coerceIn(0.28f, 0.72f),
            tileSplitY = splitY.coerceIn(0.28f, 0.72f)
        )
    }

    fun clearAllOverlays(actor: String = "UI") {
        activeJob?.cancel()
        agentExecJob?.cancel()
        agentExecJob = null
        pendingAgentCommand = null
        pendingAgentScriptPath = null
        cancelProgressNarration()
        voice.clearMediaSilence()
        _uiState.value = _uiState.value.copy(
            floatingWindows = emptyList(),
            tiledWindowsMode = false,
            tileSplitX = 0.5f,
            tileSplitY = 0.5f,
            agentExecutionWindow = null,
            activeReport = null,
            streamingDraft = "",
            statusMessage = "",
            presenceMode = PresenceMode.IDLE
        )
        finishAura(AuraPhase.OFF, "")
        speakReply("Pantalla limpia. Todo cerrado.", actor)
    }

    fun bringWindowToFront(id: String) {
        windowZCounter += 1
        _uiState.value = _uiState.value.copy(floatingWindows = _uiState.value.floatingWindows.map { if (it.id == id) it.copy(zIndex = windowZCounter) else it })
    }

    fun moveWindow(id: String, xDp: Float, yDp: Float) {
        _uiState.value = _uiState.value.copy(floatingWindows = _uiState.value.floatingWindows.map { if (it.id == id) it.copy(xDp = xDp, yDp = yDp) else it })
    }

    fun resizeWindow(id: String, widthDp: Float, heightDp: Float) {
        _uiState.value = _uiState.value.copy(floatingWindows = _uiState.value.floatingWindows.map { if (it.id == id) it.copy(widthDp = widthDp, heightDp = heightDp) else it })
    }

    fun toggleMinimizeWindow(id: String) {
        windowZCounter += 1
        _uiState.value = _uiState.value.copy(floatingWindows = _uiState.value.floatingWindows.map { if (it.id == id) it.copy(isMinimized = !it.isMinimized, zIndex = windowZCounter) else it })
    }

    fun toggleMaximizeWindow(id: String) {
        windowZCounter += 1
        _uiState.value = _uiState.value.copy(floatingWindows = _uiState.value.floatingWindows.map { if (it.id == id) it.copy(isMaximized = !it.isMaximized, isMinimized = false, zIndex = windowZCounter) else it })
    }

    fun closeWindow(id: String) {
        val remaining = _uiState.value.floatingWindows.filterNot { it.id == id }
        _uiState.value = _uiState.value.copy(
            floatingWindows = remaining,
            tiledWindowsMode = if (remaining.size <= 1) false else _uiState.value.tiledWindowsMode
        )
        if (remaining.isEmpty()) {
            voice.clearMediaSilence()
        }
    }

    private fun finishAura(phase: AuraPhase, label: String) {
        auraFadeJob?.cancel()
        if (phase == AuraPhase.OFF) {
            _uiState.value = _uiState.value.copy(aura = AuraState())
            return
        }
        _uiState.value = _uiState.value.copy(aura = AuraState(phase, 1f, label, _uiState.value.activeReport != null))
        auraFadeJob = viewModelScope.launch {
            delay(480L)
            _uiState.value = _uiState.value.copy(aura = AuraState())
        }
    }

    fun selectFocusMode(mode: FocusMode) {
        focusJob?.cancel()
        _uiState.value = _uiState.value.copy(
            focusTimer = _uiState.value.focusTimer.copy(
                running = false,
                mode = mode,
                remainingSeconds = mode.seconds,
                totalSeconds = mode.seconds
            )
        )
    }

    fun toggleFocusTimer() {
        val current = _uiState.value.focusTimer
        if (current.running) {
            focusJob?.cancel()
            _uiState.value = _uiState.value.copy(focusTimer = current.copy(running = false))
            return
        }
        val startRemaining = if (current.remainingSeconds <= 0) current.mode.seconds else current.remainingSeconds
        _uiState.value = _uiState.value.copy(
            focusTimer = current.copy(running = true, remainingSeconds = startRemaining)
        )
        focusJob?.cancel()
        focusJob = viewModelScope.launch {
            while (_uiState.value.focusTimer.running && _uiState.value.focusTimer.remainingSeconds > 0) {
                delay(1000L)
                val now = _uiState.value.focusTimer
                if (!now.running) break
                val next = (now.remainingSeconds - 1).coerceAtLeast(0)
                if (next == 0) {
                    val rounds = if (now.mode != FocusMode.BREAK_5) now.completedRounds + 1 else now.completedRounds
                    _uiState.value = _uiState.value.copy(
                        focusTimer = now.copy(running = false, remainingSeconds = 0, completedRounds = rounds),
                        statusMessage = "¡Sesión de ${now.mode.label} completada!"
                    )
                    if (!voice.isMediaSilenced.value) {
                        voice.speakQuickStatus("Jefe, completaste la sesión de ${now.mode.label}.")
                    }
                    break
                } else {
                    _uiState.value = _uiState.value.copy(focusTimer = now.copy(remainingSeconds = next))
                }
            }
        }
    }

    fun resetFocusTimer() {
        focusJob?.cancel()
        val mode = _uiState.value.focusTimer.mode
        _uiState.value = _uiState.value.copy(
            focusTimer = _uiState.value.focusTimer.copy(
                running = false,
                remainingSeconds = mode.seconds,
                totalSeconds = mode.seconds
            )
        )
    }

    fun toggleStopwatch() {
        val current = _uiState.value.focusTimer
        if (current.stopwatchRunning) {
            stopwatchJob?.cancel()
            _uiState.value = _uiState.value.copy(focusTimer = current.copy(stopwatchRunning = false))
            return
        }
        _uiState.value = _uiState.value.copy(focusTimer = current.copy(stopwatchRunning = true))
        stopwatchJob?.cancel()
        stopwatchJob = viewModelScope.launch {
            while (_uiState.value.focusTimer.stopwatchRunning) {
                delay(1000L)
                val now = _uiState.value.focusTimer
                if (!now.stopwatchRunning) break
                _uiState.value = _uiState.value.copy(
                    focusTimer = now.copy(stopwatchSeconds = now.stopwatchSeconds + 1)
                )
            }
        }
    }

    fun resetStopwatch() {
        stopwatchJob?.cancel()
        _uiState.value = _uiState.value.copy(
            focusTimer = _uiState.value.focusTimer.copy(stopwatchRunning = false, stopwatchSeconds = 0)
        )
    }

    private fun handleFocusCommand(action: String, minutes: Int): String {
        return when (action) {
            "pause" -> {
                focusJob?.cancel()
                _uiState.value = _uiState.value.copy(focusTimer = _uiState.value.focusTimer.copy(running = false))
                "Sesión de enfoque en pausa, jefe."
            }
            "reset" -> {
                resetFocusTimer()
                "Temporizador de enfoque reiniciado, jefe."
            }
            "stopwatch_start" -> {
                if (!_uiState.value.focusTimer.stopwatchRunning) toggleStopwatch()
                "Cronómetro en marcha, jefe."
            }
            "stopwatch_pause" -> {
                stopwatchJob?.cancel()
                _uiState.value = _uiState.value.copy(focusTimer = _uiState.value.focusTimer.copy(stopwatchRunning = false))
                val secs = _uiState.value.focusTimer.stopwatchSeconds
                "Cronómetro pausado en ${secs / 60} min ${secs % 60} s, jefe."
            }
            "stopwatch_reset" -> {
                resetStopwatch()
                "Cronómetro reiniciado a cero, jefe."
            }
            else -> {
                val safeMins = minutes.coerceIn(1, 180)
                val mode = when (safeMins) {
                    5 -> FocusMode.BREAK_5
                    45 -> FocusMode.DEEP_45
                    else -> FocusMode.FOCUS_25
                }
                focusJob?.cancel()
                _uiState.value = _uiState.value.copy(
                    focusTimer = _uiState.value.focusTimer.copy(
                        mode = mode,
                        totalSeconds = safeMins * 60,
                        remainingSeconds = safeMins * 60,
                        running = false
                    )
                )
                toggleFocusTimer()
                navigate(AppDestination.AGENDA)
                "Iniciando enfoque de $safeMins minutos, jefe."
            }
        }
    }

    private fun startVoiceService() {
        val intent = Intent(app, CapitainVoiceService::class.java)
        runCatching { ContextCompat.startForegroundService(app, intent) }
        _uiState.value = _uiState.value.copy(voiceServiceRunning = true)
    }

    private fun stopVoiceService() {
        val intent = Intent(app, CapitainVoiceService::class.java)
        runCatching { app.stopService(intent) }
        _uiState.value = _uiState.value.copy(voiceServiceRunning = false)
    }

    private suspend fun buildConversationMessages(
        newInput: String,
        snap: ShizukuSnapshot,
        consentedIds: Set<String>,
        interactionMode: InteractionMode = InteractionMode.CHAT
    ): JSONArray {
        val messages = JSONArray()
        val facts = repository.getAllFacts()
        val activeToolNames = toolBus.getActiveToolNames(consentedIds, snap.isConnected)
        val envCtx = runCatching {
            val envSnap = environmentEngine.collect(
                shizukuSnapshot = snap,
                voiceDiagnostics = voice.getDiagnostics(),
                openRouterPool = openRouter.getPoolSnapshot(),
                consentedCount = consentedIds.size,
                activeToolsCount = activeToolNames.size,
                forceRefresh = false
            )
            environmentEngine.toPromptContext(envSnap)
        }.getOrDefault("")
        val systemPrompt = PersonaContract.buildSystemPrompt(
            shizukuSnapshot = snap,
            consentedCategoryIds = consentedIds,
            activeToolNames = activeToolNames,
            facts = facts,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidSdk = Build.VERSION.SDK_INT,
            mood = _uiState.value.mood,
            interactionMode = interactionMode,
            environmentContext = envCtx
        )
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        repository.getRecentEpisodes(6).forEach { ep ->
            messages.put(JSONObject().put("role", "user").put("content", ep.userInput))
            messages.put(JSONObject().put("role", "assistant").put("content", ep.assistantOutput))
        }
        messages.put(JSONObject().put("role", "user").put("content", newInput))
        return messages
    }

    private fun isBatteryConstrained(): Boolean {
        val pm = app.getSystemService(PowerManager::class.java)
        if (pm?.isPowerSaveMode == true) return true
        val status = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return level >= 0 && scale > 0 && (level * 100 / scale) < 15
    }

    override fun onCleared() {
        super.onCleared()
        CapitainNotificationService.onLiveNotificationSpeak = null
        sensorsEngine.disableShakeDetection()
        sensorsEngine.stopUiSensors()
        mediaEngine.stopLocalAudio()
        voice.release()
        shizuku.release()
    }
}
