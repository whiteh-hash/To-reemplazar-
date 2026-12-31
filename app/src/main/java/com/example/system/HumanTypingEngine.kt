package com.example.system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.example.shizuku.ShizukuGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.random.Random

object HumanTypingEngine {
    suspend fun streamFastHuman(
        fullText: String,
        onProgress: (String) -> Unit
    ) {
        if (fullText.isEmpty()) return
        val sb = StringBuilder(fullText.length)
        var i = 0
        while (i < fullText.length) {
            val chunkSize = when {
                fullText.length > 350 -> Random.nextInt(5, 11)
                fullText.length > 140 -> Random.nextInt(3, 7)
                else -> Random.nextInt(2, 5)
            }
            val end = (i + chunkSize).coerceAtMost(fullText.length)
            sb.append(fullText, i, end)
            onProgress(sb.toString())
            val lastChar = fullText[end - 1]
            val pauseMs = when (lastChar) {
                '.', '!', '?', '\n' -> 26L
                ',', ';', ':' -> 18L
                else -> Random.nextLong(9L, 17L)
            }
            i = end
            delay(pauseMs)
        }
    }

    suspend fun typeTextSmart(
        context: Context,
        shizuku: ShizukuGateway,
        text: String,
        mode: String = "smart"
    ): Result<String> {
        val clean = text.take(1200)
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Texto vacío."))

        val isPureAscii = clean.all { it.code in 32..126 }
        if (mode.equals("human_keys", ignoreCase = true) && isPureAscii && clean.length <= 180) {
            val words = clean.split(" ")
            for ((idx, word) in words.withIndex()) {
                val safeChunk = word.filter { it.code in 32..126 && it !in listOf('`', '$', '"', '\'', '\\', ';', '|', '&') }
                if (safeChunk.isNotEmpty()) {
                    val res = shizuku.execArgv(arrayOf("input", "text", safeChunk))
                    if (res.isFailure) return res
                }
                if (idx < words.lastIndex) {
                    val sp = shizuku.execArgv(arrayOf("input", "keyevent", "62"))
                    if (sp.isFailure) return sp
                    delay(Random.nextLong(22L, 52L))
                }
            }
            return Result.success("Texto escrito como humano rápido (${clean.length} caracteres).")
        }

        val copied = withContext(Dispatchers.Main) {
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("C.A.P.I.T.A.I.N.", clean))
            }
        }
        if (copied.isFailure) {
            return Result.failure(IllegalStateException("No se pudo preparar el portapapeles para pegar."))
        }
        delay(60L)
        return shizuku.execArgv(arrayOf("input", "keyevent", "279")).map {
            "Texto pegado instantáneamente con acentos preservados (${clean.length} caracteres)."
        }
    }
}
