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
import java.util.UUID

enum class ShizukuState(val label: String) {
    CONNECTED("Connected"),
    NEEDS_PERMISSION("Permission Needed"),
    OFFLINE("Service Offline"),
    NOT_INSTALLED("Not Installed")
}

data class ShizukuDiagnostics(
    val state: ShizukuState,
    val installed: Boolean,
    val binderAlive: Boolean,
    val permissionGranted: Boolean,
    val serverUid: Int?,
    val serverVersion: Int?,
    val userServiceBound: Boolean,
    val privilegeSummary: String,
    val guidance: String
) {
    val isRoot: Boolean get() = serverUid == 0
    val isShellUid: Boolean get() = serverUid == 2000
}

data class ShellResult(
    val code: Int,
    val out: String,
    val err: String,
    val cancelled: Boolean = false,
    val durationMs: Long = 0L,
    val unsupportedReason: String? = null
) {
    val ok get() = code == 0 && !cancelled
    val message get() = err.ifBlank { out }
}

class ShizukuManager(private val context: Context) {

    private val _state = MutableStateFlow(ShizukuState.OFFLINE)
    val state: StateFlow<ShizukuState> = _state

    private val _diagnostics = MutableStateFlow(computeDiagnostics())
    val diagnostics: StateFlow<ShizukuDiagnostics> = _diagnostics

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
            refresh()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            refresh()
        }
    }

    init {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky { refresh() }
            Shizuku.addBinderDeadListener {
                service = null
                refresh()
            }
            Shizuku.addRequestPermissionResultListener { _, _ -> refresh() }
        }
        refresh()
    }

    fun refresh(): ShizukuDiagnostics {
        val diag = computeDiagnostics()
        _state.value = diag.state
        _diagnostics.value = diag
        return diag
    }

    private fun computeDiagnostics(): ShizukuDiagnostics {
        val isInstalled = installed()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val preV11 = if (binderAlive) runCatching { Shizuku.isPreV11() }.getOrDefault(true) else false
        val granted = if (binderAlive && !preV11) {
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        } else {
            false
        }
        val uid = if (binderAlive && !preV11) runCatching { Shizuku.getUid() }.getOrNull() else null
        val version = if (binderAlive && !preV11) runCatching { Shizuku.getVersion() }.getOrNull() else null
        val bound = service?.asBinder()?.pingBinder() == true

        val state = when {
            !binderAlive -> if (isInstalled) ShizukuState.OFFLINE else ShizukuState.NOT_INSTALLED
            preV11 -> ShizukuState.OFFLINE
            granted -> ShizukuState.CONNECTED
            else -> ShizukuState.NEEDS_PERMISSION
        }

        val privilegeSummary = when {
            state != ShizukuState.CONNECTED -> "No privileged shell session"
            uid == 0 -> "Root UID 0 (Shizuku started via root)"
            uid == 2000 -> "Android Shell UID 2000 (ADB privileges — not root)"
            uid != null -> "Shizuku UID $uid (non-root shell)"
            else -> "Android Shell UID 2000 (non-root)"
        }

        val guidance = when (state) {
            ShizukuState.NOT_INSTALLED ->
                "Install Shizuku first, enable Developer Options & Wireless Debugging, then start the Shizuku service."
            ShizukuState.OFFLINE ->
                if (preV11) "Update Shizuku to v11+ to enable UserService execution."
                else "Open Shizuku and start it via Wireless Debugging (required again after every reboot)."
            ShizukuState.NEEDS_PERMISSION ->
                "Shizuku is running. Tap the status pill to grant DXCBOOSTER permission."
            ShizukuState.CONNECTED ->
                "Ready via Shizuku UserService. Shell UID 2000 supports Android settings/cmd/am/pm operations; kernel/root-only commands remain restricted."
        }

        return ShizukuDiagnostics(
            state = state,
            installed = isInstalled,
            binderAlive = binderAlive,
            permissionGranted = granted,
            serverUid = uid,
            serverVersion = version,
            userServiceBound = bound,
            privilegeSummary = privilegeSummary,
            guidance = guidance
        )
    }

    private fun installed() = runCatching {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
    }.isSuccess

    fun requestPermission(): Boolean {
        val diag = refresh()
        if (diag.state == ShizukuState.NEEDS_PERMISSION) {
            return runCatching {
                Shizuku.requestPermission(REQUEST_CODE)
                true
            }.getOrDefault(false)
        }
        return diag.state == ShizukuState.CONNECTED
    }

    fun disconnectUserService() {
        runCatching { Shizuku.unbindUserService(args, connection, true) }
        service = null
        refresh()
    }

    private suspend fun bind(): IShellService? = bindLock.withLock {
        service?.takeIf { it.asBinder().pingBinder() }?.let { return@withLock it }
        val deferred = CompletableDeferred<IShellService>()
        pending = deferred
        val started = runCatching { Shizuku.bindUserService(args, connection); true }.getOrDefault(false)
        if (started) withTimeoutOrNull(10_000) { deferred.await() } else null
    }

    suspend fun exec(script: String, timeoutMs: Long = 30_000): ShellResult =
        execCancellable(UUID.randomUUID().toString(), script, timeoutMs)

    suspend fun execCancellable(
        opId: String,
        script: String,
        timeoutMs: Long = 60_000
    ): ShellResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val diag = refresh()
        if (diag.state != ShizukuState.CONNECTED) {
            return@withContext ShellResult(
                code = 127,
                out = "",
                err = "Shizuku unavailable (${diag.state.label}). ${diag.guidance}",
                durationMs = System.currentTimeMillis() - startMs,
                unsupportedReason = diag.guidance
            )
        }
        val s = bind() ?: return@withContext ShellResult(
            code = 127,
            out = "",
            err = "Shizuku UserService failed to bind. Re-open Shizuku and verify the service is active.",
            durationMs = System.currentTimeMillis() - startMs,
            unsupportedReason = "Shizuku UserService could not bind"
        )
        try {
            val b = s.execWithId(opId, script, timeoutMs)
            val code = b.getInt("code", 1)
            val out = b.getString("out").orEmpty()
            val err = b.getString("err").orEmpty()
            val cancelled = b.getBoolean("cancelled", false)
            val duration = System.currentTimeMillis() - startMs
            val reason = detectUnsupportedReason(script, code, out, err, diag.isRoot)
            ShellResult(code, out, err, cancelled, duration, reason)
        } catch (t: Throwable) {
            service = null
            refresh()
            ShellResult(
                code = 126,
                out = "",
                err = t.message ?: t.toString(),
                durationMs = System.currentTimeMillis() - startMs,
                unsupportedReason = "Shizuku connection interrupted"
            )
        }
    }

    suspend fun cancel(opId: String): Boolean = withContext(Dispatchers.IO) {
        val s = service?.takeIf { it.asBinder().pingBinder() } ?: return@withContext false
        runCatching { s.cancel(opId) }.getOrDefault(false)
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 7

        private val ROOT_ONLY_COMMANDS = Regex(
            "(^|[\\s;&|])(su|magisk|ksud|mount|umount|insmod|rmmod|setenforce|iptables|ip6tables)([\\s;&|]|$)|" +
                "/sys/devices/system/cpu/.*/scaling_governor|/sys/class/kgsl/|/sys/class/thermal/"
        )

        /** Explains honestly why a command failed or is unsupported under Shizuku UID 2000. */
        fun detectUnsupportedReason(
            script: String,
            exitCode: Int,
            out: String,
            err: String,
            isRoot: Boolean = false
        ): String? {
            val combined = "$out\n$err"
            if (!isRoot && ROOT_ONLY_COMMANDS.containsMatchIn(script) &&
                (exitCode != 0 || combined.contains("Permission denied", true) || combined.contains("not found", true))
            ) {
                return "Requires root (UID 0). Shizuku normally runs as Android shell (UID 2000), which cannot access root binaries, kernel sysfs governors, or system mounts."
            }
            return when {
                combined.contains("Permission denial", true) || combined.contains("SecurityException", true) ->
                    "Denied by Android/SELinux policy for shell UID 2000 on this ROM."
                combined.contains("WRITE_SECURE_SETTINGS", true) || combined.contains("WRITE_SETTINGS", true) ->
                    "ROM blocked settings write. On Xiaomi/MIUI/HyperOS or Oppo/Realme, enable 'USB debugging (Security settings)' in Developer Options."
                combined.contains("must add flag to the allowlist", true) ->
                    "Blocked by Android allowlist on this OS version for shell UID 2000."
                combined.contains("Unknown command", true) || combined.contains("Can't find service", true) ||
                    combined.contains("such command doesn't exist", true) ->
                    "Command or system service is not available on this Android version or OEM ROM."
                combined.contains("Permission denied", true) && !isRoot ->
                    "Access denied under shell UID 2000 (likely root-only path or SELinux restriction)."
                else -> null
            }
        }
    }
}
