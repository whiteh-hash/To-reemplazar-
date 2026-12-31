package com.example.system

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.view.KeyEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.util.concurrent.TimeUnit

data class PodcastEpisode(
    val title: String,
    val showTitle: String,
    val audioUrl: String,
    val pubDate: String
)

class MediaControlEngine(private val context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var mediaPlayer: MediaPlayer? = null
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun sendMediaKey(keyCode: Int): Result<String> {
        return runCatching {
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "Reproducir o pausar enviado."
                KeyEvent.KEYCODE_MEDIA_NEXT -> "Siguiente pista."
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Pista anterior."
                KeyEvent.KEYCODE_MEDIA_STOP -> "Reproducción detenida."
                else -> "Control multimedia enviado."
            }
        }
    }

    fun playAudioUri(uri: Uri): Result<String> {
        stopLocalAudio()
        return runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, uri)
                setOnPreparedListener { runCatching { it.start() } }
                setOnCompletionListener { stopLocalAudio() }
                setOnErrorListener { _, _, _ ->
                    stopLocalAudio()
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
            "Reproduciendo audio seleccionado, jefe."
        }
    }

    fun stopLocalAudio() {
        val current = mediaPlayer
        mediaPlayer = null
        runCatching { current?.stop() }
        runCatching { current?.reset() }
        runCatching { current?.release() }
    }

    suspend fun fetchPodcastRss(feedUrl: String, limit: Int = 8): Result<List<PodcastEpisode>> = withContext(Dispatchers.IO) {
        val clean = feedUrl.trim()
        if (!clean.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("El feed RSS debe usar HTTPS."))
        }
        val req = Request.Builder().url(clean).header("User-Agent", "CapitainRSS/1.0").get().build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("RSS HTTP ${resp.code}")
                val xml = resp.body?.string().orEmpty()
                val doc = Jsoup.parse(xml, "", org.jsoup.parser.Parser.xmlParser())
                val channelTitle = doc.selectFirst("channel > title")?.text().orEmpty().ifBlank { "Podcast" }
                doc.select("item").mapNotNull { item ->
                    val title = item.selectFirst("title")?.text()?.trim().orEmpty()
                    val audio = item.selectFirst("enclosure")?.attr("url")?.trim().orEmpty()
                    val pubDate = item.selectFirst("pubDate")?.text()?.trim().orEmpty()
                    if (title.isBlank() || !audio.startsWith("https://")) null
                    else PodcastEpisode(title, channelTitle, audio, pubDate)
                }.take(limit)
            }
        }
    }
}
