package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var activeFocusRequest: AudioFocusRequest? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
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
                        val latam = Locale.forLanguageTag("es-419")
                        val setRes = runCatching { textToSpeech?.setLanguage(latam) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                        if (setRes == TextToSpeech.LANG_MISSING_DATA || setRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                            runCatching { textToSpeech?.setLanguage(Locale.forLanguageTag("es-MX")) }
                        }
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

    fun applyPreferences(voiceName: String, rate: Float, pitch: Float, preferOfflineStt: Boolean) {
        preferredVoiceName = voiceName.trim()
        speechRate = rate.coerceIn(0.65f, 1.55f)
        speechPitch = pitch.coerceIn(0.75f, 1.32f)
        this.preferOfflineStt = preferOfflineStt
        mainHandler.post { applyPreferredOrBestVoice() }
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

    private fun rankSpanishVoices(voices: Set<Voice>): List<Voice> {
        val spanish = voices.filter { it.locale.language.equals("es", ignoreCase = true) }
        val pool = if (spanish.isNotEmpty()) spanish else voices.toList()
        return pool.sortedWith(
            compareByDescending<Voice> { voice ->
                var score = 0
                if (voice.quality >= Voice.QUALITY_VERY_HIGH) score += 50
                else if (voice.quality >= Voice.QUALITY_HIGH) score += 35
                else if (voice.quality >= Voice.QUALITY_NORMAL) score += 15
                val country = voice.locale.country.uppercase(Locale.ROOT)
                score += when (country) {
                    "MX" -> 28
                    "US" -> 24
                    "419" -> 26
                    "CO", "AR", "CL" -> 18
                    "ES" -> 12
                    else -> 6
                }
                val lower = voice.name.lowercase(Locale.ROOT)
                if (lower.contains("neural") || lower.contains("wavenet") || lower.contains("studio")) score += 30
                if (!voice.isNetworkConnectionRequired) score += 20
                if (voice.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) score -= 200
                score
            }.thenBy { it.name }
        )
    }

    private fun applyPreferredOrBestVoice() {
        val tts = textToSpeech ?: return
        runCatching {
            val voices = tts.voices ?: return@runCatching
            val chosen = if (preferredVoiceName.isNotBlank()) {
                voices.firstOrNull { it.name == preferredVoiceName }
            } else {
                rankSpanishVoices(voices).firstOrNull()
            }
            if (chosen != null) {
                tts.voice = chosen
            }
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
        if (nextIdx < beats.size) {
            val pauseMs = beats.getOrNull(finishedIdx)?.pauseAfterMs ?: 180L
            val task = Runnable {
                if (activeSessionId == session) {
                    speakBeat(session, beats, nextIdx)
                }
            }
            pendingNextBeat = task
            mainHandler.postDelayed(task, pauseMs)
        } else {
            stopSpeakingEnvelope()
            _isSpeaking.value = false
            _amplitude.value = 0f
            _activeSpokenSegment.value = ""
            activeBeats = emptyList()
            val callback = onSpeakFinished
            onSpeakFinished = null
            callback?.let { cb -> mainHandler.post { cb() } }
        }
    }

    private fun speakBeat(sessionId: Int, beats: List<ProsodyBeat>, index: Int) {
        if (mediaSilenceActive || sessionId != activeSessionId || index !in beats.indices) return
        val tts = textToSpeech ?: return
        val beat = beats[index]
        val uttId = "cap_${sessionId}_$index"
        activeBeatIndex = index
        activeUtteranceId = uttId
        currentBeatIntensity = when (beat.emotionTag) {
            "PROUD", "WITTY" -> 1.12f
            "CURIOUS" -> 1.04f
            "CONCERNED" -> 0.92f
            "WARM" -> 0.96f
            else -> 1.0f
        }
        _activeEmotionTag.value = beat.emotionTag
        _activeSpokenSegment.value = beat.displayText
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
        if (beats.isEmpty() || !ttsReady) {
            _activeSpokenSegment.value = ""
            onFinished()
            return
        }
        cancelPendingBeat()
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
        // Status narration must never flush, replace, or compete with active speech, listening, or media/app playback.
        if (mediaSilenceActive || _isListening.value || _isSpeaking.value) return
        val beats = SpeechProsodyEngine.buildBeats(phrase)
        if (beats.isEmpty() || !ttsReady) return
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
        // Hard-cancel TTS, STT, pending beats, callbacks (continuous loop) and release Android audio focus
        // so YouTube / Spotify / any launched in-app window plays audio uninterrupted.
        mediaSilenceActive = true
        _isMediaSilenced.value = true
        cancelPendingBeat()
        activeSessionId = sessionSeq.incrementAndGet()
        activeUtteranceId = ""
        activeBeats = emptyList()
        onSpeakFinished = null
        onTranscript = null
        onSpeechError = null
        mainHandler.post {
            runCatching { textToSpeech?.stop() }
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.stopListening() }
            destroyRecognizer()
            abandonAudioFocus()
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
        activeSessionId = sessionSeq.incrementAndGet()
        activeUtteranceId = ""
        activeBeats = emptyList()
        onSpeakFinished = null
        mainHandler.post {
            runCatching { textToSpeech?.stop() }
            abandonAudioFocus()
            stopSpeakingEnvelope()
            _isSpeaking.value = false
            _amplitude.value = 0f
            _activeSpokenSegment.value = ""
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activeFocusRequest?.let { req ->
                    am.abandonAudioFocusRequest(req)
                }
                val releaseReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                am.abandonAudioFocusRequest(releaseReq)
                activeFocusRequest = null
            } else {
                am.abandonAudioFocus(null)
            }
        }
    }

    fun release() {
        cancelPendingBeat()
        activeSessionId = sessionSeq.incrementAndGet()
        activeBeats = emptyList()
        onSpeakFinished = null
        mainHandler.post {
            abandonAudioFocus()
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
