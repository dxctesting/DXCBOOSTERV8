package dxcflix.optimizer.com.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.R
import dxcflix.optimizer.com.core.AppInfo
import dxcflix.optimizer.com.core.Booster
import dxcflix.optimizer.com.core.Config
import dxcflix.optimizer.com.core.Dns
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.Stats
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.Tier
import dxcflix.optimizer.com.core.readStats
import dxcflix.optimizer.com.service.GameGuardService
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private enum class Page(val label: String) { BOOST("Boost"), TOOLS("Tools"), LOGS("Logs") }
private enum class Picker { NONE, LAUNCH, WHITELIST, GAMES }

/** Shell work must finish even if the screen is closed halfway, so it is not tied to the UI. */
private val work = CoroutineScope(
    SupervisorJob() + Dispatchers.Default +
        CoroutineExceptionHandler { _, e -> Log.e("DXC", "Task failed", e) }
)

@Composable
fun Root(booster: Booster) {
    val config by booster.store.config.collectAsStateWithLifecycle()
    val state by booster.shizuku.state.collectAsStateWithLifecycle()
    val busy by booster.busy.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(Page.BOOST) }
    var picker by remember { mutableStateOf(Picker.NONE) }
    var showReport by rememberSaveable { mutableStateOf(false) }
    val launching by booster.launching.collectAsStateWithLifecycle()
    val backdrop = rememberGraphicsLayer()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Backdrop(backdrop)
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 14.dp)) {
                TopBar(booster, state)
                Text(
                    busy?.let { "● $it…" } ?: " ",
                    color = Neon, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
                Box(Modifier.weight(1f)) {
                    when (page) {
                        Page.BOOST -> BoostPage(booster, config, busy == null, { showReport = true }) { picker = it }
                        Page.TOOLS -> ToolsPage(booster, config, busy == null) { picker = it }
                        Page.LOGS -> LogsPage(booster)
                    }
                }
                Row(
                    Modifier.padding(vertical = 8.dp).fillMaxWidth().liquidGlass(28.dp).padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Page.entries.forEach { p ->
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (p == page) Neon.copy(alpha = 0.2f) else Color.Transparent)
                                .clickable { page = p }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(p.label, color = if (p == page) Neon else Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            launching?.let { LaunchPopup(booster, it) }
            if (showReport) ReportPopup(booster) { showReport = false }
        }
    }

    when (picker) {
        Picker.LAUNCH -> AppPicker(booster, "Add App", emptySet(), onDismiss = { picker = Picker.NONE }) { pkg ->
            picker = Picker.NONE
            booster.store.update { it.copy(customApp = pkg) }
            booster.startLaunch(pkg)
        }
        Picker.WHITELIST -> AppPicker(booster, "Protected apps", config.whitelist + config.added, onDismiss = { picker = Picker.NONE }) { pkg ->
            booster.store.update {
                if (pkg in it.whitelist || pkg in it.added) {
                    it.copy(
                        whitelist = it.whitelist - pkg,
                        added = it.added - pkg,
                        customApp = if (it.customApp == pkg) "" else it.customApp
                    )
                } else it.copy(whitelist = it.whitelist + pkg)
            }
            work.launch { booster.protectionChanged(pkg) }
        }
        Picker.GAMES -> AppPicker(booster, "Target games", config.games, onDismiss = { picker = Picker.NONE }) { pkg ->
            booster.store.update { it.copy(games = it.games.toggle(pkg)) }
            work.launch { booster.protectionChanged(pkg) }
        }
        Picker.NONE -> Unit
    }
}

private fun Set<String>.toggle(item: String) = if (item in this) this - item else this + item

private fun Context.open(intent: Intent) {
    runCatching { startActivity(intent) }
        .onFailure { Toast.makeText(this, "No app can open this", Toast.LENGTH_SHORT).show() }
}

@Composable
private fun TopBar(booster: Booster, state: ShizukuState) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.dxc_logo), "DXCFLIX STUDIO", Modifier.size(36.dp))
        Spacer(Modifier.width(8.dp))
        Text("DXC", color = Neon, fontSize = 19.sp, fontWeight = FontWeight.Black)
        Text("BOOSTER", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.weight(1f))
        val color = when (state) {
            ShizukuState.CONNECTED -> Neon
            ShizukuState.NEEDS_PERMISSION -> Amber
            else -> Danger
        }
        Row(
            Modifier
                .liquidGlass(20.dp, color)
                .clickable {
                    booster.shizuku.requestPermission()
                    booster.log.log(Tag.SHIZUKU, Status.OK, "Status: ${booster.shizuku.state.value.label}")
                    if (state != ShizukuState.CONNECTED && state != ShizukuState.NEEDS_PERMISSION) {
                        val app = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                        context.open(app ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
                    }
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(7.dp))
            Text(state.label, color = Color.White, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SpecStrip() {
    val context = LocalContext.current
    val stats by produceState(Stats()) {
        while (true) {
            value = withContext(Dispatchers.IO) { readStats(context) }
            delay(2000)
        }
    }
    GlassCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Metric("RAM FREE", String.format(Locale.US, "%.1f GB", stats.freeGb), "${stats.freePercent}% of ${String.format(Locale.US, "%.0f", stats.totalGb)} GB")
            Metric("CPU", if (stats.cpuGhz > 0) String.format(Locale.US, "%.2f GHz", stats.cpuGhz) else "-", "${stats.cores} cores")
            Metric("BATTERY", "${stats.tempC}°C", stats.thermal)
        }
    }
}

@Composable
private fun Metric(title: String, value: String, note: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Dim, fontSize = 10.sp)
        Text(value, color = Neon, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(note, color = Dim, fontSize = 10.sp)
    }
}

@Composable
private fun <T> Segments(options: List<Pair<T, String>>, selected: T, enabled: Boolean, onSelect: (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.45f)).padding(4.dp)
    ) {
        options.forEach { (value, label) ->
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                    .background(if (value == selected) Neon else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(value) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (value == selected) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun BoostPage(booster: Booster, c: Config, idle: Boolean, report: () -> Unit, pick: (Picker) -> Unit) {
    val context = LocalContext.current
    var showPerformanceWarning by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SpecStrip()
        GlassButton("⚡ Boost All", Modifier.fillMaxWidth(), Neon, idle) { work.launch { booster.boostAll() } }

        GlassCard(tint = if (c.touch) Neon else Color.White) {
            ToggleHeader("Touch Speed", "Faster UI response, press timing, refresh rate", c.touch, idle) { on ->
                work.launch { booster.setTouch(on) }
            }
            StatusPill(booster, "touch")
            AnimatedVisibility(c.touch) {
                Segments(Tier.entries.map { it to it.name.lowercase().replaceFirstChar(Char::uppercase) }, c.tier, idle) { tier ->
                    work.launch { booster.setTouch(true, tier) }
                }
            }
        }

        GlassCard(tint = if (c.ram) Neon else Color.White) {
            ToggleHeader("RAM Optimizer", "Restricts and stops background apps", c.ram, idle) { on ->
                work.launch { booster.setRam(on) }
            }
            StatusPill(booster, "ram")
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("App Whitelist (${(c.whitelist + c.added).size})", Modifier.weight(1f)) { pick(Picker.WHITELIST) }
                GlassButton("Clean now", Modifier.weight(1f), Neon, idle) { work.launch { booster.cleanNow() } }
            }
            Segments(listOf(true to "Deep (force-stop)", false to "Gentle (kill)"), c.deepClean, idle) { deep ->
                booster.store.update { it.copy(deepClean = deep) }
            }
            Segments(listOf(false to "My apps only", true to "+ Preinstalled"), c.includeSystem, idle) { all ->
                booster.store.update { it.copy(includeSystem = all) }
            }
            StatusPill(booster, "clean")
        }

        GlassCard(tint = if (c.perf) Neon else Color.White) {
            Text("PERFORMANCE PROFILE", color = Neon, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("Choose how DXCBOOSTER applies supported Android gaming optimizations.", color = Dim, fontSize = 12.sp)
            Segments(
                listOf(
                    PerformanceMode.BALANCED to "Balanced",
                    PerformanceMode.HIGH to "High",
                    PerformanceMode.PERFORMANCE to "Performance"
                ), c.performanceMode, idle
            ) { mode ->
                if (mode == PerformanceMode.PERFORMANCE) showPerformanceWarning = true
                else work.launch { booster.setPerformanceMode(mode) }
            }
            ToggleHeader("Performance Engine", "Apply the selected profile to supported game settings", c.perf, idle) { on ->
                work.launch { booster.setPerf(on) }
            }
            StatusPill(booster, "perf")
        }
        GlassCard(tint = if (c.net) Neon else Color.White) {
            ToggleHeader("Network Ping Stabilizer", "Low-latency Wi-Fi, less background traffic", c.net, idle) { on ->
                work.launch { booster.setNet(on) }
            }
            StatusPill(booster, "net")
        }
        GlassCard(tint = if (c.pro) Neon else Color.White) {
            ToggleHeader("Gaming Focus Tweaks", "Reduce interruptions and prepare the screen for play", c.pro, idle) { on ->
                work.launch { booster.setPro(on) }
            }
            StatusPill(booster, "pro")
        }

        Text("Quick Launch", color = Color.White, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Dock("com.dts.freefireth", "Free Fire", Modifier.weight(1f)) { booster.startLaunch("com.dts.freefireth") }
            Dock("com.dts.freefiremax", "FF MAX", Modifier.weight(1f)) { booster.startLaunch("com.dts.freefiremax") }
            Dock(c.customApp, if (c.customApp.isBlank()) "Add App" else booster.packages.label(c.customApp), Modifier.weight(1f)) {
                if (c.customApp.isBlank()) pick(Picker.LAUNCH) else booster.startLaunch(c.customApp)
            }
        }
        if (c.customApp.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton("Change app", Modifier.weight(1f)) { pick(Picker.LAUNCH) }
                GlassButton("Remove app", Modifier.weight(1f), Danger, idle) {
                    val pkg = c.customApp
                    work.launch { booster.removeCustomApp(pkg) }
                }
            }
        }

        StatusPill(booster, "launch")
        GlassButton("Reset to Default", Modifier.fillMaxWidth(), Danger, idle) { work.launch { booster.resetAll() } }
        StatusPill(booster, "reset")

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("▶ YouTube", Modifier.weight(1f)) {
                context.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/@dxcflixstudio")))
            }
            GlassButton("🌐 Website", Modifier.weight(1f)) {
                context.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://dxcflixstudio.blogspot.com")))
            }
            GlassButton("✉ Report Log", Modifier.weight(1f), Amber) {
                report()
            }
        }
        Spacer(Modifier.height(4.dp))
    }
    if (showPerformanceWarning) {
        AlertDialog(
            onDismissRequest = { showPerformanceWarning = false },
            title = { Text("Performance Mode warning") },
            text = { Text("Maximum supported optimization may increase device temperature and battery use. Use an external phone cooler during long gaming sessions, avoid direct sunlight, and return to Balanced or High if the phone becomes unusually hot. Android thermal protection remains active.") },
            confirmButton = {
                TextButton(onClick = {
                    showPerformanceWarning = false
                    work.launch { booster.setPerformanceMode(PerformanceMode.PERFORMANCE) }
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { showPerformanceWarning = false }) { Text("Cancel") } }
        )
    }
}

@Composable
internal fun AppIcon(pkg: String, size: Dp) {
    val context = LocalContext.current
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val d: Drawable = context.packageManager.getApplicationIcon(pkg)
                d.toBitmap(128, 128).asImageBitmap()
            }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) Image(image, null, Modifier.size(size))
    else Box(Modifier.size(size), contentAlignment = Alignment.Center) { Text("＋", color = Neon, fontSize = 26.sp) }
}

@Composable
private fun Dock(pkg: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.liquidGlass(22.dp).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppIcon(pkg, 44.dp)
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun ToolsPage(booster: Booster, c: Config, idle: Boolean, pick: (Picker) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ping by rememberSaveable { mutableStateOf("Not tested") }
    var confirmThermal by remember { mutableStateOf(false) }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(tint = if (c.autoSession) Neon else Color.White) {
            ToggleHeader("Auto Game Session", "Boost when a target game opens, restore when you leave", c.autoSession, idle) { on ->
                booster.store.update { it.copy(autoSession = on) }
                if (on) GameGuardService.start(context)
                booster.notify("auto", "✓ Auto Session ${if (on) "ON" else "OFF"} · Success")
            }
            StatusPill(booster, "auto")
            GlassButton("Target games (${c.games.size})", Modifier.fillMaxWidth().padding(top = 10.dp)) { pick(Picker.GAMES) }
        }

        GlassCard {
            Text("Render resolution", color = Color.White, fontWeight = FontWeight.Bold)
            Text("Android 13+. Lower = more FPS, softer image. Restart the game.", color = Dim, fontSize = 12.sp)
            Segments(listOf(100 to "100%", 90 to "90%", 80 to "80%", 70 to "70%"), c.renderScale, idle) { v ->
                booster.store.update { it.copy(renderScale = v) }
                if (c.perf) work.launch { booster.setPerf(true) }
            }
            Text("FPS cap", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Segments(listOf(0 to "Off", 60 to "60", 90 to "90", 120 to "120"), c.fpsCap, idle) { v ->
                booster.store.update { it.copy(fpsCap = v) }
                if (c.perf) work.launch { booster.setPerf(true) }
            }
        }

        GlassCard {
            Text("AOT compile games", color = Color.White, fontWeight = FontWeight.Bold)
            Text("Precompiles game code to reduce stutter. Repeat after game updates.", color = Dim, fontSize = 12.sp)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Compile", Modifier.weight(1f), Neon, idle) { work.launch { booster.compileGames() } }
                GlassButton("Undo", Modifier.weight(1f), enabled = idle) { work.launch { booster.resetCompile() } }
            }
            StatusPill(booster, "compile")
        }

        GlassCard {
            Text("Network", color = Color.White, fontWeight = FontWeight.Bold)
            Segments(Dns.entries.map { it to it.label }, c.dns, idle) { dns ->
                booster.store.update { it.copy(dns = dns) }
                if (c.net) work.launch { booster.setNet(true) }
            }
            Text(ping, color = Neon, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
            GlassButton("Run ping test", Modifier.fillMaxWidth(), enabled = idle) {
                scope.launch {
                    ping = "Testing…"
                    ping = booster.pingTest()
                }
            }
        }

        GlassCard(tint = Danger) {
            ToggleHeader("Extreme: thermal override", "Apps are told the phone is cool. Auto-off at 43°C battery.", c.thermal, idle) { on ->
                if (on) confirmThermal = true else work.launch { booster.setThermal(false) }
            }
            StatusPill(booster, "thermal")
        }

        GlassButton("Re-apply active boosts (after reboot)", Modifier.fillMaxWidth(), Neon, idle) {
            work.launch { booster.reapply() }
        }
        Text("Modified system values: ${booster.modifiedCount()}", color = Dim, fontSize = 12.sp)
    }

    if (confirmThermal) {
        AlertDialog(
            onDismissRequest = { confirmThermal = false },
            title = { Text("Thermal override?") },
            text = { Text("This changes the thermal status reported to Android apps; it does not cool the hardware. The device may still become hot. Use a phone cooler, avoid charging during extended gaming, and disable this feature if the device temperature rises. The automatic battery-temperature cutoff is not a substitute for monitoring.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmThermal = false
                    work.launch {
                        booster.setThermal(true)
                        GameGuardService.start(context)
                    }
                }) { Text("Enable", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmThermal = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun LogsPage(booster: Booster) {
    val context = LocalContext.current
    val all by booster.log.entries.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf<Tag?>(null) }
    var errorsOnly by rememberSaveable { mutableStateOf(false) }
    val shown = all.filter { (filter == null || it.tag == filter) && (!errorsOnly || it.status == Status.ERR) }
    val list = rememberLazyListState()
    LaunchedEffect(shown.lastOrNull()?.id) {
        if (shown.isNotEmpty()) list.scrollToItem(shown.lastIndex)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(filter?.name ?: "All tags", Modifier.weight(1f), Neon) {
                val next = (filter?.ordinal ?: -1) + 1
                filter = Tag.entries.getOrNull(next)
            }
            GlassButton(if (errorsOnly) "Errors" else "All", Modifier.weight(1f)) { errorsOnly = !errorsOnly }
            GlassButton("Copy", Modifier.weight(1f)) {
                val text = shown.joinToString("\n") { "${it.time} ${it.tag} ${it.status} ${it.message}" }
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("logs", text))
            }
            GlassButton("Clear", Modifier.weight(1f), Danger) { booster.log.clear() }
        }
        LazyColumn(
            Modifier.fillMaxSize().liquidGlass().padding(10.dp),
            state = list,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(shown, key = { it.id }) { e ->
                val color = when (e.status) {
                    Status.OK -> Neon
                    Status.WARN -> Amber
                    Status.ERR -> Danger
                }
                Column {
                    Text("${e.time}  ${e.tag}  ${e.status}", color = color, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    Text(e.message, color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun AppPicker(
    booster: Booster,
    title: String,
    selected: Set<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val apps by produceState(emptyList<AppInfo>()) {
        value = withContext(Dispatchers.IO) { booster.packages.launchable() }
    }
    val shown = apps.filter { it.label.contains(query, true) || it.pkg.contains(query, true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF2070B07),
        title = { Text(title, color = Neon) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                    items(shown, key = { it.pkg }) { app ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(app.pkg) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(app.pkg, 36.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(app.label, color = Color.White, fontSize = 14.sp, maxLines = 1)
                                Text(app.pkg, color = Dim, fontSize = 10.sp, maxLines = 1)
                            }
                            if (app.pkg in selected) Text("✓", color = Neon, fontSize = 20.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = Neon) } }
    )
}
