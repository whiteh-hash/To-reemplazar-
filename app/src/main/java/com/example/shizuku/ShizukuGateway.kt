package com.example.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

enum class ShizukuBridgeStatus {
    NOT_INSTALLED,
    UNSUPPORTED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    CONNECTED_USERSERVICE,
    CONNECTED_COMPAT_PROCESS,
    REVOKED
}

data class ShizukuSnapshot(
    val status: ShizukuBridgeStatus = ShizukuBridgeStatus.NOT_RUNNING,
    val uid: Int = -1,
    val detail: String = "Sin inicializar"
) {
    val isConnected: Boolean
        get() = status == ShizukuBridgeStatus.CONNECTED_USERSERVICE ||
            status == ShizukuBridgeStatus.CONNECTED_COMPAT_PROCESS

    val transportLabel: String
        get() = when (status) {
            ShizukuBridgeStatus.CONNECTED_USERSERVICE -> "USERSERVICE"
            ShizukuBridgeStatus.CONNECTED_COMPAT_PROCESS -> "NEWPROCESS"
            else -> "STANDARD_API"
        }
}

class ShizukuGateway(private val context: Context) {
    private val _snapshot = MutableStateFlow(ShizukuSnapshot())
    val snapshot: StateFlow<ShizukuSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var userService: ICapitainShellService? = null

    private val serviceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, CapitainShellService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("capitain_shell")
            .debuggable(false)
            .version(1)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val svc = ICapitainShellService.Stub.asInterface(binder)
            userService = svc
            val uid = runCatching { svc.uid }.getOrDefault(-1)
            _snapshot.value = ShizukuSnapshot(
                status = ShizukuBridgeStatus.CONNECTED_USERSERVICE,
                uid = uid,
                detail = "Enlace AIDL activo (UID $uid)"
            )
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            userService = null
            if (_snapshot.value.status == ShizukuBridgeStatus.CONNECTED_USERSERVICE) {
                refreshState()
            }
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        userService = null
        _snapshot.value = ShizukuSnapshot(
            status = ShizukuBridgeStatus.NOT_RUNNING,
            uid = -1,
            detail = "El proceso Shizuku se detuvo"
        )
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                refreshState()
            } else {
                _snapshot.value = ShizukuSnapshot(
                    status = ShizukuBridgeStatus.PERMISSION_REQUIRED,
                    uid = -1,
                    detail = "Permiso Shizuku rechazado por el usuario"
                )
            }
        }
    }

    init {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        }
        refreshState()
    }

    fun isShizukuInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        }.getOrDefault(false)
    }

    fun refreshState(): ShizukuSnapshot {
        val state = evaluateState()
        _snapshot.value = state
        return state
    }

    private fun evaluateState(): ShizukuSnapshot {
        if (!isShizukuInstalled()) {
            return ShizukuSnapshot(
                status = ShizukuBridgeStatus.NOT_INSTALLED,
                detail = "Shizuku no está instalado en el dispositivo"
            )
        }
        val preV11 = runCatching { Shizuku.isPreV11() }.getOrDefault(false)
        if (preV11) {
            return ShizukuSnapshot(
                status = ShizukuBridgeStatus.UNSUPPORTED,
                detail = "Versión de Shizuku no compatible (requiere v11+)"
            )
        }
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) {
            return ShizukuSnapshot(
                status = ShizukuBridgeStatus.NOT_RUNNING,
                detail = "Shizuku instalado pero no iniciado"
            )
        }
        val granted = runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
            .getOrDefault(false)
        if (!granted) {
            return ShizukuSnapshot(
                status = ShizukuBridgeStatus.PERMISSION_REQUIRED,
                detail = "Listo para solicitar autorización en Shizuku"
            )
        }
        val uid = runCatching { Shizuku.getUid() }.getOrDefault(-1)
        if (userService != null) {
            return ShizukuSnapshot(
                status = ShizukuBridgeStatus.CONNECTED_USERSERVICE,
                uid = uid,
                detail = "Enlace AIDL activo (UID $uid)"
            )
        }
        return ShizukuSnapshot(
            status = ShizukuBridgeStatus.CONNECTED_COMPAT_PROCESS,
            uid = uid,
            detail = "Autorizado (UID $uid) — transporte compatible listo"
        )
    }

    fun requestPermission(): Boolean {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) {
            refreshState()
            return false
        }
        return runCatching {
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            true
        }.getOrDefault(false)
    }

    suspend fun ensureBound(): ShizukuSnapshot = withContext(Dispatchers.IO) {
        val current = refreshState()
        if (!current.isConnected) return@withContext current
        if (userService != null) return@withContext current

        val bindAttempt = withTimeoutOrNull(BIND_TIMEOUT_MS) {
            val future = CompletableFuture<Boolean>()
            runCatching {
                Shizuku.bindUserService(serviceArgs, object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        serviceConnection.onServiceConnected(name, binder)
                        future.complete(true)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        serviceConnection.onServiceDisconnected(name)
                    }
                })
                future.get(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            }.getOrDefault(false)
        }

        if (bindAttempt == true && userService != null) {
            _snapshot.value
        } else {
            val uid = runCatching { Shizuku.getUid() }.getOrDefault(-1)
            ShizukuSnapshot(
                status = ShizukuBridgeStatus.CONNECTED_COMPAT_PROCESS,
                uid = uid,
                detail = "UserService no respondió; usando modo compatibilidad"
            ).also { _snapshot.value = it }
        }
    }

    suspend fun execArgv(argv: Array<String>): Result<String> = withContext(Dispatchers.IO) {
        val state = ensureBound()
        if (!state.isConnected) {
            return@withContext Result.failure(IllegalStateException(state.detail))
        }
        userService?.let { svc ->
            return@withContext runCatching {
                val out = svc.execArgv(argv)
                if (out.startsWith("ERROR:")) {
                    throw IllegalStateException(out.removePrefix("ERROR:"))
                }
                out
            }
        }
        execViaNewProcess(argv)
    }

    suspend fun getForegroundPackage(): String = withContext(Dispatchers.IO) {
        userService?.let { svc ->
            return@withContext runCatching { svc.foregroundPackage }.getOrDefault("")
        }
        execArgv(arrayOf("dumpsys", "activity", "activities")).getOrNull()?.let { raw ->
            Regex("""(?:topResumedActivity|mResumedActivity|ResumedActivity)[:=].*?\s([a-zA-Z0-9._]+)/""")
                .find(raw)?.groupValues?.getOrNull(1).orEmpty()
        }.orEmpty()
    }

    private fun execViaNewProcess(argv: Array<String>): Result<String> {
        return runCatching {
            val binder = Shizuku.getBinder() ?: throw IllegalStateException("Binder nulo")
            val shizukuService = IShizukuService.Stub.asInterface(binder)
            val remoteProcess = shizukuService.newProcess(argv, null, null)
                ?: throw IllegalStateException("newProcess devolvió nulo")
            val outBuilder = StringBuilder()
            val errBuilder = StringBuilder()
            val outThread = Thread {
                runCatching {
                    ParcelFileDescriptor.AutoCloseInputStream(remoteProcess.inputStream).use { stream ->
                        BufferedReader(InputStreamReader(stream)).useLines { lines ->
                            lines.take(400).forEach { outBuilder.appendLine(it) }
                        }
                    }
                }
            }
            val errThread = Thread {
                runCatching {
                    ParcelFileDescriptor.AutoCloseInputStream(remoteProcess.errorStream).use { stream ->
                        BufferedReader(InputStreamReader(stream)).useLines { lines ->
                            lines.take(200).forEach { errBuilder.appendLine(it) }
                        }
                    }
                }
            }
            outThread.start()
            errThread.start()
            var exitCode = -1
            var waitError: Throwable? = null
            val waitThread = Thread {
                try {
                    exitCode = remoteProcess.waitFor()
                } catch (t: Throwable) {
                    waitError = t
                }
            }.apply {
                isDaemon = true
                start()
            }
            waitThread.join(8_000L)
            if (waitThread.isAlive) {
                runCatching { remoteProcess.destroy() }
                outThread.join(400L)
                errThread.join(400L)
                throw IllegalStateException("El comando Shizuku excedió 8 segundos")
            }
            waitError?.let { throw it }
            outThread.join(1500L)
            errThread.join(1500L)
            runCatching { remoteProcess.destroy() }
            if (exitCode == 0) {
                outBuilder.toString().trim().ifEmpty { "OK" }
            } else {
                throw IllegalStateException(
                    errBuilder.toString().trim().ifEmpty { "Código de salida $exitCode" }
                )
            }
        }
    }

    fun killAndUnbind() {
        runCatching {
            userService?.let {
                Shizuku.unbindUserService(serviceArgs, serviceConnection, true)
            }
        }
        userService = null
        _snapshot.value = ShizukuSnapshot(
            status = ShizukuBridgeStatus.REVOKED,
            uid = -1,
            detail = "Enlace revocado por el usuario"
        )
    }

    fun release() {
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionListener)
        }
    }

    companion object {
        private const val REQUEST_CODE_SHIZUKU = 2001
        private const val BIND_TIMEOUT_MS = 8000L
    }
}
