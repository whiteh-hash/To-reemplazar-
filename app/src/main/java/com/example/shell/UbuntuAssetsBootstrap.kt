package com.example.shell

import android.content.Context
import java.io.File

object UbuntuAssetsBootstrap {
    private const val PREFS_NAME = "ubuntu_assets_meta"
    private const val KEY_MANIFEST_SIG = "manifest_sig"

    fun ensureExtracted(context: Context, rootDir: File, scriptsDir: File) {
        val ubuntuDir = File(rootDir, ".ubuntu").apply { mkdirs() }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val bundledManifest = runCatching {
            context.assets.open("ubuntu/manifest.json").bufferedReader().use { it.readText() }
        }.getOrDefault("")
        val bundledSig = bundledManifest.hashCode().toString()
        val storedSig = prefs.getString(KEY_MANIFEST_SIG, null)
        val forceRefresh = bundledManifest.isNotEmpty() && storedSig != bundledSig

        copyAsset(context, "ubuntu/os-release", File(ubuntuDir, "os-release"), forceRefresh)
        copyAsset(context, "ubuntu/motd", File(ubuntuDir, "motd"), forceRefresh)
        copyAsset(context, "ubuntu/manifest.json", File(ubuntuDir, "manifest.json"), forceRefresh)
        copyAsset(context, "ubuntu/bootstrap_ubuntu.sh", File(scriptsDir, "setup_ubuntu_termux.sh"), forceRefresh)
        copyAsset(context, "ubuntu/examples/hello_pipeline.sh", File(scriptsDir, "hello_pipeline.sh"), forceRefresh)

        if (forceRefresh) {
            prefs.edit().putString(KEY_MANIFEST_SIG, bundledSig).apply()
        }
    }

    private fun copyAsset(context: Context, assetPath: String, destFile: File, forceOverwrite: Boolean) {
        if (destFile.exists() && !forceOverwrite) return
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
