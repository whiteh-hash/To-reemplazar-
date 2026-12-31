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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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

    private var ttsReady = false
    private var envelopeTicker: Runnable? = null
    private var pendingNextBeat: Runnable? = null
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

    private val _activeVoiceBackend = MutableStateFlow("KOKORO-82M")
    val activeVoiceBackend: StateFlow<String> = _activeVoiceBackend.asStateFlow()

    private val _kokoroStatus = MutableStateFlow("Configura clave o servidor HTTPS para activar Kokoro-82M.")
    val kokoroStatus: StateFlow<String> = _kokoroStatus.asStateFlow()

    private val _spanishVoiceMissing = MutableStateFlow(false)
    val spanishVoiceMissing: StateFlow<Boolean> = _spanishVoiceMissing.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private var onTranscript: ((String) -> Unit)? = null
    private var onSpeechError: ((String) -> Unit)? = null
    private var onSpeakFinished: (() -> Unit)? = null

    init {
        mainHandler.post {
            runCatching {
                textToSpeech = TextToSpeech(context.applicationContext) { status ->
                    ttsReady = status == TextToSpeech.SUCCESS
                    if (ttsReady) {
                        ensureSpanishLocaleOnEngine()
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
                                handleBeatFinished(utteranceId)
                            }
                        })
                    }
                }
            }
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
        _activeVoiceBackend.value = when {
            kokoro.enabled && kokoro.isRemoteReady -> "KOKORO-82M"
            kokoro.enabled -> "KOKORO → LOCAL"
            else -> "LOCAL"
        }
        if (kokoro.enabled && kokoro.isRemoteReady) {
            _kokoroStatus.value = "Kokoro listo · voz ${KokoroVoiceCatalog.find(kokoro.voiceId).label} (${kokoro.voiceId})"
        } else if (kokoro.enabled) {
            _kokoroStatus.value = "Respaldo local activo. Añade tu API Key o endpoint Kokoro HTTPS en Ajustes."
        } else {
            _kokoroStatus.value = "Motor local Android activo."
        }
        mainHandler.post { applyPreferredOrBestVoice() }
    }

    fun testKokoroVoice(config: KokoroConfig, onResult: (String) -> Unit = {}) {
        clearMediaSilence()
        val profile = KokoroVoiceCatalog.find(config.voiceId)
        _kokoroStatus.value = "Sintetizando prueba con Kokoro (${profile.label})..."
        kokoroJob?.cancel()
        kokoroClient.cancelActive()
        kokoroJob = engineScope.launch {
            val sample = "Hola, jefe. Soy Capitán usando el motor neuronal Kokoro."
            when (val res = kokoroClient.synthesize(sample, config, speechRate)) {
                is KokoroSynthesisResult.Success -> {
                    _activeVoiceBackend.value = "KOKORO-82M"
                    val msg = "Kokoro ${profile.id} conectado · ${res.latencyMs} ms"
                    _kokoroStatus.value = msg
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
                    _activeVoiceBackend.value = if (config.enabled) "KOKORO → LOCAL" else "LOCAL"
                    _kokoroStatus.value = res.message
                    onResult(res.message)
                }
            }
        }
    }

    fun setMoodOffsets(rateOffset: Float, pitchOffset: Float) {
        moodRateOffset = rateOffset.coerceIn(-0.16f, 0.16f)
        moodPitchOffset = pitchOffset.coerceIn(-0.10f, 0.10f)
    }

    fun refreshVoices() {
        val voices = runCatching { textToSpeech?.voices }.getOrNull() ?: return
        val ranked = rankSpanishVoices(voices)
        _availableVoices.value = ranked.take(18).map { v ->
            val offline = !v.isNetworkConnectionRequired
            val tag = if (v.quality >= Voice.QUALITY_VERY_HIGH) "HD" else if (offline) "Offline" else "Red"
            VoiceOption(
                name = v.name,
                label = "${v.locale.displayLanguage} (${v.locale.country.ifBlank { v.locale.language }}) · $tag",
                localeTag = v.locale.toLanguageTag(),
                isOffline = offline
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
            Locale.forLanguageTag("es-ES"),
            Locale.forLanguageTag("es")
        )
        for (loc in candidates) {
            val res = runCatching { tts.setLanguage(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (res == TextToSpeech.LANG_AVAILABLE ||
                res == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
                res == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
            ) {
                return true
            }
        }
        return false
    }

    private fun rankSpanishVoices(voices: Set<Voice>): List<Voice> {
        val spanish = voices.filter { isSpanishLocale(it.locale) }
        if (spanish.isEmpty()) return emptyList()
        val installedSpanish = spanish.filter { isVoiceInstalled(it) }
        val pool = if (installedSpanish.isNotEmpty()) installedSpanish else spanish
        return pool.sortedWith(
            compareByDescending<Voice> { voice ->
                var score = 0
                if (isVoiceInstalled(voice)) score += 300
                if (voice.quality >= Voice.QUALITY_VERY_HIGH) score += 50
                else if (voice.quality >= Voice.QUALITY_HIGH) score += 35
                else if (voice.quality >= Voice.QUALITY_NORMAL) score += 15
                val country = voice.locale.country.uppercase(Locale.ROOT)
                score += when (country) {
                    "MX" -> 28
                    "419" -> 26
                    "US" -> 24
                    "CO", "AR", "CL" -> 18
                    "ES" -> 16
                    else -> 8
                }
                val lower = voice.name.lowercase(Locale.ROOT)
                if (lower.contains("neural") || lower.contains("wavenet") || lower.contains("studio")) score += 30
                if (!voice.isNetworkConnectionRequired) score += 20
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
            val chosen = if (preferredVoiceName.isNotBlank()) {
                voices.firstOrNull {
                    it.name == preferredVoiceName && isVoiceInstalled(it) && isSpanishLocale(it.locale)
                } ?: rankedSpanish.firstOrNull { isVoiceInstalled(it) }
            } else {
                rankedSpanish.firstOrNull { isVoiceInstalled(it) }
            }
            if (chosen != null) {
                tts.setLanguage(chosen.locale)
                tts.voice = chosen
                spanishConfigured = true
            } else {
                spanishConfigured = ensureSpanishLocaleOnEngine()
            }
        }.onFailure {
            spanishConfigured = ensureSpanishLocaleOnEngine()
        }
        _spanishVoiceMissing.value = !spanishConfigured
        if (!spanishConfigured && !(kokoroConfig.enabled && kokoroConfig.isRemoteReady)) {
            _kokoroStatus.value = "No hay voz española instalada en Android. Instala 'Español' en Síntesis de voz o configura Kokoro."
        }
        runCatching { tts.setSpeechRate((speechRate + moodRateOffset).coerceIn(0.68f, 1.58f)) }
        runCatching { tts.setPitch((speechPitch + moodPitchOffset).coerceIn(0.75f, 1.32f)) }
    }

    private fun handleBeatFinished(utteranceId: String?) {
        val id = utteranceId ?: return
        val session = activeSessionId
        if (!id.startsWith("cap_${session}_") || id != activeUtteranceId) return
        val beats = activeBeats
        val finishedIdx = activeBeatIndex
        val nextIdx = finishedIdx + 1
        if (nextIdx < beats.size && !mediaSilenceActive) {
            val pauseMs = beats.getOrNull(finishedIdx)?.pauseAfterMs ?: 180L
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
        if (config.enabled && config.isRemoteReady) {
            val rate = ((speechRate + moodRateOffset) * beat.rateMultiplier).coerceIn(0.68f, 1.50f)
            kokoroJob?.cancel()
            kokoroJob = engineScope.launch {
                val res = kokoroClient.synthesize(beat.spokenText, config, rate)
                if (mediaSilenceActive || sessionId != activeSessionId) {
                    if (res is KokoroSynthesisResult.Success) runCatching { res.audioFile.delete() }
                    return@launch
                }
                when (res) {
                    is KokoroSynthesisResult.Success -> {
                        _activeVoiceBackend.value = "KOKORO-82M"
                        _kokoroStatus.value = "Kokoro ${res.voiceId} · ${res.latencyMs} ms"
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
                        _activeVoiceBackend.value = "KOKORO → LOCAL"
                        _kokoroStatus.value = "${res.message} (usando respaldo local)"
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
            finishSession(sessionId)
            return
        }
        val currentVoiceIsSpanish = runCatching { isSpanishLocale(tts.voice?.locale) }.getOrDefault(false)
        if (!currentVoiceIsSpanish) {
            applyPreferredOrBestVoice()
        }
        val verifiedSpanish = runCatching {
            isSpanishLocale(tts.voice?.locale) || isSpanishLocale(tts.language)
        }.getOrDefault(false)
        if (_spanishVoiceMissing.value || !verifiedSpanish) {
            _kokoroStatus.value = "Voz española no instalada en este dispositivo. Instala el paquete 'Español' en Síntesis de voz o configura Kokoro."
            finishSession(sessionId)
            return
        }
        val uttId = "cap_${sessionId}_$index"
        activeUtteranceId = uttId
        val rate = ((speechRate + moodRateOffset) * beat.rateMultiplier).coerceIn(0.68f, 1.55f)
        val pitch = ((speechPitch + moodPitchOffset) * beat.pitchMultiplier).coerceIn(0.75f, 1.32f)
        runCatching { tts.setSpeechRate(rate) }
        runCatching { tts.setPitch(pitch) }
        val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, if (beat.emotionTag == "WARM") 0.96f else 1.0f)
        }
        val queued = runCatching { tts.speak(beat.spokenText, mode, params, uttId) }.getOrDefault(TextToSpeech.ERROR)
        if (queued == TextToSpeech.ERROR) {
            handleBeatFinished(uttId)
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
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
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
            return
        }
        val beats = SpeechProsodyEngine.buildBeats(text)
        val canUseKokoro = kokoroConfig.enabled && kokoroConfig.isRemoteReady
        if (beats.isEmpty() || (!ttsReady && !canUseKokoro)) {
            _activeSpokenSegment.value = ""
            onFinished()
            return
        }
        cancelPendingBeat()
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

    fun speakQuickStatus(phrase: String) {
        if (mediaSilenceActive || _isListening.value || _isSpeaking.value) return
        val beats = SpeechProsodyEngine.buildBeats(phrase)
        val canUseKokoro = kokoroConfig.enabled && kokoroConfig.isRemoteReady
        if (beats.isEmpty() || (!ttsReady && !canUseKokoro)) return
        cancelPendingBeat()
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
        // Idempotent! Never spam abandonAudioFocus() or textToSpeech.stop() while a WebView video is already playing.
        val hadActiveAudio = _isSpeaking.value || _isListening.value || kokoroPlayer != null ||
            activeBeats.isNotEmpty() || hasAudioFocus || kokoroJob?.isActive == true
        if (mediaSilenceActive && !hadActiveAudio) {
            return
        }
        mediaSilenceActive = true
        _isMediaSilenced.value = true
        cancelPendingBeat()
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
        cancelPendingBeat()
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
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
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
        cancelPendingBeat()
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
