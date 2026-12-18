package dxcflix.optimizer.com.gaming

import android.app.NotificationManager
import android.content.Context
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.PermissionManager
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class FocusResult(
    val applied: Boolean,
    val message: String,
    val permissionMissing: Boolean = false
)

/**
 * Gaming Focus Mode Manager.
 * Integrates optional Android Do Not Disturb (NotificationManager.setInterruptionFilter)
 * strictly when the user enables it and grants ACCESS_NOTIFICATION_POLICY.
 * Always snapshots the user's previous filter to disk and restores it when the game session ends.
 */
class GamingFocusManager(
    private val context: Context,
    private val permissions: PermissionManager,
    private val log: Logger
) {

    private val prefs = context.getSharedPreferences("dxc_focus", Context.MODE_PRIVATE)
    private val _active = MutableStateFlow(prefs.getBoolean(KEY_ACTIVE, false))
    val active: StateFlow<Boolean> = _active

    private val _activeGamePkg = MutableStateFlow(prefs.getString(KEY_GAME_PKG, null))
    val activeGamePkg: StateFlow<String?> = _activeGamePkg

    fun applyForGame(game: SmartGameEntry): FocusResult {
        if (!game.focus.dndEnabled && !game.focus.suppressNotifications) {
            return FocusResult(false, "Gaming Focus is OFF for ${game.name}.")
        }
        return enableDnd(
            gamePkg = game.pkg,
            gameName = game.name,
            strictAlarmsOnly = game.focus.suppressNotifications
        )
    }

    fun enableDnd(gamePkg: String?, gameName: String, strictAlarmsOnly: Boolean = false): FocusResult {
        if (!permissions.hasDndPolicyAccess()) {
            log.log(Tag.FOCUS, Status.WARN, "Gaming Focus skipped: Do Not Disturb access not granted.")
            return FocusResult(
                applied = false,
                message = "Do Not Disturb permission is required before Gaming Focus can silence notifications.",
                permissionMissing = true
            )
        }
        val nm = context.getSystemService(NotificationManager::class.java)
            ?: return FocusResult(false, "NotificationManager unavailable on this device.")

        return runCatching {
            // Snapshot exact previous filter BEFORE first change so restore always returns to user's original state.
            if (!prefs.getBoolean(KEY_HAS_SNAPSHOT, false)) {
                prefs.edit()
                    .putInt(KEY_PREV_FILTER, nm.currentInterruptionFilter)
                    .putBoolean(KEY_HAS_SNAPSHOT, true)
                    .commit()
            }
            val targetFilter = if (strictAlarmsOnly) {
                NotificationManager.INTERRUPTION_FILTER_ALARMS
            } else {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            }
            nm.setInterruptionFilter(targetFilter)
            prefs.edit()
                .putBoolean(KEY_ACTIVE, true)
                .putString(KEY_GAME_PKG, gamePkg)
                .apply()
            _active.value = true
            _activeGamePkg.value = gamePkg
            val modeLabel = if (strictAlarmsOnly) "Alarms Only" else "Priority Only"
            log.log(Tag.FOCUS, Status.OK, "Gaming Focus ($modeLabel) enabled for $gameName")
            FocusResult(true, "Gaming Focus ($modeLabel) enabled for $gameName.")
        }.getOrElse { e ->
            log.log(Tag.FOCUS, Status.ERR, "Failed to enable Gaming Focus: ${e.message}")
            FocusResult(false, "Could not change Do Not Disturb: ${e.message ?: "Restricted by OS"}")
        }
    }

    fun restorePreviousSettings(reason: String = "Game session ended"): FocusResult {
        val hadSnapshot = prefs.getBoolean(KEY_HAS_SNAPSHOT, false)
        if (!hadSnapshot && !_active.value) {
            return FocusResult(false, "No active Gaming Focus change to restore.")
        }
        val nm = context.getSystemService(NotificationManager::class.java)
        val prev = prefs.getInt(KEY_PREV_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL)
        val restored = if (nm != null && permissions.hasDndPolicyAccess()) {
            runCatching {
                nm.setInterruptionFilter(prev)
                true
            }.getOrDefault(false)
        } else {
            false
        }
        prefs.edit()
            .putBoolean(KEY_ACTIVE, false)
            .putBoolean(KEY_HAS_SNAPSHOT, false)
            .remove(KEY_GAME_PKG)
            .apply()
        _active.value = false
        _activeGamePkg.value = null
        val msg = if (restored) {
            "Gaming Focus restored previous Do Not Disturb setting ($reason)."
        } else {
            "Gaming Focus cleared ($reason; DND permission unavailable to restore system filter)."
        }
        log.log(Tag.FOCUS, if (restored) Status.OK else Status.WARN, msg)
        return FocusResult(restored, msg)
    }

    companion object {
        private const val KEY_ACTIVE = "focus_active"
        private const val KEY_HAS_SNAPSHOT = "focus_has_snapshot"
        private const val KEY_PREV_FILTER = "focus_prev_filter"
        private const val KEY_GAME_PKG = "focus_game_pkg"
    }
}
