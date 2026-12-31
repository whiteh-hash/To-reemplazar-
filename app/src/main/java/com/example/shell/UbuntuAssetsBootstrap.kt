package com.example.shell

import android.content.Context
import java.io.File

object UbuntuAssetsBootstrap {
    fun ensureExtracted(context: Context, rootDir: File, scriptsDir: File) {
        val ubuntuDir = File(rootDir, ".ubuntu").apply { mkdirs() }
        copyAssetIfMissing(context, "ubuntu/os-release", File(ubuntuDir, "os-release"))
        copyAssetIfMissing(context, "ubuntu/motd", File(ubuntuDir, "motd"))
        copyAssetIfMissing(context, "ubuntu/manifest.json", File(ubuntuDir, "manifest.json"))
        copyAssetIfMissing(context, "ubuntu/bootstrap_ubuntu.sh", File(scriptsDir, "setup_ubuntu_termux.sh"))
        copyAssetIfMissing(context, "ubuntu/examples/hello_pipeline.sh", File(scriptsDir, "hello_pipeline.sh"))
    }

    private fun copyAssetIfMissing(context: Context, assetPath: String, destFile: File) {
        if (destFile.exists()) return
        runCatching {
            destFile.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                destFile.writeBytes(input.readBytes())
            }
        }
    }

    fun readUbuntuPrettyName(rootDir: File): String {
        val osRelease = File(rootDir, ".ubuntu/os-release")
        if (!osRelease.exists()) return "Ubuntu 24.04 LTS (compiled)"
        return runCatching {
            osRelease.readLines()
                .firstOrNull { it.startsWith("VERSION_ID=") }
                ?.substringAfter("=")
                ?.trim('"')
                ?.let { "$it LTS" }
                ?: "24.04 LTS"
        }.getOrDefault("24.04 LTS")
    }
}
