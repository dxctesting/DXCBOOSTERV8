package dxcflix.optimizer.com.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.io.File

data class Stats(
    val freeGb: Float = 0f,
    val totalGb: Float = 0f,
    val freePercent: Int = 0,
    val cpuGhz: Float = 0f,
    val cores: Int = 0,
    val tempC: Float = 0f,
    val thermal: String = "-"
)

fun batteryTemp(context: Context): Float {
    val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    return (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
}

fun readStats(context: Context): Stats {
    val mem = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(mem)
    val cores = Runtime.getRuntime().availableProcessors()
    // Android blocks /proc/stat, so show the average current core clock instead.
    val clocks = (0 until cores).mapNotNull { n ->
        runCatching {
            File("/sys/devices/system/cpu/cpu$n/cpufreq/scaling_cur_freq").readText().trim().toFloat() / 1_000_000f
        }.getOrNull()
    }
    val thermal = if (Build.VERSION.SDK_INT >= 29) {
        when (context.getSystemService(PowerManager::class.java).currentThermalStatus) {
            0 -> "Cool"
            1 -> "Light"
            2 -> "Warm"
            3 -> "Hot"
            else -> "Critical"
        }
    } else "-"
    return Stats(
        freeGb = mem.availMem / 1_073_741_824f,
        totalGb = mem.totalMem / 1_073_741_824f,
        freePercent = (mem.availMem * 100 / mem.totalMem.coerceAtLeast(1)).toInt(),
        cpuGhz = if (clocks.isEmpty()) 0f else clocks.average().toFloat(),
        cores = cores,
        tempC = batteryTemp(context),
        thermal = thermal
    )
}
