package dxcflix.optimizer.com.analytics

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.view.Display
import android.view.InputDevice
import dxcflix.optimizer.com.core.DeviceCapabilityEngine
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.PermissionManager
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.readBatterySnapshot
import dxcflix.optimizer.com.core.readStats
import dxcflix.optimizer.com.shell.ShizukuManager
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Combined Device Diagnostic Lab, Sensor Lab, Controller Support Center,
 * and One-Tap Device Health Scan Engine.
 * - Strictly real Android checks (InputManager, SensorManager, DisplayManager, StatFs, PowerManager, Permissions).
 * - Never invents numerical health scores; reports honest qualitative status + real detected issues & unsupported features.
 */
class DiagnosticsSensorsControllerEngine(
    private val context: Context,
    private val capabilities: DeviceCapabilityEngine,
    private val permissions: PermissionManager,
    private val shizuku: ShizukuManager,
    private val telemetry: TelemetryAndThermalEngine,
    private val networkLab: NetworkStabilityEngine,
    private val ramStorage: RamStorageBenchmarkEngine,
    private val log: Logger
) {
    private val prefs = context.getSharedPreferences("dxc_health_scan_v1", Context.MODE_PRIVATE)

    private val _scanHistory = MutableStateFlow(loadScanHistory())
    val scanHistory: StateFlow<List<HealthScanReport>> = _scanHistory

    private val _controllers = MutableStateFlow<List<ControllerDevice>>(emptyList())
    val controllers: StateFlow<List<ControllerDevice>> = _controllers

    // -------------------------------------------------------------------------
    // J. DEVICE DIAGNOSTIC LAB
    // -------------------------------------------------------------------------
    fun runFullDiagnostics(): List<DiagnosticCheckItem> {
        val stats = readStats(context)
        val bat = readBatterySnapshot(context)
        val storage = ramStorage.readStorageOverview()
        val net = networkLab.refreshSnapshot()
        val sensors = enumerateSensors()
        val caps = capabilities.capabilities.value

        val dm = context.getSystemService(DisplayManager::class.java)
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        val modes = display?.supportedModes?.map { it.refreshRate.toInt() }?.distinct()?.sorted().orEmpty()
        val displayVal = if (modes.isNotEmpty()) {
            "${display?.refreshRate?.toInt() ?: 0} Hz (modes: ${modes.joinToString("/")} Hz)"
        } else if (stats.refreshRateHz > 0f) {
            "${stats.refreshRateHz.toInt()} Hz"
        } else "Unavailable"

        val primarySensorsOk = sensors.count { it.isPrimary && it.available }
        val primarySensorsTotal = sensors.count { it.isPrimary }

        return listOf(
            DiagnosticCheckItem(
                "Device",
                "Hardware & OS",
                "${Build.MANUFACTURER} ${Build.MODEL}",
                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${stats.cores} CPU cores · ${caps.socModel}",
                CheckSeverity.PASS
            ),
            DiagnosticCheckItem(
                "Shizuku",
                "ADB Shell Bridge",
                shizuku.state.value.label,
                if (shizuku.state.value == ShizukuState.CONNECTED) "UID 2000 shell access active." else "Optional: connect Shizuku for shell performance profiles & aSHELL.",
                if (shizuku.state.value == ShizukuState.CONNECTED) CheckSeverity.PASS else CheckSeverity.WARN
            ),
            DiagnosticCheckItem(
                "Permissions",
                "Overlay & Usage Access",
                "Overlay=${if (permissions.canDrawOverlays()) "Granted" else "Off"} · Usage=${if (permissions.hasUsageStatsAccess()) "Granted" else "Off"}",
                "Notifications=${if (permissions.snapshot.value.notificationsGranted) "Granted" else "Off"} · DND=${if (permissions.hasDndPolicyAccess()) "Granted" else "Off"}",
                if (permissions.canDrawOverlays() && permissions.hasUsageStatsAccess()) CheckSeverity.PASS else CheckSeverity.WARN
            ),
            DiagnosticCheckItem(
                "Display",
                "Refresh Rate Support",
                displayVal,
                if (modes.size > 1) "Multi-refresh display detected." else "Single or reported refresh mode.",
                if (stats.refreshRateHz > 0f) CheckSeverity.PASS else CheckSeverity.UNAVAILABLE
            ),
            DiagnosticCheckItem(
                "Sensors",
                "Core Gaming Sensors",
                "$primarySensorsOk/$primarySensorsTotal primary · ${sensors.count { it.available }} total",
                sensors.filter { it.isPrimary }.joinToString(" · ") { "${it.name}: ${if (it.available) "OK" else "Missing"}" },
                if (primarySensorsOk == primarySensorsTotal) CheckSeverity.PASS else CheckSeverity.WARN
            ),
            DiagnosticCheckItem(
                "Memory",
                "RAM Availability",
                String.format(Locale.US, "%.1f / %.1f GB free (%d%%)", stats.freeGb, stats.totalGb, stats.freePercent),
                if (stats.lowMemory) "Android reports lowMemory pressure." else "Normal system memory pressure.",
                if (stats.lowMemory || stats.freePercent < 15) CheckSeverity.WARN else CheckSeverity.PASS
            ),
            DiagnosticCheckItem(
                "Battery",
                "Power & Voltage",
                "${if (bat.percent >= 0) "${bat.percent}%" else "N/A"} · ${bat.chargingStatus}",
                "Temp: ${bat.tempC}°C · Voltage: ${if (bat.voltageMv > 0) "${bat.voltageMv} mV" else "N/A"} · Health: ${bat.healthLabel}",
                if (bat.percent in 0..15 || bat.tempC >= 41f) CheckSeverity.WARN else CheckSeverity.PASS
            ),
            DiagnosticCheckItem(
                "Storage",
                "Internal Capacity",
                String.format(Locale.US, "%.1f GB free / %.1f GB (%d%% used)", storage.availableGb, storage.totalGb, storage.usedPercent),
                if (storage.usedPercent >= 90) "Storage is critically full; gaming updates and shader caches need headroom." else "Healthy internal storage headroom.",
                if (storage.usedPercent >= 90) CheckSeverity.WARN else CheckSeverity.PASS
            ),
            DiagnosticCheckItem(
                "Thermal",
                "Android Thermal API",
                "${stats.thermal} (${bat.tempC}°C)",
                if (Build.VERSION.SDK_INT >= 29) "PowerManager thermal API supported (API 29+)." else "Android Thermal API requires Android 10+ (API 29).",
                when {
                    Build.VERSION.SDK_INT < 29 -> CheckSeverity.UNAVAILABLE
                    stats.thermalStatusCode >= 2 || bat.tempC >= 41f -> CheckSeverity.WARN
                    else -> CheckSeverity.PASS
                }
            ),
            DiagnosticCheckItem(
                "Network",
                "Connectivity",
                net.transportType,
                net.detailNote,
                if (net.connected) CheckSeverity.PASS else CheckSeverity.WARN
            )
        )
    }

    // -------------------------------------------------------------------------
    // K. SENSOR LAB
    // -------------------------------------------------------------------------
    fun enumerateSensors(): List<SensorItem> {
        val sm = context.getSystemService(SensorManager::class.java)
        val primaryDefs = listOf(
            Sensor.TYPE_ACCELEROMETER to "Accelerometer",
            Sensor.TYPE_GYROSCOPE to "Gyroscope",
            Sensor.TYPE_PROXIMITY to "Proximity",
            Sensor.TYPE_LIGHT to "Ambient Light"
        )
        val result = mutableListOf<SensorItem>()
        val coveredTypes = mutableSetOf<Int>()

        primaryDefs.forEach { (type, label) ->
            coveredTypes += type
            val sensor = sm?.getDefaultSensor(type)
            result += if (sensor != null) {
                SensorItem(
                    type = type,
                    name = label,
                    vendor = sensor.vendor ?: "Unknown",
                    available = true,
                    maxRange = sensor.maximumRange,
                    powerMa = sensor.power,
                    isPrimary = true
                )
            } else {
                SensorItem(
                    type = type,
                    name = label,
                    vendor = "Not present on this hardware",
                    available = false,
                    isPrimary = true
                )
            }
        }

        // Additional real sensors available on this device
        val extras = runCatching { sm?.getSensorList(Sensor.TYPE_ALL).orEmpty() }.getOrDefault(emptyList())
        extras.distinctBy { it.type }
            .filter { it.type !in coveredTypes }
            .take(24)
            .forEach { s ->
                result += SensorItem(
                    type = s.type,
                    name = s.name ?: "Sensor #${s.type}",
                    vendor = s.vendor ?: "Unknown",
                    available = true,
                    maxRange = s.maximumRange,
                    powerMa = s.power,
                    isPrimary = false
                )
            }
        return result
    }

    // -------------------------------------------------------------------------
    // L. CONTROLLER SUPPORT CENTER (Real InputManager Detection)
    // -------------------------------------------------------------------------
    fun refreshControllers(): List<ControllerDevice> {
        val im = context.getSystemService(InputManager::class.java)
        val ids = runCatching { im?.inputDeviceIds ?: InputDevice.getDeviceIds() }.getOrDefault(IntArray(0))
        val found = ids.toList().mapNotNull { id ->
            val dev = runCatching { im?.getInputDevice(id) ?: InputDevice.getDevice(id) }.getOrNull() ?: return@mapNotNull null
            val sources = dev.sources
            val isGamepad = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
            val isJoystick = (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            if (!isGamepad && !isJoystick) return@mapNotNull null

            val external = if (Build.VERSION.SDK_INT >= 29) dev.isExternal else true
            val name = dev.name ?: "Controller #$id"
            val transport = when {
                name.contains("bluetooth", true) || name.contains("wireless", true) || name.contains("dualsense", true) || name.contains("xbox", true) -> "Bluetooth / Wireless"
                external -> "USB / External HID"
                else -> "Integrated"
            }
            @Suppress("DEPRECATION")
            val hasVib = runCatching { dev.vibrator.hasVibrator() }.getOrDefault(false)
            ControllerDevice(
                id = dev.id,
                name = name,
                descriptor = dev.descriptor ?: "",
                vendorId = dev.vendorId,
                productId = dev.productId,
                isExternal = external,
                hasGamepad = isGamepad,
                hasJoystick = isJoystick,
                hasVibrator = hasVib,
                transportHint = transport
            )
        }
        _controllers.value = found
        return found
    }

    // -------------------------------------------------------------------------
    // M. ONE-TAP DEVICE HEALTH SCAN (Qualitative Status Only — NO Fake Score)
    // -------------------------------------------------------------------------
    fun runOneTapHealthScan(): HealthScanReport {
        val checks = runFullDiagnostics()
        telemetry.captureSample()
        val issues = mutableListOf<String>()
        val unsupported = mutableListOf<String>()
        val actions = mutableListOf<String>()

        checks.forEach { c ->
            when (c.severity) {
                CheckSeverity.WARN -> {
                    issues += "${c.title}: ${c.value}"
                    when (c.category) {
                        "Shizuku" -> actions += "Connect Shizuku if you want shell-level profiles, Deep Force Stop, and aSHELL."
                        "Permissions" -> actions += "Grant Overlay or Usage Access in Permission Manager for auto game detection and floating tools."
                        "Memory" -> actions += "Run Safe RAM Clean or review Protected Apps before launching heavy games."
                        "Battery" -> actions += "Charge battery safely or let device cool before long sessions."
                        "Storage" -> actions += "Open Storage Intelligence and clean large unneeded files via the folder picker."
                        "Thermal" -> actions += "Let the device cool down; App Cooling Mode reduces DXCBOOSTER overhead automatically."
                        "Network" -> actions += "Check Wi-Fi/Mobile Data connectivity and run a Network Stability Lab probe."
                        "Sensors" -> actions += "Some gaming sensors (e.g., Gyroscope) are absent on this hardware — gyro aiming will not be available."
                    }
                }
                CheckSeverity.UNAVAILABLE -> unsupported += "${c.title}: ${c.detail}"
                CheckSeverity.PASS -> Unit
            }
        }

        val criticalCount = checks.count {
            it.severity == CheckSeverity.WARN && it.category in setOf("Thermal", "Storage", "Memory", "Battery")
        }
        val status = when {
            criticalCount >= 2 -> OverallHealthStatus.ACTION_RECOMMENDED
            issues.isNotEmpty() -> OverallHealthStatus.ATTENTION_NEEDED
            else -> OverallHealthStatus.HEALTHY
        }
        val summary = when (status) {
            OverallHealthStatus.HEALTHY -> "All checked device diagnostics are within normal operating conditions."
            OverallHealthStatus.ATTENTION_NEEDED -> "${issues.size} item(s) need attention for optimal gaming readiness."
            OverallHealthStatus.ACTION_RECOMMENDED -> "Multiple hardware/resource constraints detected (${issues.size} item(s)). Review safe actions below."
        }

        val report = HealthScanReport(
            id = System.currentTimeMillis(),
            timestampMs = System.currentTimeMillis(),
            status = status,
            summary = summary,
            detectedIssues = issues,
            unsupportedFeatures = unsupported,
            suggestedActions = actions.distinct(),
            checks = checks
        )
        val updated = (listOf(report) + _scanHistory.value).take(20)
        _scanHistory.value = updated
        persistScanHistory(updated)
        log.log(Tag.SCAN, if (status == OverallHealthStatus.HEALTHY) Status.OK else Status.WARN, "Health Scan: ${status.label} (${issues.size} issues)")
        return report
    }

    fun clearScanHistory() {
        _scanHistory.value = emptyList()
        prefs.edit().remove("scan_history_json").apply()
    }

    private fun loadScanHistory(): List<HealthScanReport> = runCatching {
        val arr = JSONArray(prefs.getString("scan_history_json", "[]").orEmpty())
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                fun readStrList(key: String): List<String> = buildList {
                    o.optJSONArray(key)?.let { a -> for (j in 0 until a.length()) add(a.optString(j)) }
                }
                add(
                    HealthScanReport(
                        id = o.optLong("id", i.toLong()),
                        timestampMs = o.optLong("ts", 0L),
                        status = runCatching { OverallHealthStatus.valueOf(o.optString("status", "HEALTHY")) }
                            .getOrDefault(OverallHealthStatus.HEALTHY),
                        summary = o.optString("summary", ""),
                        detectedIssues = readStrList("issues"),
                        unsupportedFeatures = readStrList("unsupported"),
                        suggestedActions = readStrList("actions"),
                        checks = emptyList()
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistScanHistory(list: List<HealthScanReport>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("ts", r.timestampMs)
                    .put("status", r.status.name)
                    .put("summary", r.summary)
                    .put("issues", JSONArray(r.detectedIssues))
                    .put("unsupported", JSONArray(r.unsupportedFeatures))
                    .put("actions", JSONArray(r.suggestedActions))
            )
        }
        prefs.edit().putString("scan_history_json", arr.toString()).apply()
    }
}
