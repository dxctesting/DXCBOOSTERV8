package dxcflix.optimizer.com.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.Tier
import dxcflix.optimizer.com.gaming.SensitivityProfile
import dxcflix.optimizer.com.service.FloatingOverlayService
import dxcflix.optimizer.com.service.GameGuardService
import kotlinx.coroutines.launch

/** Touch Presets + Sensitivity Studio (General, Red Dot, 2x, 4x, Sniper, notes, SAF JSON export/import). */
@Composable
fun SensitivityStudioScreen(core: CoreEngine, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val config by core.store.config.collectAsStateWithLifecycle()
    val profiles by core.sensitivity.profiles.collectAsStateWithLifecycle()
    val games by core.gameLibrary.games.collectAsStateWithLifecycle()

    var selectedId by remember { mutableStateOf(profiles.firstOrNull()?.id ?: "sens_new") }
    val current = profiles.find { it.id == selectedId }

    var name by remember(selectedId, current) { mutableStateOf(current?.name ?: "New Profile") }
    var general by remember(selectedId, current) { mutableIntStateOf(current?.general ?: 100) }
    var redDot by remember(selectedId, current) { mutableIntStateOf(current?.redDot ?: 95) }
    var scope2x by remember(selectedId, current) { mutableIntStateOf(current?.scope2x ?: 85) }
    var scope4x by remember(selectedId, current) { mutableIntStateOf(current?.scope4x ?: 75) }
    var sniper by remember(selectedId, current) { mutableIntStateOf(current?.sniperScope ?: 55) }
    var notes by remember(selectedId, current) { mutableStateOf(current?.notes ?: "") }
    var linkedPkg by remember(selectedId, current) { mutableStateOf(current?.linkedGamePkg) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            core.sensitivity.exportToUri(uri)
                .onSuccess { count -> Toast.makeText(context, "Exported $count sensitivity profile(s)", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, "Export failed: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            core.sensitivity.importFromUri(uri)
                .onSuccess { count -> Toast.makeText(context, "Imported $count sensitivity profile(s)", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("sens_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NeonOrange)
            }
            Column(Modifier.weight(1f)) {
                Text("TOUCH & SENSITIVITY STUDIO", color = NeonOrange, fontFamily = SpaceGroteskFamily, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Personal reference profiles & supported device presets", color = Dim, fontSize = 11.sp)
            }
        }

        // Touch Presets (Standard / High / Ultra) with honest disclosure
        GlassCard(tint = Neon, blurEnabled = false) {
            Text("TOUCH RESPONSE PRESETS", color = Neon, fontFamily = SpaceGroteskFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "App-side / Android system animation & touch-timing presets only. DXCBOOSTER does NOT directly modify Free Fire's internal aim sensitivity.",
                color = Amber,
                fontSize = 11.sp
            )
            Segments(
                options = listOf(Tier.STANDARD to "Standard", Tier.HIGH to "High", Tier.ULTRA to "Ultra"),
                selected = config.tier,
                enabled = true,
                accent = Neon
            ) { tier ->
                work.launch { core.performanceEngine.setTier(tier) }
                Toast.makeText(context, "Touch preset set to ${tier.name}", Toast.LENGTH_SHORT).show()
            }
        }

        // Saved Profiles Bar + Export / Import
        GlassCard(tint = NeonOrange, blurEnabled = false) {
            Text("SENSITIVITY PROFILES", color = NeonOrange, fontFamily = SpaceGroteskFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                profiles.forEach { p ->
                    val sel = p.id == selectedId
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) NeonOrange.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                            .border(1.dp, if (sel) NeonOrange else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .clickable { selectedId = p.id }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(p.name, color = if (sel) NeonOrange else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("New", Modifier.weight(1f), NeonCyan, icon = Icons.Default.Add) {
                    selectedId = "sens_${System.currentTimeMillis()}"
                    name = "Custom Preset"
                    general = 100; redDot = 95; scope2x = 85; scope4x = 75; sniper = 55; notes = ""; linkedPkg = null
                }
                GlassButton("Export JSON", Modifier.weight(1f).testTag("sens_export_button"), NeonYellow, icon = Icons.Default.Download) {
                    exportLauncher.launch("dxcbooster-sensitivity.json")
                }
                GlassButton("Import JSON", Modifier.weight(1f).testTag("sens_import_button"), NeonPurple, icon = Icons.Default.UploadFile) {
                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
            }
        }

        // Editable 5-Scope Values + Game Link + Notes
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth().testTag("sens_name_input"),
                singleLine = true,
                label = { Text("Profile Name", fontSize = 11.sp) }
            )
            Spacer(Modifier.height(10.dp))
            SensSlider("General", general, Neon) { general = it }
            SensSlider("Red Dot", redDot, NeonCyan) { redDot = it }
            SensSlider("2x Scope", scope2x, NeonYellow) { scope2x = it }
            SensSlider("4x Scope", scope4x, NeonOrange) { scope4x = it }
            SensSlider("Sniper Scope", sniper, NeonPink) { sniper = it }

            Spacer(Modifier.height(8.dp))
            Text("Link to Game (shown inside Floating Panel notes)", color = Dim, fontSize = 11.sp)
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                games.forEach { g ->
                    val sel = linkedPkg == g.pkg
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) NeonCyan.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                            .border(1.dp, if (sel) NeonCyan else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .clickable { linkedPkg = if (sel) null else g.pkg }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(g.name, color = if (sel) NeonCyan else Color.White, fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                modifier = Modifier.fillMaxWidth().testTag("sens_notes_input"),
                label = { Text("Personal Notes", fontSize = 11.sp) },
                minLines = 2
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Save Profile", Modifier.weight(1f).testTag("sens_save_button"), Neon, icon = Icons.Default.Save) {
                    val saved = SensitivityProfile(selectedId, name, general, redDot, scope2x, scope4x, sniper, notes, linkedPkg)
                    core.sensitivity.saveProfile(saved)
                    linkedPkg?.let { pkg ->
                        core.gameLibrary.find(pkg)?.let { g ->
                            core.gameLibrary.upsert(g.copy(sensitivityProfileId = saved.id))
                        }
                    }
                    Toast.makeText(context, "Saved '${saved.name}'", Toast.LENGTH_SHORT).show()
                }
                GlassButton("Delete", Modifier.weight(1f), Danger, icon = Icons.Default.Delete) {
                    core.sensitivity.deleteProfile(selectedId)
                    selectedId = core.sensitivity.profiles.value.firstOrNull()?.id ?: "sens_${System.currentTimeMillis()}"
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SensSlider(label: String, value: Int, accent: Color, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text("$value", color = accent, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.toInt()) },
        valueRange = 0f..200f,
        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
    )
}

/** Universal Floating System + Gaming Focus + Game Session Detection Control Hub. */
@Composable
fun FloatingAndFocusHubScreen(
    core: CoreEngine,
    onOpenGameProfile: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val perms by core.permissions.snapshot.collectAsStateWithLifecycle()
    val games by core.gameLibrary.games.collectAsStateWithLifecycle()
    val focusActive by core.gamingFocus.active.collectAsStateWithLifecycle()
    val activeSession by core.sessionDetector.activeSession.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("float_hub_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NeonPurple)
            }
            Column(Modifier.weight(1f)) {
                Text("FLOATING SYSTEM & FOCUS", color = NeonPurple, fontFamily = SpaceGroteskFamily, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Game-only overlay, DND restore & dual-path detection", color = Dim, fontSize = 11.sp)
            }
        }

        // Session Detection Status
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Text("GAME SESSION DETECTION", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Active source: ${core.sessionDetector.detectionSourceLabel()}", color = Color.White, fontSize = 12.sp)
            Text(
                activeSession?.let { "Tracking: ${it.name} (Peak ${it.peakTempC}°C)" } ?: "No active game session currently running.",
                color = Dim,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Start Guard", Modifier.weight(1f), Neon) {
                    GameGuardService.start(context)
                    Toast.makeText(context, "Game Session Guard running", Toast.LENGTH_SHORT).show()
                }
                GlassButton("Show Panel", Modifier.weight(1f), NeonCyan) {
                    val targetPkg = activeSession?.pkg ?: games.firstOrNull { it.floating.enabled }?.pkg ?: games.firstOrNull()?.pkg.orEmpty()
                    if (!core.permissions.canDrawOverlays()) {
                        core.permissions.openOverlaySettings(context)
                        Toast.makeText(context, "Grant Overlay permission first.", Toast.LENGTH_SHORT).show()
                    } else if (targetPkg.isNotBlank()) {
                        FloatingOverlayService.showForGame(context, targetPkg, preview = activeSession == null)
                    } else {
                        Toast.makeText(context, "Add a game first in Gaming Library.", Toast.LENGTH_SHORT).show()
                    }
                }
                GlassButton("End", Modifier.weight(0.75f), Danger) {
                    FloatingOverlayService.stop(context)
                }
            }
        }

        // Permissions Required (Clear Explanations, Never Silent)
        GlassCard(tint = NeonPurple, blurEnabled = false) {
            Text("PERMISSIONS & PLATFORM LIMITS", color = NeonPurple, fontFamily = SpaceGroteskFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            PermActionRow("Overlay (Floating Panel)", perms.overlayGranted) {
                core.permissions.openOverlaySettings(context)
            }
            PermActionRow("Usage Access (Auto-Detect Fallback)", perms.usageStatsGranted) {
                core.permissions.openUsageAccessSettings(context)
            }
            PermActionRow("Do Not Disturb (Gaming Focus)", perms.dndPolicyGranted) {
                core.permissions.openDndPolicySettings(context)
            }
            PermActionRow("Modify Settings (Brightness / Rotation)", perms.writeSettingsGranted) {
                core.permissions.openWriteSettings(context)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Note: Floating panel defaults to OFF and activates ONLY during an enabled game session. Touch pass-through outside panel bounds uses Android WindowManager flags where OEM ROMs allow.",
                color = Dim,
                fontSize = 10.sp
            )
        }

        // Gaming Focus Manual Restore Safety
        GlassCard(tint = NeonPink, blurEnabled = false) {
            Text("GAMING FOCUS (DO NOT DISTURB)", color = NeonPink, fontFamily = SpaceGroteskFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                if (focusActive) "Gaming Focus DND is currently ACTIVE. Previous DND state will restore automatically when your game closes."
                else "Gaming Focus is STANDBY. Configure per-game DND rules inside any game's Smart Profile.",
                color = Color.White,
                fontSize = 11.sp
            )
            if (focusActive) {
                Spacer(Modifier.height(8.dp))
                GlassButton("Restore Previous DND Now", Modifier.fillMaxWidth(), Neon) {
                    val res = core.gamingFocus.restorePreviousSettings("Manual restore")
                    Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                }
            }
        }

        // Per-Game Floating Status List
        GlassCard(tint = NeonYellow, blurEnabled = false) {
            Text("PER-GAME FLOATING ACTIVATION", color = NeonYellow, fontFamily = SpaceGroteskFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            if (games.isEmpty()) {
                Text("Add a game in Gaming Library 2.0 to configure per-game floating rules.", color = Dim, fontSize = 11.sp)
            } else {
                games.forEach { g ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenGameProfile(g.pkg) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GameIconView(g.pkg, sizeDp = 32)
                        Spacer(Modifier.padding(start = 8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (g.floating.enabled) "ON · ${g.floating.mode.label} mode" else "OFF (default)",
                                color = if (g.floating.enabled) NeonPurple else Dim,
                                fontSize = 10.sp
                            )
                        }
                        NeonSwitch(
                            checked = g.floating.enabled,
                            enabled = true,
                            accent = NeonPurple
                        ) { next ->
                            if (next && !core.permissions.canDrawOverlays()) {
                                core.permissions.openOverlaySettings(context)
                                Toast.makeText(context, "Grant Overlay permission first.", Toast.LENGTH_SHORT).show()
                            } else {
                                core.gameLibrary.updateFloatingConfig(g.pkg) { it.copy(enabled = next) }
                                if (next) GameGuardService.start(context)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PermActionRow(title: String, granted: Boolean, onGrant: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = Color.White, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
        if (granted) {
            AccentBadge("Granted", Neon)
        } else {
            GlassButton("Grant", tint = NeonCyan, onClick = onGrant)
        }
    }
}
