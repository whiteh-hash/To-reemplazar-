package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.scraper.WebResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlin.math.max

object CapitainHelpers {
    private val nameRegex = Regex("""(?:me llamo|soy)\s+([A-Za-zÁÉÍÓÚáéíóúÑñ]{2,28})""", RegexOption.IGNORE_CASE)
    private val callMeRegex = Regex("""(?:ll[aá]mame|dime|tr[aá]tame\s+como)\s+([A-Za-zÁÉÍÓÚáéíóúÑñ ]{2,24})""", RegexOption.IGNORE_CASE)
    private val cityRegex = Regex("""(?:vivo\s+en|estoy\s+en|mi\s+ciudad\s+es)\s+([A-Za-zÁÉÍÓÚáéíóúÑñ ,]{2,40})""", RegexOption.IGNORE_CASE)

    fun extractImplicitFacts(input: String): List<Pair<String, String>> {
        val found = mutableListOf<Pair<String, String>>()
        nameRegex.find(input)?.let { m ->
            val v = m.groupValues[1].trim()
            if (v.length >= 2) found.add("nombre" to v)
        }
        callMeRegex.find(input)?.let { m ->
            val v = m.groupValues[1].trim().trimEnd('.', ',', '!')
            if (v.length >= 2) found.add("trato" to v)
        }
        cityRegex.find(input)?.let { m ->
            val v = m.groupValues[1].trim().trimEnd('.', ',', '!')
            if (v.length >= 2) found.add("ciudad" to v)
        }
        return found
    }

    fun extractSourcesFromPayload(json: String): List<WebResult> {
        return runCatching {
            val arr = JSONObject(json).optJSONArray("results") ?: return emptyList()
            val out = mutableListOf<WebResult>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url")
                if (url.startsWith("https://")) {
                    out.add(
                        WebResult(
                            title = obj.optString("title"),
                            url = url,
                            snippet = obj.optString("snippet"),
                            engine = obj.optString("engine"),
                            imageUrl = obj.optString("image_url")
                        )
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    fun parseSourcesJson(raw: String): List<Pair<String, String>> {
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<Pair<String, String>>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(obj.optString("title") to obj.optString("url"))
            }
            list
        }.getOrDefault(emptyList())
    }

    fun encodeImageUriToBase64Jpeg(context: Context, uri: Uri, maxDim: Int = 1024): Result<String> {
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("No se pudo abrir la imagen seleccionada.")
            val original = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: error("Formato de imagen no soportado.")
            val longest = max(original.width, original.height)
            val scaled = if (longest > maxDim) {
                val ratio = maxDim.toFloat() / longest.toFloat()
                val w = (original.width * ratio).toInt().coerceAtLeast(1)
                val h = (original.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(original, w, h, true).also {
                    if (it !== original) original.recycle()
                }
            } else {
                original
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
            scaled.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    }

    fun looksLikeWebSearch(text: String): Boolean {
        val lower = text.lowercase()
        return listOf("busca", "buscar", "investiga", "noticias", "resumen", "wikipedia", "qué pasó", "que paso", "últimas", "ultimas", "precio")
            .any { lower.contains(it) }
    }
}
