package dxcflix.optimizer.com.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import dxcflix.optimizer.com.App
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Phase 4 Section B: Android Quick Settings Tile — DXCBOOSTER Quick Boost.
 * Displays actual current Performance/Boost state and respects Shizuku availability & Safe Mode.
 */
class QuickBoostTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val core = (application as? App)?.core ?: return
        if (core.safeBackupShare.safeMode.value.safeModeActive) {
            Toast.makeText(this, "DXCBOOSTER Safe Mode is active.", Toast.LENGTH_SHORT).show()
            refreshTile()
            return
        }
        core.shizuku.refresh()
        if (core.shizuku.state.value != ShizukuState.CONNECTED) {
            Toast.makeText(this, "Connect Shizuku in DXCBOOSTER for Quick Boost.", Toast.LENGTH_SHORT).show()
            refreshTile()
            return
        }
        val booster = core.performanceEngine
        val targetOn = !core.store.config.value.perf
        scope.launch {
            booster.setPerf(targetOn)
            refreshTile()
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val core = (application as? App)?.core ?: return
        val safe = core.safeBackupShare.safeMode.value.safeModeActive
        val shizukuReady = core.shizuku.state.value == ShizukuState.CONNECTED
        val cfg = core.store.config.value

        tile.label = "DXC Quick Boost"
        when {
            safe -> {
                tile.state = Tile.STATE_UNAVAILABLE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "Safe Mode ON"
            }
            !shizukuReady -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "Needs Shizuku"
            }
            cfg.perf -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "${cfg.performanceMode.name} ON"
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "${cfg.performanceMode.name} OFF"
            }
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/**
 * Phase 4 Section B: Android Quick Settings Tile — Gaming Focus ON/OFF.
 * Displays actual Gaming Focus (DND) state and handles missing DND Policy Access cleanly.
 */
class GamingFocusTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val core = (application as? App)?.core ?: return
        core.permissions.refresh()
        if (!core.permissions.hasDndPolicyAccess()) {
            Toast.makeText(this, "Grant Do Not Disturb Policy Access in DXCBOOSTER.", Toast.LENGTH_SHORT).show()
            refreshTile()
            return
        }
        val active = core.gamingFocus.active.value
        if (active) {
            core.gamingFocus.restorePreviousSettings("Quick Settings Tile")
        } else {
            core.gamingFocus.enableDnd(null, "Quick Settings Tile", strictAlarmsOnly = false)
        }
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val core = (application as? App)?.core ?: return
        val hasDnd = core.permissions.hasDndPolicyAccess()
        val active = core.gamingFocus.active.value

        tile.label = "Gaming Focus"
        when {
            !hasDnd -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "Needs DND Access"
            }
            active -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "Focus ON"
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "Focus OFF"
            }
        }
        tile.updateTile()
    }
}
