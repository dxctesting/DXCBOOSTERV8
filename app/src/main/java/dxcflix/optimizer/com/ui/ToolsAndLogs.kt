package dxcflix.optimizer.com.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DeviceThermostat
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartButton
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.core.Booster
import dxcflix.optimizer.com.core.Config
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.Dns
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.service.GameGuardService
import kotlinx.coroutines.launch

private enum class ToolsSubView {
    HUB, TIMELINE, SESSIONS, NETWORK_LAB, BATTERY, THERMAL, RAM, STORAGE, BENCHMARK, DIAGNOSTICS, SENSORS, CONTROLLERS, HEALTH_SCAN,
    AUTOMATION, ADVISOR, REPORTS, SAFE_MODE, BACKUP_SHARE, THEME_STUDIO, CLOUD_PLUGINS
}

@Composable
internal fun ToolsPage(
    core: CoreEngine,
    c: Config,
    idle: Boolean,
    busy: String? = null,
    onRequestNotifications: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenHelpAbout: () -> Unit = {},
    pick: (Picker) -> Unit
) {
    var subView by rememberSaveable { mutableStateOf(ToolsSubView.HUB) }

    AnimatedContent(
        targetState = subView,
        transitionSpec = {
            val entering = targetState != ToolsSubView.HUB
            val dir = if (entering) 1 else -1
            (slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 430f),
                initialOffsetX = { full -> dir * (full / 5) }
            ) + fadeIn(tween(200, easing = FastOutSlowInEasing)) + scaleIn(
                initialScale = 0.975f,
                animationSpec = tween(210, easing = FastOutSlowInEasing)
            )).togetherWith(
                slideOutHorizontally(
                    animationSpec = tween(160, easing = FastOutSlowInEasing),
                    targetOffsetX = { full -> -dir * (full / 6) }
                ) + fadeOut(tween(130))
            )
        },
        label = "toolsSubView"
    ) { view ->
        when (view) {
            ToolsSubView.HUB -> ToolsHubContent(
                core = core,
                c = c,
                idle = idle,
                busy = busy,
                onRequestNotifications = onRequestNotifications,
                onOpenGuide = onOpenGuide,
                onOpenHelpAbout = onOpenHelpAbout,
                pick = pick,
                onOpenSubView = { subView = it }
            )
            ToolsSubView.TIMELINE -> LiveTimelineScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.SESSIONS -> SessionHistory2Screen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.NETWORK_LAB -> NetworkStabilityLabScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.BATTERY -> BatteryIntelligenceScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.THERMAL -> ThermalControlScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.RAM -> RamIntelligenceScreen(
                core = core,
                onOpenProtectedApps = { pick(Picker.WHITELIST) },
                onBack = { subView = ToolsSubView.HUB }
            )
            ToolsSubView.STORAGE -> StorageIntelligenceScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.BENCHMARK -> RealBenchmarkScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.DIAGNOSTICS -> DiagnosticLabScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.SENSORS -> SensorLabScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.CONTROLLERS -> ControllerCenterScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.HEALTH_SCAN -> HealthScanScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.AUTOMATION -> AutomationStudioScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.ADVISOR -> PerformanceAdvisorScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.REPORTS -> ReportStudioScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.SAFE_MODE -> SafeModeRecoveryScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.BACKUP_SHARE -> BackupAndShareScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.THEME_STUDIO -> ThemeStudioScreen(core) { subView = ToolsSubView.HUB }
            ToolsSubView.CLOUD_PLUGINS -> CloudAndPluginScreen(core) { subView = ToolsSubView.HUB }
        }
    }
}

@Composable
private fun ToolsHubContent(
    core: CoreEngine,
    c: Config,
    idle: Boolean,
    busy: String?,
    onRequestNotifications: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenHelpAbout: () -> Unit,
    pick: (Picker) -> Unit,
    onOpenSubView: (ToolsSubView) -> Unit
) {
    val booster = core.performanceEngine
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ping by rememberSaveable { mutableStateOf("Not tested") }
    var pinging by rememberSaveable { mutableStateOf(false) }
    val thermalState by core.telemetryThermal.thermalState.collectAsStateWithLifecycle()
    val netOvCfg by core.networkLab.overlayConfig.collectAsStateWithLifecycle()
    val safeState by core.safeBackupShare.safeMode.collectAsStateWithLifecycle()
    val ruleCount by core.automation.rules.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Phase 4 Automation, Hybrid Advisor & Studio Hub
        GlassCard(modifier = Modifier.staggeredReveal(0), tint = NeonCyan, blurEnabled = false) {
            Text(
                "AUTOMATION, ADVISOR & STUDIO",
                color = NeonCyan,
                fontFamily = SpaceGroteskFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Rules with floating color-wave alerts, Hybrid Gemini + Offline Advisor, PDF/PNG reports, Safe Mode & Theme Studio.",
                color = Dim,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubTile(
                    "Automation Studio",
                    "${ruleCount.count { it.enabled }} active · Wave alerts",
                    Icons.Default.SmartButton,
                    Neon,
                    Modifier.weight(1f).testTag("hub_automation")
                ) { onOpenSubView(ToolsSubView.AUTOMATION) }
                HubTile(
                    "Smart Advisor",
                    "Gemini AI + Offline",
                    Icons.Default.AutoAwesome,
                    NeonCyan,
                    Modifier.weight(1f).testTag("hub_advisor")
                ) { onOpenSubView(ToolsSubView.ADVISOR) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubTile(
                    "Report Studio",
                    "PDF & AMOLED PNG",
                    Icons.Default.PictureAsPdf,
                    NeonYellow,
                    Modifier.weight(1f).testTag("hub_reports")
                ) { onOpenSubView(ToolsSubView.REPORTS) }
                HubTile(
                    "Safe Mode",
                    if (safeState.safeModeActive) "SAFE MODE ON" else "Recovery Center",
                    Icons.Default.Shield,
                    if (safeState.safeModeActive) Danger else Amber,
                    Modifier.weight(1f).testTag("hub_safemode")
                ) { onOpenSubView(ToolsSubView.SAFE_MODE) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubTile(
                    "Backup & Share",
                    "JSON & Profile Codes",
                    Icons.Default.Backup,
                    ElectricBlue,
                    Modifier.weight(1f).testTag("hub_backup_share")
                ) { onOpenSubView(ToolsSubView.BACKUP_SHARE) }
                HubTile(
                    "Theme Studio",
                    "AMOLED & Glass",
                    Icons.Default.Palette,
                    NeonPink,
                    Modifier.weight(1f).testTag("hub_theme_studio")
                ) { onOpenSubView(ToolsSubView.THEME_STUDIO) }
            }
            Spacer(Modifier.height(8.dp))
            HubTile(
                "Cloud Sync & Declarative Plugins",
                "Optional opt-in sync architecture · Zero-DCL plugin registry",
                Icons.Default.Cloud,
                NeonPurple,
                Modifier.fillMaxWidth().testTag("hub_cloud_plugins")
            ) { onOpenSubView(ToolsSubView.CLOUD_PLUGINS) }
        }

        // Phase 3 Analytics & Diagnostics Command Hub
        GlassCard(modifier = Modifier.staggeredReveal(1), tint = Neon, blurEnabled = false) {
            Text(
                "ANALYTICS & DIAGNOSTICS HUB",
                color = Neon,
                fontFamily = SpaceGroteskFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Real Android telemetry, network stability, safe thermal control, storage & hardware labs — 100% free.",
                color = Dim,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(10.dp))
            GlassButton(
                text = "One-Tap Device Health Scan",
                modifier = Modifier.fillMaxWidth().testTag("hub_health_scan_btn"),
                tint = Neon,
                icon = Icons.Default.HealthAndSafety
            ) { onOpenSubView(ToolsSubView.HEALTH_SCAN) }

            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubTile("Live Timeline", "Charts & sensors", Icons.Default.Timeline, NeonCyan, Modifier.weight(1f).testTag("hub_timeline")) {
                    onOpenSubView(ToolsSubView.TIMELINE)
                }
                HubTile("Session History", "Before / After 2.0", Icons.Default.History, NeonYellow, Modifier.weight(1f).testTag("hub_sessions")) {
                    onOpenSubView(ToolsSubView.SESSIONS)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubTile(
                    "Network Lab",
                    if (netOvCfg.enabled) "Widget ON · Probes" else "Latency & Jitter",
                    Icons.Default.NetworkCheck,
                    ElectricBlue,
                    Modifier.weight(1f).testTag("hub_network")
                ) { onOpenSubView(ToolsSubView.NETWORK_LAB) }
                HubTile(
                    "Safe Thermal",
                    if (thermalState.appCoolingModeActive) "Cooling Mode ON" else "Alerts & History",
                    Icons.Default.DeviceThermostat,
                    NeonOrange,
                    Modifier.weight(1f).testTag("hub_thermal")
                ) { onOpenSubView(ToolsSubView.THERMAL) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubTile("Battery Intel", "Voltage & Drain", Icons.Default.BatteryChargingFull, Neon, Modifier.weight(1f).testTag("hub_battery")) {
                    onOpenSubView(ToolsSubView.BATTERY)
                }
                HubTile("RAM Intel", "Deep Stop & Guard", Icons.Default.Memory, NeonCyan, Modifier.weight(1f).testTag("hub_ram")) {
                    onOpenSubView(ToolsSubView.RAM)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubTile("Storage Intel", "StatFs & SAF Scan", Icons.Default.Storage, NeonPurple, Modifier.weight(1f).testTag("hub_storage")) {
                    onOpenSubView(ToolsSubView.STORAGE)
                }
                HubTile("Real Benchmark", "No fake scores", Icons.Default.Assessment, NeonYellow, Modifier.weight(1f).testTag("hub_benchmark")) {
                    onOpenSubView(ToolsSubView.BENCHMARK)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubTile("Diagnostic Lab", "System checks", Icons.Default.MonitorHeart, ElectricBlue, Modifier.weight(1f).testTag("hub_diagnostics")) {
                    onOpenSubView(ToolsSubView.DIAGNOSTICS)
                }
                HubTile("Sensor Lab", "Gyro, Accel, Light", Icons.Default.Sensors, NeonPink, Modifier.weight(1f).testTag("hub_sensors")) {
                    onOpenSubView(ToolsSubView.SENSORS)
                }
            }
            Spacer(Modifier.height(8.dp))
            HubTile("Controller Support Center", "Bluetooth & USB HID gamepad detection", Icons.Default.SportsEsports, NeonYellow, Modifier.fillMaxWidth().testTag("hub_controllers")) {
                onOpenSubView(ToolsSubView.CONTROLLERS)
            }
        }

        // Dynamic Device Capability Engine
        DeviceCapabilitySection(core)

        // Independent Permission Manager
        PermissionManagerCard(
            core = core,
            onRequestNotifications = onRequestNotifications,
            onOpenGuide = onOpenGuide
        )

        // Auto Game Session
        GlassCard(tint = if (c.autoSession) Neon else NeonOrange, blurEnabled = false) {
            ToggleHeader("Auto Game Session", "Boost when a target game opens, restore when you leave", c.autoSession, idle, Neon) { on ->
                booster.store.update { it.copy(autoSession = on) }
                if (on) GameGuardService.start(context)
                booster.notify("auto", "Auto Session ${if (on) "ON" else "OFF"} · Success")
            }
            StatusPill(booster, "auto")
            GlassButton("Target Games (${c.games.size})", Modifier.fillMaxWidth().padding(top = 10.dp), NeonOrange, icon = Icons.Default.SportsEsports) {
                pick(Picker.GAMES)
            }
        }

        // Render Resolution & FPS Cap
        GlassCard(tint = NeonPurple, blurEnabled = false) {
            Text("Render Resolution", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold)
            Text("Android 13+. Lower = smoother FPS, softer image. Restart the game.", color = Dim, fontSize = 12.sp)
            Segments(listOf(100 to "100%", 90 to "90%", 80 to "80%", 70 to "70%"), c.renderScale, idle, NeonPurple) { v ->
                booster.store.update { it.copy(renderScale = v) }
                if (c.perf) work.launch { booster.setPerf(true) }
            }
            Text("FPS Cap", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Segments(listOf(0 to "Off", 60 to "60", 90 to "90", 120 to "120"), c.fpsCap, idle, NeonMagenta) { v ->
                booster.store.update { it.copy(fpsCap = v) }
                if (c.perf) work.launch { booster.setPerf(true) }
            }
        }

        // AOT Compile Games
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Text("AOT Compile Games", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold)
            Text("Precompiles game DEX code to reduce JIT stutter. Repeat after game updates.", color = Dim, fontSize = 12.sp)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = "Compile",
                    modifier = Modifier.weight(1f),
                    tint = NeonCyan,
                    enabled = idle,
                    loading = busy?.contains("Compil", ignoreCase = true) == true
                ) { work.launch { booster.compileGames() } }
                GlassButton("Undo", Modifier.weight(1f), enabled = idle) { work.launch { booster.resetCompile() } }
            }
            StatusPill(booster, "compile")
        }

        // Network DNS & Quick Endpoint Ping
        GlassCard(tint = ElectricBlue, blurEnabled = false) {
            Text("Network & Private DNS", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold)
            Segments(Dns.entries.map { it to it.label }, c.dns, idle, ElectricBlue) { dns ->
                booster.store.update { it.copy(dns = dns) }
                if (c.net) work.launch { booster.setNet(true) }
            }
            Text(ping, color = NeonCyan, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
            GlassButton(
                text = if (pinging) "Measuring Endpoint…" else "Quick Test Endpoint Ping",
                modifier = Modifier.fillMaxWidth(),
                tint = ElectricBlue,
                enabled = idle && !pinging,
                icon = Icons.Default.NetworkCheck,
                loading = pinging
            ) {
                scope.launch {
                    pinging = true
                    ping = "Testing…"
                    ping = booster.pingTest()
                    pinging = false
                }
            }
        }

        // Reboot Recovery & Help Footer grouped inside a crisp glass card (zero floating gaps)
        GlassCard(modifier = Modifier.staggeredReveal(4), tint = Neon, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("SYSTEM RECOVERY & HELP", color = Neon, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                AccentBadge("Journal: ${booster.modifiedCount()}", NeonCyan)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Re-apply active boosts cleanly after device reboot or view the discreet Floating Color Wave Legend & About info.",
                color = Dim,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(10.dp))
            GlassButton(
                text = "Re-apply Active Boosts (After Reboot)",
                modifier = Modifier.fillMaxWidth(),
                tint = Neon,
                enabled = idle,
                icon = Icons.Default.Refresh,
                loading = busy != null && !pinging
            ) {
                work.launch { booster.reapply() }
            }
            Spacer(Modifier.height(8.dp))
            GlassButton(
                text = "Help · Color Wave Legend & About DXCFLIX STUDIO",
                modifier = Modifier.fillMaxWidth().testTag("tools_footer_help_btn"),
                tint = Color.White,
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                onClick = onOpenHelpAbout
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun HubTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val animMult = LocalThemeStudio.current.animationIntensity.speedMultiplier
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animMult > 0f) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f),
        label = "hubTilePress"
    )
    Column(
        modifier
            .heightIn(min = 70.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .liquidGlass(16.dp, tint = tint, blurEnabled = false)
            .clickable(
                interactionSource = source,
                indication = ripple(color = tint.copy(alpha = 0.42f)),
                onClick = onClick
            )
            .padding(11.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        Text(title, color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = tint.copy(alpha = 0.88f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun LogsPage(booster: Booster, onReport: () -> Unit) {
    val context = LocalContext.current
    val all by booster.log.entries.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf<Tag?>(null) }
    var errorsOnly by rememberSaveable { mutableStateOf(false) }
    val shown = all.filter { (filter == null || it.tag == filter) && (!errorsOnly || it.status == Status.ERR) }
    val list = rememberLazyListState()
    LaunchedEffect(shown.lastOrNull()?.id) {
        if (shown.isNotEmpty()) list.scrollToItem(shown.lastIndex)
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(filter?.name ?: "All Tags", Modifier.weight(1f), NeonPink) {
                val next = (filter?.ordinal ?: -1) + 1
                filter = Tag.entries.getOrNull(next)
            }
            GlassButton(if (errorsOnly) "Errors Only" else "All Levels", Modifier.weight(1f), NeonCyan) {
                errorsOnly = !errorsOnly
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Copy", Modifier.weight(1f), ElectricBlue, icon = Icons.Default.ContentCopy) {
                val text = shown.joinToString("\n") { "${it.time} ${it.tag} ${it.status} ${it.message}" }
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("logs", text))
                Toast.makeText(context, "Logs copied", Toast.LENGTH_SHORT).show()
            }
            GlassButton("Report", Modifier.weight(1f), Amber, icon = Icons.Default.Report, onClick = onReport)
            GlassButton("Clear", Modifier.weight(1f), Danger, icon = Icons.Default.DeleteSweep) {
                booster.log.clear()
            }
        }
        // Live Telemetry Log Counter Strip
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AccentBadge("Total: ${all.size}", NeonPink)
            AccentBadge("OK: ${all.count { it.status == Status.OK }}", Neon)
            AccentBadge("Warn: ${all.count { it.status == Status.WARN }}", Amber)
            AccentBadge("Err: ${all.count { it.status == Status.ERR }}", Danger)
        }
        LazyColumn(
            Modifier.fillMaxSize().liquidGlass(20.dp, NeonPink, blurEnabled = false).padding(12.dp),
            state = list,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (shown.isEmpty()) {
                item(key = "logs_empty_card") {
                    GlassCard(modifier = Modifier.staggeredReveal(0), tint = NeonCyan, blurEnabled = false) {
                        Text(
                            if (all.isEmpty()) "Execution Audit Log Ready" else "No Entries Match Active Filter",
                            color = Color.White,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (all.isEmpty()) {
                                "Every boost, game session, Shizuku shell command, module run, thermal alert, and automation trigger is recorded here in real time."
                            } else {
                                "Filter '${filter?.name ?: "All Tags"}' (${if (errorsOnly) "Errors Only" else "All Levels"}) matched 0 of ${all.size} captured events."
                            },
                            color = Dim,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (filter != null || errorsOnly) {
                                GlassButton("Reset Filters", Modifier.weight(1f), NeonCyan) {
                                    filter = null
                                    errorsOnly = false
                                }
                            }
                            GlassButton("Open Report", Modifier.weight(1f), Amber, icon = Icons.Default.Report, onClick = onReport)
                        }
                    }
                }
            }
            items(shown, key = { it.id }) { e ->
                val color = when (e.status) {
                    Status.OK -> Neon
                    Status.WARN -> Amber
                    Status.ERR -> Danger
                }
                Column {
                    Text(
                        "${e.time}  [${e.tag}]  ${e.status}",
                        color = color,
                        fontSize = 10.sp,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    )
                    Text(e.message, color = Color.White, fontSize = 11.sp, fontFamily = JetBrainsMonoFamily)
                }
            }
        }
    }
}
