package dxcflix.optimizer.com.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.BuildConfig
import dxcflix.optimizer.com.R
import dxcflix.optimizer.com.core.AppLanguage
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.phase4.AccentPreset
import dxcflix.optimizer.com.phase4.AdvisorEngineUsed
import dxcflix.optimizer.com.phase4.AdvisorMode
import dxcflix.optimizer.com.phase4.AdvisorUiState
import dxcflix.optimizer.com.phase4.AnimationIntensity
import dxcflix.optimizer.com.phase4.CardStyleMode
import dxcflix.optimizer.com.phase4.FloatingAlertType
import dxcflix.optimizer.com.phase4.PluginManifest
import dxcflix.optimizer.com.phase4.SurfaceTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// =============================================================================
// G. DXC REPORT STUDIO SCREEN (Native PDF + AMOLED Shareable PNG Card)
// =============================================================================
@Composable
internal fun ReportStudioScreen(core: CoreEngine, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val previewLines = remember { core.reportStudio.buildReportLines() }
    var busyPdf by remember { mutableStateOf(false) }
    var busyPng by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf("") }

    val savePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busyPdf = true
            runCatching {
                val bytes = withContext(Dispatchers.IO) { core.reportStudio.generatePdfBytes() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: error("Could not write PDF.")
                }
                status = "Saved PDF report cleanly (${bytes.size / 1024} KB)."
            }.onFailure { status = "PDF save failed: ${it.message}" }
            busyPdf = false
        }
    }

    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("report_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text("DXC REPORT STUDIO", color = NeonYellow, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Text("Real sessions, benchmarks, network, battery, thermal & health reports", color = Dim, fontSize = 11.sp)
            }
        }

        GlassCard(tint = NeonYellow, blurEnabled = false) {
            Text("EXPORT & SHARE", color = NeonYellow, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text("Unavailable sensors are marked honestly. Zero fabricated FPS or ping.", color = Dim, fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = "Save PDF",
                    modifier = Modifier.weight(1f).testTag("report_save_pdf_btn"),
                    tint = NeonYellow,
                    icon = Icons.Default.PictureAsPdf,
                    loading = busyPdf
                ) { savePdfLauncher.launch("DXCBOOSTER_Report.pdf") }
                GlassButton(
                    text = "Share PDF",
                    modifier = Modifier.weight(1f).testTag("report_share_pdf_btn"),
                    tint = NeonCyan,
                    icon = Icons.Default.Share,
                    loading = busyPdf
                ) {
                    scope.launch {
                        busyPdf = true
                        val res = withContext(Dispatchers.IO) { core.reportStudio.exportPdfFile() }
                        busyPdf = false
                        res.onSuccess {
                            status = it.summary
                            context.openIntent(Intent.createChooser(core.reportStudio.buildShareIntent(it), "Share DXCBOOSTER PDF"))
                        }.onFailure { status = "Share failed: ${it.message}" }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            GlassButton(
                text = "Generate & Share AMOLED PNG Card",
                modifier = Modifier.fillMaxWidth().testTag("report_share_png_btn"),
                tint = Neon,
                icon = Icons.Default.Image,
                loading = busyPng
            ) {
                scope.launch {
                    busyPng = true
                    val res = withContext(Dispatchers.IO) { core.reportStudio.exportSummaryPngCard() }
                    busyPng = false
                    res.onSuccess {
                        status = it.summary
                        context.openIntent(Intent.createChooser(core.reportStudio.buildShareIntent(it), "Share DXCBOOSTER Card"))
                    }.onFailure { status = "PNG error: ${it.message}" }
                }
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(status, color = Neon, fontSize = 11.sp)
            }
        }

        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Description, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("LIVE REPORT PREVIEW", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            previewLines.forEach { line ->
                Text(
                    line,
                    color = if (line.matches(Regex("^\\d+\\..*"))) NeonYellow else Color.White.copy(alpha = 0.88f),
                    fontSize = 10.sp,
                    fontFamily = JetBrainsMonoFamily
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

// =============================================================================
// H. THEME STUDIO SCREEN (Preserves Beloved AMOLED Black + Vivid Neon Defaults)
// =============================================================================
@Composable
internal fun ThemeStudioScreen(core: CoreEngine, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val cfg by core.themeStudio.config.collectAsStateWithLifecycle()

    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("theme_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text("THEME STUDIO", color = NeonPink, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Text("Default AMOLED Black & vivid multi-neon glass preserved", color = Dim, fontSize = 11.sp)
            }
        }

        GlassCard(tint = Color(cfg.accentPreset.colorLong), blurEnabled = false) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Palette, contentDescription = null, tint = Color(cfg.accentPreset.colorLong), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("ACCENT COLOR PRESET", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            AccentPreset.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { preset ->
                        val c = Color(preset.colorLong)
                        val selected = cfg.accentPreset == preset
                        GlassButton(
                            text = if (selected) "✓ ${preset.label}" else preset.label,
                            modifier = Modifier.weight(1f),
                            tint = if (selected) c else Color.White
                        ) { core.themeStudio.update { it.copy(accentPreset = preset) } }
                    }
                }
            }
        }

        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Text("GLASS & ANIMATION TUNING", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Text("Glass Density: ${(cfg.glassTransparency * 100).toInt()}%", color = Color.White, fontSize = 12.sp)
            Slider(
                value = cfg.glassTransparency,
                onValueChange = { v -> core.themeStudio.update { it.copy(glassTransparency = v) } },
                valueRange = 0.50f..0.95f,
                colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = NeonCyan)
            )
            Text("Floating Panel Opacity: ${(cfg.floatingOpacity * 100).toInt()}%", color = Color.White, fontSize = 12.sp)
            Slider(
                value = cfg.floatingOpacity,
                onValueChange = { v -> core.themeStudio.update { it.copy(floatingOpacity = v) } },
                valueRange = 0.45f..1.0f,
                colors = SliderDefaults.colors(thumbColor = Neon, activeTrackColor = Neon)
            )
            Text("Card Style", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Segments(CardStyleMode.entries.map { it to it.label }, cfg.cardStyle, true, NeonCyan) { style ->
                core.themeStudio.update { it.copy(cardStyle = style) }
            }
            Spacer(Modifier.height(10.dp))
            Text("Animation Smoothness", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Segments(AnimationIntensity.entries.map { it to it.label }, cfg.animationIntensity, true, Neon) { anim ->
                core.themeStudio.update { it.copy(animationIntensity = anim) }
            }
            Spacer(Modifier.height(10.dp))
            Text("Surface Tone", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Segments(SurfaceTone.entries.map { it to it.label.substringBefore(" (") }, cfg.surfaceTone, true, NeonPurple) { tone ->
                core.themeStudio.update { it.copy(surfaceTone = tone) }
            }
            Spacer(Modifier.height(12.dp))
            GlassButton(
                text = "Restore Default AMOLED Black + Vivid Neon",
                modifier = Modifier.fillMaxWidth().testTag("theme_reset_btn"),
                tint = Neon,
                icon = Icons.Default.Refresh
            ) { core.themeStudio.resetToDefault() }
        }
        Spacer(Modifier.height(10.dp))
    }
}

// =============================================================================
// I & J. DXC CLOUD SYNC ARCHITECTURE & DECLARATIVE PLUGIN REGISTRY SCREEN
// =============================================================================
@Composable
internal fun CloudAndPluginScreen(core: CoreEngine, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val cloud by core.cloudSync.config.collectAsStateWithLifecycle()
    val plugins by core.plugins.plugins.collectAsStateWithLifecycle()
    val pluginLogs by core.plugins.logs.collectAsStateWithLifecycle()
    var pendingApproval by remember { mutableStateOf<PluginManifest?>(null) }

    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("cloud_plugin_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text("CLOUD SYNC & PLUGINS", color = ElectricBlue, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Text("Privacy-first opt-in sync architecture · Zero-DCL declarative plugins", color = Dim, fontSize = 11.sp)
            }
        }

        // Section I: Optional Future Cloud Sync Module
        GlassCard(tint = ElectricBlue, blurEnabled = false) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Cloud, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("DXC CLOUD SYNC (OPTIONAL MODULE)", color = ElectricBlue, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Text("100% Free · No mandatory login · Zero automatic upload without explicit user consent.", color = Dim, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            ToggleHeader("Opt-In Sync Consent", "Prepare encrypted-ready sync scope (currently local SAF export)", cloud.consentGranted, true, ElectricBlue) { on ->
                core.cloudSync.update { it.copy(consentGranted = on) }
            }
            if (cloud.consentGranted) {
                Spacer(Modifier.height(6.dp))
                ToggleHeader("Sync Game Profiles", "Per-game presets & sensitivity notes", cloud.syncProfiles, true, Neon) { v ->
                    core.cloudSync.update { it.copy(syncProfiles = v) }
                }
                ToggleHeader("Sync HUD & Theme", "Custom HUD layouts & Theme Studio", cloud.syncHudLayouts, true, NeonCyan) { v ->
                    core.cloudSync.update { it.copy(syncHudLayouts = v, syncThemeSettings = v) }
                }
                ToggleHeader("Sync Automation Rules", "User automation triggers & actions", cloud.syncAutomationRules, true, NeonPurple) { v ->
                    core.cloudSync.update { it.copy(syncAutomationRules = v) }
                }
            }
        }

        // Section J: Declarative Plugin Architecture (Strictly Zero DCL)
        GlassCard(tint = NeonPurple, blurEnabled = false) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Extension, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("DXC PLUGIN ARCHITECTURE", color = NeonPurple, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Text("Declarative manifest registry only (version checked, permission-approved). Never executes untrusted .dex/.jar/.so binaries.", color = Dim, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            plugins.forEach { p ->
                val compat = p.isCompatible(BuildConfig.VERSION_CODE)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(10.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${p.name} v${p.version}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("by ${p.author} · ${if (compat) "Compatible" else "Incompatible"}", color = if (compat) Neon else Danger, fontSize = 10.sp)
                            Text(p.description, color = Dim, fontSize = 11.sp)
                            Text("Permissions: ${p.declaredPermissions.joinToString()}", color = NeonCyan, fontSize = 10.sp)
                        }
                        NeonSwitch(checked = p.enabled, enabled = compat, accent = NeonPurple) { wantOn ->
                            if (wantOn && !p.approvedByUser) {
                                pendingApproval = p
                            } else {
                                core.plugins.setEnabled(p.id, wantOn)
                                    .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() }
                            }
                        }
                    }
                    if (!p.builtIn) {
                        Spacer(Modifier.height(6.dp))
                        GlassButton("Uninstall Plugin", Modifier.fillMaxWidth(), Danger, icon = Icons.Default.Delete) {
                            core.plugins.uninstall(p.id)
                        }
                    }
                }
            }
            if (pluginLogs.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Plugin Audit Log:", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                pluginLogs.take(5).forEach { entry ->
                    Text("• [${entry.pluginId}] ${entry.message}", color = Dim, fontSize = 10.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    pendingApproval?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingApproval = null },
            containerColor = Color(0xFF0A0F1A),
            title = { Text("Approve Plugin Permissions?", color = NeonPurple, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "${target.name} v${target.version} declares:\n• ${target.declaredPermissions.joinToString("\n• ")}\n\nThis plugin is strictly declarative (no native/DEX code execution).",
                    color = Color.White,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    core.plugins.approveAndEnable(target.id)
                    pendingApproval = null
                }) { Text("Approve & Enable", color = Neon, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { pendingApproval = null }) { Text("Decline", color = Dim) } }
        )
    }
}

// =============================================================================
// K. HYBRID PERFORMANCE ADVISOR SCREEN (Live Gemini AI + Offline Rule Engine)
// =============================================================================
@Composable
internal fun PerformanceAdvisorScreen(core: CoreEngine, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val mode by core.advisor.mode.collectAsStateWithLifecycle()
    val uiState by core.advisor.state.collectAsStateWithLifecycle()
    var question by rememberSaveable { mutableStateOf("") }
    val isBusy = uiState is AdvisorUiState.Loading || uiState is AdvisorUiState.Streaming

    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("advisor_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text("PERFORMANCE ADVISOR", color = Neon, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Text("Hybrid Gemini AI (Firebase AI Logic) + Instant Offline Rule Engine", color = Dim, fontSize = 11.sp)
            }
        }

        GlassCard(tint = Neon, blurEnabled = false) {
            Text("ADVISOR ENGINE MODE", color = Neon, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text("Auto switches cleanly to the Offline Rule Engine whenever internet or Gemini AI is unavailable.", color = Dim, fontSize = 11.sp)
            Segments(
                listOf(
                    AdvisorMode.AUTO_HYBRID to "Auto Hybrid",
                    AdvisorMode.GEMINI_AI to "Gemini AI",
                    AdvisorMode.OFFLINE_RULES to "Offline Rules"
                ),
                mode,
                !isBusy,
                Neon
            ) { core.advisor.setMode(it) }

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                label = { Text("Optional focus (e.g. Free Fire heat, RAM drops)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("advisor_question_input")
            )
            Spacer(Modifier.height(10.dp))
            GlassButton(
                text = if (isBusy) "Analyzing Real Telemetry…" else "Analyze My Device Now",
                modifier = Modifier.fillMaxWidth().testTag("advisor_run_btn"),
                tint = Neon,
                icon = Icons.Default.AutoAwesome,
                loading = isBusy
            ) {
                scope.launch { core.advisor.analyze(question) }
            }
        }

        when (val st = uiState) {
            AdvisorUiState.Idle -> {
                GlassCard(tint = NeonCyan, blurEnabled = false) {
                    Text("Ready to inspect real RAM, Battery, Thermal, Storage & Network readings.", color = Color.White, fontSize = 12.sp)
                }
            }
            is AdvisorUiState.Loading -> {
                GlassCard(tint = NeonCyan, blurEnabled = false) {
                    Text(st.statusText, color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    NeonWavePreviewBar(color = NeonCyan, height = 3.dp)
                }
            }
            is AdvisorUiState.Streaming -> {
                GlassCard(tint = Neon, blurEnabled = false) {
                    AccentBadge(st.engine.badgeLabel, Neon)
                    Spacer(Modifier.height(8.dp))
                    Text(st.text, color = Color.White, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    NeonWavePreviewBar(color = Neon, height = 3.dp)
                }
            }
            is AdvisorUiState.Success -> {
                val badgeColor = if (st.engine == AdvisorEngineUsed.GEMINI_AI) Neon else NeonCyan
                GlassCard(tint = badgeColor, blurEnabled = false) {
                    AccentBadge(st.engine.badgeLabel, badgeColor)
                    Spacer(Modifier.height(6.dp))
                    Text(st.headline, color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    st.fallbackNote?.let { note ->
                        Spacer(Modifier.height(4.dp))
                        Text(note, color = Amber, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    st.recommendations.forEach { tip ->
                        Text("• $tip", color = Color.White.copy(alpha = 0.94f), fontSize = 12.sp, modifier = Modifier.padding(vertical = 3.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(st.detailBody, color = Dim, fontSize = 11.sp, fontFamily = JetBrainsMonoFamily)
                }
            }
            is AdvisorUiState.Error -> {
                GlassCard(tint = Danger, blurEnabled = false) {
                    Text(st.message, color = Danger, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    GlassButton("Switch to Offline Rule Engine", Modifier.fillMaxWidth(), NeonCyan) {
                        core.advisor.setMode(AdvisorMode.OFFLINE_RULES)
                        scope.launch { core.advisor.analyze(question) }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

// =============================================================================
// DISCREET HIDDEN HELP, FLOATING COLOR WAVE LEGEND & DXCFLIX STUDIO ABOUT MODAL
// (Tucked behind '?' in Top Bar + discreet footer in Tools — zero clutter on main specs)
// =============================================================================
@Composable
internal fun HiddenHelpAndAboutModal(
    core: CoreEngine,
    onOpenShizukuGuide: () -> Unit,
    onDismiss: () -> Unit
) {
    val cfg by core.store.config.collectAsStateWithLifecycle()
    val isSi = cfg.language == AppLanguage.SI

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF070B14),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, Neon.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                ) {
                    Image(
                        painter = painterResource(R.drawable.dxc_logo),
                        contentDescription = "DXCFLIX STUDIO Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("DXCBOOSTER · HELP & GUIDE", color = Neon, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Black, fontSize = 14.sp)
                    Text("DXCFLIX STUDIO · v${BuildConfig.VERSION_NAME} (Free & Unlocked)", color = NeonCyan, fontSize = 10.sp)
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (isSi) "Floating Slide Bar සහ Wave Bar වර්ණ සංඥා මාර්ගෝපදේශය:"
                    else "Floating Slide Bar & Drawer Wave Color Alert Guide:",
                    color = Color.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    if (isSi) "ක්‍රීඩාවට කිසිදු බාධාවක් නොවී, දාරයේ Slide Bar එක සහ Floating Drawer ඇතුලත තුනී Wave Bar එක පහත පාටවලින් දැනුවත් කරයි:"
                    else "Without interrupting gameplay, the Edge Slide Bar and the slim bi-directional Wave Bar inside the Floating Drawer light up in these colors:",
                    color = Dim,
                    fontSize = 11.sp
                )

                FloatingAlertType.entries.forEach { alert ->
                    val c = Color(android.graphics.Color.parseColor(alert.colorHex))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(0.8.dp, c.copy(alpha = 0.50f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(c))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isSi) alert.titleSi else alert.titleEn,
                                color = c,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (isSi) alert.descriptionSi else alert.descriptionEn,
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        NeonWavePreviewBar(color = c, height = 2.5.dp)
                    }
                }

                Text(
                    if (isSi) "Quick Settings: Notification shade එකේ Edit ගොස් 'DXC Quick Boost' සහ 'Gaming Focus' tiles එකතු කරගත හැක."
                    else "Quick Settings: Edit your Android Quick Settings shade to add 'DXC Quick Boost' and 'Gaming Focus' tiles.",
                    color = NeonCyan,
                    fontSize = 11.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onOpenShizukuGuide()
            }) { Text("Shizuku Setup Guide", color = NeonCyan, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = Neon, fontWeight = FontWeight.Bold) }
        }
    )
}
