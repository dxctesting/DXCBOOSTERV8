package dxcflix.optimizer.com.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.gaming.GameSessionRecord
import dxcflix.optimizer.com.service.NetworkMonitorOverlayService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

// =============================================================================
// A. LIVE PERFORMANCE TIMELINE
// =============================================================================
@Composable
fun LiveTimelineScreen(core: CoreEngine, onBack: () -> Unit) {
    val samples by core.telemetryThermal.timeline.collectAsStateWithLifecycle()
    val thermalState by core.telemetryThermal.thermalState.collectAsStateWithLifecycle()
    val activeSession by core.sessionDetector.activeSession.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        while (isActive) {
            withContext(Dispatchers.IO) { core.telemetryThermal.captureSample() }
            delay(core.telemetryThermal.recommendedPollIntervalMs())
        }
    }

    val latest = samples.lastOrNull()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Phase3Header(
            title = "Live Performance Timeline",
            subtitle = "Real Android RAM, battery, thermal, CPU & refresh readings",
            accent = NeonCyan,
            onBack = onBack,
            trailing = {
                IconButton(
                    onClick = { core.telemetryThermal.clearTimeline() },
                    modifier = Modifier.testTag("clear_timeline_button")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear timeline", tint = Dim)
                }
            }
        )

        if (thermalState.appCoolingModeActive) {
            GlassCard(tint = Amber, blurEnabled = false) {
                AccentBadge("APP COOLING MODE ACTIVE (6s polling)", Amber)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Device temperature is elevated. DXCBOOSTER automatically slowed background sampling to minimize app-side heat.",
                    color = Color.White,
                    fontSize = 11.sp
                )
            }
        }

        // Real measurements summary grid
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("REAL LIVE SENSORS", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                AccentBadge(
                    activeSession?.let { "Session: ${it.name}" } ?: "No Active Game",
                    if (activeSession != null) Neon else Dim
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(
                    "RAM Used",
                    latest?.let { "${it.ramUsedPercent}%" } ?: "-",
                    NeonCyan,
                    Modifier.weight(1f)
                )
                MetricTile(
                    "Available RAM",
                    latest?.let { String.format(Locale.US, "%.2f GB", it.ramFreeGb) } ?: "-",
                    Neon,
                    Modifier.weight(1f)
                )
                MetricTile(
                    "Battery",
                    latest?.let { if (it.batteryPercent >= 0) "${it.batteryPercent}%" else "N/A" } ?: "-",
                    NeonYellow,
                    Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(
                    "Battery Temp",
                    latest?.let { if (it.batteryTempC > 0f) String.format(Locale.US, "%.1f°C", it.batteryTempC) else "N/A" } ?: "-",
                    if ((latest?.batteryTempC ?: 0f) >= 40f) Danger else NeonOrange,
                    Modifier.weight(1f)
                )
                MetricTile(
                    "Thermal",
                    latest?.thermalStatus ?: "-",
                    if ((latest?.thermalCode ?: 0) >= 2) Amber else Neon,
                    Modifier.weight(1f)
                )
                MetricTile(
                    "Refresh Rate",
                    latest?.let { if (it.refreshRateHz > 0f) "${it.refreshRateHz.toInt()} Hz" else "N/A" } ?: "-",
                    NeonPurple,
                    Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(
                    "CPU Info",
                    latest?.let {
                        if (it.cpuGhz > 0f) String.format(Locale.US, "%dc · %.2fGHz", it.cores, it.cpuGhz)
                        else "${it.cores} cores (clock restricted)"
                    } ?: "-",
                    ElectricBlue,
                    Modifier.weight(1.3f)
                )
                MetricTile(
                    "Network",
                    latest?.networkStatus ?: "-",
                    NeonCyan,
                    Modifier.weight(0.9f)
                )
                MetricTile(
                    "Session",
                    latest?.let { if (it.sessionDurationSec > 0) formatDurationShort(it.sessionDurationSec * 1000L) else "Idle" } ?: "Idle",
                    NeonPink,
                    Modifier.weight(0.8f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Only genuine Android OS metrics are displayed. FPS, restricted CPU clocks, and game-server ping are never invented.",
                color = Dim,
                fontSize = 10.sp
            )
        }

        // Real Timeline Charts
        TelemetryLineChart(
            title = "RAM USAGE TIMELINE (%)",
            values = samples.map { it.ramUsedPercent.toFloat() },
            unit = "%",
            accent = NeonCyan,
            minFloor = 0f,
            maxCeil = 100f
        )

        TelemetryLineChart(
            title = "BATTERY TEMPERATURE TIMELINE (°C)",
            values = samples.map { it.batteryTempC }.filter { it > 0f },
            unit = "°C",
            accent = NeonOrange
        )

        TelemetryLineChart(
            title = "BATTERY LEVEL TIMELINE (%)",
            values = samples.map { it.batteryPercent.toFloat() }.filter { it >= 0f },
            unit = "%",
            accent = Neon,
            minFloor = 0f,
            maxCeil = 100f
        )

        Spacer(Modifier.height(8.dp))
    }
}

// =============================================================================
// B. GAMING SESSION HISTORY 2.0
// =============================================================================
@Composable
fun SessionHistory2Screen(core: CoreEngine, onBack: () -> Unit) {
    val games by core.gameLibrary.games.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var modeFilter by rememberSaveable { mutableStateOf<PerformanceMode?>(null) }
    var floatingOnly by rememberSaveable { mutableStateOf(false) }
    var expandedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }

    val allRecords = remember(games) { core.gameLibrary.allSessionRecords() }
    val filtered = remember(allRecords, query, modeFilter, floatingOnly) {
        val q = query.trim().lowercase()
        allRecords.filter { r ->
            val matchQuery = q.isEmpty() || r.gameName.lowercase().contains(q) || r.pkg.lowercase().contains(q)
            val matchMode = modeFilter == null || r.performanceMode == modeFilter
            val matchFloat = !floatingOnly || r.floatingUsed
            matchQuery && matchMode && matchFloat
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Phase3Header(
            title = "Gaming Session History 2.0",
            subtitle = "${allRecords.size} recorded session(s) · Before/After metrics",
            accent = NeonYellow,
            onBack = onBack,
            trailing = {
                if (allRecords.isNotEmpty()) {
                    IconButton(
                        onClick = { confirmClearAll = true },
                        modifier = Modifier.testTag("clear_all_sessions_button")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear all sessions", tint = Danger)
                    }
                }
            }
        )

        // Search & Filter card
        GlassCard(tint = NeonYellow, blurEnabled = false) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().testTag("session_search_input"),
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = NeonYellow) },
                placeholder = { Text("Search by game name or package…", color = Dim, fontSize = 12.sp) }
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterPill("All Modes", modeFilter == null, NeonYellow) { modeFilter = null }
                PerformanceMode.entries.forEach { m ->
                    FilterPill(m.name, modeFilter == m, Neon) { modeFilter = m }
                }
                FilterPill("Floating Used", floatingOnly, NeonPurple) { floatingOnly = !floatingOnly }
            }
        }

        if (filtered.isEmpty()) {
            GlassCard(tint = Dim, blurEnabled = false) {
                Text("No gaming sessions recorded yet", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Launch any game from Gaming Library 2.0 or enable Auto Game Session to record real before/after battery, RAM, thermal, and network session logs.",
                    color = Dim,
                    fontSize = 12.sp
                )
            }
        } else {
            filtered.forEach { rec ->
                SessionHistoryCard(
                    rec = rec,
                    expanded = expandedId == rec.id,
                    onToggleExpand = { expandedId = if (expandedId == rec.id) null else rec.id },
                    onDelete = { core.gameLibrary.deleteSessionRecord(rec.pkg, rec.id) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = Color(0xF5080B12),
            title = { Text("Clear All Session History?", color = Danger, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
            text = { Text("This permanently deletes all ${allRecords.size} recorded gaming session logs.", color = Color.White, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAll = false
                    core.gameLibrary.clearAllSessionHistory()
                }) { Text("Clear All", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) { Text("Cancel", color = Dim) }
            }
        )
    }
}

@Composable
private fun SessionHistoryCard(
    rec: GameSessionRecord,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onDelete: () -> Unit
) {
    val batDelta = if (rec.batteryBeforePercent >= 0 && rec.batteryAfterPercent >= 0) {
        rec.batteryAfterPercent - rec.batteryBeforePercent
    } else null

    GlassCard(tint = NeonCyan, blurEnabled = false) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    rec.gameName.ifBlank { rec.pkg },
                    color = Color.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${formatDateTimeShort(rec.startedAtMs)} · ${formatDurationShort(rec.durationMs)}",
                    color = Dim,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_session_${rec.id}")
            ) {
                Icon(Icons.Default.Delete, contentDescription = "Delete session", tint = Danger)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AccentBadge("Mode: ${rec.performanceMode.name}", Neon)
            if (batDelta != null) AccentBadge("Bat: ${rec.batteryBeforePercent}%→${rec.batteryAfterPercent}% (${batDelta}%)", if (batDelta <= -10) NeonOrange else NeonYellow)
            if (rec.peakTempC > 0f) AccentBadge(String.format(Locale.US, "Peak %.1f°C", rec.peakTempC), if (rec.peakTempC >= 41f) Danger else NeonOrange)
            if (rec.floatingUsed) AccentBadge("Floating Used", NeonPurple)
        }
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF050810))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("BEFORE / AFTER COMPARISON", color = NeonCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                DetailRow("Window", "${formatDateTimeShort(rec.startedAtMs)} → ${formatDateTimeShort(rec.endedAtMs)}")
                DetailRow(
                    "Battery",
                    if (rec.batteryBeforePercent >= 0 && rec.batteryAfterPercent >= 0) "${rec.batteryBeforePercent}% → ${rec.batteryAfterPercent}%"
                    else "Unavailable"
                )
                DetailRow(
                    "Thermal",
                    "Start ${String.format(Locale.US, "%.1f°C", rec.startTempC)} · Peak ${String.format(Locale.US, "%.1f°C", rec.peakTempC)} (${rec.thermalStatus})"
                )
                DetailRow(
                    "Free RAM",
                    if (rec.ramFreeBeforeMb > 0L || rec.ramFreeAfterMb > 0L) "${rec.ramFreeBeforeMb} MB → ${rec.ramFreeAfterMb} MB"
                    else "Unavailable"
                )
                DetailRow(
                    "Network",
                    "${rec.networkStatus} · Endpoint Latency: ${rec.avgLatencyMs?.let { "${it} ms" } ?: "Not measured"}"
                )
                DetailRow("Floating Panel", if (rec.floatingUsed) "Active during session" else "Off")
            }
        }
    }
}

// =============================================================================
// C & D. NETWORK STABILITY LAB + FLOATING NETWORK MONITOR OVERLAY
// =============================================================================
@Composable
fun NetworkStabilityLabScreen(core: CoreEngine, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap by core.networkLab.snapshot.collectAsStateWithLifecycle()
    val history by core.networkLab.history.collectAsStateWithLifecycle()
    val ovCfg by core.networkLab.overlayConfig.collectAsStateWithLifecycle()
    val testing by core.networkLab.testing.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { core.networkLab.refreshSnapshot() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Phase3Header(
            title = "Network Stability Lab",
            subtitle = "Real TCP endpoint latency, jitter, loss & floating widget",
            accent = ElectricBlue,
            onBack = onBack,
            trailing = {
                IconButton(onClick = { core.networkLab.refreshSnapshot() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh network", tint = ElectricBlue)
                }
            }
        )

        // Live Connectivity & Wi-Fi Info
        GlassCard(tint = ElectricBlue, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("LIVE CONNECTION", color = ElectricBlue, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                AccentBadge(if (snap.connected) snap.transportType else "Offline", if (snap.connected) Neon else Danger)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Link Speed", snap.wifiLinkSpeedMbps?.let { "$it Mbps" } ?: "N/A", NeonCyan, Modifier.weight(1f))
                MetricTile("Wi-Fi Band", snap.wifiFrequencyMhz?.let { if (it >= 4900) "5 GHz" else "2.4 GHz" } ?: "N/A", NeonPurple, Modifier.weight(1f))
                MetricTile("Signal", snap.signalRssiDbm?.let { "$it dBm" } ?: "Restricted", Neon, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Text(snap.detailNote, color = Dim, fontSize = 11.sp)
        }

        // Endpoint Selection & Multi-Probe Test
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Text("TEST ENDPOINT PROBE", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Segments(
                options = core.networkLab.endpoints.map { it.id to it.host },
                selected = ovCfg.endpointId,
                enabled = !testing,
                accent = NeonCyan,
                onSelect = { core.networkLab.selectEndpoint(it) }
            )
            Spacer(Modifier.height(10.dp))
            GlassButton(
                text = if (testing) "Running 8 TCP Probes…" else "Run Stability Test (${core.networkLab.selectedEndpoint().host})",
                modifier = Modifier.fillMaxWidth().testTag("run_network_test_button"),
                tint = NeonCyan,
                enabled = !testing,
                icon = Icons.Default.NetworkCheck
            ) {
                scope.launch { core.networkLab.runStabilityTest() }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Honesty Note: Measured TCP latency to a test endpoint is NOT necessarily the ping to a specific game server. DXCBOOSTER cannot reduce mobile carrier or game-server ping.",
                color = Amber,
                fontSize = 10.5.sp
            )

            history.firstOrNull()?.let { latest ->
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("Avg Latency", latest.avgLatencyMs?.let { "${it} ms" } ?: "N/A", Neon, Modifier.weight(1f))
                    MetricTile("Jitter", latest.jitterMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "N/A", NeonCyan, Modifier.weight(1f))
                    MetricTile("Packet Loss", String.format(Locale.US, "%.0f%%", latest.packetLossPercent), if (latest.packetLossPercent > 0f) Danger else Neon, Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                AccentBadge("Stability: ${latest.stabilityLabel} (${latest.probesSucceeded}/${latest.probesSent} ok)", ElectricBlue)
            }
        }

        // Section D: Floating Network Monitor Overlay Controls
        GlassCard(tint = NeonPurple, blurEnabled = false) {
            ToggleHeader(
                title = "Floating Network Monitor",
                subtitle = "Touch-through floating pill showing live network type, latency, jitter & loss (defaults OFF)",
                checked = ovCfg.enabled,
                enabled = true,
                accent = NeonPurple
            ) { on ->
                if (on && !core.permissions.canDrawOverlays()) {
                    Toast.makeText(context, "Grant Display Over Other Apps permission first.", Toast.LENGTH_SHORT).show()
                    core.permissions.openOverlaySettings(context)
                } else {
                    core.networkLab.updateOverlayConfig { it.copy(enabled = on) }
                    if (on) NetworkMonitorOverlayService.start(context)
                    else NetworkMonitorOverlayService.stop(context)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Widget Size: ${(ovCfg.scale * 100).toInt()}%", color = Color.White, fontSize = 12.sp)
            Slider(
                value = ovCfg.scale,
                onValueChange = { v ->
                    core.networkLab.updateOverlayConfig { it.copy(scale = v) }
                    if (ovCfg.enabled) NetworkMonitorOverlayService.refreshStyle(context)
                },
                valueRange = 0.75f..1.35f,
                colors = SliderDefaults.colors(thumbColor = NeonPurple, activeTrackColor = NeonPurple)
            )
            Text("Transparency: ${(ovCfg.alpha * 100).toInt()}%", color = Color.White, fontSize = 12.sp)
            Slider(
                value = ovCfg.alpha,
                onValueChange = { v ->
                    core.networkLab.updateOverlayConfig { it.copy(alpha = v) }
                    if (ovCfg.enabled) NetworkMonitorOverlayService.refreshStyle(context)
                },
                valueRange = 0.40f..1.0f,
                colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = NeonCyan)
            )
            Text("Drag the floating pill anywhere on screen — position saves automatically.", color = Dim, fontSize = 10.sp)
        }

        // Connection History Chart & List
        if (history.size >= 2) {
            TelemetryLineChart(
                title = "ENDPOINT LATENCY HISTORY (ms)",
                values = history.reversed().mapNotNull { it.avgLatencyMs?.toFloat() },
                unit = "ms",
                accent = ElectricBlue,
                minFloor = 0f
            )
        }

        if (history.isNotEmpty()) {
            GlassCard(tint = ElectricBlue, blurEnabled = false) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("TEST HISTORY (${history.size})", color = ElectricBlue, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { core.networkLab.clearHistory() }) {
                        Text("Clear", color = Danger, fontSize = 11.sp)
                    }
                }
                history.take(10).forEach { r ->
                    DetailRow(
                        "${formatDateTimeShort(r.timestampMs)} · ${r.transportType}",
                        "${r.avgLatencyMs?.let { "${it}ms" } ?: "Fail"} · J:${r.jitterMs?.let { String.format(Locale.US, "%.1f", it) } ?: "-"} · L:${r.packetLossPercent.toInt()}%"
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun FilterPill(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
            .border(1.dp, if (selected) accent else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) accent else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Dim, fontSize = 11.sp, modifier = Modifier.padding(end = 8.dp))
        Text(value, color = Color.White, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
