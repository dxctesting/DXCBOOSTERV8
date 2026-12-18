package dxcflix.optimizer.com.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

data class Stats(
    val freeGb: Float = 0f,
    val totalGb: Float = 0f,
    val freePercent: Int = 0,
    val cpuGhz: Float = 0f,
    val cores: Int = 0,
    val tempC: Float = 0f,
    val batteryPercent: Int = -1,
    val thermal: String = "-",
    val networkStatus: String = "Unknown",
    val voltageMv: Int = -1,
    val chargingStatus: String = "Unknown",
    val lowMemory: Boolean = false,
    val refreshRateHz: Float = 0f,
    val thermalStatusCode: Int = -1
) {
    val usedGb: Float get() = (totalGb - freeGb).coerceAtLeast(0f)
    val usedPercent: Int get() = (100 - freePercent).coerceIn(0, 100)
    val freeMb: Long get() = (freeGb * 1024f).toLong()
}

data class BatterySnapshot(
    val percent: Int,
    val tempC: Float,
    val voltageMv: Int,
    val chargingStatus: String,
    val pluggedSource: String,
    val healthLabel: String
)

fun readBatterySnapshot(context: Context): BatterySnapshot {
    val i = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        ?: return BatterySnapshot(-1, 0f, -1, "Unavailable", "Unknown", "Unavailable")
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val pct = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
    val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
    val mv = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
    val status = when (i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
        BatteryManager.BATTERY_STATUS_FULL -> "Full"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
        else -> "Unknown"
    }
    val plugged = when (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
        BatteryManager.BATTERY_PLUGGED_AC -> "AC Charger"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
        else -> "Unplugged"
    }
    val health = when (i.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
        BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Degraded"
        else -> "Unavailable"
    }
    return BatterySnapshot(pct, temp, mv, status, plugged, health)
}

fun batteryTemp(context: Context): Float = readBatterySnapshot(context).tempC

fun batteryPercent(context: Context): Int = readBatterySnapshot(context).percent

fun readDisplayRefreshHz(context: Context): Float = runCatching {
    context.getSystemService(DisplayManager::class.java)
        ?.getDisplay(Display.DEFAULT_DISPLAY)
        ?.refreshRate
        ?: 0f
}.getOrDefault(0f)

/**
 * Safely reads CPU or GPU thermal zone temperature ONLY if the kernel exposes readable sysfs zones.
 * Returns null if SELinux or OEM kernel blocks access — NEVER spoofs or invents values.
 */
fun readAccessibleThermalZoneC(keyword: String): Float? = runCatching {
    val base = File("/sys/class/thermal")
    val dirs = base.listFiles()?.filter { it.name.startsWith("thermal_zone") } ?: return null
    for (dir in dirs) {
        val type = runCatching { File(dir, "type").readText().trim().lowercase() }.getOrNull() ?: continue
        if (type.contains(keyword)) {
            val raw = runCatching { File(dir, "temp").readText().trim().toFloat() }.getOrNull() ?: continue
            val normalized = if (raw > 1000f) raw / 1000f else if (raw > 200f) raw / 10f else raw
            if (normalized in 5f..125f) return normalized
        }
    }
    null
}.getOrNull()

fun readNetworkStatus(context: Context): String = runCatching {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return "Unavailable"
    val active = cm.activeNetwork ?: return "Offline"
    val caps = cm.getNetworkCapabilities(active) ?: return "Offline"
    when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
        else -> "Connected"
    }
}.getOrDefault("Unavailable")

/**
 * Measures real TCP handshake latency to a selected endpoint on a background thread.
 * Returns null if offline, blocked, or timed out — never invents synthetic ping values.
 */
fun measureTcpLatencyMs(timeoutMs: Int = 1200, host: String = "1.1.1.1", port: Int = 53): Int? = runCatching {
    val start = SystemClock.elapsedRealtime()
    Socket().use { socket ->
        socket.connect(InetSocketAddress(host, port), timeoutMs)
    }
    (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
}.getOrNull()

fun readStats(context: Context): Stats {
    val mem = ActivityManager.MemoryInfo()
    runCatching { context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(mem) }
    val cores = Runtime.getRuntime().availableProcessors()
    val clocks = (0 until cores).mapNotNull { n ->
        runCatching {
            File("/sys/devices/system/cpu/cpu$n/cpufreq/scaling_cur_freq").readText().trim().toFloat() / 1_000_000f
        }.getOrNull()
    }
    val thermalCode = if (Build.VERSION.SDK_INT >= 29) {
        runCatching { context.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: -1 }.getOrDefault(-1)
    } else -1
    val thermal = when (thermalCode) {
        0 -> "Cool"
        1 -> "Light"
        2 -> "Warm"
        3 -> "Hot"
        4, 5, 6 -> "Critical"
        else -> "-"
    }
    val bat = readBatterySnapshot(context)
    return Stats(
        freeGb = mem.availMem / 1_073_741_824f,
        totalGb = mem.totalMem / 1_073_741_824f,
        freePercent = if (mem.totalMem > 0L) (mem.availMem * 100 / mem.totalMem).toInt() else 0,
        cpuGhz = if (clocks.isEmpty()) 0f else clocks.average().toFloat(),
        cores = cores,
        tempC = bat.tempC,
        batteryPercent = bat.percent,
        thermal = thermal,
        networkStatus = readNetworkStatus(context),
        voltageMv = bat.voltageMv,
        chargingStatus = bat.chargingStatus,
        lowMemory = mem.lowMemory,
        refreshRateHz = readDisplayRefreshHz(context),
        thermalStatusCode = thermalCode
    )
}
