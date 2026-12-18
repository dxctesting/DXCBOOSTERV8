package dxcflix.optimizer.com.core

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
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
    val overlayGranted: Boolean = false,
    val usageStatsGranted: Boolean = false,
    val dndPolicyGranted: Boolean = false,
    val writeSettingsGranted: Boolean = false,
    val items: List<PermissionItem> = emptyList()
)

/** Centralized manager for Phase 1 & Phase 2 permissions with safe, crash-proof checks and Settings launchers. */
class PermissionManager(
    private val context: Context,
    private val shizuku: ShizukuManager,
    private val log: Logger
) {

    private val _snapshot = MutableStateFlow(computeSnapshot())
    val snapshot: StateFlow<PermissionSnapshot> = _snapshot

    fun refresh(): PermissionSnapshot = computeSnapshot().also { _snapshot.value = it }

    fun canDrawOverlays(): Boolean = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

    fun hasUsageStatsAccess(): Boolean = runCatching {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun hasDndPolicyAccess(): Boolean = runCatching {
        context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted ?: false
    }.getOrDefault(false)

    fun canWriteSystemSettings(): Boolean = runCatching { Settings.System.canWrite(context) }.getOrDefault(false)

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
        val overlay = canDrawOverlays()
        val usage = hasUsageStatsAccess()
        val dnd = hasDndPolicyAccess()
        val writeSys = canWriteSystemSettings()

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
                id = "overlay",
                title = "Display Over Other Apps (Floating Panel)",
                granted = overlay,
                detail = if (overlay) "Allowed for game-specific Universal Floating Panel and HUD widgets."
                else "Required ONLY if you enable the Universal Floating Panel for a game. Never shown over non-game apps.",
                actionLabel = if (overlay) null else "Grant"
            ),
            PermissionItem(
                id = "usage_stats",
                title = "Usage Access (Game Session Fallback)",
                granted = usage,
                detail = if (usage) "Enabled for automatic game launch/exit detection even when Shizuku is offline."
                else "Optional fallback: detects game start & exit automatically when Shizuku is disconnected.",
                actionLabel = if (usage) null else "Grant"
            ),
            PermissionItem(
                id = "dnd_policy",
                title = "Do Not Disturb Access (Gaming Focus)",
                granted = dnd,
                detail = if (dnd) "Allowed to toggle DND during supported game sessions and auto-restore on exit."
                else "Optional: enables Gaming Focus DND mode during games. Previous DND state is always restored after play.",
                actionLabel = if (dnd) null else "Grant"
            ),
            PermissionItem(
                id = "write_settings",
                title = "Modify System Settings (Brightness / Rotation)",
                granted = writeSys,
                detail = if (writeSys) "Allowed for floating panel brightness slider and rotation lock toggle."
                else "Optional: required by Android for the floating brightness slider and rotation lock control.",
                actionLabel = if (writeSys) null else "Grant"
            ),
            PermissionItem(
                id = "notifications",
                title = "Notifications (Game Guard & Floating Service)",
                granted = notifGranted,
                detail = if (notifGranted) "Allowed for Auto Game Session, thermal alerts, and active overlay status."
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
                title = "File, Module & Sensitivity Import (Android SAF)",
                granted = true,
                detail = "Uses zero-permission Android Document Picker for .sh scripts, module .zip files, and sensitivity JSON."
            )
        )

        return PermissionSnapshot(
            shizukuState = diag.state,
            notificationsGranted = notifGranted,
            ignoringBatteryOptimizations = batteryOptIgnored,
            overlayGranted = overlay,
            usageStatsGranted = usage,
            dndPolicyGranted = dnd,
            writeSettingsGranted = writeSys,
            items = items
        )
    }

    fun openOverlaySettings(from: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { from.startActivity(intent) }
            .onFailure { openAppSettings(from) }
    }

    fun openUsageAccessSettings(from: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { from.startActivity(intent) }
            .onFailure { openAppSettings(from) }
    }

    fun openDndPolicySettings(from: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { from.startActivity(intent) }
            .onFailure { openAppSettings(from) }
    }

    fun openWriteSettings(from: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { from.startActivity(intent) }
            .onFailure { openAppSettings(from) }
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
