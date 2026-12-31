package com.example.shizuku

import android.os.Process
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

class CapitainShellService : ICapitainShellService.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun execArgv(argv: Array<String>): String {
        if (argv.isEmpty()) return "ERROR:argv_empty"
        return runCatching {
            val process = ProcessBuilder(*argv).redirectErrorStream(false).start()
            val outBuilder = StringBuilder()
            val errBuilder = StringBuilder()
            val outThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(process.inputStream)).useLines { lines ->
                        lines.take(400).forEach { outBuilder.appendLine(it) }
                    }
                }
            }
            val errThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(process.errorStream)).useLines { lines ->
                        lines.take(200).forEach { errBuilder.appendLine(it) }
                    }
                }
            }
            outThread.start()
            errThread.start()
            val finished = process.waitFor(8, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                outThread.join(400L)
                errThread.join(400L)
                return@runCatching "ERROR:timeout:Comando excedió 8 segundos"
            }
            val code = process.exitValue()
            outThread.join(1500L)
            errThread.join(1500L)
            if (code == 0) {
                outBuilder.toString().trim().ifEmpty { "OK" }
            } else {
                "ERROR:$code:${errBuilder.toString().trim().ifEmpty { outBuilder.toString().trim() }}"
            }
        }.getOrElse { error ->
            "ERROR:${error.message ?: "exec_failed"}"
        }
    }

    override fun getUid(): Int = Process.myUid()

    override fun getForegroundPackage(): String {
        val raw = execArgv(arrayOf("dumpsys", "activity", "activities"))
        val regex = Regex("""(?:topResumedActivity|mResumedActivity|ResumedActivity)[:=].*?\s([a-zA-Z0-9._]+)/""")
        return regex.find(raw)?.groupValues?.getOrNull(1).orEmpty()
    }
}
