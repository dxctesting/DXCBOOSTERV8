package dxcflix.optimizer.com.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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

@Composable
internal fun ToolsPage(
    core: CoreEngine,
    c: Config,
    idle: Boolean,
    onRequestNotifications: () -> Unit,
    onOpenGuide: () -> Unit,
    pick: (Picker) -> Unit
) {
    val booster = core.performanceEngine
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ping by rememberSaveable { mutableStateOf("Not tested") }
    var confirmThermal by remember { mutableStateOf(false) }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                GlassButton("Compile", Modifier.weight(1f), NeonCyan, idle) { work.launch { booster.compileGames() } }
                GlassButton("Undo", Modifier.weight(1f), enabled = idle) { work.launch { booster.resetCompile() } }
            }
            StatusPill(booster, "compile")
        }

        // Network DNS & Ping Test
        GlassCard(tint = ElectricBlue, blurEnabled = false) {
            Text("Network & Private DNS", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold)
            Segments(Dns.entries.map { it to it.label }, c.dns, idle, ElectricBlue) { dns ->
                booster.store.update { it.copy(dns = dns) }
                if (c.net) work.launch { booster.setNet(true) }
            }
            Text(ping, color = NeonCyan, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
            GlassButton("Run Ping Test", Modifier.fillMaxWidth(), ElectricBlue, enabled = idle, icon = Icons.Default.NetworkCheck) {
                scope.launch {
                    ping = "Testing…"
                    ping = booster.pingTest()
                }
            }
        }

        // Thermal Override (Extreme)
        GlassCard(tint = Danger, blurEnabled = false) {
            ToggleHeader("Extreme: Thermal Override", "Reports cool status to apps. Auto-off at 43°C battery.", c.thermal, idle, Danger) { on ->
                if (on) confirmThermal = true else work.launch { booster.setThermal(false) }
            }
            StatusPill(booster, "thermal")
        }

        GlassButton("Re-apply Active Boosts (After Reboot)", Modifier.fillMaxWidth(), Neon, idle, icon = Icons.Default.Refresh) {
            work.launch { booster.reapply() }
        }
        Text("Modified system values in undo journal: ${booster.modifiedCount()}", color = Dim, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
    }

    if (confirmThermal) {
        AlertDialog(
            onDismissRequest = { confirmThermal = false },
            containerColor = Color(0xF50B0E13),
            title = { Text("Thermal Override?", color = Danger, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This changes the thermal status reported to Android apps; it does NOT cool hardware. The device can still get hot. Use a phone cooler, avoid charging while gaming, and disable immediately if hot.",
                    color = Color.White,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmThermal = false
                    work.launch {
                        booster.setThermal(true)
                        GameGuardService.start(context)
                    }
                }) { Text("Enable", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmThermal = false }) { Text("Cancel", color = Dim) } }
        )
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
        LazyColumn(
            Modifier.fillMaxSize().liquidGlass(20.dp, NeonPink, blurEnabled = false).padding(12.dp),
            state = list,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (shown.isEmpty()) {
                item {
                    Text("No logs match the current filter.", color = Dim, fontSize = 12.sp)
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
