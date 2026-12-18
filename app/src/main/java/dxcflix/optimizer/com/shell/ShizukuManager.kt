package dxcflix.optimizer.com.shell

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import dxcflix.optimizer.com.BuildConfig
import dxcflix.optimizer.com.IShellService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

enum class ShizukuState(val label: String) {
    CONNECTED("Connected"),
    NEEDS_PERMISSION("Permission Needed"),
    OFFLINE("Service Offline"),
    NOT_INSTALLED("Not Installed")
}

data class ShellResult(val code: Int, val out: String, val err: String) {
    val ok get() = code == 0
    val message get() = err.ifBlank { out }
}

class ShizukuManager(private val context: Context) {

    private val _state = MutableStateFlow(ShizukuState.OFFLINE)
    val state: StateFlow<ShizukuState> = _state

    private val bindLock = Mutex()
    @Volatile private var service: IShellService? = null
    @Volatile private var pending: CompletableDeferred<IShellService>? = null

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(BuildConfig.APPLICATION_ID, ShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || !binder.pingBinder()) return
            val s = IShellService.Stub.asInterface(binder)
            service = s
            pending?.complete(s)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
        }
    }

    init {
        Shizuku.addBinderReceivedListenerSticky { refresh() }
        Shizuku.addBinderDeadListener {
            service = null
            refresh()
        }
        Shizuku.addRequestPermissionResultListener { _, _ -> refresh() }
        refresh()
    }

    fun refresh() {
        _state.value = runCatching {
            when {
                !Shizuku.pingBinder() -> if (installed()) ShizukuState.OFFLINE else ShizukuState.NOT_INSTALLED
                Shizuku.isPreV11() -> ShizukuState.OFFLINE
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuState.CONNECTED
                else -> ShizukuState.NEEDS_PERMISSION
            }
        }.getOrDefault(ShizukuState.OFFLINE)
    }

    private fun installed() = runCatching {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
    }.isSuccess

    fun requestPermission() {
        refresh()
        if (_state.value == ShizukuState.NEEDS_PERMISSION) {
            runCatching { Shizuku.requestPermission(7) }
        }
    }

    private suspend fun bind(): IShellService? = bindLock.withLock {
        service?.takeIf { it.asBinder().pingBinder() }?.let { return@withLock it }
        val deferred = CompletableDeferred<IShellService>()
        pending = deferred
        runCatching { Shizuku.bindUserService(args, connection) }.isSuccess.let { started ->
            if (started) withTimeoutOrNull(10_000) { deferred.await() } else null
        }
    }

    suspend fun exec(script: String, timeoutMs: Long = 30_000): ShellResult = withContext(Dispatchers.IO) {
        refresh()
        if (_state.value != ShizukuState.CONNECTED) {
            return@withContext ShellResult(127, "", "Shizuku: ${_state.value.label}")
        }
        val s = bind() ?: return@withContext ShellResult(127, "", "Shizuku user service did not start")
        try {
            val b = s.exec(script, timeoutMs)
            ShellResult(b.getInt("code", 1), b.getString("out").orEmpty(), b.getString("err").orEmpty())
        } catch (t: Throwable) {
            service = null
            ShellResult(126, "", t.toString())
        }
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    }
}
