package dxcflix.optimizer.com.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import dxcflix.optimizer.com.shell.ShizukuManager
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class PermissionItem(
    val id: String,
    val title: String,
    val granted: Boolean,
    val detail: String,
    val actionLabel: String? = null
)

data class PermissionSnapshot(
    val shizukuState: ShizukuState = ShizukuState.OFFLINE,
    val notificationsGranted: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = false,
    val items: List<PermissionItem> = emptyList()
)

/** Centralized manager for Shizuku, notification, battery guard, and zero-permission SAF status. */
class PermissionManager(
    private val context: Context,
    private val shizuku: ShizukuManager,
    private val log: Logger
) {

    private val _snapshot = MutableStateFlow(computeSnapshot())
    val snapshot: StateFlow<PermissionSnapshot> = _snapshot

    fun refresh(): PermissionSnapshot = computeSnapshot().also { _snapshot.value = it }

    private fun computeSnapshot(): PermissionSnapshot {
        val diag = shizuku.refresh()
        val notifGranted = if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val batteryOptIgnored = runCatching {
            context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        }.getOrDefault(false)

        val items = listOf(
            PermissionItem(
                id = "shizuku",
                title = "Shizuku Shell Permission (UID 2000)",
                granted = diag.state == ShizukuState.CONNECTED,
                detail = diag.guidance,
                actionLabel = when (diag.state) {
                    ShizukuState.CONNECTED -> null
                    ShizukuState.NEEDS_PERMISSION -> "Grant"
                    ShizukuState.OFFLINE -> "Open Shizuku"
                    ShizukuState.NOT_INSTALLED -> "Get Shizuku"
                }
            ),
            PermissionItem(
                id = "notifications",
                title = "Notifications (Game Guard)",
                granted = notifGranted,
                detail = if (notifGranted) "Allowed for Auto Game Session and thermal guard alerts."
                else "Recommended on Android 13+ so Game Guard status and 43°C thermal alerts stay visible.",
                actionLabel = if (notifGranted) null else "Request"
            ),
            PermissionItem(
                id = "battery_opt",
                title = "Background Guard Reliability",
                granted = batteryOptIgnored,
                detail = if (batteryOptIgnored) "Unrestricted background execution enabled."
                else "Optional: exempt DXCBOOSTER from battery optimization if Auto Game Session stops in background.",
                actionLabel = if (batteryOptIgnored) null else "Settings"
            ),
            PermissionItem(
                id = "saf_picker",
                title = "File & Module Import (Android SAF)",
                granted = true,
                detail = "Uses zero-permission Android Document Picker for .sh scripts and module .zip files."
            )
        )

        return PermissionSnapshot(
            shizukuState = diag.state,
            notificationsGranted = notifGranted,
            ignoringBatteryOptimizations = batteryOptIgnored,
            items = items
        )
    }

    fun openAppSettings(from: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { from.startActivity(intent) }
            .onFailure { log.log(Tag.PERM, Status.WARN, "Could not open app settings: ${it.message}") }
    }

    fun openShizukuOrDownload(from: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
        val intent = launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
        runCatching { from.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { log.log(Tag.PERM, Status.WARN, "Could not open Shizuku app or download page") }
    }
}
