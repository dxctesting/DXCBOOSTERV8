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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.Tier
import dxcflix.optimizer.com.gaming.FloatingMode
import dxcflix.optimizer.com.gaming.SmartGameEntry
import dxcflix.optimizer.com.service.FloatingOverlayService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Per-game Smart Profile Editor covering Performance, Floating Panel, HUD Layout, Gaming Focus, Touch, Sensitivity & Session History. */
@Composable
fun GameProfileSheet(
    core: CoreEngine,
    game: SmartGameEntry,
    onDismiss: () -> Unit,
    onLaunch: (SmartGameEntry) -> Unit
) {
    val context = LocalContext.current
    val layouts by core.hudLayouts.layouts.collectAsStateWithLifecycle()
    val sensProfiles by core.sensitivity.profiles.collectAsStateWithLifecycle()
    val perms by core.permissions.snapshot.collectAsStateWithLifecycle()
    val refreshRates = remember { core.performanceEngine.supportedRefreshRates() }

    var perfMode by remember(game.pkg) { mutableStateOf(game.performanceMode) }
    var renderScale by remember(game.pkg) { mutableIntStateOf(game.renderScale) }
    var targetHz by remember(game.pkg) { mutableFloatStateOf(game.targetRefreshHz) }

    var floatEnabled by remember(game.pkg) { mutableStateOf(game.floating.enabled) }
    var floatMode by remember(game.pkg) { mutableStateOf(game.floating.mode) }
    var floatScale by remember(game.pkg) { mutableFloatStateOf(game.floating.scale) }
    var floatAlpha by remember(game.pkg) { mutableFloatStateOf(game.floating.alpha) }
    var floatLocked by remember(game.pkg) { mutableStateOf(game.floating.positionLocked) }
    var floatAutoClose by remember(game.pkg) { mutableStateOf(game.floating.autoClose5s) }

    var hudLayoutId by remember(game.pkg) { mutableStateOf(game.hudLayoutId) }
    var focusDnd by remember(game.pkg) { mutableStateOf(game.focus.dndEnabled) }
    var focusStrict by remember(game.pkg) { mutableStateOf(game.focus.suppressNotifications) }
    var focusRestore by remember(game.pkg) { mutableStateOf(game.focus.restoreAfterSession) }

    var touchPreset by remember(game.pkg) { mutableStateOf(game.touchPreset) }
    var sensId by remember(game.pkg) { mutableStateOf(game.sensitivityProfileId) }
    var notes by remember(game.pkg) { mutableStateOf(game.sensitivityNotes) }

    fun buildUpdated(): SmartGameEntry = game.copy(
        performanceMode = perfMode,
        renderScale = renderScale,
        targetRefreshHz = targetHz,
        floating = game.floating.copy(
            enabled = floatEnabled,
            mode = floatMode,
            scale = floatScale,
            alpha = floatAlpha,
            positionLocked = floatLocked,
            autoClose5s = floatAutoClose
        ),
        hudLayoutId = hudLayoutId,
        focus = game.focus.copy(
            dndEnabled = focusDnd,
            suppressNotifications = focusStrict,
            restoreAfterSession = focusRestore
        ),
        touchPreset = touchPreset,
        sensitivityProfileId = sensId,
        sensitivityNotes = notes
    )

    GlassModal(tint = NeonYellow, onClose = onDismiss) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GameIconView(game.pkg, sizeDp = 40)
            Spacer(Modifier.padding(start = 10.dp))
            Column(Modifier.weight(1f)) {
                Text(game.name, color = NeonYellow, fontFamily = SpaceGroteskFamily, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(game.pkg, color = Dim, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(10.dp))

        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1) Performance & Display
            ProfileSection("PERFORMANCE & DISPLAY", Neon) {
                Segments(
                    options = listOf(
                        PerformanceMode.BALANCED to "Balanced",
                        PerformanceMode.HIGH to "High",
                        PerformanceMode.PERFORMANCE to "Performance"
                    ),
                    selected = perfMode,
                    enabled = true,
                    accent = Neon,
                    onSelect = { perfMode = it }
                )
                Spacer(Modifier.height(8.dp))
                Text("Render Scale: $renderScale%", color = Color.White, fontSize = 12.sp)
                Slider(
                    value = renderScale.toFloat(),
                    onValueChange = { renderScale = (it / 5f).toInt() * 5 },
                    valueRange = 60f..100f,
                    colors = SliderDefaults.colors(thumbColor = Neon, activeTrackColor = Neon)
                )
                Text("Refresh Rate Request", color = Dim, fontSize = 11.sp)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val hzOpts = listOf(0f) + refreshRates
                    hzOpts.forEach { hz ->
                        val label = if (hz == 0f) "Auto" else "${hz.toInt()} Hz"
                        val selected = targetHz == hz
                        Box(
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) Neon.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                                .border(1.dp, if (selected) Neon else Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                                .clickable { targetHz = hz }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, color = if (selected) Neon else Color.White, fontSize = 11.sp)
                        }
                    }
                }
            }

            // 2) Universal Floating Panel (Per Game)
            ProfileSection("UNIVERSAL FLOATING PANEL", NeonPurple) {
                ToggleHeader(
                    title = "Enable During ${game.name}",
                    subtitle = "Default OFF · Opens as Edge Slide Bar on game launch (tap/swipe to expand)",
                    checked = floatEnabled,
                    enabled = true,
                    accent = NeonPurple
                ) { next ->
                    if (next && !core.permissions.canDrawOverlays()) {
                        core.permissions.openOverlaySettings(context)
                        Toast.makeText(context, "Grant Display Over Other Apps first, then enable.", Toast.LENGTH_LONG).show()
                    } else {
                        floatEnabled = next
                    }
                }
                if (!perms.overlayGranted) {
                    Spacer(Modifier.height(4.dp))
                    Text("Overlay permission not granted yet. Tap above to open Android Overlay Settings.", color = Amber, fontSize = 10.sp)
                }
                Segments(
                    options = listOf(
                        FloatingMode.MINI to "MINI",
                        FloatingMode.COMPACT to "COMPACT",
                        FloatingMode.FULL to "FULL"
                    ),
                    selected = if (floatMode == FloatingMode.EDGE_HIDDEN) FloatingMode.FULL else floatMode,
                    enabled = true,
                    accent = NeonPurple,
                    onSelect = { floatMode = it }
                )
                Spacer(Modifier.height(8.dp))
                Text("Size: ${(floatScale * 100).toInt()}%", color = Color.White, fontSize = 11.sp)
                Slider(
                    value = floatScale,
                    onValueChange = { floatScale = it },
                    valueRange = 0.75f..1.35f,
                    colors = SliderDefaults.colors(thumbColor = NeonPurple, activeTrackColor = NeonPurple)
                )
                Text("Transparency: ${(floatAlpha * 100).toInt()}%", color = Color.White, fontSize = 11.sp)
                Slider(
                    value = floatAlpha,
                    onValueChange = { floatAlpha = it },
                    valueRange = 0.35f..1.0f,
                    colors = SliderDefaults.colors(thumbColor = NeonPurple, activeTrackColor = NeonPurple)
                )
                ToggleHeader("Lock Position", "Prevent accidental drags during play", floatLocked, true, NeonCyan) {
                    floatLocked = it
                }
                Spacer(Modifier.height(4.dp))
                ToggleHeader("Auto-Hide (~5s)", "Dock FULL/COMPACT to Screen Edge Tab after 5s idle", floatAutoClose, true, NeonCyan) {
                    floatAutoClose = it
                }
                Spacer(Modifier.height(6.dp))
                GlassButton(
                    text = "Preview Floating Panel Now",
                    modifier = Modifier.fillMaxWidth().testTag("preview_floating_button"),
                    tint = NeonPurple
                ) {
                    val saved = buildUpdated()
                    core.gameLibrary.upsert(saved)
                    if (!core.permissions.canDrawOverlays()) {
                        core.permissions.openOverlaySettings(context)
                    } else {
                        FloatingOverlayService.startForGame(context, saved.pkg, preview = true)
                    }
                }
            }

            // 3) Assigned Custom HUD Layout
            ProfileSection("ASSIGNED HUD LAYOUT", NeonCyan) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    layouts.forEach { l ->
                        val selected = l.id == hudLayoutId
                        Box(
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) NeonCyan.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                                .border(1.dp, if (selected) NeonCyan else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .clickable { hudLayoutId = l.id }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${l.name} (${l.widgets.size})", color = if (selected) NeonCyan else Color.White, fontSize = 11.sp)
                        }
                    }
                }
            }

            // 4) Gaming Focus Mode (Per Game)
            ProfileSection("GAMING FOCUS (OPTIONAL DND)", NeonPink) {
                ToggleHeader(
                    title = "Enable Do Not Disturb",
                    subtitle = "Silences interruptions during ${game.name} when DND access is granted",
                    checked = focusDnd,
                    enabled = true,
                    accent = NeonPink
                ) { next ->
                    if (next && !core.permissions.hasDndPolicyAccess()) {
                        core.permissions.openDndPolicySettings(context)
                        Toast.makeText(context, "Grant Do Not Disturb access first.", Toast.LENGTH_LONG).show()
                    } else {
                        focusDnd = next
                    }
                }
                Spacer(Modifier.height(4.dp))
                ToggleHeader("Strict Alarms Only", "Suppress priority notifications too", focusStrict, focusDnd, NeonPink) {
                    focusStrict = it
                }
                Spacer(Modifier.height(4.dp))
                ToggleHeader("Auto-Restore After Session", "Always restore previous DND state on exit", focusRestore, true, Neon) {
                    focusRestore = it
                }
            }

            // 5) Touch Preset & Sensitivity
            ProfileSection("TOUCH PRESET & SENSITIVITY", NeonOrange) {
                Segments(
                    options = listOf(Tier.STANDARD to "Standard", Tier.HIGH to "High", Tier.ULTRA to "Ultra"),
                    selected = touchPreset,
                    enabled = true,
                    accent = NeonOrange,
                    onSelect = { touchPreset = it }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "App-side / Android timing preset only. Does not directly alter Free Fire's internal aim sensitivity.",
                    color = Dim,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(8.dp))
                Text("Linked Sensitivity Profile", color = Dim, fontSize = 11.sp)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sensProfiles.forEach { sp ->
                        val selected = sensId == sp.id
                        Box(
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) NeonOrange.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                                .border(1.dp, if (selected) NeonOrange else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .clickable { sensId = if (selected) null else sp.id }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(sp.name, color = if (selected) NeonOrange else Color.White, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    modifier = Modifier.fillMaxWidth().testTag("game_profile_notes"),
                    label = { Text("Sensitivity / Strategy Notes", fontSize = 11.sp) },
                    minLines = 2
                )
            }

            // 6) Session History
            ProfileSection("SESSION HISTORY (${game.sessionHistory.size})", NeonCyan) {
                if (game.sessionHistory.isEmpty()) {
                    Text("No sessions recorded yet for ${game.name}.", color = Dim, fontSize = 11.sp)
                } else {
                    val fmt = remember { SimpleDateFormat("MMM dd HH:mm", Locale.US) }
                    game.sessionHistory.take(8).forEach { rec ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(fmt.format(Date(rec.startedAtMs)), color = Dim, fontSize = 11.sp)
                            Text(
                                "${formatDurationShort(rec.durationMs)} · Peak ${rec.peakTempC}°C · ${rec.performanceMode.name}",
                                color = Color.White,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Save", Modifier.weight(1f).testTag("save_smart_profile"), Neon, icon = Icons.Default.Save) {
                core.gameLibrary.upsert(buildUpdated())
                Toast.makeText(context, "Saved Smart Profile for ${game.name}", Toast.LENGTH_SHORT).show()
                onDismiss()
            }
            GlassButton("Save & Launch", Modifier.weight(1f), NeonYellow, icon = Icons.Default.PlayArrow) {
                val updated = buildUpdated()
                core.gameLibrary.upsert(updated)
                onLaunch(updated)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Remove", Modifier.weight(1f), Danger, icon = Icons.Default.Delete) {
                core.gameLibrary.removeGame(game.pkg)
                onDismiss()
            }
            GlassButton("Close", Modifier.weight(1f), Dim, icon = Icons.Default.Close, onClick = onDismiss)
        }
    }
}

@Composable
private fun ProfileSection(
    title: String,
    accent: Color,
    content: @Composable () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Text(title, color = accent, fontFamily = SpaceGroteskFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        content()
    }
}
