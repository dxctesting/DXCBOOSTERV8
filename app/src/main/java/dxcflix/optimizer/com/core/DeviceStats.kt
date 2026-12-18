package dxcflix.optimizer.com.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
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
    val networkStatus: String = "Unknown"
)

fun batteryTemp(context: Context): Float {
    val i = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
    return (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
}

fun batteryPercent(context: Context): Int {
    val i = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        ?: return -1
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    return if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
}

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
 * Measures real TCP handshake latency to a public DNS endpoint (1.1.1.1:53) on a background thread.
 * Returns null if offline, blocked, or timed out — never invents synthetic ping values.
 */
fun measureTcpLatencyMs(timeoutMs: Int = 1200): Int? = runCatching {
    val start = SystemClock.elapsedRealtime()
    Socket().use { socket ->
        socket.connect(InetSocketAddress("1.1.1.1", 53), timeoutMs)
    }
    (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
}.getOrNull()

fun readStats(context: Context): Stats {
    val mem = ActivityManager.MemoryInfo()
    runCatching { context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(mem) }
    val cores = Runtime.getRuntime().availableProcessors()
    // Android blocks /proc/stat, so show the average current core clock where readable.
    val clocks = (0 until cores).mapNotNull { n ->
        runCatching {
            File("/sys/devices/system/cpu/cpu$n/cpufreq/scaling_cur_freq").readText().trim().toFloat() / 1_000_000f
        }.getOrNull()
    }
    val thermal = if (Build.VERSION.SDK_INT >= 29) {
        runCatching {
            when (context.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: -1) {
                0 -> "Cool"
                1 -> "Light"
                2 -> "Warm"
                3 -> "Hot"
                4, 5, 6 -> "Critical"
                else -> "-"
            }
        }.getOrDefault("-")
    } else "-"
    return Stats(
        freeGb = mem.availMem / 1_073_741_824f,
        totalGb = mem.totalMem / 1_073_741_824f,
        freePercent = if (mem.totalMem > 0L) (mem.availMem * 100 / mem.totalMem).toInt() else 0,
        cpuGhz = if (clocks.isEmpty()) 0f else clocks.average().toFloat(),
        cores = cores,
        tempC = batteryTemp(context),
        batteryPercent = batteryPercent(context),
        thermal = thermal,
        networkStatus = readNetworkStatus(context)
    )
}
