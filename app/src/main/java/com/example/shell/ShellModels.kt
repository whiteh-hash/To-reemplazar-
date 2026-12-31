package com.example.shell

data class TerminalEntry(
    val id: Long,
    val command: String,
    val output: String,
    val source: String,
    val isError: Boolean,
    val durationMs: Long,
    val timestamp: Long = System.currentTimeMillis()
)

data class PlaybookSummary(
    val id: String,
    val name: String,
    val description: String,
    val stepsCount: Int,
    val filePath: String
)

data class PlaybookStep(
    val kind: String,
    val command: String,
    val argsJson: String = "{}"
)

data class ShellEnvironmentSnapshot(
    val kernelRelease: String,
    val architecture: String,
    val cpuCores: Int,
    val ramAvailableMb: Long,
    val ramTotalMb: Long,
    val diskFreeGb: Double,
    val diskTotalGb: Double,
    val workspacePath: String,
    val workspaceFilesCount: Int,
    val workspaceBytes: Long,
    val shizukuConnected: Boolean,
    val shizukuUid: Int,
    val termuxInstalled: Boolean,
    val termuxVersion: String,
    val ubuntuBridgeScriptReady: Boolean,
    val currentDir: String = "~",
    val ubuntuLayerVersion: String = "24.04 LTS",
    val aliasesCount: Int = 0,
    val mountedStorageReady: Boolean = false,
    val mountedStorageName: String = "",
    val mountedStorageUri: String = ""
)

data class WorkspaceFileItem(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long
)
