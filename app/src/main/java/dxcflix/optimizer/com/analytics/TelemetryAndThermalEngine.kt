package dxcflix.optimizer.com.analytics

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import dxcflix.optimizer.com.R
import dxcflix.optimizer.com.core.BatterySnapshot
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.PermissionManager
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.readAccessibleThermalZoneC
import dxcflix.optimizer.com.core.readBatterySnapshot
import dxcflix.optimizer.com.core.readStats
import dxcflix.optimizer.com.gaming.GameSessionDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Combined Live Performance Timeline, Battery Intelligence, and Safe Thermal Control Engine.
 * - Reads ONLY real Android metrics (ActivityManager, BatteryManager, PowerManager, readable sysfs zones).
 * - NEVER disables thermal safeguards, NEVER bypasses thermal throttling, NEVER spoofs readings.
 * - Automatically enables app-side Cooling Mode (reducing polling frequency and visual effects) when overheating.
 */
class TelemetryAndThermalEngine(
    private val context: Context,
    private val permissions: PermissionManager,
    private val sessionDetector: GameSessionDetector,
    private val log: Logger
) {
    private val prefs = context.getSharedPreferences("dxc_telemetry_thermal_v1", Context.MODE_PRIVATE)

    private val _timeline = MutableStateFlow<List<TimelineSample>>(emptyList())
    val timeline: StateFlow<List<TimelineSample>> = _timeline

    private val _battery = MutableStateFlow(readBatterySnapshot(context))
    val battery: StateFlow<BatterySnapshot> = _battery

    private val _alertConfig = MutableStateFlow(loadAlertConfig())
    val alertConfig: StateFlow<BatteryThermalAlertConfig> = _alertConfig

    private val _thermalState = MutableStateFlow(ThermalControlState())
    val thermalState: StateFlow<ThermalControlState> = _thermalState

    private val _thermalHistory = MutableStateFlow(loadThermalHistory())
    val thermalHistory: StateFlow<List<ThermalHistoryPoint>> = _thermalHistory

    private val _lowBatteryBanner = MutableStateFlow<String?>(null)
    val lowBatteryBanner: StateFlow<String?> = _lowBatteryBanner

    private var lastAlertNotifMs = 0L

    /** Adaptive polling interval: slows down automatically in App Cooling Mode to save CPU & battery. */
    fun recommendedPollIntervalMs(): Long =
        if (_thermalState.value.appCoolingModeActive) 6_000L else 2_000L

    /** Captures a real telemetry sample, updates battery & thermal states, and triggers safe cooling mode if hot. */
    fun captureSample(): TimelineSample {
        val now = System.currentTimeMillis()
        val stats = readStats(context)
        val bat = readBatterySnapshot(context)
        _battery.value = bat

        val active = sessionDetector.activeSession.value
        if (active != null && stats.tempC > 0f) {
            sessionDetector.updatePeakTemp(stats.tempC)
        }
        val sessionSec = if (active != null) ((now - active.startedAtMs) / 1000L).coerceAtLeast(0L) else 0L

        val sample = TimelineSample(
            timestampMs = now,
            ramUsedPercent = stats.usedPercent,
            ramFreeGb = stats.freeGb,
            ramTotalGb = stats.totalGb,
            batteryPercent = stats.batteryPercent,
            batteryTempC = stats.tempC,
            thermalStatus = stats.thermal,
            thermalCode = stats.thermalStatusCode,
            cpuGhz = stats.cpuGhz,
            cores = stats.cores,
            networkStatus = stats.networkStatus,
            refreshRateHz = stats.refreshRateHz,
            sessionDurationSec = sessionSec
        )
        _timeline.value = (_timeline.value + sample).takeLast(MAX_TIMELINE_POINTS)

        // Read CPU/GPU thermal zones ONLY if exposed read-only by the kernel (null when restricted)
        val cpuTemp = readAccessibleThermalZoneC("cpu")
        val gpuTemp = readAccessibleThermalZoneC("gpu")

        evaluateBatteryAndThermal(
            now = now,
            bat = bat,
            thermalStatus = stats.thermal,
            thermalCode = stats.thermalStatusCode,
            cpuTempC = cpuTemp,
            gpuTempC = gpuTemp
        )

        return sample
    }

    /** Evaluates real thermal & battery readings against user alert thresholds. Public for deterministic unit tests. */
    fun evaluateBatteryAndThermal(
        now: Long = System.currentTimeMillis(),
        bat: BatterySnapshot,
        thermalStatus: String,
        thermalCode: Int,
        cpuTempC: Float? = null,
        gpuTempC: Float? = null
    ): ThermalControlState {
        val cfg = _alertConfig.value
        val isHot = (bat.tempC > 0f && bat.tempC >= cfg.thermalAlertTempC) || thermalCode >= 2
        val coolingActive = cfg.autoCoolingModeEnabled && isHot

        val recs = buildSafeRecommendations(bat, thermalCode, coolingActive)
        val alertBanner = when {
            !cfg.monitoringEnabled -> null
            bat.tempC >= cfg.thermalAlertTempC -> String.format(
                Locale.US,
                "Thermal Alert: Battery at %.1f°C (limit %.1f°C).%s",
                bat.tempC,
                cfg.thermalAlertTempC,
                if (coolingActive) " App Cooling Mode reduced polling & effects." else ""
            )
            thermalCode >= 3 -> "Android Thermal Status is $thermalStatus. Pause heavy gaming to protect hardware."
            thermalCode == 2 -> "Device is Warm ($thermalStatus). Lowering render scale or brightness helps stability."
            else -> null
        }

        val state = ThermalControlState(
            batteryTempC = bat.tempC,
            cpuTempC = cpuTempC,
            gpuTempC = gpuTempC,
            thermalStatus = thermalStatus,
            thermalCode = thermalCode,
            isOverheating = isHot,
            appCoolingModeActive = coolingActive,
            activeAlertBanner = alertBanner,
            recommendations = recs
        )
        val wasCooling = _thermalState.value.appCoolingModeActive
        _thermalState.value = state
        if (coolingActive && !wasCooling) {
            log.log(Tag.THERM, Status.WARN, "App Cooling Mode activated at ${bat.tempC}°C ($thermalStatus)")
        }

        // Low battery warning evaluation
        val lowBat = cfg.monitoringEnabled &&
            bat.percent in 1..cfg.lowBatteryAlertPercent &&
            bat.chargingStatus != "Charging" &&
            bat.chargingStatus != "Full"
        val lowBanner = if (lowBat) {
            "Low Battery (${bat.percent}% ≤ ${cfg.lowBatteryAlertPercent}% alert). Save progress or plug in safely."
        } else null
        _lowBatteryBanner.value = lowBanner

        // Record thermal history point (throttled to avoid duplicate rapid entries unless forced)
        val lastPoint = _thermalHistory.value.lastOrNull()
        if (bat.tempC > 0f && (lastPoint == null || now - lastPoint.timestampMs >= 20_000L || kotlin.math.abs(bat.tempC - lastPoint.batteryTempC) >= 0.4f)) {
            val next = (_thermalHistory.value + ThermalHistoryPoint(
                timestampMs = now,
                batteryTempC = bat.tempC,
                cpuTempC = cpuTempC,
                gpuTempC = gpuTempC,
                thermalStatus = thermalStatus,
                thermalCode = thermalCode
            )).takeLast(MAX_THERMAL_HISTORY)
            _thermalHistory.value = next
            persistThermalHistory(next)
        }

        // Optional Android notification (strictly throttled to once per 3 minutes and only if permitted)
        if (cfg.notificationsEnabled && (alertBanner != null || lowBanner != null) && now - lastAlertNotifMs >= 180_000L) {
            val title = if (alertBanner != null) "DXCBOOSTER Thermal Alert" else "DXCBOOSTER Low Battery"
            val body = alertBanner ?: lowBanner.orEmpty()
            postAlertNotification(title, body)
            lastAlertNotifMs = now
        }

        return state
    }

    fun updateAlertConfig(transform: (BatteryThermalAlertConfig) -> BatteryThermalAlertConfig) {
        val next = transform(_alertConfig.value).let {
            it.copy(
                lowBatteryAlertPercent = it.lowBatteryAlertPercent.coerceIn(5, 45),
                thermalAlertTempC = it.thermalAlertTempC.coerceIn(36f, 46f)
            )
        }
        _alertConfig.value = next
        prefs.edit()
            .putBoolean("mon_enabled", next.monitoringEnabled)
            .putInt("low_bat_pct", next.lowBatteryAlertPercent)
            .putFloat("therm_alert_c", next.thermalAlertTempC)
            .putBoolean("auto_cool", next.autoCoolingModeEnabled)
            .putBoolean("notif_enabled", next.notificationsEnabled)
            .apply()
        log.log(Tag.THERM, Status.OK, "Updated alerts: thermal≥${next.thermalAlertTempC}°C, lowBat≤${next.lowBatteryAlertPercent}%")
    }

    fun clearTimeline() {
        _timeline.value = emptyList()
    }

    fun clearThermalHistory() {
        _thermalHistory.value = emptyList()
        prefs.edit().remove("thermal_history_json").apply()
        log.log(Tag.THERM, Status.OK, "Cleared thermal history")
    }

    private fun buildSafeRecommendations(bat: BatterySnapshot, thermalCode: Int, coolingActive: Boolean): List<String> = buildList {
        if (coolingActive) {
            add("App Cooling Mode active: DXCBOOSTER automatically slowed polling cadence to 6s to reduce its own overhead.")
        }
        if (bat.chargingStatus == "Charging" && (bat.tempC >= 38f || thermalCode >= 2)) {
            add("Avoid playing heavy games while charging — charging heat stacks with SoC heat.")
        }
        if (bat.tempC >= 40f || thermalCode >= 2) {
            add("Lower screen brightness by 15–25% and remove thick phone cases for passive airflow.")
            add("Switch game graphics or render scale down a tier to stabilize frame pacing without overheating.")
        }
        if (bat.percent in 1..20) {
            add("Battery is below 20%. Consider Balanced mode to prevent sudden shutdowns.")
        }
        if (isEmpty()) {
            add("Thermal conditions are within normal operating range. Android's built-in thermal safeguards remain fully active.")
        }
    }

    private fun postAlertNotification(title: String, body: String) {
        if (!permissions.snapshot.value.notificationsGranted) return
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(ALERT_CHANNEL, "Battery & Thermal Alerts", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val notif = NotificationCompat.Builder(context, ALERT_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .build()
            nm.notify(ALERT_NOTIF_ID, notif)
        }
    }

    private fun loadAlertConfig(): BatteryThermalAlertConfig = BatteryThermalAlertConfig(
        monitoringEnabled = prefs.getBoolean("mon_enabled", true),
        lowBatteryAlertPercent = prefs.getInt("low_bat_pct", 20).coerceIn(5, 45),
        thermalAlertTempC = prefs.getFloat("therm_alert_c", 41.0f).coerceIn(36f, 46f),
        autoCoolingModeEnabled = prefs.getBoolean("auto_cool", true),
        notificationsEnabled = prefs.getBoolean("notif_enabled", true)
    )

    private fun loadThermalHistory(): List<ThermalHistoryPoint> = runCatching {
        val arr = JSONArray(prefs.getString("thermal_history_json", "[]").orEmpty())
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    ThermalHistoryPoint(
                        timestampMs = o.optLong("ts", 0L),
                        batteryTempC = o.optDouble("bat", 0.0).toFloat(),
                        cpuTempC = if (o.has("cpu")) o.optDouble("cpu").toFloat() else null,
                        gpuTempC = if (o.has("gpu")) o.optDouble("gpu").toFloat() else null,
                        thermalStatus = o.optString("status", "-"),
                        thermalCode = o.optInt("code", -1)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistThermalHistory(list: List<ThermalHistoryPoint>) {
        val arr = JSONArray()
        list.forEach { p ->
            val o = JSONObject()
                .put("ts", p.timestampMs)
                .put("bat", p.batteryTempC.toDouble())
                .put("status", p.thermalStatus)
                .put("code", p.thermalCode)
            if (p.cpuTempC != null) o.put("cpu", p.cpuTempC.toDouble())
            if (p.gpuTempC != null) o.put("gpu", p.gpuTempC.toDouble())
            arr.put(o)
        }
        prefs.edit().putString("thermal_history_json", arr.toString()).apply()
    }

    companion object {
        const val MAX_TIMELINE_POINTS = 90
        const val MAX_THERMAL_HISTORY = 60
        private const val ALERT_CHANNEL = "dxc_alerts"
        private const val ALERT_NOTIF_ID = 309
    }
}
