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
import com.example.brain.KeyUsageInfo
import com.example.brain.OpenRouterOutcome
import com.example.brain.PersonaContract
import com.example.brain.PersonalityEngine
import com.example.brain.ResearchTelemetry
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
import com.example.shell.ShellEnvironmentSnapshot
import com.example.shell.TerminalEntry
import com.example.shell.WorkspaceFileItem
import com.example.shizuku.ShizukuSnapshot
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
import com.example.ui.theme.VoiceFontPreset
import com.example.ui.windows.FloatingWindowState
import com.example.ui.windows.InAppUrlResolver
import com.example.ui.windows.InAppWindowKind
import com.example.voice.CapitainVoiceService
import com.example.voice.KokoroConfig
import com.example.voice.VoiceOption
import kotlinx.coroutines.Job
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
    val exportedAuditJson: String? = null,
    val exportedBackupPayload: String? = null,
    val diagnosticJson: String? = null,
    val voiceServiceRunning: Boolean = false,
    val floatingWindows: List<FloatingWindowState> = emptyList(),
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
    val focusTimer: FocusTimerState = FocusTimerState()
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
    private val sensorsEngine = app.sensorsEngine
    private val weatherEngine = app.weatherEngine
    private val mediaEngine = app.mediaEngine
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
            val messages = buildConversationMessages(input, snap, consentedIds)
            val collectedSources = mutableListOf<Pair<String, String>>()
            val reportPanels = mutableListOf<ReportPanel>()
            var activeModel = tokenStore.getActiveModel()
            var finalText = ""
            var silenceVoiceAfterTool = false

            for (round in 0 until 5) {
                val outcome = openRouter.completeWithFailover(
                    token = token,
                    messages = messages,
                    tools = toolsSchema,
                    preferredModel = _uiState.value.settings.preferredModel,
                    onStreamDelta = { delta ->
                        _uiState.value = _uiState.value.copy(streamingDraft = _uiState.value.streamingDraft + delta)
                    }
                )
                when (outcome) {
                    is OpenRouterOutcome.Failure -> {
                        cancelProgressNarration()
                        applyDynamicMood(input = input, isError = true)
                        finishAura(AuraPhase.ERROR, "Error OpenRouter")
                        _uiState.value = _uiState.value.copy(
                            presenceMode = PresenceMode.ERROR,
                            streamingDraft = "",
                            statusMessage = "${outcome.message} (HTTP ${outcome.code})"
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
                            break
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
            } else if (!openedReport) {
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
                _uiState.value = _uiState.value.copy(floatingWindows = emptyList())
                voice.clearMediaSilence()
                speakReply("Ventanas cerradas, jefe.")
            }
            "tile" -> {
                val tiled = list.take(2).mapIndexed { idx, w ->
                    w.copy(isMinimized = false, isMaximized = false, xDp = 12f, yDp = if (idx == 0) 64f else 330f, widthDp = 340f, heightDp = 250f)
                }
                _uiState.value = _uiState.value.copy(floatingWindows = tiled + list.drop(2))
                speakReply("Ventanas organizadas en mosaico, jefe.")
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
        viewModelScope.launch {
            val allowShizuku = repository.isConsentAccepted(ConsentCategory.DIAGNOSTICS_CAPTURE.id)
            val entry = shell.executeCommand(clean, allowShizuku = allowShizuku, recordHistory = true)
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
        extraPanels: List<ReportPanel>
    ) {
        val leadImage = extraPanels.firstOrNull { it.imageUrl.startsWith("https://") }?.imageUrl.orEmpty()
        val cover = ReportPanel("cover_${System.currentTimeMillis()}", ReportPanelKind.COVER, "Informe Cine", title, summary, imageUrl = leadImage)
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
            isPlaying = true
        )
        _uiState.value = _uiState.value.copy(
            activeReport = session,
            streamingDraft = "",
            destination = AppDestination.COMMAND,
            aura = _uiState.value.aura.copy(dimmed = _uiState.value.aura.phase != AuraPhase.OFF)
        )
        speakActivePanel(session)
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
        val continuous = actor == "VOICE" && _uiState.value.settings.continuousLoop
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
            _uiState.value = _uiState.value.copy(
                floatingWindows = current.map {
                    if (it.id == existing.id) {
                        it.copy(
                            title = resolvedTitle,
                            url = resolvedUrl,
                            kind = resolvedKind,
                            appKey = appKey,
                            isMinimized = false,
                            autoPlay = autoPlay,
                            zIndex = windowZCounter,
                            loadSeq = if (urlChanged) it.loadSeq + 1 else it.loadSeq
                        )
                    } else it
                }
            )
            return
        }
        val cascadeOffset = (current.size % 4) * 18f
        windowZCounter += 1
        val (wDp, hDp) = when (resolvedKind) {
            InAppWindowKind.YOUTUBE -> 338f to 278f
            InAppWindowKind.APP -> 332f to 304f
            InAppWindowKind.WEB -> 326f to 310f
        }
        val newWin = FloatingWindowState(
            id = "win_${System.currentTimeMillis()}",
            title = resolvedTitle,
            url = resolvedUrl,
            kind = resolvedKind,
            appKey = appKey,
            xDp = 16f + cascadeOffset,
            yDp = 76f + cascadeOffset,
            widthDp = wDp,
            heightDp = hDp,
            zIndex = windowZCounter,
            autoPlay = autoPlay,
            loadSeq = 1
        )
        _uiState.value = _uiState.value.copy(floatingWindows = current + newWin)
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
        _uiState.value = _uiState.value.copy(floatingWindows = remaining)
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

    private suspend fun buildConversationMessages(newInput: String, snap: ShizukuSnapshot, consentedIds: Set<String>): JSONArray {
        val messages = JSONArray()
        val facts = repository.getAllFacts()
        val activeToolNames = toolBus.getActiveToolNames(consentedIds, snap.isConnected)
        val systemPrompt = PersonaContract.buildSystemPrompt(
            shizukuSnapshot = snap,
            consentedCategoryIds = consentedIds,
            activeToolNames = activeToolNames,
            facts = facts,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidSdk = Build.VERSION.SDK_INT,
            mood = _uiState.value.mood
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
