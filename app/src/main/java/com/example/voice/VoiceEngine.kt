package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.brain.EventSeverity
import com.example.brain.EventSubsystem
import com.example.brain.OpenJarvisEventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.sin

data class VoiceOption(
    val name: String,
    val label: String,
    val localeTag: String,
    val isOffline: Boolean
)

data class VoiceDiagnostics(
    val activeBackend: String,
    val ttsInitialized: Boolean,
    val ttsEnginePackage: String,
    val activeVoiceName: String,
    val activeLocaleTag: String,
    val spanishVoicesCount: Int,
    val spanishVoiceMissing: Boolean,
    val kokoroEnabled: Boolean,
    val kokoroRemoteReady: Boolean,
    val kokoroVoiceId: String,
    val kokoroIsSpanishVoice: Boolean,
    val kokoroCooldownSec: Long,
    val kokoroLastLatencyMs: Long,
    val mediaSilenced: Boolean,
    val statusSummary: String
)

private data class PendingSpeech(
    val text: String,
    val onFinished: () -> Unit,
    val queuedAtMs: Long
)

class VoiceEngine(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val kokoroClient = KokoroTtsClient(context.cacheDir)

    private var activeFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var kokoroPlayer: MediaPlayer? = null
    private var activeKokoroFile: File? = null
    private var kokoroJob: Job? = null
    private var prefetchJob: Deferred<KokoroSynthesisResult>? = null
    private var prefetchSessionId: Int = -1
    private var prefetchBeatIndex: Int = -1

    @Volatile private var ttsReady = false
    @Volatile private var ttsInitializing = false
    @Volatile private var spanishLocaleVerified = false
    @Volatile private var spanishVoicesCount = 0
    @Volatile private var activeLocalVoiceName = "predeterminada"
    @Volatile private var activeLocalLocaleTag = "desconocido"
    @Volatile private var pendingSpeech: PendingSpeech? = null

    private var envelopeTicker: Runnable? = null
    private var pendingNextBeat: Runnable? = null
    private var beatWatchdog: Runnable? = null
    private var envelopePhase = 0f

    @Volatile private var preferredVoiceName = ""
    @Volatile private var speechRate = 1.02f
    @Volatile private var speechPitch = 1.0f
    @Volatile private var moodRateOffset = 0f
    @Volatile private var moodPitchOffset = 0f
    @Volatile private var preferOfflineStt = false
    @Volatile private var kokoroConfig = KokoroConfig()

    private val sessionSeq = AtomicInteger(0)
    @Volatile private var activeSessionId = 0
    @Volatile private var activeBeats: List<ProsodyBeat> = emptyList()
    @Volatile private var activeBeatIndex = 0
    @Volatile private var activeUtteranceId = ""
    @Volatile private var currentBeatIntensity = 1.0f
    @Volatile private var mediaSilenceActive = false
    private val streamLock = Any()
    private val streamSentenceQueue = ArrayDeque<String>()
    @Volatile private var streamSpeechActive = false
    @Volatile private var streamSpeechEnded = false
    @Volatile private var streamSessionId = -1

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isMediaSilenced = MutableStateFlow(false)
    val isMediaSilenced: StateFlow<Boolean> = _isMediaSilenced.asStateFlow()

    private val _activeSpokenSegment = MutableStateFlow("")
    val activeSpokenSegment: StateFlow<String> = _activeSpokenSegment.asStateFlow()

    private val _activeEmotionTag = MutableStateFlow("CALM")
    val activeEmotionTag: StateFlow<String> = _activeEmotionTag.asStateFlow()

    private val _activeVoiceBackend = MutableStateFlow("LOCAL-ES")
    val activeVoiceBackend: StateFlow<String> = _activeVoiceBackend.asStateFlow()

    private val _kokoroStatus = MutableStateFlow("Inicializando motor de voz en español...")
    val kokoroStatus: StateFlow<String> = _kokoroStatus.asStateFlow()

    private val _spanishVoiceMissing = MutableStateFlow(false)
    val spanishVoiceMissing: StateFlow<Boolean> = _spanishVoiceMissing.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private var onTranscript: ((String) -> Unit)? = null
    private var onSpeechError: ((String) -> Unit)? = null
    private var onSpeakFinished: (() -> Unit)? = null

    private val speechAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }

    init {
        mainHandler.post { initTextToSpeech() }
    }

    private fun initTextToSpeech() {
        if (ttsInitializing) return
        ttsInitializing = true
        runCatching {
            textToSpeech = TextToSpeech(context.applicationContext) { status ->
                ttsInitializing = false
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    runCatching { textToSpeech?.setAudioAttributes(speechAudioAttributes) }
                    val localeOk = ensureSpanishLocaleOnEngine()
                    refreshVoices()
                    applyPreferredOrBestVoice()
                    textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            val id = utteranceId ?: return
                            if (id != activeUtteranceId) return
                            _isSpeaking.value = true
                            startSpeakingEnvelope()
                        }

                        override fun onDone(utteranceId: String?) {
                            handleBeatFinished(utteranceId)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            handleBeatError(utteranceId, -1)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            handleBeatError(utteranceId, errorCode)
                        }
                    })
                    OpenJarvisEventBus.emit(
                        subsystem = EventSubsystem.VOICE,
                        title = if (spanishLocaleVerified || localeOk) "TTS español listo" else "TTS activo sin voz ES",
                        detail = "$activeLocalVoiceName ($activeLocalLocaleTag) · $spanishVoicesCount voces ES",
                        severity = if (spanishLocaleVerified || localeOk) EventSeverity.NOMINAL else EventSeverity.WARNING
                    )
                    updateBackendStatusLabel()
                    val queued = pendingSpeech
                    pendingSpeech = null
                    if (queued != null && !mediaSilenceActive && (System.currentTimeMillis() - queued.queuedAtMs) < 12_000L) {
                        speak(queued.text, queued.onFinished)
                    }
                } else {
                    _kokoroStatus.value = "Motor TTS de Android no disponible (código $status)."
                    OpenJarvisEventBus.emit(
                        subsystem = EventSubsystem.VOICE,
                        title = "TTS init error ($status)",
                        severity = EventSeverity.ERROR
                    )
                    pendingSpeech?.onFinished?.invoke()
                    pendingSpeech = null
                }
            }
        }.onFailure { err ->
            ttsInitializing = false
            ttsReady = false
            _kokoroStatus.value = "No se pudo iniciar TTS: ${err.message ?: "error"}"
        }
    }

    fun applyPreferences(
        voiceName: String,
        rate: Float,
        pitch: Float,
        preferOfflineStt: Boolean,
        kokoro: KokoroConfig = kokoroConfig
    ) {
        preferredVoiceName = voiceName.trim()
        speechRate = rate.coerceIn(0.65f, 1.55f)
        speechPitch = pitch.coerceIn(0.75f, 1.32f)
        this.preferOfflineStt = preferOfflineStt
        this.kokoroConfig = kokoro
        kokoroClient.resetCircuit()
        updateBackendStatusLabel()
        mainHandler.post {
            if (ttsReady) {
                refreshVoices()
                applyPreferredOrBestVoice()
                updateBackendStatusLabel()
            } else {
                initTextToSpeech()
            }
        }
    }

    private fun updateBackendStatusLabel() {
        val k = kokoroConfig
        val hasKokoroSpanish = KokoroVoiceCatalog.isSpanishVoice(k.voiceId)
        val cooldown = kokoroClient.cooldownRemainingSec()
        val kokoroActive = k.enabled && k.isRemoteReady && cooldown == 0L
        _activeVoiceBackend.value = when {
            kokoroActive -> "KOKORO-82M"
            k.enabled && k.isRemoteReady && cooldown > 0L -> "LOCAL-ES (COOLDOWN)"
            !_spanishVoiceMissing.value -> "LOCAL-ES"
            else -> "LOCAL (SIN ES)"
        }
        _kokoroStatus.value = when {
            kokoroActive && !hasKokoroSpanish ->
                "Aviso: la voz Kokoro '${k.voiceId}' no es española. Recomendado: ef_dora o em_alex."
            kokoroActive ->
                "Kokoro listo · voz ${KokoroVoiceCatalog.find(k.voiceId).label} (${k.voiceId})"
            k.enabled && k.isRemoteReady && cooldown > 0L ->
                "Kokoro en pausa (${cooldown}s), usando voz local española: $activeLocalVoiceName ($activeLocalLocaleTag)."
            _spanishVoiceMissing.value ->
                "Falta paquete de voz española en Android. Pulsa 'Instalar voces ES' o configura Kokoro HTTPS."
            k.enabled ->
                "Voz local ES activa: $activeLocalVoiceName ($activeLocalLocaleTag) · $spanishVoicesCount voces ES."
            else ->
                "Voz local ES activa: $activeLocalVoiceName ($activeLocalLocaleTag)."
        }
    }

    fun getDiagnostics(): VoiceDiagnostics {
        val k = kokoroConfig
        val enginePkg = runCatching { textToSpeech?.defaultEngine.orEmpty() }.getOrDefault("")
        return VoiceDiagnostics(
            activeBackend = _activeVoiceBackend.value,
            ttsInitialized = ttsReady,
            ttsEnginePackage = enginePkg.ifBlank { "sistema" },
            activeVoiceName = activeLocalVoiceName,
            activeLocaleTag = activeLocalLocaleTag,
            spanishVoicesCount = spanishVoicesCount,
            spanishVoiceMissing = _spanishVoiceMissing.value,
            kokoroEnabled = k.enabled,
            kokoroRemoteReady = k.isRemoteReady,
            kokoroVoiceId = k.voiceId,
            kokoroIsSpanishVoice = KokoroVoiceCatalog.isSpanishVoice(k.voiceId),
            kokoroCooldownSec = kokoroClient.cooldownRemainingSec(),
            kokoroLastLatencyMs = kokoroClient.lastLatencyMs(),
            mediaSilenced = mediaSilenceActive,
            statusSummary = _kokoroStatus.value
        )
    }

    fun buildInstallTtsDataIntent(): Intent {
        return Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun testLocalSpanishVoice(onResult: (String) -> Unit = {}) {
        clearMediaSilence()
        if (!ttsReady) {
            initTextToSpeech()
            val msg = "Inicializando motor de voz Android. Reintentando en un momento..."
            _kokoroStatus.value = msg
            onResult(msg)
            pendingSpeech = PendingSpeech(
                text = "Prueba de voz local en español completada. Soy Capitán, listo para asistirte.",
                onFinished = {},
                queuedAtMs = System.currentTimeMillis()
            )
            return
        }
        refreshVoices()
        applyPreferredOrBestVoice()
        val msg = if (_spanishVoiceMissing.value) {
            "Sin voz española nativa detectada; probando salida de respaldo (${activeLocalLocaleTag})."
        } else {
            "Probando voz española local: $activeLocalVoiceName ($activeLocalLocaleTag)."
        }
        _kokoroStatus.value = msg
        onResult(msg)
        val beats = SpeechProsodyEngine.buildBeats("Hola jefe. Esta es una prueba de mi voz en español. Todo está operativo.")
        cancelPendingBeat()
        cancelPrefetch()
        kokoroJob?.cancel()
        kokoroClient.cancelActive()
        releaseKokoroPlayer()
        val sid = sessionSeq.incrementAndGet()
        activeSessionId = sid
        activeBeats = beats
        onSpeakFinished = null
        mainHandler.post {
            if (!mediaSilenceActive && activeSessionId == sid && beats.isNotEmpty()) {
                speakBeatLocalTts(sid, beats[0], 0)
            }
        }
    }

    fun testKokoroVoice(config: KokoroConfig, onResult: (String) -> Unit = {}) {
        clearMediaSilence()
        kokoroClient.resetCircuit()
        val profile = KokoroVoiceCatalog.find(config.voiceId)
        if (!config.isRemoteReady) {
            val fallbackMsg = "Falta API Key para Kokoro (${profile.label}). Probando voz española local."
            _kokoroStatus.value = fallbackMsg
            testLocalSpanishVoice { onResult("$fallbackMsg $it") }
            return
        }
        _kokoroStatus.value = "Sintetizando prueba con Kokoro (${profile.label})..."
        kokoroJob?.cancel()
        kokoroClient.cancelActive()
        kokoroJob = engineScope.launch {
            val sample = "Hola, jefe. Soy Capitán usando el motor neuronal Kokoro en español."
            when (val res = kokoroClient.synthesize(sample, config, speechRate, bypassCooldown = true)) {
                is KokoroSynthesisResult.Success -> {
                    _activeVoiceBackend.value = "KOKORO-82M"
                    val msg = "Kokoro ${profile.id} conectado · ${res.latencyMs} ms"
                    _kokoroStatus.value = msg
                    OpenJarvisEventBus.emit(
                        subsystem = EventSubsystem.VOICE,
                        title = "Prueba Kokoro OK",
                        detail = "${profile.id} · ${res.latencyMs} ms",
                        latencyMs = res.latencyMs,
                        severity = EventSeverity.NOMINAL
                    )
                    onResult(msg)
                    val sid = sessionSeq.incrementAndGet()
                    activeSessionId = sid
                    playKokoroFile(sid, res.audioFile, onCompleted = {
                        _isSpeaking.value = false
                        _amplitude.value = 0f
                        stopSpeakingEnvelope()
                        abandonAudioFocusIfHeld()
                    })
                }
                is KokoroSynthesisResult.Failure -> {
                    updateBackendStatusLabel()
                    _kokoroStatus.value = "${res.message} · usando respaldo español local."
                    onResult("${res.message} · usando respaldo español local.")
                    testLocalSpanishVoice()
                }
            }
        }
    }

    fun setMoodOffsets(rateOffset: Float, pitchOffset: Float) {
        moodRateOffset = rateOffset.coerceIn(-0.16f, 0.16f)
        moodPitchOffset = pitchOffset.coerceIn(-0.10f, 0.10f)
    }

    fun refreshVoices() {
        val tts = textToSpeech ?: return
        val voices = runCatching { tts.voices }.getOrNull().orEmpty()
        val ranked = rankSpanishVoices(voices)
        spanishVoicesCount = ranked.size
        _availableVoices.value = ranked.take(20).map { v ->
            val offline = !v.isNetworkConnectionRequired
            val installed = isVoiceInstalled(v)
            val tag = when {
                !installed -> "Descarga"
                v.quality >= Voice.QUALITY_VERY_HIGH -> "HD"
                offline -> "Offline"
                else -> "Red"
            }
            VoiceOption(
                name = v.name,
                label = "${v.locale.displayLanguage} (${v.locale.country.ifBlank { v.locale.language }}) · $tag",
                localeTag = v.locale.toLanguageTag(),
                isOffline = offline && installed
            )
        }
    }

    private fun isVoiceInstalled(voice: Voice): Boolean {
        val features = voice.features ?: return true
        return !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
    }

    private fun isSpanishLocale(locale: Locale?): Boolean {
        return locale?.language?.equals("es", ignoreCase = true) == true
    }

    private fun ensureSpanishLocaleOnEngine(): Boolean {
        val tts = textToSpeech ?: return false
        val candidates = listOf(
            Locale.forLanguageTag("es-MX"),
            Locale.forLanguageTag("es-419"),
            Locale.forLanguageTag("es-US"),
            Locale.forLanguageTag("es-CO"),
            Locale.forLanguageTag("es-AR"),
            Locale.forLanguageTag("es-CL"),
            Locale.forLanguageTag("es-PE"),
            Locale.forLanguageTag("es-ES"),
            Locale.forLanguageTag("es")
        )
        for (loc in candidates) {
            val res = runCatching { tts.setLanguage(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (res == TextToSpeech.LANG_AVAILABLE ||
                res == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
                res == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
            ) {
                activeLocalLocaleTag = loc.toLanguageTag()
                return true
            }
        }
        return false
    }

    private fun rankSpanishVoices(voices: Set<Voice>): List<Voice> {
        val spanish = voices.filter { isSpanishLocale(it.locale) }
        if (spanish.isEmpty()) return emptyList()
        return spanish.sortedWith(
            compareByDescending<Voice> { voice ->
                var score = 0
                if (isVoiceInstalled(voice)) score += 400
                if (!voice.isNetworkConnectionRequired) score += 60
                if (voice.quality >= Voice.QUALITY_VERY_HIGH) score += 50
                else if (voice.quality >= Voice.QUALITY_HIGH) score += 35
                else if (voice.quality >= Voice.QUALITY_NORMAL) score += 15
                val country = voice.locale.country.uppercase(Locale.ROOT)
                score += when (country) {
                    "MX" -> 28
                    "419" -> 26
                    "US" -> 24
                    "CO", "AR", "CL", "PE" -> 18
                    "ES" -> 16
                    else -> 8
                }
                val lower = voice.name.lowercase(Locale.ROOT)
                if (lower.contains("neural") || lower.contains("wavenet") || lower.contains("studio")) score += 30
                score
            }.thenBy { it.name }
        )
    }

    private fun applyPreferredOrBestVoice() {
        val tts = textToSpeech ?: return
        var spanishConfigured = false
        runCatching {
            val voices = tts.voices.orEmpty()
            val rankedSpanish = rankSpanishVoices(voices)
            spanishVoicesCount = rankedSpanish.size

            val defaultVoice = runCatching { tts.defaultVoice }.getOrNull()
            val preferred = if (preferredVoiceName.isNotBlank()) {
                voices.firstOrNull { it.name == preferredVoiceName && isSpanishLocale(it.locale) }
            } else null

            val candidateList = buildList {
                if (preferred != null) add(preferred)
                addAll(rankedSpanish.filter { isVoiceInstalled(it) })
                if (defaultVoice != null && isSpanishLocale(defaultVoice.locale)) add(defaultVoice)
                addAll(rankedSpanish.filter { !isVoiceInstalled(it) })
            }.distinctBy { it.name }

            for (candidate in candidateList) {
                val langRes = runCatching { tts.setLanguage(candidate.locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                val voiceSet = runCatching { tts.voice = candidate }.isSuccess
                if (voiceSet && langRes >= TextToSpeech.LANG_AVAILABLE) {
                    activeLocalVoiceName = candidate.name
                    activeLocalLocaleTag = candidate.locale.toLanguageTag()
                    spanishConfigured = true
                    break
                }
            }

            if (!spanishConfigured) {
                spanishConfigured = ensureSpanishLocaleOnEngine()
                val activeVoice = runCatching { tts.voice }.getOrNull()
                if (activeVoice != null) {
                    activeLocalVoiceName = activeVoice.name
                    activeLocalLocaleTag = activeVoice.locale?.toLanguageTag().orEmpty().ifBlank { activeLocalLocaleTag }
                    if (isSpanishLocale(activeVoice.locale)) spanishConfigured = true
                }
            }
        }.onFailure {
            spanishConfigured = ensureSpanishLocaleOnEngine()
        }
        spanishLocaleVerified = spanishConfigured
        _spanishVoiceMissing.value = !spanishConfigured
        runCatching { tts.setSpeechRate((speechRate + moodRateOffset).coerceIn(0.68f, 1.58f)) }
        runCatching { tts.setPitch((speechPitch + moodPitchOffset).coerceIn(0.75f, 1.32f)) }
    }

    private fun handleBeatError(utteranceId: String?, errorCode: Int) {
        val id = utteranceId ?: return
        val session = activeSessionId
        if (!id.startsWith("cap_${session}_") || id != activeUtteranceId) return
        OpenJarvisEventBus.emit(
            subsystem = EventSubsystem.VOICE,
            title = "Error TTS ($errorCode)",
            detail = "Avanzando al siguiente fragmento",
            severity = EventSeverity.WARNING
        )
        handleBeatFinished(utteranceId)
    }

    private fun handleBeatFinished(utteranceId: String?) {
        val id = utteranceId ?: return
        val session = activeSessionId
        if (!id.startsWith("cap_${session}_") || id != activeUtteranceId) return
        cancelBeatWatchdog()
        val beats = activeBeats
        val finishedIdx = activeBeatIndex
        val nextIdx = finishedIdx + 1
        if (nextIdx < beats.size && !mediaSilenceActive) {
            val pauseMs = beats.getOrNull(finishedIdx)?.pauseAfterMs ?: 120L
            val task = Runnable {
                if (activeSessionId == session && !mediaSilenceActive) {
                    speakBeat(session, beats, nextIdx)
                }
            }
            pendingNextBeat = task
            mainHandler.postDelayed(task, pauseMs)
        } else {
            finishSession(session)
        }
    }

    private fun finishSession(sessionId: Int) {
        if (sessionId != activeSessionId) return
        cancelBeatWatchdog()
        cancelPrefetch()
        val nextStreamSentence = synchronized(streamLock) {
            if (streamSpeechActive && sessionId == streamSessionId && !mediaSilenceActive && streamSentenceQueue.isNotEmpty()) {
                streamSentenceQueue.removeFirst()
            } else null
        }
        if (nextStreamSentence != null) {
            val nextBeats = SpeechProsodyEngine.buildBeats(nextStreamSentence)
            if (nextBeats.isNotEmpty()) {
                activeBeats = nextBeats
                mainHandler.post {
                    if (!mediaSilenceActive && activeSessionId == sessionId) {
                        speakBeat(sessionId, nextBeats, 0)
                    }
                }
                return
            }
        }
        val stillWaitingForStream = synchronized(streamLock) {
            if (streamSpeechActive && sessionId == streamSessionId) {
                if (streamSpeechEnded || mediaSilenceActive) {
                    streamSpeechActive = false
                    streamSpeechEnded = false
                    streamSessionId = -1
                    false
                } else {
                    true
                }
            } else false
        }
        if (stillWaitingForStream) {
            stopSpeakingEnvelope()
            releaseKokoroPlayer()
            _isSpeaking.value = false
            _amplitude.value = 0f
            activeBeats = emptyList()
            return
        }
        stopSpeakingEnvelope()
        releaseKokoroPlayer()
        abandonAudioFocusIfHeld()
        _isSpeaking.value = false
        _amplitude.value = 0f
        _activeSpokenSegment.value = ""
        activeBeats = emptyList()
        val callback = onSpeakFinished
        onSpeakFinished = null
        callback?.let { cb -> mainHandler.post { cb() } }
    }

    private fun scheduleBeatWatchdog(sessionId: Int, utteranceId: String, spokenText: String) {
        cancelBeatWatchdog()
        // Generous safety timeout so broken TTS engines never freeze _isSpeaking = true permanently.
        val expectedMs = ((spokenText.length * 95L) / speechRate.coerceAtLeast(0.7f)).toLong()
        val timeoutMs = (expectedMs + 6_500L).coerceIn(7_000L, 38_000L)
        val task = Runnable {
            if (activeSessionId == sessionId && activeUtteranceId == utteranceId && _isSpeaking.value) {
                OpenJarvisEventBus.emit(
                    subsystem = EventSubsystem.VOICE,
                    title = "Watchdog TTS liberado",
                    detail = utteranceId,
                    severity = EventSeverity.WARNING
                )
                handleBeatFinished(utteranceId)
            }
        }
        beatWatchdog = task
        mainHandler.postDelayed(task, timeoutMs)
    }

    private fun cancelBeatWatchdog() {
        beatWatchdog?.let { mainHandler.removeCallbacks(it) }
        beatWatchdog = null
    }

    private fun cancelPrefetch() {
        val job = prefetchJob
        prefetchJob = null
        prefetchSessionId = -1
        prefetchBeatIndex = -1
        job?.cancel()
    }

    private fun maybePrefetchNextKokoroBeat(sessionId: Int, beats: List<ProsodyBeat>, nextIndex: Int) {
        val config = kokoroConfig
        if (!config.enabled || !config.isRemoteReady || kokoroClient.isCircuitOpen(config)) return
        if (nextIndex !in beats.indices || mediaSilenceActive || activeSessionId != sessionId) return
        if (prefetchSessionId == sessionId && prefetchBeatIndex == nextIndex && prefetchJob != null) return
        cancelPrefetch()
        val nextBeat = beats[nextIndex]
        val rate = ((speechRate + moodRateOffset) * nextBeat.rateMultiplier).coerceIn(0.68f, 1.50f)
        prefetchSessionId = sessionId
        prefetchBeatIndex = nextIndex
        prefetchJob = engineScope.async(Dispatchers.IO) {
            kokoroClient.synthesize(nextBeat.spokenText, config, rate)
        }
    }

    private fun speakBeat(sessionId: Int, beats: List<ProsodyBeat>, index: Int) {
        if (mediaSilenceActive || sessionId != activeSessionId || index !in beats.indices) return
        val beat = beats[index]
        activeBeatIndex = index
        currentBeatIntensity = when (beat.emotionTag) {
            "PROUD", "WITTY" -> 1.12f
            "CURIOUS" -> 1.04f
            "CONCERNED" -> 0.92f
            "WARM" -> 0.96f
            else -> 1.0f
        }
        _activeEmotionTag.value = beat.emotionTag
        _activeSpokenSegment.value = beat.displayText

        val config = kokoroConfig
        val canTryKokoro = config.enabled && config.isRemoteReady && !kokoroClient.isCircuitOpen(config)
        if (canTryKokoro) {
            val rate = ((speechRate + moodRateOffset) * beat.rateMultiplier).coerceIn(0.68f, 1.50f)
            val pre = if (prefetchSessionId == sessionId && prefetchBeatIndex == index) prefetchJob else null
            if (pre != null) {
                prefetchJob = null
                prefetchSessionId = -1
                prefetchBeatIndex = -1
            }
            kokoroJob?.cancel()
            kokoroJob = engineScope.launch {
                val res = pre?.await() ?: kokoroClient.synthesize(beat.spokenText, config, rate)
                if (mediaSilenceActive || sessionId != activeSessionId) {
                    if (res is KokoroSynthesisResult.Success) runCatching { res.audioFile.delete() }
                    return@launch
                }
                when (res) {
                    is KokoroSynthesisResult.Success -> {
                        _activeVoiceBackend.value = "KOKORO-82M"
                        _kokoroStatus.value = "Kokoro ${res.voiceId} · ${res.latencyMs} ms"
                        // Pipeline: prefetch the NEXT sentence while this audio plays!
                        maybePrefetchNextKokoroBeat(sessionId, beats, index + 1)
                        playKokoroFile(sessionId, res.audioFile) {
                            val nextIdx = index + 1
                            if (nextIdx < beats.size && !mediaSilenceActive && activeSessionId == sessionId) {
                                val task = Runnable {
                                    if (activeSessionId == sessionId && !mediaSilenceActive) {
                                        speakBeat(sessionId, beats, nextIdx)
                                    }
                                }
                                pendingNextBeat = task
                                mainHandler.postDelayed(task, beat.pauseAfterMs)
                            } else {
                                finishSession(sessionId)
                            }
                        }
                    }
                    is KokoroSynthesisResult.Failure -> {
                        updateBackendStatusLabel()
                        speakBeatLocalTts(sessionId, beat, index)
                    }
                }
            }
            return
        }

        speakBeatLocalTts(sessionId, beat, index)
    }

    private fun speakBeatLocalTts(sessionId: Int, beat: ProsodyBeat, index: Int) {
        if (mediaSilenceActive || sessionId != activeSessionId) return
        val tts = textToSpeech
        if (tts == null || !ttsReady) {
            // Re-init TTS instead of dropping speech forever.
            initTextToSpeech()
            finishSession(sessionId)
            return
        }
        val currentVoiceIsSpanish = runCatching { isSpanishLocale(tts.voice?.locale) }.getOrDefault(false)
        if (!currentVoiceIsSpanish && !spanishLocaleVerified) {
            applyPreferredOrBestVoice()
        }
        val verifiedSpanish = spanishLocaleVerified || runCatching {
            isSpanishLocale(tts.voice?.locale) || isSpanishLocale(tts.language)
        }.getOrDefault(false)

        if (!verifiedSpanish) {
            // Last-resort safeguard: request es-MX and still speak so the assistant is NEVER completely mute.
            runCatching { tts.setLanguage(Locale.forLanguageTag("es-MX")) }
            _spanishVoiceMissing.value = true
            updateBackendStatusLabel()
        }

        val uttId = "cap_${sessionId}_$index"
        activeUtteranceId = uttId
        val rate = ((speechRate + moodRateOffset) * beat.rateMultiplier).coerceIn(0.68f, 1.55f)
        val pitch = ((speechPitch + moodPitchOffset) * beat.pitchMultiplier).coerceIn(0.75f, 1.32f)
        runCatching { tts.setAudioAttributes(speechAudioAttributes) }
        runCatching { tts.setSpeechRate(rate) }
        runCatching { tts.setPitch(pitch) }
        requestAssistantAudioFocus()
        val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, if (beat.emotionTag == "WARM") 0.96f else 1.0f)
        }
        val queued = runCatching { tts.speak(beat.spokenText, mode, params, uttId) }.getOrDefault(TextToSpeech.ERROR)
        if (queued == TextToSpeech.ERROR) {
            handleBeatError(uttId, TextToSpeech.ERROR)
        } else {
            _isSpeaking.value = true
            startSpeakingEnvelope()
            scheduleBeatWatchdog(sessionId, uttId, beat.spokenText)
        }
    }

    private fun playKokoroFile(
        sessionId: Int,
        file: File,
        onCompleted: () -> Unit
    ) {
        if (mediaSilenceActive || sessionId != activeSessionId) {
            runCatching { file.delete() }
            return
        }
        releaseKokoroPlayer()
        activeKokoroFile = file
        requestAssistantAudioFocus()
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(speechAudioAttributes)
                setDataSource(file.absolutePath)
                setOnPreparedListener { player ->
                    if (mediaSilenceActive || sessionId != activeSessionId) {
                        releaseKokoroPlayer()
                        return@setOnPreparedListener
                    }
                    _isSpeaking.value = true
                    startSpeakingEnvelope()
                    runCatching { player.start() }
                }
                setOnCompletionListener {
                    if (sessionId == activeSessionId) {
                        releaseKokoroPlayer()
                        onCompleted()
                    }
                }
                setOnErrorListener { _, _, _ ->
                    if (sessionId == activeSessionId) {
                        releaseKokoroPlayer()
                        onCompleted()
                    }
                    true
                }
                prepareAsync()
            }
            kokoroPlayer = mp
        }.onFailure {
            releaseKokoroPlayer()
            onCompleted()
        }
        kokoroClient.cleanupOldCache()
    }

    private fun releaseKokoroPlayer() {
        runCatching {
            kokoroPlayer?.let { mp ->
                if (runCatching { mp.isPlaying }.getOrDefault(false)) {
                    mp.stop()
                }
                mp.reset()
                mp.release()
            }
        }
        kokoroPlayer = null
        activeKokoroFile?.let { runCatching { it.delete() } }
        activeKokoroFile = null
    }

    fun startListening(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        clearMediaSilence()
        onTranscript = onResult
        onSpeechError = onError
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onError("Reconocimiento de voz no disponible en este dispositivo.")
                return@post
            }
            stopSpeaking()
            destroyRecognizer()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _amplitude.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    _isListening.value = false
                    _amplitude.value = 0f
                }

                override fun onError(error: Int) {
                    _isListening.value = false
                    _amplitude.value = 0f
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "No se detectó una orden clara."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Tiempo de escucha agotado."
                        SpeechRecognizer.ERROR_AUDIO -> "Error de entrada de micrófono."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permiso de micrófono requerido."
                        SpeechRecognizer.ERROR_NETWORK -> "Red no disponible para STT."
                        else -> "Error STT ($error)"
                    }
                    onSpeechError?.invoke(msg)
                }

                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    _amplitude.value = 0f
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (text.isNotBlank()) {
                        onTranscript?.invoke(stripWakeWord(text))
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-419")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOfflineStt)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            runCatching { recognizer.startListening(intent) }.onFailure { err ->
                _isListening.value = false
                _amplitude.value = 0f
                destroyRecognizer()
                onSpeechError?.invoke(err.message ?: "No se pudo iniciar el micrófono.")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            runCatching { speechRecognizer?.stopListening() }
            destroyRecognizer()
            _isListening.value = false
            _amplitude.value = 0f
        }
    }

    fun speak(text: String, onFinished: () -> Unit = {}) {
        if (mediaSilenceActive) {
            _activeSpokenSegment.value = ""
            onFinished()
            return
        }
        val beats = SpeechProsodyEngine.buildBeats(text)
        if (beats.isEmpty()) {
            _activeSpokenSegment.value = ""
            onFinished()
            return
        }
        val canUseKokoro = kokoroConfig.enabled && kokoroConfig.isRemoteReady && !kokoroClient.isCircuitOpen(kokoroConfig)
        if (!ttsReady && !canUseKokoro) {
            // Queue instead of silently dropping replies during TTS startup!
            pendingSpeech = PendingSpeech(text, onFinished, System.currentTimeMillis())
            initTextToSpeech()
            return
        }
        cancelPendingBeat()
        cancelBeatWatchdog()
        cancelPrefetch()
        kokoroJob?.cancel()
        kokoroClient.cancelActive()
        releaseKokoroPlayer()
        val sessionId = sessionSeq.incrementAndGet()
        activeSessionId = sessionId
        activeBeats = beats
        onSpeakFinished = onFinished
        mainHandler.post {
            if (!mediaSilenceActive && activeSessionId == sessionId) {
                speakBeat(sessionId, beats, 0)
            }
        }
    }

    fun beginStreamSpeech(onFinished: () -> Unit = {}) {
        if (mediaSilenceActive) {
            onFinished()
            return
        }
        cancelPendingBeat()
        cancelBeatWatchdog()
        cancelPrefetch()
        kokoroJob?.cancel()
        kokoroClient.cancelActive()
        releaseKokoroPlayer()
        val sid = sessionSeq.incrementAndGet()
        activeSessionId = sid
        activeBeats = emptyList()
        onSpeakFinished = onFinished
        synchronized(streamLock) {
            streamSentenceQueue.clear()
            streamSpeechActive = true
            streamSpeechEnded = false
            streamSessionId = sid
        }
    }

    fun enqueueStreamSentence(sentence: String) {
        val clean = sentence.trim()
        if (clean.isEmpty() || mediaSilenceActive) return
        val canUseKokoro = kokoroConfig.enabled && kokoroConfig.isRemoteReady && !kokoroClient.isCircuitOpen(kokoroConfig)
        if (!ttsReady && !canUseKokoro) {
            initTextToSpeech()
            return
        }
        val shouldStartNow: Boolean
        val sid: Int
        synchronized(streamLock) {
            if (!streamSpeechActive || streamSessionId != activeSessionId) return
            sid = streamSessionId
            if (activeBeats.isEmpty() && !_isSpeaking.value) {
                shouldStartNow = true
            } else {
                streamSentenceQueue.addLast(clean)
                shouldStartNow = false
            }
        }
        if (shouldStartNow) {
            val beats = SpeechProsodyEngine.buildBeats(clean)
            if (beats.isEmpty()) return
            activeBeats = beats
            mainHandler.post {
                if (!mediaSilenceActive && activeSessionId == sid) {
                    speakBeat(sid, beats, 0)
                }
            }
        }
    }

    fun endStreamSpeech() {
        val shouldFinishNow: Boolean
        val sid: Int
        synchronized(streamLock) {
            streamSpeechEnded = true
            sid = streamSessionId
            shouldFinishNow = streamSpeechActive &&
                sid == activeSessionId &&
                activeBeats.isEmpty() &&
                streamSentenceQueue.isEmpty() &&
                !_isSpeaking.value
        }
        if (shouldFinishNow && sid > 0) {
            finishSession(sid)
        }
    }

    fun speakQuickStatus(phrase: String) {
        if (mediaSilenceActive || _isListening.value || _isSpeaking.value) return
        val beats = SpeechProsodyEngine.buildBeats(phrase)
        val canUseKokoro = kokoroConfig.enabled && kokoroConfig.isRemoteReady && !kokoroClient.isCircuitOpen(kokoroConfig)
        if (beats.isEmpty() || (!ttsReady && !canUseKokoro)) return
        cancelPendingBeat()
        cancelBeatWatchdog()
        cancelPrefetch()
        val sessionId = sessionSeq.incrementAndGet()
        activeSessionId = sessionId
        activeBeats = beats
        onSpeakFinished = null
        mainHandler.post {
            if (!mediaSilenceActive && activeSessionId == sessionId) {
                speakBeat(sessionId, beats, 0)
            }
        }
    }

    fun silenceForMediaOrAppLaunch() {
        val hadActiveAudio = _isSpeaking.value || _isListening.value || kokoroPlayer != null ||
            activeBeats.isNotEmpty() || hasAudioFocus || kokoroJob?.isActive == true
        if (mediaSilenceActive && !hadActiveAudio) {
            return
        }
        mediaSilenceActive = true
        _isMediaSilenced.value = true
        pendingSpeech = null
        cancelPendingBeat()
        cancelBeatWatchdog()
        cancelPrefetch()
        kokoroJob?.cancel()
        kokoroJob = null
        kokoroClient.cancelActive()
        activeSessionId = sessionSeq.incrementAndGet()
        activeUtteranceId = ""
        activeBeats = emptyList()
        onSpeakFinished = null
        onTranscript = null
        onSpeechError = null
        mainHandler.post {
            releaseKokoroPlayer()
            runCatching { textToSpeech?.stop() }
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.stopListening() }
            destroyRecognizer()
            abandonAudioFocusIfHeld()
            stopSpeakingEnvelope()
            _isSpeaking.value = false
            _isListening.value = false
            _amplitude.value = 0f
            _activeSpokenSegment.value = ""
        }
    }

    fun clearMediaSilence() {
        mediaSilenceActive = false
        _isMediaSilenced.value = false
    }

    fun stopSpeaking() {
        pendingSpeech = null
        synchronized(streamLock) {
            streamSentenceQueue.clear()
            streamSpeechActive = false
            streamSpeechEnded = false
            streamSessionId = -1
        }
        cancelPendingBeat()
        cancelBeatWatchdog()
        cancelPrefetch()
        kokoroJob?.cancel()
        kokoroJob = null
        kokoroClient.cancelActive()
        activeSessionId = sessionSeq.incrementAndGet()
        activeUtteranceId = ""
        activeBeats = emptyList()
        onSpeakFinished = null
        mainHandler.post {
            releaseKokoroPlayer()
            runCatching { textToSpeech?.stop() }
            abandonAudioFocusIfHeld()
            stopSpeakingEnvelope()
            _isSpeaking.value = false
            _amplitude.value = 0f
            _activeSpokenSegment.value = ""
        }
    }

    @Suppress("DEPRECATION")
    private fun requestAssistantAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(speechAudioAttributes)
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            stopSpeaking()
                        }
                    }
                    .build()
                val res = am.requestAudioFocus(req)
                if (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    activeFocusRequest = req
                    hasAudioFocus = true
                }
            } else {
                val res = am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                hasAudioFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonAudioFocusIfHeld() {
        if (!hasAudioFocus && activeFocusRequest == null) return
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activeFocusRequest?.let { req ->
                    am.abandonAudioFocusRequest(req)
                }
                activeFocusRequest = null
            } else {
                am.abandonAudioFocus(null)
            }
        }
        hasAudioFocus = false
    }

    fun release() {
        pendingSpeech = null
        cancelPendingBeat()
        cancelBeatWatchdog()
        cancelPrefetch()
        kokoroJob?.cancel()
        kokoroClient.cancelActive()
        engineScope.cancel()
        activeSessionId = sessionSeq.incrementAndGet()
        activeBeats = emptyList()
        onSpeakFinished = null
        mainHandler.post {
            releaseKokoroPlayer()
            abandonAudioFocusIfHeld()
            stopSpeakingEnvelope()
            destroyRecognizer()
            runCatching { textToSpeech?.shutdown() }
            textToSpeech = null
        }
    }

    private fun cancelPendingBeat() {
        pendingNextBeat?.let { mainHandler.removeCallbacks(it) }
        pendingNextBeat = null
    }

    private fun destroyRecognizer() {
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    private fun startSpeakingEnvelope() {
        stopSpeakingEnvelope()
        val runnable = object : Runnable {
            override fun run() {
                if (!_isSpeaking.value) return
                envelopePhase += 0.34f
                val wave = (
                    (0.42f +
                        0.32f * abs(sin(envelopePhase)) +
                        0.24f * abs(sin(envelopePhase * 2.15f))
                        ) * currentBeatIntensity
                    ).coerceIn(0.15f, 1f)
                _amplitude.value = wave
                mainHandler.postDelayed(this, 48L)
            }
        }
        envelopeTicker = runnable
        mainHandler.post(runnable)
    }

    private fun stopSpeakingEnvelope() {
        envelopeTicker?.let { mainHandler.removeCallbacks(it) }
        envelopeTicker = null
    }

    private fun stripWakeWord(raw: String): String {
        val cleaned = raw.trim()
        val prefixes = listOf("oye capitán", "oye capitan", "capitán", "capitan", "capitaine")
        val lower = cleaned.lowercase(Locale.ROOT)
        for (prefix in prefixes) {
            if (lower.startsWith(prefix)) {
                return cleaned.substring(prefix.length).trimStart(',', ' ', ':', '.').ifBlank { cleaned }
            }
        }
        return cleaned
    }
}
