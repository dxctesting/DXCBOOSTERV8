package dxcflix.optimizer.com.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.phase4.AutomationAction
import dxcflix.optimizer.com.phase4.AutomationRule
import dxcflix.optimizer.com.phase4.AutomationTrigger
import dxcflix.optimizer.com.phase4.FloatingAlertType
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

// =============================================================================
// A. AUTOMATION STUDIO SCREEN (Rules, History, Permissions, Manual Test + Live Wave Preview)
// =============================================================================
@Composable
internal fun AutomationStudioScreen(core: CoreEngine, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rules by core.automation.rules.collectAsStateWithLifecycle()
    val history by core.automation.history.collectAsStateWithLifecycle()
    val activeAlert by core.automation.activeAlert.collectAsStateWithLifecycle()
    val safeMode by core.safeBackupShare.safeMode.collectAsStateWithLifecycle()

    var editingRule by remember { mutableStateOf<AutomationRule?>(null) }
    var testingRuleId by remember { mutableStateOf<String?>(null) }
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("automation_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text("AUTOMATION STUDIO", color = Neon, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Text("User-controlled rules · Non-intrusive Floating Color Wave alerts", color = Dim, fontSize = 11.sp)
            }
            GlassButton("New Rule", tint = Neon, icon = Icons.Default.Add, modifier = Modifier.testTag("automation_new_rule_btn")) {
                editingRule = AutomationRule(
                    id = "rule_${UUID.randomUUID().toString().take(8)}",
                    name = "Custom Rule",
                    trigger = AutomationTrigger.GAME_OPEN,
                    action = AutomationAction.ACTIVATE_SAVED_PROFILE,
                    thresholdValue = 20,
                    targetPerformanceMode = PerformanceMode.HIGH
                )
            }
        }

        if (safeMode.safeModeActive) {
            GlassCard(tint = Danger, blurEnabled = false) {
                Text("SAFE MODE ACTIVE", color = Danger, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text("Automation rules are paused while Safe Mode is ON.", color = Color.White, fontSize = 11.sp)
            }
        }

        // Live Non-Intrusive Floating Color Wave Indicator preview
        GlassCard(tint = activeAlert?.let { Color(android.graphics.Color.parseColor(it.type.colorHex)) } ?: NeonCyan, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("FLOATING WAVE ALERT STATUS", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (activeAlert != null) {
                    TextButton(onClick = { core.automation.clearAlert() }) {
                        Text("Clear", color = Dim, fontSize = 11.sp)
                    }
                }
            }
            if (activeAlert != null) {
                val c = Color(android.graphics.Color.parseColor(activeAlert!!.type.colorHex))
                Text(activeAlert!!.type.titleEn, color = c, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(activeAlert!!.message, color = Color.White, fontSize = 11.sp)
                Spacer(Modifier.height(8.dp))
                NeonWavePreviewBar(color = c, height = 4.dp)
            } else {
                Text("Idle · Edge Slide Bar glows default Neon Green. Tap any test alert below to preview:", color = Dim, fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FloatingAlertType.entries.take(3).forEach { t ->
                    val c = Color(android.graphics.Color.parseColor(t.colorHex))
                    GlassButton(
                        text = t.name.substringBefore("_"),
                        modifier = Modifier.weight(1f),
                        tint = c
                    ) {
                        core.automation.emitAlert(t, "Preview: ${t.titleEn}")
                    }
                }
            }
        }

        // Rule list
        rules.forEach { rule ->
            val (permOk, permNote) = core.automation.permissionStatusFor(rule.action)
            val isTesting = testingRuleId == rule.id
            GlassCard(tint = if (rule.enabled) Neon else Color.White, blurEnabled = false) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(rule.name, color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("When: ${rule.trigger.label}${if (rule.trigger.needsThreshold) " (${rule.thresholdValue})" else ""}", color = NeonCyan, fontSize = 11.sp)
                        Text("Then: ${rule.action.label}", color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp)
                        Text("Permission: $permNote", color = if (permOk) Neon else Amber, fontSize = 10.sp)
                    }
                    NeonSwitch(
                        checked = rule.enabled,
                        enabled = !safeMode.safeModeActive,
                        accent = Neon
                    ) { core.automation.toggleRule(rule.id, it) }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(
                        text = if (isTesting) "Testing…" else "Test",
                        modifier = Modifier.weight(1f).testTag("rule_test_${rule.id}"),
                        tint = NeonCyan,
                        icon = Icons.Default.PlayArrow,
                        loading = isTesting
                    ) {
                        scope.launch {
                            testingRuleId = rule.id
                            val res = core.automation.testRuleManually(rule, safeModeBlocked = safeMode.safeModeActive)
                            testingRuleId = null
                            Toast.makeText(context, res.outcome, Toast.LENGTH_SHORT).show()
                        }
                    }
                    GlassButton(
                        text = "Edit",
                        modifier = Modifier.weight(1f),
                        tint = NeonYellow,
                        icon = Icons.Default.Edit
                    ) { editingRule = rule }
                    GlassButton(
                        text = "Delete",
                        modifier = Modifier.weight(1f),
                        tint = Danger,
                        icon = Icons.Default.Delete
                    ) { core.automation.deleteRule(rule.id) }
                }
            }
        }

        // Rule History
        GlassCard(tint = NeonPurple, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("RULE EXECUTION HISTORY (${history.size})", color = NeonPurple, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (history.isNotEmpty()) {
                    TextButton(onClick = { core.automation.clearHistory() }) {
                        Text("Clear", color = Dim, fontSize = 11.sp)
                    }
                }
            }
            if (history.isEmpty()) {
                Text("No rules triggered yet. Tap Test on any rule above.", color = Dim, fontSize = 11.sp)
            } else {
                history.take(12).forEach { h ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (h.success) Neon else Amber))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${fmt.format(Date(h.timestampMs))} · ${h.ruleName}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text(h.outcome, color = Dim, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    editingRule?.let { draft ->
        RuleEditorDialog(
            initial = draft,
            onSave = { saved ->
                core.automation.createOrUpdateRule(saved)
                editingRule = null
            },
            onDismiss = { editingRule = null }
        )
    }
}

@Composable
private fun RuleEditorDialog(
    initial: AutomationRule,
    onSave: (AutomationRule) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var trigger by remember { mutableStateOf(initial.trigger) }
    var action by remember { mutableStateOf(initial.action) }
    var threshold by remember { mutableIntStateOf(initial.thresholdValue) }
    var mode by remember { mutableStateOf(initial.targetPerformanceMode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0A0F1A),
        title = { Text("Configure Automation Rule", color = Neon, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Rule Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Trigger", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                AutomationTrigger.entries.forEach { t ->
                    GlassButton(
                        text = t.label,
                        modifier = Modifier.fillMaxWidth(),
                        tint = if (trigger == t) NeonCyan else Color.White
                    ) { trigger = t }
                }
                if (trigger.needsThreshold) {
                    Text("Threshold: $threshold ${if (trigger == AutomationTrigger.LOW_BATTERY) "%" else "°C"}", color = Amber, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton("-5", Modifier.weight(1f), Amber) { threshold = (threshold - 5).coerceAtLeast(10) }
                        GlassButton("+5", Modifier.weight(1f), Amber) { threshold = (threshold + 5).coerceAtMost(55) }
                    }
                }
                Text("Action", color = NeonPurple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                AutomationAction.entries.forEach { a ->
                    GlassButton(
                        text = a.label,
                        modifier = Modifier.fillMaxWidth(),
                        tint = if (action == a) NeonPurple else Color.White
                    ) { action = a }
                }
                if (action == AutomationAction.SELECT_PERFORMANCE_MODE) {
                    Segments(
                        listOf(PerformanceMode.BALANCED to "Balanced", PerformanceMode.HIGH to "High", PerformanceMode.PERFORMANCE to "Performance"),
                        mode,
                        true,
                        Neon
                    ) { mode = it }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    initial.copy(
                        name = name.trim().ifBlank { "Automation Rule" },
                        trigger = trigger,
                        action = action,
                        thresholdValue = threshold,
                        targetPerformanceMode = mode
                    )
                )
            }) { Text("Save Rule", color = Neon, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Dim) }
        }
    )
}

// =============================================================================
// D. SAFE MODE & RECOVERY CENTER SCREEN
// =============================================================================
@Composable
internal fun SafeModeRecoveryScreen(core: CoreEngine, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeState by core.safeBackupShare.safeMode.collectAsStateWithLifecycle()
    val logs by core.logger.entries.collectAsStateWithLifecycle()
    var restoring by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("safemode_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text("SAFE MODE & RECOVERY", color = Amber, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Text("Instant overlay shutdown, saved-state restore & honest rollback limits", color = Dim, fontSize = 11.sp)
            }
        }

        GlassCard(tint = if (safeState.safeModeActive) Danger else Neon, blurEnabled = false) {
            ToggleHeader(
                title = "DXCBOOSTER Safe Mode",
                subtitle = "Disables floating panels, stops monitoring services & blocks new display changes",
                checked = safeState.safeModeActive,
                enabled = true,
                accent = Danger
            ) { on ->
                val msg = if (on) core.safeBackupShare.enableSafeMode() else core.safeBackupShare.disableSafeMode()
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
            if (safeState.lastSafeActionNote.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(safeState.lastSafeActionNote, color = NeonCyan, fontSize = 11.sp)
            }
        }

        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Text("RECOVERY ACTIONS", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(
                "Saved journal entries: ${core.performanceEngine.modifiedCount()}. DXCBOOSTER only restores settings where it saved a previous state and never claims arbitrary custom shell scripts can always be reversed.",
                color = Dim,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(10.dp))
            GlassButton(
                text = "Disable Floating Panels & Services",
                modifier = Modifier.fillMaxWidth().testTag("safe_stop_services_btn"),
                tint = Amber,
                icon = Icons.Default.Shield
            ) {
                core.safeBackupShare.disableAllOverlaysAndServices()
                Toast.makeText(context, "Overlays and monitoring services stopped", Toast.LENGTH_SHORT).show()
            }
            Spacer(Modifier.height(8.dp))
            GlassButton(
                text = if (restoring) "Restoring Saved State…" else "Restore Saved Previous Settings",
                modifier = Modifier.fillMaxWidth().testTag("safe_restore_saved_btn"),
                tint = Neon,
                icon = Icons.Default.Restore,
                loading = restoring
            ) {
                scope.launch {
                    restoring = true
                    val msg = core.safeBackupShare.restoreSavedPreviousSettings()
                    restoring = false
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            }
            Spacer(Modifier.height(8.dp))
            GlassButton(
                text = "Reset DXCBOOSTER App Preferences",
                modifier = Modifier.fillMaxWidth().testTag("safe_reset_prefs_btn"),
                tint = Danger,
                icon = Icons.Default.Warning
            ) { showResetConfirm = true }
        }

        GlassCard(tint = NeonPurple, blurEnabled = false) {
            Text("RECENT APP CHANGES (${logs.size})", color = NeonPurple, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            logs.takeLast(10).reversed().forEach { e ->
                Text("${e.time} [${e.tag}] ${e.message}", color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp, fontFamily = JetBrainsMonoFamily)
                Spacer(Modifier.height(3.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = Color(0xFF0A0F1A),
            title = { Text("Reset DXCBOOSTER Preferences?", color = Danger, fontWeight = FontWeight.Bold) },
            text = { Text("Resets toggles, Theme Studio, and Automation rules to safe defaults. Installed apps and user files are untouched.", color = Color.White, fontSize = 12.sp) },
            confirmButton = {
                TextButton(onClick = {
                    val msg = core.safeBackupShare.resetAppPreferences()
                    showResetConfirm = false
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }) { Text("Reset", color = Danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showResetConfirm = false }) { Text("Cancel", color = Dim) } }
        )
    }
}

// =============================================================================
// E & F. BACKUP, RESTORE & VALIDATED GAME PROFILE SHARING SCREEN
// =============================================================================
@Composable
internal fun BackupAndShareScreen(core: CoreEngine, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val games by core.gameLibrary.games.collectAsStateWithLifecycle()
    var includeSessions by rememberSaveable { mutableStateOf(false) }
    var statusMsg by rememberSaveable { mutableStateOf("") }
    var shareCodeInput by rememberSaveable { mutableStateOf("") }
    var generatedCode by rememberSaveable { mutableStateOf("") }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val json = core.safeBackupShare.createBackupJson(includeSessions)
            context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                ?: error("Could not write backup file.")
            core.cloudSync.markLocalBundlePrepared()
            statusMsg = "Backup exported cleanly (zero private credentials included)."
        }.onFailure { statusMsg = "Export failed: ${it.message}" }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
                ?: error("Could not read selected file.")
            core.safeBackupShare.restoreFromBackupJson(raw).getOrThrow()
        }.onSuccess { statusMsg = it }
            .onFailure { statusMsg = "Restore rejected: ${it.message}" }
    }

    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("backup_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text("BACKUP & PROFILE SHARE", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Text("SAF JSON Backup/Restore · Script-free validated profile codes", color = Dim, fontSize = 11.sp)
            }
        }

        // Section E: Backup & Restore
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Text("FULL VALIDATED BACKUP (JSON)", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("Includes preferences, game profiles, HUD layouts, floating settings, sensitivity notes, automation rules, theme studio & metadata. Zero credentials.", color = Dim, fontSize = 11.sp)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = includeSessions, onCheckedChange = { includeSessions = it })
                Text("Include optional gaming session history", color = Color.White, fontSize = 12.sp)
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = "Export Backup",
                    modifier = Modifier.weight(1f).testTag("backup_export_btn"),
                    tint = Neon,
                    icon = Icons.Default.Backup
                ) { exportLauncher.launch("DXCBOOSTER_Backup_v4.json") }
                GlassButton(
                    text = "Import Backup",
                    modifier = Modifier.weight(1f).testTag("backup_import_btn"),
                    tint = NeonCyan,
                    icon = Icons.Default.UploadFile
                ) { importLauncher.launch(arrayOf("application/json", "text/*")) }
            }
            if (statusMsg.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(statusMsg, color = NeonYellow, fontSize = 11.sp)
            }
        }

        // Section F: Validated Game Profile Sharing
        GlassCard(tint = NeonPurple, blurEnabled = false) {
            Text("GAME PROFILE SHARING", color = NeonPurple, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("Share per-game presets safely via validated share codes. Executable scripts are strictly blocked.", color = Dim, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            games.take(5).forEach { game ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(game.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("${game.performanceMode.name} · ${game.renderScale}% · ${game.touchPreset.name}", color = Dim, fontSize = 10.sp)
                    }
                    GlassButton("Share Code", tint = NeonPurple, icon = Icons.Default.Share) {
                        val code = core.safeBackupShare.exportGameProfileCode(game)
                        generatedCode = code
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("DXC Profile", code))
                        Toast.makeText(context, "Copied validated share code for ${game.name}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (generatedCode.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text("Last Generated Code (copied):", color = Neon, fontSize = 10.sp)
                Text(generatedCode.take(86) + "…", color = Color.White, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
            }

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = shareCodeInput,
                onValueChange = { shareCodeInput = it },
                label = { Text("Paste DXCPROFILE1:... code or JSON") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("profile_share_input")
            )
            Spacer(Modifier.height(8.dp))
            GlassButton(
                text = "Validate & Import Profile",
                modifier = Modifier.fillMaxWidth().testTag("profile_share_import_btn"),
                tint = NeonCyan,
                icon = Icons.Default.AutoAwesome
            ) {
                core.safeBackupShare.importGameProfileCode(shareCodeInput)
                    .onSuccess { imported ->
                        statusMsg = "Imported validated profile for '${imported.name}' (${imported.pkg})."
                        shareCodeInput = ""
                        Toast.makeText(context, statusMsg, Toast.LENGTH_SHORT).show()
                    }
                    .onFailure {
                        statusMsg = "Blocked: ${it.message}"
                        Toast.makeText(context, statusMsg, Toast.LENGTH_LONG).show()
                    }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}
