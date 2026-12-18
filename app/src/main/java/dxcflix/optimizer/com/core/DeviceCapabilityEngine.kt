package dxcflix.optimizer.com.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.util.DisplayMetrics
import android.view.Display
import dxcflix.optimizer.com.shell.ShizukuDiagnostics
import dxcflix.optimizer.com.shell.ShizukuManager
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

data class FeatureSupport(
    val id: String,
    val name: String,
    val supported: Boolean,
    val requiresShizuku: Boolean,
    val reason: String
)

data class DeviceCapabilities(
    val manufacturer: String = Build.MANUFACTURER.orEmpty(),
    val model: String = Build.MODEL.orEmpty(),
    val brand: String = Build.BRAND.orEmpty(),
    val device: String = Build.DEVICE.orEmpty(),
    val androidVersion: String = Build.VERSION.RELEASE.orEmpty(),
    val apiLevel: Int = Build.VERSION.SDK_INT,
    val securityPatch: String = Build.VERSION.SECURITY_PATCH.orEmpty(),
    val socModel: String = "Unavailable",
    val cpuCores: Int = Runtime.getRuntime().availableProcessors(),
    val cpuAbis: List<String> = Build.SUPPORTED_ABIS.toList(),
    val cpuCurGhz: Float = 0f,
    val cpuMaxGhz: Float = 0f,
    val gpuVendor: String = "Unavailable",
    val gpuRenderer: String = "Unavailable",
    val ramTotalGb: Float = 0f,
    val ramAvailGb: Float = 0f,
    val ramFreePercent: Int = 0,
    val storageTotalGb: Float = 0f,
    val storageAvailGb: Float = 0f,
    val displayWidthPx: Int = 0,
    val displayHeightPx: Int = 0,
    val displayDensityDpi: Int = 0,
    val activeRefreshHz: Float = 60f,
    val supportedRefreshRates: List<Float> = listOf(60f),
    val batteryLevel: Int = -1,
    val batteryStatus: String = "Unknown",
    val batteryHealth: String = "Unknown",
    val batteryTempC: Float = 0f,
    val batteryVoltageMv: Int = 0,
    val batteryTech: String = "Unknown",
    val thermalStatus: String = "Unavailable",
    val thermalStatusCode: Int = -1,
    val thermalHeadroom: Float? = null,
    val shizuku: ShizukuDiagnostics? = null,
    val features: List<FeatureSupport> = emptyList()
)

/**
 * Dynamically probes device hardware, OS capabilities, display modes, battery, thermal status,
 * and Shizuku availability without hardcoding any device model or specs.
 */
class DeviceCapabilityEngine(
    private val context: Context,
    private val shizuku: ShizukuManager,
    private val log: Logger
) {

    private val _capabilities = MutableStateFlow(DeviceCapabilities())
    val capabilities: StateFlow<DeviceCapabilities> = _capabilities

    @Volatile private var cachedGpu: Pair<String, String>? = null

    suspend fun refresh(): DeviceCapabilities = withContext(Dispatchers.IO) {
        val diag = shizuku.refresh()
        val stats = readStats(context)

        val storageStat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val storageTotalGb = storageStat?.let { it.totalBytes / BYTES_PER_GB } ?: 0f
        val storageAvailGb = storageStat?.let { it.availableBytes / BYTES_PER_GB } ?: 0f

        val displayInfo = probeDisplay()
        val batteryInfo = probeBattery()
        val cpuMaxGhz = probeCpuMaxGhz(stats.cores)
        val soc = probeSoc()
        val (gpuVendor, gpuRenderer) = cachedGpu ?: probeGpu().also { cachedGpu = it }

        val power = context.getSystemService(PowerManager::class.java)
        val thermalCode = if (Build.VERSION.SDK_INT >= 29) runCatching { power.currentThermalStatus }.getOrDefault(-1) else -1
        val thermalHeadroom = if (Build.VERSION.SDK_INT >= 30) {
            runCatching { power.getThermalHeadroom(10).takeIf { !it.isNaN() && it >= 0f } }.getOrNull()
        } else {
            null
        }

        val features = buildFeatureMatrix(diag, displayInfo.supportedRates)

        val snapshot = DeviceCapabilities(
            manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() },
            model = Build.MODEL.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            apiLevel = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
            socModel = soc,
            cpuCores = stats.cores,
            cpuAbis = Build.SUPPORTED_ABIS.toList(),
            cpuCurGhz = stats.cpuGhz,
            cpuMaxGhz = cpuMaxGhz,
            gpuVendor = gpuVendor,
            gpuRenderer = gpuRenderer,
            ramTotalGb = stats.totalGb,
            ramAvailGb = stats.freeGb,
            ramFreePercent = stats.freePercent,
            storageTotalGb = storageTotalGb,
            storageAvailGb = storageAvailGb,
            displayWidthPx = displayInfo.widthPx,
            displayHeightPx = displayInfo.heightPx,
            displayDensityDpi = displayInfo.densityDpi,
            activeRefreshHz = displayInfo.activeHz,
            supportedRefreshRates = displayInfo.supportedRates,
            batteryLevel = batteryInfo.level,
            batteryStatus = batteryInfo.status,
            batteryHealth = batteryInfo.health,
            batteryTempC = batteryInfo.tempC,
            batteryVoltageMv = batteryInfo.voltageMv,
            batteryTech = batteryInfo.tech,
            thermalStatus = stats.thermal,
            thermalStatusCode = thermalCode,
            thermalHeadroom = thermalHeadroom,
            shizuku = diag,
            features = features
        )
        _capabilities.value = snapshot
        log.log(
            Tag.DEVICE,
            Status.OK,
            "Probed ${snapshot.manufacturer} ${snapshot.model} · Android ${snapshot.androidVersion} (API ${snapshot.apiLevel}) · Max ${snapshot.supportedRefreshRates.maxOrNull()?.roundToInt() ?: 60}Hz"
        )
        snapshot
    }

    private data class DisplayInfo(
        val widthPx: Int,
        val heightPx: Int,
        val densityDpi: Int,
        val activeHz: Float,
        val supportedRates: List<Float>
    )

    private fun probeDisplay(): DisplayInfo {
        val dm = context.getSystemService(DisplayManager::class.java)
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        val metrics = context.resources.displayMetrics
        if (display == null) {
            return DisplayInfo(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi, 60f, listOf(60f))
        }
        val mode = runCatching { display.mode }.getOrNull()
        val rates = runCatching {
            display.supportedModes
                .map { (it.refreshRate * 10f).roundToInt() / 10f }
                .distinct()
                .sorted()
        }.getOrDefault(listOf(60f)).ifEmpty { listOf(60f) }

        val w = mode?.physicalWidth ?: metrics.widthPixels
        val h = mode?.physicalHeight ?: metrics.heightPixels
        val active = mode?.refreshRate ?: rates.first()
        return DisplayInfo(w, h, metrics.densityDpi.takeIf { it > 0 } ?: DisplayMetrics.DENSITY_DEFAULT, active, rates)
    }

    private data class BatteryInfo(
        val level: Int,
        val status: String,
        val health: String,
        val tempC: Float,
        val voltageMv: Int,
        val tech: String
    )

    private fun probeBattery(): BatteryInfo {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (intent == null) return BatteryInfo(-1, "Unknown", "Unknown", 0f, 0, "Unknown")
        val rawLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val level = if (rawLevel >= 0) (rawLevel * 100) / scale else -1
        val status = when (intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "Unknown"
        }
        val health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }
        val tempC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val tech = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "Unknown" }
        return BatteryInfo(level, status, health, tempC, voltageMv, tech)
    }

    private fun probeSoc(): String {
        if (Build.VERSION.SDK_INT >= 31) {
            val soc = Build.SOC_MODEL.orEmpty().trim()
            val mfg = Build.SOC_MANUFACTURER.orEmpty().trim()
            if (soc.isNotBlank() && !soc.equals("unknown", ignoreCase = true)) {
                return listOf(mfg, soc).filter { it.isNotBlank() && !it.equals("unknown", true) }.joinToString(" ")
            }
        }
        val cpuInfo = runCatching {
            File("/proc/cpuinfo").readLines()
                .firstOrNull { it.startsWith("Hardware", true) || it.startsWith("model name", true) }
                ?.substringAfter(':')
                ?.trim()
        }.getOrNull()
        return cpuInfo?.takeIf { it.isNotBlank() } ?: Build.HARDWARE.orEmpty().ifBlank { "Restricted by OS" }
    }

    private fun probeCpuMaxGhz(cores: Int): Float {
        val maxFreqs = (0 until cores).mapNotNull { n ->
            runCatching {
                File("/sys/devices/system/cpu/cpu$n/cpufreq/cpuinfo_max_freq").readText().trim().toFloat() / 1_000_000f
            }.getOrNull()
        }
        return maxFreqs.maxOrNull() ?: 0f
    }

    /** Safely queries OpenGL ES vendor/renderer via an offscreen 1x1 EGL pbuffer. */
    private fun probeGpu(): Pair<String, String> = runCatching {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) return "Unavailable" to "Unavailable"
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) return "Unavailable" to "Unavailable"
        try {
            val attrib = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            if (!EGL14.eglChooseConfig(display, attrib, 0, configs, 0, 1, num, 0) || num[0] == 0) {
                return "Unavailable" to "Unavailable"
            }
            val ctxAttrib = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            val ctx = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttrib, 0)
            val pbufAttrib = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            val surface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufAttrib, 0)
            if (ctx == EGL14.EGL_NO_CONTEXT || surface == EGL14.EGL_NO_SURFACE) {
                return "Unavailable" to "Unavailable"
            }
            try {
                EGL14.eglMakeCurrent(display, surface, surface, ctx)
                val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty().ifBlank { "Unavailable" }
                val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty().ifBlank { "Unavailable" }
                vendor to renderer
            } finally {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, surface)
                EGL14.eglDestroyContext(display, ctx)
            }
        } finally {
            EGL14.eglTerminate(display)
        }
    }.getOrDefault("Unavailable" to "Unavailable")

    companion object {
        private const val BYTES_PER_GB = 1_073_741_824f

        fun buildFeatureMatrix(
            diag: ShizukuDiagnostics,
            supportedRates: List<Float>,
            apiLevel: Int = Build.VERSION.SDK_INT
        ): List<FeatureSupport> {
            val shizukuReady = diag.state == ShizukuState.CONNECTED
            val maxHz = supportedRates.maxOrNull() ?: 60f
            return listOf(
                FeatureSupport(
                    id = "shizuku_shell",
                    name = "Shizuku Shell UserService (UID 2000)",
                    supported = shizukuReady,
                    requiresShizuku = true,
                    reason = if (shizukuReady) diag.privilegeSummary else diag.guidance
                ),
                FeatureSupport(
                    id = "game_mode",
                    name = "Android Game Mode & Downscale (cmd game)",
                    supported = apiLevel >= 33 && shizukuReady,
                    requiresShizuku = true,
                    reason = when {
                        apiLevel < 33 -> "Requires Android 13 (API 33+); device is API $apiLevel."
                        !shizukuReady -> "Supported on Android $apiLevel once Shizuku is connected."
                        else -> "Available for installed games declaring game category."
                    }
                ),
                FeatureSupport(
                    id = "fixed_perf",
                    name = "Fixed Performance Mode (cmd power)",
                    supported = apiLevel >= 30 && shizukuReady,
                    requiresShizuku = true,
                    reason = when {
                        apiLevel < 30 -> "Requires Android 11 (API 30+)."
                        !shizukuReady -> "Requires Shizuku connection (OEM Power HAL support varies)."
                        else -> "Available via cmd power; actual effect depends on OEM Power HAL."
                    }
                ),
                FeatureSupport(
                    id = "high_refresh",
                    name = "High Refresh Rate Request",
                    supported = maxHz > 60.5f && shizukuReady,
                    requiresShizuku = true,
                    reason = when {
                        maxHz <= 60.5f -> "Display reports only ${maxHz.roundToInt()} Hz modes."
                        !shizukuReady -> "Display supports up to ${maxHz.roundToInt()} Hz; connect Shizuku to request."
                        else -> "Supported modes: ${supportedRates.joinToString { "${it.roundToInt()}Hz" }}"
                    }
                ),
                FeatureSupport(
                    id = "deep_force_stop",
                    name = "Deep Force Stop & Standby Buckets",
                    supported = shizukuReady,
                    requiresShizuku = true,
                    reason = if (shizukuReady) "Available via Shizuku am force-stop with protected-app exclusions."
                    else "Requires active Shizuku UserService."
                ),
                FeatureSupport(
                    id = "thermal_monitor",
                    name = "Android Thermal Status Monitoring",
                    supported = apiLevel >= 29,
                    requiresShizuku = false,
                    reason = if (apiLevel >= 29) "Available via PowerManager thermal API & BatteryManager."
                    else "PowerManager thermal API requires Android 10+; battery temperature still available."
                ),
                FeatureSupport(
                    id = "liquid_glass",
                    name = "Liquid Glass Blur / AGSL Refraction",
                    supported = apiLevel >= 31,
                    requiresShizuku = false,
                    reason = when {
                        apiLevel >= 33 -> "Full RenderEffect backdrop blur + AGSL edge refraction."
                        apiLevel >= 31 -> "Backdrop blur active (AGSL refraction requires Android 13+)."
                        else -> "Using lightweight translucent AMOLED glass fallback (Android 8–11)."
                    }
                ),
                FeatureSupport(
                    id = "root_kernel",
                    name = "CPU/GPU Governor, Touch Sampling & Magisk Mounts",
                    supported = diag.isRoot,
                    requiresShizuku = true,
                    reason = if (diag.isRoot) "Shizuku is running as root (UID 0); kernel/root commands may work depending on SELinux."
                    else "Not supported without root (UID 0). Shizuku shell UID 2000 cannot modify kernel governors, hardware touch rates, or /system mounts."
                )
            )
        }
    }
}
