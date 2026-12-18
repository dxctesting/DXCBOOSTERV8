package dxcflix.optimizer.com.analytics

/** Single real-time telemetry reading for the Live Performance Timeline. */
data class TimelineSample(
    val timestampMs: Long,
    val ramUsedPercent: Int,
    val ramFreeGb: Float,
    val ramTotalGb: Float,
    val batteryPercent: Int,
    val batteryTempC: Float,
    val thermalStatus: String,
    val thermalCode: Int,
    val cpuGhz: Float,
    val cores: Int,
    val networkStatus: String,
    val refreshRateHz: Float,
    val sessionDurationSec: Long
)

/** Real selectable network stability probe endpoint (test server — NOT a game server). */
data class NetworkEndpoint(
    val id: String,
    val label: String,
    val host: String,
    val port: Int
)

/** Real-time snapshot of Android network capabilities & Wi-Fi telemetry where permitted. */
data class NetworkSnapshot(
    val connected: Boolean,
    val transportType: String,
    val metered: Boolean,
    val wifiLinkSpeedMbps: Int?,
    val wifiFrequencyMhz: Int?,
    val signalRssiDbm: Int?,
    val downstreamKbps: Int?,
    val upstreamKbps: Int?,
    val detailNote: String
)

/** Result of a real multi-probe TCP stability measurement to a test endpoint. */
data class NetworkTestResult(
    val id: Long,
    val timestampMs: Long,
    val endpointLabel: String,
    val endpointHost: String,
    val transportType: String,
    val probesSent: Int,
    val probesSucceeded: Int,
    val minLatencyMs: Int?,
    val avgLatencyMs: Int?,
    val maxLatencyMs: Int?,
    val jitterMs: Float?,
    val packetLossPercent: Float,
    val stabilityLabel: String
)

/** Persisted preferences for the optional Floating Network Monitor overlay (defaults to OFF). */
data class NetworkOverlayConfig(
    val enabled: Boolean = false,
    val scale: Float = 1.0f,
    val alpha: Float = 0.88f,
    val lastX: Int = 24,
    val lastY: Int = 140,
    val endpointId: String = "cloudflare"
)

/** User-configurable Battery & Thermal alert settings (safe monitoring only). */
data class BatteryThermalAlertConfig(
    val monitoringEnabled: Boolean = true,
    val lowBatteryAlertPercent: Int = 20,
    val thermalAlertTempC: Float = 41.0f,
    val autoCoolingModeEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true
)

/** Persisted thermal reading point for thermal history charts. */
data class ThermalHistoryPoint(
    val timestampMs: Long,
    val batteryTempC: Float,
    val cpuTempC: Float?,
    val gpuTempC: Float?,
    val thermalStatus: String,
    val thermalCode: Int
)

/** Current Safe Thermal Control Engine state. */
data class ThermalControlState(
    val batteryTempC: Float = 0f,
    val cpuTempC: Float? = null,
    val gpuTempC: Float? = null,
    val thermalStatus: String = "-",
    val thermalCode: Int = -1,
    val isOverheating: Boolean = false,
    val appCoolingModeActive: Boolean = false,
    val activeAlertBanner: String? = null,
    val recommendations: List<String> = emptyList()
)

/** Real StatFs storage summary for internal storage. */
data class StorageOverview(
    val totalBytes: Long,
    val availableBytes: Long,
    val usedBytes: Long,
    val usedPercent: Int
) {
    val totalGb: Float get() = totalBytes / 1_073_741_824f
    val availableGb: Float get() = availableBytes / 1_073_741_824f
    val usedGb: Float get() = usedBytes / 1_073_741_824f
}

/** Real per-app storage breakdown (populated ONLY when PACKAGE_USAGE_STATS is granted). */
data class AppStorageEntry(
    val pkg: String,
    val label: String,
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long
) {
    val totalBytes: Long get() = appBytes + dataBytes + cacheBytes
}

/** Large file discovered inside a user-selected SAF folder (zero broad storage permissions). */
data class SafLargeFile(
    val uriString: String,
    val name: String,
    val relativePath: String,
    val sizeBytes: Long,
    val mimeType: String,
    val lastModifiedMs: Long
)

/** Snapshot of real device observations captured during a Real Performance Benchmark run. */
data class BenchmarkSnapshot(
    val timestampMs: Long,
    val freeRamMb: Long,
    val usedRamMb: Long,
    val totalRamMb: Long,
    val batteryPercent: Int,
    val batteryTempC: Float,
    val thermalStatus: String,
    val refreshRateHz: Float,
    val networkType: String,
    val avgLatencyMs: Int?,
    val jitterMs: Float?,
    val packetLossPercent: Float?,
    val cpuCores: Int,
    val cpuClockGhz: Float,
    val shizukuConnected: Boolean
)

/** Persisted Real Performance Benchmark record supporting Before/After real comparison (no fake scores). */
data class BenchmarkRecord(
    val id: Long,
    val label: String,
    val timestampMs: Long,
    val before: BenchmarkSnapshot,
    val after: BenchmarkSnapshot?,
    val fpsNote: String = "FPS and frame-time are unavailable without root/system profiler access — DXCBOOSTER never fabricates FPS or synthetic scores."
)

enum class CheckSeverity(val label: String) {
    PASS("OK"),
    WARN("Attention"),
    UNAVAILABLE("Unavailable")
}

/** Single real diagnostic check item in Device Diagnostic Lab & One-Tap Health Scan. */
data class DiagnosticCheckItem(
    val category: String,
    val title: String,
    val value: String,
    val detail: String,
    val severity: CheckSeverity
)

/** Sensor item reported by Sensor Lab (honestly marks unavailable hardware). */
data class SensorItem(
    val type: Int,
    val name: String,
    val vendor: String,
    val available: Boolean,
    val maxRange: Float = 0f,
    val powerMa: Float = 0f,
    val isPrimary: Boolean = false
)

/** Real connected game controller reported by Android InputManager. */
data class ControllerDevice(
    val id: Int,
    val name: String,
    val descriptor: String,
    val vendorId: Int,
    val productId: Int,
    val isExternal: Boolean,
    val hasGamepad: Boolean,
    val hasJoystick: Boolean,
    val hasVibrator: Boolean,
    val transportHint: String
)

enum class OverallHealthStatus(val label: String) {
    HEALTHY("Healthy"),
    ATTENTION_NEEDED("Attention Needed"),
    ACTION_RECOMMENDED("Action Recommended")
}

/** One-Tap Device Health Scan report — strictly qualitative status (NO fake numeric health score). */
data class HealthScanReport(
    val id: Long,
    val timestampMs: Long,
    val status: OverallHealthStatus,
    val summary: String,
    val detectedIssues: List<String>,
    val unsupportedFeatures: List<String>,
    val suggestedActions: List<String>,
    val checks: List<DiagnosticCheckItem>
)
