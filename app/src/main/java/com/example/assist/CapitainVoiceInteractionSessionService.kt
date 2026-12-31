package com.example.assist

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.brain.EventSeverity
import com.example.brain.EventSubsystem
import com.example.brain.OpenJarvisEventBus
import com.example.system.CapitainTileService
import java.util.Locale

class CapitainVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = CapitainVoiceInteractionSession(this)
}

private class CapitainVoiceInteractionSession(
    private val ctx: Context
) : VoiceInteractionSession(ctx) {

    private var speechRecognizer: SpeechRecognizer? = null
    private var statusText: TextView? = null
    private var transcriptText: TextView? = null
    private var listenBtn: Button? = null
    private var isListening = false

    override fun onCreateContentView(): View {
        val root = FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#66020509"))
            setOnClickListener { hide() }
        }

        val sheetBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.parseColor("#F2090F18"))
            setStroke(dp(1), Color.parseColor("#8038BDF8"))
            cornerRadii = floatArrayOf(dpF(24), dpF(24), dpF(24), dpF(24), 0f, 0f, 0f, 0f)
        }

        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = sheetBg
            setPadding(dp(20), dp(18), dp(20), dp(26))
            isClickable = true
        }

        val handle = View(ctx).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(Color.parseColor("#6694A3B8"))
                cornerRadius = dpF(4)
            }
        }
        sheet.addView(
            handle,
            LinearLayout.LayoutParams(dp(42), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            }
        )

        val headerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(ctx).apply {
            text = "C.A.P.I.T.A.I.N."
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        headerRow.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val closeBtn = Button(ctx).apply {
            text = "Cerrar"
            isAllCaps = false
            setTextColor(Color.parseColor("#CBD5E1"))
            setBackgroundColor(Color.TRANSPARENT)
            minimumHeight = dp(48)
            minimumWidth = dp(48)
            setOnClickListener { hide() }
        }
        headerRow.addView(closeBtn)
        sheet.addView(headerRow)

        val status = TextView(ctx).apply {
            text = "Te escucho..."
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(0, dp(6), 0, dp(4))
        }
        statusText = status
        sheet.addView(status)

        val transcript = TextView(ctx).apply {
            text = "Habla para ejecutar acciones, buscar, crear scripts o abrir God's Eye 16:9."
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, dp(16))
        }
        transcriptText = transcript
        sheet.addView(transcript)

        val actionRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val micBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.parseColor("#2A38BDF8"))
            setStroke(dp(1), Color.parseColor("#CC38BDF8"))
            cornerRadius = dpF(14)
        }
        val micBtn = Button(ctx).apply {
            text = "Escuchar"
            isAllCaps = false
            setTextColor(Color.parseColor("#E0F2FE"))
            background = micBg
            minimumHeight = dp(48)
            setOnClickListener {
                if (isListening) stopListening() else startQuickListening()
            }
        }
        listenBtn = micBtn
        actionRow.addView(
            micBtn,
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(8) }
        )

        val openBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.parseColor("#1E293B"))
            setStroke(dp(1), Color.parseColor("#6694A3B8"))
            cornerRadius = dpF(14)
        }
        val openFullBtn = Button(ctx).apply {
            text = "Abrir Capitán"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = openBg
            minimumHeight = dp(48)
            setOnClickListener { launchMainActivity(prompt = null, startVoice = true) }
        }
        actionRow.addView(openFullBtn, LinearLayout.LayoutParams(0, dp(48), 1f))
        sheet.addView(actionRow)

        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        root.addView(sheet, params)
        return root
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        OpenJarvisEventBus.emit(
            subsystem = EventSubsystem.HOME_ASSIST,
            title = "Invocado con botón Home",
            detail = "Overlay de asistente activo",
            severity = EventSeverity.NOMINAL
        )
        startQuickListening()
    }

    override fun onHide() {
        stopListening()
        super.onHide()
    }

    override fun onDestroy() {
        stopListening()
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        super.onDestroy()
    }

    private fun startQuickListening() {
        val micGranted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!micGranted) {
            statusText?.text = "Permiso de micrófono necesario"
            transcriptText?.text = "Toca 'Abrir Capitán' para habilitar el micrófono."
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            launchMainActivity(prompt = null, startVoice = true)
            return
        }

        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                        statusText?.text = "Escuchando..."
                        listenBtn?.text = "Detener"
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        isListening = false
                        statusText?.text = "Procesando..."
                        listenBtn?.text = "Escuchar"
                    }

                    override fun onError(error: Int) {
                        isListening = false
                        listenBtn?.text = "Escuchar"
                        statusText?.text = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "No entendí la frase, intenta de nuevo"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Sin voz detectada · toca Escuchar"
                            SpeechRecognizer.ERROR_AUDIO -> "Error de micrófono"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta permiso de micrófono"
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sin conexión para voz"
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Reconocedor ocupado, reintenta"
                            SpeechRecognizer.ERROR_CLIENT -> "Escucha cancelada"
                            else -> "Error de voz ($error)"
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        isListening = false
                        listenBtn?.text = "Escuchar"
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (text.isNotBlank()) {
                            transcriptText?.text = text
                            statusText?.text = "Enviando a C.A.P.I.T.A.I.N..."
                            launchMainActivity(prompt = text, startVoice = false)
                        } else {
                            statusText?.text = "No alcancé a escuchar"
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (text.isNotBlank()) {
                            transcriptText?.text = text
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-419")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { speechRecognizer?.startListening(intent) }
    }

    private fun stopListening() {
        isListening = false
        listenBtn?.text = "Escuchar"
        runCatching { speechRecognizer?.stopListening() }
    }

    private fun launchMainActivity(prompt: String?, startVoice: Boolean) {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(CapitainVoiceInteractionService.EXTRA_FROM_HOME_ASSIST, true)
            if (!prompt.isNullOrBlank()) {
                putExtra(CapitainVoiceInteractionService.EXTRA_ASSIST_PROMPT, prompt)
            } else if (startVoice) {
                putExtra(CapitainTileService.EXTRA_START_VOICE, true)
            }
        }
        runCatching { ctx.startActivity(intent) }
        hide()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        ctx.resources.displayMetrics
    ).toInt()

    private fun dpF(value: Int): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        ctx.resources.displayMetrics
    )
}
