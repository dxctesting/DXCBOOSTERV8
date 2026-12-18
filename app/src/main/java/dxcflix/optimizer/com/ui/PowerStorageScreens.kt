package dxcflix.optimizer.com.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.analytics.RamIntelligenceReport
import dxcflix.optimizer.com.core.CoreEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

// =============================================================================
// E. BATTERY INTELLIGENCE
// =============================================================================
@Composable
fun BatteryIntelligenceScreen(core: CoreEngine, onBack: () -> Unit) {
    val bat by core.telemetryThermal.battery.collectAsStateWithLifecycle()
    val cfg by core.telemetryThermal.alertConfig.collectAsStateWithLifecycle()
    val lowBanner by core.telemetryThermal.lowBatteryBanner.collectAsStateWithLifecycle()
    val games by core.gameLibrary.games.collectAsStateWithLifecycle()
    val sessions = remember(games) {
        core.gameLibrary.allSessionRecords().filter { it.batteryBeforePercent >= 0 && it.batteryAfterPercent >= 0 }.take(8)
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            withContext(Dispatchers.IO) { core.telemetryThermal.captureSample() }
            delay(core.telemetryThermal.recommendedPollIntervalMs())
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Phase3Header(
            title = "Battery Intelligence",
            subtitle = "Live %, temperature, voltage, gaming impact & safe alerts",
            accent = Neon,
            onBack = onBack
        )

        lowBanner?.let { warn ->
            GlassCard(tint = Danger, blurEnabled = false) {
                AccentBadge("LOW BATTERY WARNING", Danger)
                Spacer(Modifier.height(4.dp))
                Text(warn, color = Color.White, fontSize = 12.sp)
            }
        }

        GlassCard(tint = Neon, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("REAL BATTERY TELEMETRY", color = Neon, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                AccentBadge(bat.chargingStatus, if (bat.chargingStatus == "Charging") NeonCyan else Neon)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Charge", if (bat.percent >= 0) "${bat.percent}%" else "N/A", Neon, Modifier.weight(1f))
                MetricTile("Temp", if (bat.tempC > 0f) String.format(Locale.US, "%.1f°C", bat.tempC) else "N/A", if (bat.tempC >= 40f) Danger else NeonOrange, Modifier.weight(1f))
                MetricTile("Voltage", if (bat.voltageMv > 0) "${bat.voltageMv} mV" else "N/A", NeonCyan, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            DetailRow("Power Source", bat.pluggedSource)
            DetailRow("Android Reported Health", bat.healthLabel)
            Spacer(Modifier.height(6.dp))
            Text(
                "Honesty Note: DXCBOOSTER monitors real Android battery sensors and alerts you safely. Software cannot repair battery health or increase physical battery capacity.",
                color = Dim,
                fontSize = 10.sp
            )
        }

        // Configurable Alerts & Monitoring Controls
        GlassCard(tint = NeonYellow, blurEnabled = false) {
            ToggleHeader(
                title = "Battery & Thermal Monitoring",
                subtitle = "Enable live threshold checks and optional low-battery alerts",
                checked = cfg.monitoringEnabled,
                enabled = true,
                accent = NeonYellow
            ) { on -> core.telemetryThermal.updateAlertConfig { it.copy(monitoringEnabled = on) } }
            Spacer(Modifier.height(8.dp))
            Text("Low Battery Alert Threshold: ${cfg.lowBatteryAlertPercent}%", color = Color.White, fontSize = 12.sp)
            Slider(
                value = cfg.lowBatteryAlertPercent.toFloat(),
                onValueChange = { v -> core.telemetryThermal.updateAlertConfig { it.copy(lowBatteryAlertPercent = v.toInt()) } },
                valueRange = 10f..35f,
                colors = SliderDefaults.colors(thumbColor = NeonYellow, activeTrackColor = NeonYellow)
            )
            ToggleHeader(
                title = "Alert Notifications",
                subtitle = "Post Android notification on low battery or overheating (when permitted)",
                checked = cfg.notificationsEnabled,
                enabled = cfg.monitoringEnabled,
                accent = NeonCyan
            ) { on -> core.telemetryThermal.updateAlertConfig { it.copy(notificationsEnabled = on) } }
        }

        // Gaming Session Battery Impact
        GlassCard(tint = NeonOrange, blurEnabled = false) {
            Text("GAMING SESSION BATTERY IMPACT", color = NeonOrange, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            if (sessions.isEmpty()) {
                Text("Play a tracked gaming session to observe real before/after battery drain per game.", color = Dim, fontSize = 12.sp)
            } else {
                sessions.forEach { s ->
                    val diff = s.batteryAfterPercent - s.batteryBeforePercent
                    DetailRow(
                        "${s.gameName.ifBlank { s.pkg }} (${formatDurationShort(s.durationMs)})",
                        "${s.batteryBeforePercent}%→${s.batteryAfterPercent}% (${diff}%)"
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// =============================================================================
// F. SAFE THERMAL CONTROL ENGINE (Zero Spoofing / Zero Bypass)
// =============================================================================
@Composable
fun ThermalControlScreen(core: CoreEngine, onBack: () -> Unit) {
    val state by core.telemetryThermal.thermalState.collectAsStateWithLifecycle()
    val cfg by core.telemetryThermal.alertConfig.collectAsStateWithLifecycle()
    val history by core.telemetryThermal.thermalHistory.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        while (isActive) {
            withContext(Dispatchers.IO) { core.telemetryThermal.captureSample() }
            delay(core.telemetryThermal.recommendedPollIntervalMs())
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Phase3Header(
            title = "Safe Thermal Control Engine",
            subtitle = "Real thermal sensors, alerts & automatic App Cooling Mode",
            accent = NeonOrange,
            onBack = onBack
        )

        state.activeAlertBanner?.let { alert ->
            GlassCard(tint = Danger, blurEnabled = false) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Danger)
                    Text("THERMAL ALERT", color = Danger, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(alert, color = Color.White, fontSize = 12.sp)
            }
        }

        GlassCard(tint = if (state.isOverheating) Danger else NeonOrange, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("LIVE THERMAL SENSORS", color = NeonOrange, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                AccentBadge(
                    if (state.appCoolingModeActive) "App Cooling ON" else "Status: ${state.thermalStatus}",
                    if (state.appCoolingModeActive) Amber else Neon
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Battery", if (state.batteryTempC > 0f) String.format(Locale.US, "%.1f°C", state.batteryTempC) else "N/A", NeonOrange, Modifier.weight(1f))
                MetricTile("CPU Zone", state.cpuTempC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "Restricted", NeonCyan, Modifier.weight(1f))
                MetricTile("GPU Zone", state.gpuTempC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "Restricted", NeonPurple, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Safety Guarantee: DXCBOOSTER NEVER disables Android thermal safeguards, NEVER bypasses thermal throttling, and NEVER spoofs thermal status.",
                color = Neon,
                fontSize = 10.5.sp
            )
        }

        GlassCard(tint = Amber, blurEnabled = false) {
            ToggleHeader(
                title = "Automatic App Cooling Mode",
                subtitle = "Slows DXCBOOSTER's own polling & visual overhead automatically when overheating",
                checked = cfg.autoCoolingModeEnabled,
                enabled = true,
                accent = Amber
            ) { on -> core.telemetryThermal.updateAlertConfig { it.copy(autoCoolingModeEnabled = on) } }
            Spacer(Modifier.height(8.dp))
            Text(String.format(Locale.US, "Temperature Alert Limit: %.1f°C", cfg.thermalAlertTempC), color = Color.White, fontSize = 12.sp)
            Slider(
                value = cfg.thermalAlertTempC,
                onValueChange = { v -> core.telemetryThermal.updateAlertConfig { it.copy(thermalAlertTempC = v) } },
                valueRange = 37f..45f,
                colors = SliderDefaults.colors(thumbColor = NeonOrange, activeTrackColor = NeonOrange)
            )
        }

        TelemetryLineChart(
            title = "RECORDED THERMAL HISTORY (°C)",
            values = history.map { it.batteryTempC },
            unit = "°C",
            accent = NeonOrange
        )

        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("SAFE RECOMMENDATIONS", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (history.isNotEmpty()) {
                    TextButton(onClick = { core.telemetryThermal.clearThermalHistory() }) {
                        Text("Clear History", color = Dim, fontSize = 11.sp)
                    }
                }
            }
            state.recommendations.forEach { rec ->
                Text("• $rec", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(vertical = 3.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// =============================================================================
// G. ADVANCED RAM INTELLIGENCE (With Protected Apps & Deep Force Stop)
// =============================================================================
@Composable
fun RamIntelligenceScreen(
    core: CoreEngine,
    onOpenProtectedApps: () -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<RamIntelligenceReport?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDeepStop by remember { mutableStateOf(false) }
    val notices by core.performanceEngine.notices.collectAsStateWithLifecycle()

    fun refresh() {
        scope.launch { report = core.ramStorageBenchmark.inspectRam() }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Phase3Header(
            title = "Advanced RAM Intelligence",
            subtitle = "Real memory pressure, protected apps & Deep Force Stop",
            accent = NeonCyan,
            onBack = onBack,
            trailing = {
                IconButton(onClick = { refresh() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh RAM", tint = NeonCyan)
                }
            }
        )

        val r = report
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("MEMORY PRESSURE", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                AccentBadge(
                    if (r?.lowMemoryPressure == true) "Low Memory Pressure" else "Normal Pressure",
                    if (r?.lowMemoryPressure == true) Danger else Neon
                )
            }
            Spacer(Modifier.height(10.dp))
            SegmentedCapacityBar(usedFraction = (r?.usedPercent ?: 0) / 100f, accent = NeonCyan)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Used", r?.let { "${it.usedMb} MB" } ?: "-", NeonOrange, Modifier.weight(1f))
                MetricTile("Available", r?.let { "${it.freeMb} MB" } ?: "-", Neon, Modifier.weight(1f))
                MetricTile("Total", r?.let { "${it.totalMb} MB" } ?: "-", NeonCyan, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = "Safe Clean",
                    modifier = Modifier.weight(1f).testTag("ram_safe_clean_btn"),
                    tint = Neon,
                    enabled = !busy,
                    icon = Icons.Default.CleaningServices
                ) {
                    scope.launch {
                        busy = true
                        val prevDeep = core.store.config.value.deepClean
                        core.store.update { it.copy(deepClean = false) }
                        core.performanceEngine.cleanNow()
                        core.store.update { it.copy(deepClean = prevDeep) }
                        refresh()
                        busy = false
                    }
                }
                GlassButton(
                    text = "Protected (${r?.protectedCount ?: 0})",
                    modifier = Modifier.weight(1f).testTag("ram_protected_apps_btn"),
                    tint = NeonPurple,
                    icon = Icons.Default.Security,
                    onClick = onOpenProtectedApps
                )
            }
            Spacer(Modifier.height(8.dp))
            GlassButton(
                text = "Deep Force Stop (Excludes Protected Apps)",
                modifier = Modifier.fillMaxWidth().testTag("ram_deep_force_stop_btn"),
                tint = Danger,
                enabled = !busy,
                icon = Icons.Default.Warning
            ) { confirmDeepStop = true }

            notices["clean"]?.text?.let { msg ->
                Spacer(Modifier.height(6.dp))
                AccentBadge(msg, NeonCyan)
            }
            Spacer(Modifier.height(6.dp))
            Text("Real before/after Android ActivityManager readings are logged — never fake RAM cleanup claims.", color = Dim, fontSize = 10.sp)
        }

        if (r != null) {
            GlassCard(tint = ElectricBlue, blurEnabled = false) {
                Text("BACKGROUND PROCESSES (${r.visibleRunningApps.size})", color = ElectricBlue, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(r.visibilityNote, color = Dim, fontSize = 11.sp, modifier = Modifier.padding(vertical = 4.dp))
                if (r.visibleRunningApps.isEmpty()) {
                    Text("No third-party background packages exposed under current Android sandbox.", color = Dim, fontSize = 11.sp)
                } else {
                    r.visibleRunningApps.take(15).forEach { pkg ->
                        Text("• $pkg", color = Color.White, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                    }
                }
            }

            GlassCard(tint = Neon, blurEnabled = false) {
                Text("SAFE MEMORY RECOMMENDATIONS", color = Neon, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                r.recommendations.forEach { rec ->
                    Text("• $rec", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(vertical = 3.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (confirmDeepStop) {
        AlertDialog(
            onDismissRequest = { confirmDeepStop = false },
            containerColor = Color(0xF5080B12),
            title = { Text("Confirm Deep Force Stop", color = Danger, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Deep Force Stop uses Shizuku to stop non-protected third-party background apps. Protected Apps (${core.store.config.value.whitelist.size}) and system/DXCBOOSTER packages are strictly excluded. Proceed?",
                    color = Color.White,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeepStop = false
                    scope.launch {
                        busy = true
                        val prevDeep = core.store.config.value.deepClean
                        core.store.update { it.copy(deepClean = true) }
                        core.performanceEngine.cleanNow()
                        core.store.update { it.copy(deepClean = prevDeep) }
                        refresh()
                        busy = false
                    }
                }) { Text("Run Deep Force Stop", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeepStop = false }) { Text("Cancel", color = Dim) }
            }
        )
    }
}

// =============================================================================
// H. STORAGE INTELLIGENCE (StatFs + UsageAccess + Zero-Permission SAF Picker)
// =============================================================================
@Composable
fun StorageIntelligenceScreen(core: CoreEngine, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val overview by core.ramStorageBenchmark.storageOverview.collectAsStateWithLifecycle()
    val appStorage by core.ramStorageBenchmark.appStorageList.collectAsStateWithLifecycle()
    val safFiles by core.ramStorageBenchmark.safLargeFiles.collectAsStateWithLifecycle()

    var hasUsage by remember { mutableStateOf(core.permissions.hasUsageStatsAccess()) }
    var scanningSaf by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDelete by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            scope.launch {
                scanningSaf = true
                selectedUris = emptySet()
                val found = core.ramStorageBenchmark.scanSafFolderForLargeFiles(uri, minBytes = 10L * 1024L * 1024L)
                scanningSaf = false
                if (found.isEmpty()) {
                    Toast.makeText(context, "No files ≥ 10 MB found in selected folder.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        hasUsage = core.permissions.hasUsageStatsAccess()
        core.ramStorageBenchmark.refreshStorageBreakdown()
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Phase3Header(
            title = "Storage Intelligence",
            subtitle = "Real StatFs capacity, app cache insights & SAF folder cleaner",
            accent = NeonPurple,
            onBack = onBack,
            trailing = {
                IconButton(onClick = {
                    hasUsage = core.permissions.hasUsageStatsAccess()
                    scope.launch { core.ramStorageBenchmark.refreshStorageBreakdown() }
                }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh storage", tint = NeonPurple)
                }
            }
        )

        GlassCard(tint = NeonPurple, blurEnabled = false) {
            Text("INTERNAL STORAGE (StatFs)", color = NeonPurple, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            SegmentedCapacityBar(usedFraction = overview.usedPercent / 100f, accent = if (overview.usedPercent >= 90) Danger else NeonPurple)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Total", String.format(Locale.US, "%.1f GB", overview.totalGb), NeonCyan, Modifier.weight(1f))
                MetricTile("Used", String.format(Locale.US, "%.1f GB", overview.usedGb), NeonOrange, Modifier.weight(1f))
                MetricTile("Available", String.format(Locale.US, "%.1f GB", overview.availableGb), Neon, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Text("${overview.usedPercent}% used · Keep at least 10% free for smooth game updates and shader compilation.", color = Dim, fontSize = 11.sp)
        }

        // Per-App & Cache Storage via Usage Access
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Text("APP & CACHE STORAGE", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            if (!hasUsage) {
                Text(
                    "Grant Usage Access so Android's StorageStatsManager can display per-app & cache sizes (no broad storage permission needed).",
                    color = Dim,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                GlassButton(
                    text = "Open Usage Access Settings",
                    modifier = Modifier.fillMaxWidth(),
                    tint = NeonCyan,
                    icon = Icons.Default.Settings
                ) { core.permissions.openUsageAccessSettings(context) }
            } else if (appStorage.isEmpty()) {
                Text("Scanning installed app storage stats…", color = Dim, fontSize = 11.sp)
            } else {
                appStorage.take(12).forEach { app ->
                    DetailRow(
                        app.label,
                        "${formatBytesShort(app.totalBytes)} (cache ${formatBytesShort(app.cacheBytes)})"
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("To clear another app's private cache safely on Android 11+, use Android's App Info → Storage screen.", color = Dim, fontSize = 10.sp)
            }
        }

        // SAF Large File Discovery (Explicit User Folder Selection + Explicit Confirmation Before Deletion)
        GlassCard(tint = NeonOrange, blurEnabled = false) {
            Text("LARGE FILE DISCOVERY (SAF PICKER)", color = NeonOrange, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Pick a specific folder (e.g. Downloads) via Android's safe Storage Access Framework to inspect files ≥ 10 MB. Files are NEVER deleted unless you select and confirm.",
                color = Dim,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            GlassButton(
                text = if (scanningSaf) "Scanning Selected Folder…" else "Choose Folder to Scan (≥ 10 MB)",
                modifier = Modifier.fillMaxWidth().testTag("saf_pick_folder_button"),
                tint = NeonOrange,
                enabled = !scanningSaf,
                icon = Icons.Default.FolderOpen
            ) { folderPicker.launch(null) }

            if (safFiles.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Found ${safFiles.size} large file(s) — tap to select:", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                safFiles.take(15).forEach { f ->
                    val checked = f.uriString in selectedUris
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (checked) Danger.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f))
                            .border(1.dp, if (checked) Danger else Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                            .clickable {
                                selectedUris = if (checked) selectedUris - f.uriString else selectedUris + f.uriString
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { c ->
                                selectedUris = if (c) selectedUris + f.uriString else selectedUris - f.uriString
                            },
                            colors = CheckboxDefaults.colors(checkedColor = Danger)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(f.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(f.relativePath, color = Dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(formatBytesShort(f.sizeBytes), color = NeonOrange, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                    }
                }
                if (selectedUris.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    GlassButton(
                        text = "Delete ${selectedUris.size} Selected File(s)",
                        modifier = Modifier.fillMaxWidth().testTag("saf_delete_selected_btn"),
                        tint = Danger,
                        icon = Icons.Default.Delete
                    ) { confirmDelete = true }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (confirmDelete) {
        val totalBytes = safFiles.filter { it.uriString in selectedUris }.sumOf { it.sizeBytes }
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Color(0xF5080B12),
            title = { Text("Delete Selected Files?", color = Danger, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Permanently delete ${selectedUris.size} explicitly selected file(s) (${formatBytesShort(totalBytes)}) from your chosen folder?",
                    color = Color.White,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val toDelete = selectedUris
                    confirmDelete = false
                    scope.launch {
                        val (ok, fail) = core.ramStorageBenchmark.deleteSelectedSafFiles(toDelete)
                        selectedUris = emptySet()
                        Toast.makeText(context, "Deleted $ok file(s)${if (fail > 0) " ($fail failed)" else ""}", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Delete Permanently", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = Dim) }
            }
        )
    }
}
