package dxcflix.optimizer.com.gaming

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import dxcflix.optimizer.com.core.Booster
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.PermissionManager
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.readStats
import dxcflix.optimizer.com.shell.ShizukuManager
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class FloatingActivationCheck(
    val allowed: Boolean,
    val reason: String
)

/**
 * Dual-path Game Session Detector & Floating Eligibility Coordinator.
 * - Primary detection: Shizuku foreground window query (when connected).
 * - Fallback detection: Android UsageStatsManager (when Usage Access is granted).
 * - Also supports direct launcher session tracking when launching via DXCBOOSTER.
 */
class GameSessionDetector(
    private val context: Context,
    private val shizuku: ShizukuManager,
    private val permissions: PermissionManager,
    private val library: GameLibraryManager,
    private val focus: GamingFocusManager,
    private val log: Logger
) {

    private val _activeSession = MutableStateFlow<ActiveGameSession?>(null)
    val activeSession: StateFlow<ActiveGameSession?> = _activeSession

    fun detectionSourceLabel(): String = when {
        shizuku.state.value == ShizukuState.CONNECTED -> "Shizuku + Usage Access"
        permissions.hasUsageStatsAccess() -> "Usage Access (Fallback)"
        else -> "DXC Launcher Only (Grant Usage Access or Shizuku for auto-detect)"
    }

    /** Detects current foreground package using Shizuku first, falling back to UsageStatsManager. */
    suspend fun detectForegroundPackage(booster: Booster): String? {
        if (shizuku.state.value == ShizukuState.CONNECTED) {
            val viaShizuku = runCatching { booster.foregroundPackage() }.getOrNull()
            if (!viaShizuku.isNullOrBlank()) return viaShizuku
        }
        if (permissions.hasUsageStatsAccess()) {
            return queryForegroundViaUsageStats()
        }
        return null
    }

    private fun queryForegroundViaUsageStats(): String? = runCatching {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val end = System.currentTimeMillis()
        val start = end - 60_000L
        val events = usm.queryEvents(start, end) ?: return null
        val event = UsageEvents.Event()
        var latestPkg: String? = null
        var latestTs = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            @Suppress("DEPRECATION")
            val isResumed = (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q &&
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            if (isResumed && event.timeStamp >= latestTs && !event.packageName.isNullOrBlank()) {
                latestTs = event.timeStamp
                latestPkg = event.packageName
            }
        }
        latestPkg
    }.getOrNull()

    /**
     * Enforces strict game-specific activation rules:
     * 1) Overlay permission MUST be granted.
     * 2) Floating panel MUST be explicitly enabled for this specific game (defaults to OFF).
     * 3) Must correspond to a tracked game package (never shown over general non-game apps).
     */
    fun checkFloatingEligibility(pkg: String): FloatingActivationCheck {
        val game = library.find(pkg)
            ?: return FloatingActivationCheck(false, "Package '$pkg' is not a tracked game in Gaming Library.")
        if (!game.floating.enabled) {
            return FloatingActivationCheck(false, "Floating Panel is OFF for ${game.name} (defaults to OFF).")
        }
        if (!permissions.canDrawOverlays()) {
            return FloatingActivationCheck(false, "Display Over Other Apps permission is not granted.")
        }
        return FloatingActivationCheck(true, "Eligible for ${game.name} (${game.floating.mode.label} mode).")
    }

    fun startTrackedSession(pkg: String): ActiveGameSession {
        val existing = _activeSession.value
        if (existing != null && existing.pkg == pkg) return existing
        if (existing != null) endTrackedSession("Switched to $pkg")

        val game = library.find(pkg)
        val name = game?.name ?: pkg
        val startStats = readStats(context)
        val focusRes = if (game != null) focus.applyForGame(game) else FocusResult(false, "")
        val floatCheck = checkFloatingEligibility(pkg)
        val session = ActiveGameSession(
            pkg = pkg,
            name = name,
            startedAtMs = System.currentTimeMillis(),
            peakTempC = startStats.tempC,
            startTempC = startStats.tempC,
            batteryBeforePercent = startStats.batteryPercent,
            ramFreeBeforeMb = startStats.freeMb,
            networkStatus = startStats.networkStatus,
            avgLatencyMs = null,
            focusApplied = focusRes.applied,
            floatingActive = floatCheck.allowed
        )
        _activeSession.value = session
        log.log(
            Tag.GAME,
            Status.OK,
            "Game session started: $name (bat=${startStats.batteryPercent}%, ram=${startStats.freeMb}MB, net=${startStats.networkStatus}, float=${floatCheck.allowed})"
        )
        return session
    }

    fun updatePeakTemp(tempC: Float) {
        val current = _activeSession.value ?: return
        if (tempC > current.peakTempC) {
            _activeSession.value = current.copy(peakTempC = tempC)
        }
    }

    fun recordSessionLatency(latencyMs: Int) {
        val current = _activeSession.value ?: return
        val nextAvg = current.avgLatencyMs?.let { (it + latencyMs) / 2 } ?: latencyMs
        _activeSession.value = current.copy(avgLatencyMs = nextAvg)
    }

    fun endTrackedSession(reason: String = "Exited game"): GameSessionRecord? {
        val current = _activeSession.value ?: return null
        val endedAt = System.currentTimeMillis()
        _activeSession.value = null
        if (current.focusApplied || focus.active.value) {
            val game = library.find(current.pkg)
            if (game == null || game.focus.restoreAfterSession) {
                focus.restorePreviousSettings(reason)
            }
        }
        val endStats = readStats(context)
        val peak = maxOf(current.peakTempC, endStats.tempC)
        library.recordSession(
            pkg = current.pkg,
            startedAtMs = current.startedAtMs,
            endedAtMs = endedAt,
            peakTempC = peak,
            batteryBeforePercent = current.batteryBeforePercent,
            batteryAfterPercent = endStats.batteryPercent,
            startTempC = current.startTempC,
            thermalStatus = endStats.thermal,
            ramFreeBeforeMb = current.ramFreeBeforeMb,
            ramFreeAfterMb = endStats.freeMb,
            networkStatus = if (current.networkStatus != "Unknown") current.networkStatus else endStats.networkStatus,
            avgLatencyMs = current.avgLatencyMs,
            floatingUsed = current.floatingActive
        )
        val durSec = ((endedAt - current.startedAtMs) / 1000L).coerceAtLeast(1L)
        log.log(
            Tag.GAME,
            Status.OK,
            "Game session ended: ${current.name} (${durSec}s · bat ${current.batteryBeforePercent}%→${endStats.batteryPercent}% · peak ${peak}°C)"
        )
        return library.find(current.pkg)?.sessionHistory?.firstOrNull()
    }
}
