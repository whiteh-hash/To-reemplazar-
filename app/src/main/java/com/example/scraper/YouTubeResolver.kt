package com.example.scraper

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class YouTubeVideoMatch(
    val videoId: String,
    val title: String,
    val watchUrl: String
)

object YouTubeResolver {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val fallbackVideoIdRegex = Regex(""""videoId":"([A-Za-z0-9_-]{11})"""")

    suspend fun resolveTopVideo(query: String): YouTubeVideoMatch? = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext null

        val encoded = Uri.encode(cleanQuery)
        val searchUrl = "https://www.youtube.com/results?search_query=$encoded&hl=es&gl=US&sp=EgIQAQ%253D%253D"
        val request = Request.Builder()
            .url(searchUrl)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            )
            .header("Accept-Language", "es-419,es;q=0.9,en;q=0.7")
            .get()
            .build()

        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val rawBody = response.body ?: return@withContext null
                val html = rawBody.string()
                if (html.isBlank()) return@withContext null

                parseFirstRenderer(html, cleanQuery)?.let { return@withContext it }

                val fallbackId = fallbackVideoIdRegex.find(html)?.groupValues?.getOrNull(1)
                if (fallbackId != null) {
                    return@withContext YouTubeVideoMatch(
                        videoId = fallbackId,
                        title = cleanQuery,
                        watchUrl = "https://m.youtube.com/watch?v=$fallbackId"
                    )
                }
                null
            }
        }.getOrNull()
    }

    private fun parseFirstRenderer(html: String, fallbackTitle: String): YouTubeVideoMatch? {
        var searchFrom = 0
        val marker = "\"videoRenderer\":{\"videoId\":\""
        var attempts = 0
        while (attempts < 12) {
            attempts++
            val start = html.indexOf(marker, searchFrom)
            if (start < 0) return null
            val idStart = start + marker.length
            val idEnd = html.indexOf('"', idStart)
            if (idEnd < 0 || idEnd - idStart !in 8..15) {
                searchFrom = idStart
                continue
            }
            val videoId = html.substring(idStart, idEnd)
            val windowEnd = (start + 2400).coerceAtMost(html.length)
            val slice = html.substring(start, windowEnd)
            val titleMarker = "\"title\":{\"runs\":[{\"text\":\""
            val tIdx = slice.indexOf(titleMarker)
            val title = if (tIdx >= 0) {
                val tStart = tIdx + titleMarker.length
                val tEnd = findJsonStringEnd(slice, tStart)
                if (tEnd > tStart) unescapeJsonText(slice.substring(tStart, tEnd)) else fallbackTitle
            } else {
                fallbackTitle
            }
            return YouTubeVideoMatch(
                videoId = videoId,
                title = title.ifBlank { fallbackTitle }.take(120),
                watchUrl = "https://m.youtube.com/watch?v=$videoId"
            )
        }
        return null
    }

    private fun findJsonStringEnd(s: String, start: Int): Int {
        var i = start
        val limit = (start + 240).coerceAtMost(s.length)
        while (i < limit) {
            val ch = s[i]
            if (ch == '\\') {
                i += 2
                continue
            }
            if (ch == '"') return i
            i++
        }
        return -1
    }

    private fun unescapeJsonText(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    '"' -> { out.append('"'); i += 2 }
                    '\\' -> { out.append('\\'); i += 2 }
                    '/' -> { out.append('/'); i += 2 }
                    'n' -> { out.append(' '); i += 2 }
                    'r' -> { i += 2 }
                    't' -> { out.append(' '); i += 2 }
                    'u' -> {
                        if (i + 5 < raw.length) {
                            val hex = raw.substring(i + 2, i + 6)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                out.append(code.toChar())
                                i += 6
                            } else {
                                out.append(ch)
                                i += 1
                            }
                        } else {
                            out.append(ch)
                            i += 1
                        }
                    }
                    else -> { out.append(next); i += 2 }
                }
            } else {
                out.append(ch)
                i += 1
            }
        }
        return out.toString().trim()
    }
}
