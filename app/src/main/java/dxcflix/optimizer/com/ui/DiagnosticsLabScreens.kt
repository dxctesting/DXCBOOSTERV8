package dxcflix.optimizer.com.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.analytics.BenchmarkRecord
import dxcflix.optimizer.com.analytics.CheckSeverity
import dxcflix.optimizer.com.analytics.OverallHealthStatus
import dxcflix.optimizer.com.core.CoreEngine
import kotlinx.coroutines.launch
import java.util.Locale

// =============================================================================
// I. REAL PERFORMANCE BENCHMARK (Zero Synthetic Scores, Zero Fake FPS)
// =============================================================================
@Composable
fun RealBenchmarkScreen(core: CoreEngine, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val records by core.ramStorageBenchmark.benchmarks.collectAsStateWithLifecycle()
    val baseline by core.ramStorageBenchmark.pendingBaseline.collectAsStateWithLifecycle()
    var labelInput by rememberSaveable { mutableStateOf("Gaming Check") }
    var busy by remember { mutableStateOf(false) }
    var exportTarget by remember { mutableStateOf<BenchmarkRecord?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val rec = exportTarget
        exportTarget = null
        if (uri != null && rec != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(core.ramStorageBenchmark.exportBenchmarkReportText(rec).toByteArray())
                }
            }.onSuccess {
                Toast.makeText(context, "Benchmark report exported", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Export failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Phase3Header(
            title = "Real Performance Benchmark",
            subtitle = "Real memory, thermal & network comparisons — zero fake scores",
            accent = Neon,
            onBack = onBack
        )

        GlassCard(tint = Neon, blurEnabled = false) {
            AccentBadge("FPS / Frame-Time: Unavailable on non-root Android", Amber)
            Spacer(Modifier.height(6.dp))
            Text(
                "DXCBOOSTER records real Android RAM, battery thermal, display refresh, CPU capability, and TCP endpoint latency before & after your optimizations. No artificial benchmark scores are ever invented.",
                color = Dim,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = labelInput,
                onValueChange = { labelInput = it },
                modifier = Modifier.fillMaxWidth().testTag("benchmark_label_input"),
                singleLine = true,
                label = { Text("Run Label", fontSize = 11.sp) }
            )
            Spacer(Modifier.height(10.dp))
            if (baseline == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(
                        text = if (busy) "Measuring…" else "1. Capture Before",
                        modifier = Modifier.weight(1f).testTag("bench_capture_before"),
                        tint = NeonCyan,
                        enabled = !busy,
                        icon = Icons.Default.Assessment
                    ) {
                        scope.launch {
                            busy = true
                            core.ramStorageBenchmark.startBeforeBaseline()
                            busy = false
                        }
                    }
                    GlassButton(
                        text = "Single Snapshot",
                        modifier = Modifier.weight(1f).testTag("bench_single_snapshot"),
                        tint = Neon,
                        enabled = !busy
                    ) {
                        scope.launch {
                            busy = true
                            core.ramStorageBenchmark.recordSingleSnapshot(labelInput)
                            busy = false
                        }
                    }
                }
            } else {
                val b = baseline!!
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeonCyan.copy(alpha = 0.10f))
                        .border(1.dp, NeonCyan.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Text("BEFORE BASELINE READY", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Free RAM: ${b.freeRamMb} MB · Temp: ${b.batteryTempC}°C · Latency: ${b.avgLatencyMs?.let { "${it}ms" } ?: "N/A"}",
                        color = Color.White,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp
                    )
                    Text("Now apply your boosts or play, then tap Capture After below.", color = Dim, fontSize = 10.sp)
                }
                Spacer(Modifier.height(8.dp))
                GlassButton(
                    text = if (busy) "Measuring After…" else "2. Capture After & Compare",
                    modifier = Modifier.fillMaxWidth().testTag("bench_capture_after"),
                    tint = Neon,
                    enabled = !busy,
                    icon = Icons.Default.Assessment
                ) {
                    scope.launch {
                        busy = true
                        core.ramStorageBenchmark.completeAfterComparison(labelInput)
                        busy = false
                    }
                }
            }
        }

        if (records.isEmpty()) {
            GlassCard(tint = Dim, blurEnabled = false) {
                Text("No benchmark records yet. Capture a Before/After run or Single Snapshot above.", color = Dim, fontSize = 12.sp)
            }
        } else {
            records.forEach { rec ->
                GlassCard(tint = NeonCyan, blurEnabled = false) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(rec.label, color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(formatDateTimeShort(rec.timestampMs), color = Dim, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
                        }
                        IconButton(onClick = {
                            exportTarget = rec
                            exportLauncher.launch("dxcbooster-benchmark-${rec.id}.txt")
                        }) {
                            Icon(Icons.Default.FileDownload, contentDescription = "Export report", tint = NeonCyan)
                        }
                        IconButton(onClick = { core.ramStorageBenchmark.deleteBenchmark(rec.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete benchmark", tint = Danger)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val aft = rec.after
                    if (aft != null) {
                        val ramDelta = aft.freeRamMb - rec.before.freeRamMb
                        val tempDelta = aft.batteryTempC - rec.before.batteryTempC
                        DetailRow("Free RAM", "${rec.before.freeRamMb} MB → ${aft.freeRamMb} MB (${if (ramDelta >= 0) "+$ramDelta" else "$ramDelta"} MB)")
                        DetailRow("Battery Temp", "${rec.before.batteryTempC}°C → ${aft.batteryTempC}°C (${String.format(Locale.US, "%+.1f°C", tempDelta)})")
                        DetailRow("Thermal", "${rec.before.thermalStatus} → ${aft.thermalStatus}")
                        DetailRow("Endpoint Latency", "${rec.before.avgLatencyMs?.let { "${it}ms" } ?: "N/A"} → ${aft.avgLatencyMs?.let { "${it}ms" } ?: "N/A"}")
                    } else {
                        DetailRow("Free RAM", "${rec.before.freeRamMb} / ${rec.before.totalRamMb} MB")
                        DetailRow("Battery & Temp", "${rec.before.batteryPercent}% · ${rec.before.batteryTempC}°C (${rec.before.thermalStatus})")
                        DetailRow("Refresh & CPU", "${rec.before.refreshRateHz.toInt()} Hz · ${rec.before.cpuCores} cores")
                        DetailRow("Network Probe", "${rec.before.networkType} · ${rec.before.avgLatencyMs?.let { "${it}ms" } ?: "N/A"}")
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// =============================================================================
// J. DEVICE DIAGNOSTIC LAB
// =============================================================================
@Composable
fun DiagnosticLabScreen(core: CoreEngine, onBack: () -> Unit) {
    var checks by remember { mutableStateOf(core.diagnostics.runFullDiagnostics()) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Phase3Header(
            title = "Device Diagnostic Lab",
            subtitle = "Live hardware, permissions, display, sensors & network checks",
            accent = ElectricBlue,
            onBack = onBack,
            trailing = {
                IconButton(onClick = {
                    core.refreshRuntimeStatus()
                    checks = core.diagnostics.runFullDiagnostics()
                }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Re-run diagnostics", tint = ElectricBlue)
                }
            }
        )

        checks.forEach { item ->
            val accent = when (item.severity) {
                CheckSeverity.PASS -> Neon
                CheckSeverity.WARN -> Amber
                CheckSeverity.UNAVAILABLE -> Dim
            }
            GlassCard(tint = accent, blurEnabled = false) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${item.category.uppercase()} · ${item.title}", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    AccentBadge(item.severity.label, accent)
                }
                Spacer(Modifier.height(4.dp))
                Text(item.value, color = accent, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(item.detail, color = Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// =============================================================================
// K. SENSOR LAB (Live Real SensorEventListener)
// =============================================================================
@Composable
fun SensorLabScreen(core: CoreEngine, onBack: () -> Unit) {
    val context = LocalContext.current
    val sensors = remember { core.diagnostics.enumerateSensors() }
    val liveReadings = remember { mutableStateMapOf<Int, String>() }

    DisposableEffect(Unit) {
        val sm = context.getSystemService(SensorManager::class.java)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val vals = event.values
                val formatted = when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE ->
                        if (vals.size >= 3) String.format(Locale.US, "X:%.2f  Y:%.2f  Z:%.2f", vals[0], vals[1], vals[2])
                        else String.format(Locale.US, "%.2f", vals.firstOrNull() ?: 0f)
                    Sensor.TYPE_PROXIMITY -> String.format(Locale.US, "%.1f cm", vals.firstOrNull() ?: 0f)
                    Sensor.TYPE_LIGHT -> String.format(Locale.US, "%.0f lux", vals.firstOrNull() ?: 0f)
                    else -> vals.take(3).joinToString("  ") { String.format(Locale.US, "%.2f", it) }
                }
                liveReadings[event.sensor.type] = formatted
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val primaryTypes = listOf(
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_PROXIMITY,
            Sensor.TYPE_LIGHT
        )
        primaryTypes.forEach { t ->
            sm?.getDefaultSensor(t)?.let { s ->
                sm.registerListener(listener, s, SensorManager.SENSOR_DELAY_UI)
            }
        }
        onDispose { sm?.unregisterListener(listener) }
    }

    val primary = sensors.filter { it.isPrimary }
    val extras = sensors.filterNot { it.isPrimary }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Phase3Header(
            title = "Sensor Lab",
            subtitle = "Real-time Accelerometer, Gyroscope, Proximity, Light & hardware list",
            accent = NeonPink,
            onBack = onBack
        )

        primary.forEach { s ->
            val accent = if (s.available) NeonCyan else Danger
            GlassCard(tint = accent, blurEnabled = false) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(s.name, color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    AccentBadge(if (s.available) "Live" else "Unavailable", accent)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (s.available) (liveReadings[s.type] ?: "Waiting for sensor event…") else "Hardware sensor not present on this device.",
                    color = accent,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 12.sp
                )
                if (s.available) {
                    Text(
                        String.format(Locale.US, "Vendor: %s · Range: %.1f · Power: %.2f mA", s.vendor, s.maxRange, s.powerMa),
                        color = Dim,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }

        GlassCard(tint = NeonPurple, blurEnabled = false) {
            Text("OTHER AVAILABLE SENSORS (${extras.size})", color = NeonPurple, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            if (extras.isEmpty()) {
                Text("No additional sensors reported by Android SensorManager.", color = Dim, fontSize = 11.sp)
            } else {
                extras.forEach { s ->
                    DetailRow(s.name, s.vendor)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// =============================================================================
// L. CONTROLLER SUPPORT CENTER (Real InputManager Detection)
// =============================================================================
@Composable
fun ControllerCenterScreen(core: CoreEngine, onBack: () -> Unit) {
    val controllers by core.diagnostics.controllers.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { core.diagnostics.refreshControllers() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Phase3Header(
            title = "Controller Support Center",
            subtitle = "Real Bluetooth & USB gamepad detection via Android InputManager",
            accent = NeonYellow,
            onBack = onBack,
            trailing = {
                IconButton(onClick = { core.diagnostics.refreshControllers() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Rescan controllers", tint = NeonYellow)
                }
            }
        )

        GlassCard(tint = NeonYellow, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("CONNECTED CONTROLLERS", color = NeonYellow, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                AccentBadge("${controllers.size} Connected", if (controllers.isNotEmpty()) Neon else Dim)
            }
            Spacer(Modifier.height(8.dp))
            if (controllers.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.SportsEsports, contentDescription = null, tint = Dim)
                    Text(
                        "No Bluetooth or USB gamepads currently detected. Pair a controller in Android Bluetooth Settings or plug in a USB-OTG controller, then tap Refresh.",
                        color = Dim,
                        fontSize = 12.sp
                    )
                }
            } else {
                controllers.forEach { dev ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF050810))
                            .border(1.dp, Neon.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Text(dev.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        DetailRow("Transport", dev.transportHint)
                        DetailRow("HID IDs", "VID 0x${dev.vendorId.toString(16)} · PID 0x${dev.productId.toString(16)}")
                        DetailRow("Capabilities", buildList {
                            if (dev.hasGamepad) add("Gamepad")
                            if (dev.hasJoystick) add("Joystick")
                            if (dev.hasVibrator) add("Rumble")
                        }.joinToString(" · "))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Compatibility Note: Controller button mapping and in-game support depend on each individual Android game and controller HID profile. DXCBOOSTER does not claim universal controller support.",
                color = Dim,
                fontSize = 10.sp
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

// =============================================================================
// M. ONE-TAP DEVICE HEALTH SCAN (Qualitative Status Only — NO Fake Score)
// =============================================================================
@Composable
fun HealthScanScreen(core: CoreEngine, onBack: () -> Unit) {
    val history by core.diagnostics.scanHistory.collectAsStateWithLifecycle()
    var latest by remember { mutableStateOf(history.firstOrNull()) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Phase3Header(
            title = "One-Tap Device Health Scan",
            subtitle = "Real system check — honest status without fake numeric scores",
            accent = Neon,
            onBack = onBack
        )

        GlassCard(tint = Neon, blurEnabled = false) {
            GlassButton(
                text = "Run One-Tap Device Health Scan",
                modifier = Modifier.fillMaxWidth().testTag("run_health_scan_button"),
                tint = Neon,
                icon = Icons.Default.HealthAndSafety
            ) {
                core.refreshRuntimeStatus()
                latest = core.diagnostics.runOneTapHealthScan()
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Runs real checks on RAM, battery, thermal status, storage, sensors, permissions, Shizuku, and connectivity.",
                color = Dim,
                fontSize = 11.sp
            )
        }

        latest?.let { report ->
            val statusColor = when (report.status) {
                OverallHealthStatus.HEALTHY -> Neon
                OverallHealthStatus.ATTENTION_NEEDED -> Amber
                OverallHealthStatus.ACTION_RECOMMENDED -> Danger
            }
            GlassCard(tint = statusColor, blurEnabled = false) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("OVERALL STATUS", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    AccentBadge(report.status.label, statusColor)
                }
                Spacer(Modifier.height(6.dp))
                Text(report.summary, color = Color.White, fontSize = 12.sp)
                Text("Scanned: ${formatDateTimeShort(report.timestampMs)}", color = Dim, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)

                if (report.detectedIssues.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("DETECTED ISSUES (${report.detectedIssues.size})", color = Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    report.detectedIssues.forEach { Text("• $it", color = Color.White, fontSize = 11.sp) }
                }
                if (report.unsupportedFeatures.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("UNSUPPORTED / RESTRICTED ON THIS DEVICE", color = Dim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    report.unsupportedFeatures.forEach { Text("• $it", color = Dim, fontSize = 11.sp) }
                }
                if (report.suggestedActions.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("SAFE SUGGESTED ACTIONS", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    report.suggestedActions.forEach { Text("• $it", color = Color.White, fontSize = 11.sp) }
                }
            }
        }

        if (history.isNotEmpty()) {
            GlassCard(tint = NeonCyan, blurEnabled = false) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("SCAN HISTORY (${history.size})", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = {
                        core.diagnostics.clearScanHistory()
                        latest = null
                    }) { Text("Clear", color = Danger, fontSize = 11.sp) }
                }
                history.take(8).forEach { h ->
                    DetailRow(formatDateTimeShort(h.timestampMs), "${h.status.label} · ${h.detectedIssues.size} issue(s)")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
