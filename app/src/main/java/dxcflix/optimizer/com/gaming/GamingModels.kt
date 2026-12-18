package dxcflix.optimizer.com.gaming

import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.Tier

enum class FloatingMode(val label: String) {
    MINI("Mini"),
    COMPACT("Compact"),
    FULL("Full"),
    EDGE_HIDDEN("Edge Tab")
}

enum class GameSort(val label: String) {
    PRIORITY("Priority"),
    RECENT("Recent"),
    FAVORITES("Favorites"),
    NAME("A–Z")
}

enum class HudWidgetType(val label: String, val shortLabel: String, val unitHint: String) {
    BATTERY_PERCENT("Battery Level", "BAT", "%"),
    BATTERY_TEMP("Battery Temp", "TEMP", "°C"),
    RAM_INFO("RAM Status", "RAM", "GB free"),
    SESSION_TIMER("Session Timer", "TIME", "mm:ss"),
    NETWORK_STATUS("Network Status", "NET", "Wi-Fi/Data"),
    NETWORK_LATENCY("Measured Latency", "PING", "ms (TCP)"),
    THERMAL_STATUS("Thermal Status", "THERM", "Cool–Crit")
}

data class HudWidgetItem(
    val id: String,
    val type: HudWidgetType,
    val x: Float = 0.05f,
    val y: Float = 0.08f,
    val scale: Float = 1.0f,
    val alpha: Float = 0.88f,
    val visible: Boolean = true
)

data class HudLayout(
    val id: String,
    val name: String,
    val widgets: List<HudWidgetItem>
)

/**
 * Per-game floating overlay configuration.
 * Defaults strictly to OFF (enabled = false). When enabled, defaults to FULL mode as confirmed by user.
 */
data class FloatingGameConfig(
    val enabled: Boolean = false,
    val mode: FloatingMode = FloatingMode.FULL,
    val scale: Float = 1.0f,
    val alpha: Float = 0.90f,
    val positionLocked: Boolean = false,
    val autoClose5s: Boolean = false,
    val lastX: Int = 24,
    val lastY: Int = 180,
    val edgeRight: Boolean = true,
    val edgeY: Int = 260
)

data class GamingFocusConfig(
    val dndEnabled: Boolean = false,
    val suppressNotifications: Boolean = false,
    val restoreAfterSession: Boolean = true
)

data class GameSessionRecord(
    val id: Long,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val durationMs: Long,
    val peakTempC: Float,
    val performanceMode: PerformanceMode,
    val gameName: String = "",
    val pkg: String = "",
    val batteryBeforePercent: Int = -1,
    val batteryAfterPercent: Int = -1,
    val startTempC: Float = 0f,
    val thermalStatus: String = "-",
    val ramFreeBeforeMb: Long = 0L,
    val ramFreeAfterMb: Long = 0L,
    val networkStatus: String = "Unknown",
    val avgLatencyMs: Int? = null,
    val floatingUsed: Boolean = false
)

/** Complete Smart Game Profile combining library metadata, launcher stats, HUD, floating, focus, touch & sensitivity. */
data class SmartGameEntry(
    val pkg: String,
    val name: String,
    val isCustom: Boolean = false,
    val isFavorite: Boolean = false,
    val isPriorityTitle: Boolean = false,
    val installed: Boolean = true,
    val lastPlayedAtMs: Long = 0L,
    val lastSessionDurationMs: Long = 0L,
    val performanceMode: PerformanceMode = PerformanceMode.HIGH,
    val renderScale: Int = 100,
    val fpsCap: Int = 0,
    val targetRefreshHz: Float = 0f,
    val floating: FloatingGameConfig = FloatingGameConfig(),
    val hudLayoutId: String = "layout_ff_clean",
    val focus: GamingFocusConfig = GamingFocusConfig(),
    val touchPreset: Tier = Tier.STANDARD,
    val sensitivityProfileId: String? = null,
    val sensitivityNotes: String = "",
    val sessionHistory: List<GameSessionRecord> = emptyList()
)

data class SensitivityProfile(
    val id: String,
    val name: String,
    val general: Int = 95,
    val redDot: Int = 90,
    val scope2x: Int = 85,
    val scope4x: Int = 78,
    val sniperScope: Int = 55,
    val notes: String = "",
    val linkedGamePkg: String? = null
)

data class PreGameHealthReport(
    val gameName: String,
    val freeRamGb: Float,
    val freeRamPercent: Int,
    val batteryPercent: Int,
    val batteryTempC: Float,
    val thermalStatus: String,
    val networkStatus: String,
    val measuredLatencyMs: Int?,
    val shizukuReady: Boolean,
    val warnings: List<String>
)

data class ActiveGameSession(
    val pkg: String,
    val name: String,
    val startedAtMs: Long,
    val peakTempC: Float = 0f,
    val startTempC: Float = 0f,
    val batteryBeforePercent: Int = -1,
    val ramFreeBeforeMb: Long = 0L,
    val networkStatus: String = "Unknown",
    val avgLatencyMs: Int? = null,
    val focusApplied: Boolean = false,
    val floatingActive: Boolean = false
)
