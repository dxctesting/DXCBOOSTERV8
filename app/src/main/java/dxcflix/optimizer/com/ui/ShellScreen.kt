package dxcflix.optimizer.com.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import dxcflix.optimizer.com.module.ModuleCompatibility
import dxcflix.optimizer.com.module.ModuleInspectionResult
import dxcflix.optimizer.com.shell.ImportedScript
import dxcflix.optimizer.com.shell.IssueSeverity
import dxcflix.optimizer.com.shell.ScriptImportPreview
import dxcflix.optimizer.com.shell.ShizukuState
import dxcflix.optimizer.com.shell.TerminalEntry
import kotlinx.coroutines.launch

private enum class ShellSubTab(val label: String) {
    CONSOLE("Console"),
    SCRIPTS("Scripts"),
    SAVED("Saved & History")
}

@Composable
fun ShellPage(
    core: CoreEngine,
    onModuleInstalled: () -> Unit
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val entries by core.shellEngine.entries.collectAsStateWithLifecycle()
    val runningOpId by core.shellEngine.runningOpId.collectAsStateWithLifecycle()
    val history by core.shellEngine.history.collectAsStateWithLifecycle()
    val savedCommands by core.shellEngine.savedCommands.collectAsStateWithLifecycle()
    val scripts by core.shellEngine.scripts.collectAsStateWithLifecycle()
    val shizukuDiag by core.shizuku.diagnostics.collectAsStateWithLifecycle()

    var subTab by rememberSaveable { mutableStateOf(ShellSubTab.CONSOLE) }
    var commandText by rememberSaveable { mutableStateOf("") }
    var saveSnippetDialog by remember { mutableStateOf(false) }

    var pendingScriptPreview by remember { mutableStateOf<ScriptImportPreview?>(null) }
    var confirmRunScript by remember { mutableStateOf<ImportedScript?>(null) }
    var pendingModuleUri by remember { mutableStateOf<Uri?>(null) }
    var pendingModuleInspection by remember { mutableStateOf<ModuleInspectionResult?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }

    val shPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                core.shellEngine.inspectScriptUri(uri)
                    .onSuccess { pendingScriptPreview = it }
                    .onFailure { importError = it.message ?: "Failed to read .sh file." }
            }
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                core.moduleManager.inspectZipUri(uri)
                    .onSuccess {
                        pendingModuleUri = uri
                        pendingModuleInspection = it
                    }
                    .onFailure { importError = it.message ?: "Failed to inspect ZIP archive." }
            }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // TWO SEPARATE LIQUID GLASS IMPORT BUTTONS (Requirement D)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton(
                text = s.addShFile,
                modifier = Modifier.weight(1f).testTag("add_sh_file_button"),
                tint = NeonCyan,
                icon = Icons.Default.Description
            ) {
                shPicker.launch(arrayOf("text/*", "application/x-sh", "application/octet-stream", "*/*"))
            }
            GlassButton(
                text = s.importModule,
                modifier = Modifier.weight(1f).testTag("import_module_button"),
                tint = NeonMagenta,
                icon = Icons.Default.Extension
            ) {
                zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            }
        }

        // Privilege banner clearly distinguishing Shell UID 2000 from Root
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(GlassDarkSurface.copy(alpha = 0.85f))
                .border(1.dp, NeonCyan.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Terminal, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = shizukuDiag.privilegeSummary,
                    color = if (shizukuDiag.state == ShizukuState.CONNECTED) Color.White else Amber,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AccentBadge(
                text = if (runningOpId != null) "RUNNING" else "aSHELL",
                color = if (runningOpId != null) NeonYellow else ElectricBlue
            )
        }

        Segments(
            options = ShellSubTab.entries.map { it to it.label },
            selected = subTab,
            enabled = true,
            accent = NeonCyan
        ) { subTab = it }

        androidx.compose.animation.AnimatedContent(
            targetState = subTab,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                (androidx.compose.animation.slideInHorizontally(
                    androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 440f)
                ) { dir * (it / 6) } + androidx.compose.animation.fadeIn(
                    androidx.compose.animation.core.tween(180)
                )).togetherWith(
                    androidx.compose.animation.slideOutHorizontally(
                        androidx.compose.animation.core.tween(150)
                    ) { -dir * (it / 8) } + androidx.compose.animation.fadeOut(
                        androidx.compose.animation.core.tween(130)
                    )
                )
            },
            label = "shellSubTab"
        ) { activeTab ->
        when (activeTab) {
            ShellSubTab.CONSOLE -> {
                ConsoleSection(
                    entries = entries,
                    commandText = commandText,
                    onCommandChange = { commandText = it },
                    running = runningOpId != null,
                    onExecute = {
                        if (commandText.isNotBlank()) {
                            core.shellEngine.executeAsync(commandText)
                            commandText = ""
                        }
                    },
                    onStop = { core.shellEngine.stopActive() },
                    onClear = { core.shellEngine.clearConsole() },
                    onCopy = {
                        val ok = core.shellEngine.copyConsoleOutput()
                        Toast.makeText(context, if (ok) "Output copied" else "Copy failed", Toast.LENGTH_SHORT).show()
                    },
                    onSaveCurrent = { saveSnippetDialog = true }
                )
            }

            ShellSubTab.SCRIPTS -> {
                ScriptsLibrarySection(
                    scripts = scripts,
                    running = runningOpId != null,
                    onImportScript = {
                        shPicker.launch(arrayOf("text/*", "application/x-sh", "application/octet-stream", "*/*"))
                    },
                    onRequestRun = { confirmRunScript = it },
                    onDelete = { core.shellEngine.deleteScript(it.id) }
                )
            }

            ShellSubTab.SAVED -> {
                SavedAndHistorySection(
                    saved = savedCommands,
                    history = history,
                    running = runningOpId != null,
                    onPickCommand = { cmd ->
                        commandText = cmd
                        subTab = ShellSubTab.CONSOLE
                    },
                    onRunNow = { cmd ->
                        subTab = ShellSubTab.CONSOLE
                        core.shellEngine.executeAsync(cmd)
                    },
                    onAddSaved = { saveSnippetDialog = true },
                    onDeleteSaved = { core.shellEngine.deleteSavedCommand(it) }
                )
            }
        }
        }
    }

    pendingScriptPreview?.let { preview ->
        ScriptImportPreviewModal(
            preview = preview,
            onSaveOnly = { category ->
                core.shellEngine.saveImportedScript(preview, category)
                pendingScriptPreview = null
                subTab = ShellSubTab.SCRIPTS
            },
            onSaveAndConfirmRun = { category ->
                val saved = core.shellEngine.saveImportedScript(preview, category)
                pendingScriptPreview = null
                confirmRunScript = saved
            },
            onClose = { pendingScriptPreview = null }
        )
    }

    confirmRunScript?.let { script ->
        AlertDialog(
            onDismissRequest = { confirmRunScript = null },
            containerColor = Color(0xF50B0E13),
            title = { Text("Execute '${script.name}'?", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This script will run through Shizuku UserService (${shizukuDiag.privilegeSummary}).", color = Color.White, fontSize = 12.sp)
                    Text(script.validation.summary, color = if (script.validation.validSyntax) Neon else Danger, fontSize = 12.sp)
                    if (script.validation.hasDangerousPatterns) {
                        Text("WARNING: High-risk destructive or reboot command detected. Only proceed if you trust every line.", color = Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        script.preview.take(450),
                        color = Dim,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.7f))
                            .padding(8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = script
                        confirmRunScript = null
                        subTab = ShellSubTab.CONSOLE
                        scope.launch { core.shellEngine.executeScript(target) }
                    },
                    modifier = Modifier.testTag("confirm_run_script_button")
                ) { Text("Run Script", color = Neon) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRunScript = null }) { Text("Cancel", color = Dim) }
            }
        )
    }

    val modInspection = pendingModuleInspection
    val modUri = pendingModuleUri
    if (modInspection != null && modUri != null) {
        ModuleImportPreviewModal(
            inspection = modInspection,
            onConfirmInstall = {
                scope.launch {
                    core.moduleManager.installFromUri(modUri, modInspection)
                        .onSuccess {
                            pendingModuleInspection = null
                            pendingModuleUri = null
                            Toast.makeText(context, "Installed ${it.manifest.name}", Toast.LENGTH_SHORT).show()
                            onModuleInstalled()
                        }
                        .onFailure {
                            pendingModuleInspection = null
                            pendingModuleUri = null
                            importError = it.message ?: "Module install failed."
                        }
                }
            },
            onClose = {
                pendingModuleInspection = null
                pendingModuleUri = null
            }
        )
    }

    if (saveSnippetDialog) {
        SaveCommandDialog(
            initialCommand = commandText,
            onSave = { label, cmd ->
                core.shellEngine.addSavedCommand(label, cmd)
                saveSnippetDialog = false
            },
            onDismiss = { saveSnippetDialog = false }
        )
    }

    importError?.let { err ->
        AlertDialog(
            onDismissRequest = { importError = null },
            containerColor = Color(0xF50B0E13),
            title = { Text("Import Error", color = Danger, fontWeight = FontWeight.Bold) },
            text = { Text(err, color = Color.White, fontSize = 13.sp) },
            confirmButton = { TextButton(onClick = { importError = null }) { Text("OK", color = NeonCyan) } }
        )
    }
}

@Composable
private fun ConsoleSection(
    entries: List<TerminalEntry>,
    commandText: String,
    onCommandChange: (String) -> Unit,
    running: Boolean,
    onExecute: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onCopy: () -> Unit,
    onSaveCurrent: () -> Unit
) {
    val s = LocalStrings.current
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size, entries.lastOrNull()?.running) {
        if (entries.isNotEmpty()) listState.scrollToItem(entries.lastIndex)
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Command input bar
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            OutlinedTextField(
                value = commandText,
                onValueChange = onCommandChange,
                placeholder = { Text(s.shellPlaceholder, color = Dim, fontSize = 12.sp) },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = JetBrainsMonoFamily,
                    color = Color.White,
                    fontSize = 13.sp
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                    cursorColor = NeonCyan
                ),
                modifier = Modifier.fillMaxWidth().testTag("shell_command_input")
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = if (running) "Running…" else s.execute,
                    modifier = Modifier.weight(1f).testTag("shell_execute_button"),
                    tint = Neon,
                    enabled = !running && commandText.isNotBlank(),
                    icon = Icons.Default.PlayArrow,
                    loading = running,
                    onClick = onExecute
                )
                GlassButton(
                    text = s.stop,
                    modifier = Modifier.weight(1f).testTag("shell_stop_button"),
                    tint = Danger,
                    enabled = running,
                    icon = Icons.Default.Stop,
                    onClick = onStop
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(s.copy, Modifier.weight(1f), NeonCyan, icon = Icons.Default.ContentCopy, onClick = onCopy)
                GlassButton(s.clear, Modifier.weight(1f), Amber, icon = Icons.Default.DeleteSweep, onClick = onClear)
                GlassButton("Save", Modifier.weight(1f), ElectricBlue, icon = Icons.Default.Bookmark, onClick = onSaveCurrent)
            }
        }

        // Live output window
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF04070B))
                .border(1.dp, NeonCyan.copy(alpha = 0.26f), RoundedCornerShape(18.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (entries.isEmpty()) {
                item(key = "console_ready_card") {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Terminal, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(28.dp))
                            Column {
                                Text("aSHELL Console Ready", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    "Execute real Android shell commands via Shizuku UID 2000 or tap a safe starter probe below:",
                                    color = Dim,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                        val starters = listOf(
                            "UID Check" to "id",
                            "Device Info" to "getprop ro.product.model",
                            "Battery Dump" to "dumpsys battery",
                            "Display Size" to "wm size"
                        )
                        starters.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { (label, cmd) ->
                                    GlassButton(
                                        text = label,
                                        tint = NeonCyan,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        onCommandChange(cmd)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            items(entries, key = { it.id }) { e ->
                val statusColor = when {
                    e.running -> NeonYellow
                    e.cancelled -> Amber
                    e.succeeded -> Neon
                    else -> Danger
                }
                val statusLabel = when {
                    e.running -> "RUNNING..."
                    e.cancelled -> "STOPPED (130)"
                    e.succeeded -> "OK (0) · ${e.durationMs}ms"
                    else -> "FAILED (${e.exitCode}) · ${e.durationMs}ms"
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("[${e.time}] $ ${e.command}", color = NeonCyan, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        Text(statusLabel, color = statusColor, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    if (e.stdout.isNotBlank()) {
                        Text(e.stdout, color = Color.White, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                    }
                    if (e.stderr.isNotBlank()) {
                        Text(e.stderr, color = Danger, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                    }
                    if (!e.unsupportedReason.isNullOrBlank()) {
                        Text("Why: ${e.unsupportedReason}", color = Amber, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScriptsLibrarySection(
    scripts: List<ImportedScript>,
    running: Boolean,
    onImportScript: () -> Unit,
    onRequestRun: (ImportedScript) -> Unit,
    onDelete: (ImportedScript) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (scripts.isEmpty()) {
            item(key = "scripts_empty_guide") {
                GlassCard(modifier = Modifier.staggeredReveal(0), tint = NeonCyan, blurEnabled = false) {
                    Text("Imported .sh Script Library", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Import any .sh file via Android Storage Access Framework. DXCBOOSTER validates syntax, flags dangerous or root-only patterns, previews every line, and requires confirmation before execution.",
                        color = Dim,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    GlassButton(
                        text = "Import .sh Script Now",
                        modifier = Modifier.fillMaxWidth(),
                        tint = NeonCyan,
                        icon = Icons.Default.Description,
                        onClick = onImportScript
                    )
                }
            }
            item(key = "scripts_safety_card") {
                GlassCard(modifier = Modifier.staggeredReveal(1), tint = ElectricBlue, blurEnabled = false) {
                    Text("SCRIPT SAFETY CHECKS", color = ElectricBlue, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("• Automatic syntax & unbalanced quote check before saving", color = Color.White.copy(alpha = 0.9f), fontSize = 11.5.sp)
                    Text("• Flags destructive patterns (rm -rf, dd, reboot, su) honestly", color = Amber, fontSize = 11.5.sp)
                    Text("• Runs strictly under Shizuku UID 2000 with live Stop button", color = Neon, fontSize = 11.5.sp)
                }
            }
        }
        items(scripts, key = { it.id }) { script ->
            val badgeColor = when {
                !script.validation.validSyntax -> Danger
                script.validation.hasDangerousPatterns || script.validation.requiresRootLikely -> Amber
                else -> Neon
            }
            GlassCard(tint = badgeColor, blurEnabled = false) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(script.name, color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${script.category} · ${script.byteSize} B · ${script.validation.lineCount} lines", color = Dim, fontSize = 11.sp)
                    }
                    IconButton(onClick = { onDelete(script) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete script", tint = Danger, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                AccentBadge(script.validation.summary, badgeColor)
                script.lastRunSummary?.let {
                    Text("Last run: $it", color = NeonCyan, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    script.preview.lineSequence().take(5).joinToString("\n"),
                    color = Dim,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(8.dp)
                )
                Spacer(Modifier.height(8.dp))
                GlassButton(
                    text = "Review & Execute",
                    modifier = Modifier.fillMaxWidth(),
                    tint = NeonCyan,
                    enabled = !running,
                    icon = Icons.Default.PlayArrow
                ) { onRequestRun(script) }
            }
        }
    }
}

@Composable
private fun SavedAndHistorySection(
    saved: List<dxcflix.optimizer.com.shell.SavedCommand>,
    history: List<String>,
    running: Boolean,
    onPickCommand: (String) -> Unit,
    onRunNow: (String) -> Unit,
    onAddSaved: () -> Unit,
    onDeleteSaved: (String) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("SAVED COMMANDS", color = ElectricBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                GlassButton("Add Snippet", tint = ElectricBlue, icon = Icons.Default.Add, onClick = onAddSaved)
            }
        }
        items(saved, key = { it.id }) { item ->
            GlassCard(tint = ElectricBlue, blurEnabled = false) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { onPickCommand(item.command) }) {
                        Text(item.label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(item.command, color = NeonCyan, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, maxLines = 2)
                    }
                    IconButton(onClick = { onRunNow(item.command) }, enabled = !running) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Run saved command", tint = Neon, modifier = Modifier.size(22.dp))
                    }
                    IconButton(onClick = { onDeleteSaved(item.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete saved command", tint = Danger, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Icon(Icons.Default.History, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("COMMAND HISTORY (${history.size})", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (history.isEmpty()) {
            item { Text("Executed commands appear here.", color = Dim, fontSize = 12.sp) }
        } else {
            items(history) { cmd ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GlassDarkSurface.copy(alpha = 0.85f))
                        .clickable { onPickCommand(cmd) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(cmd, color = Color.White, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { onRunNow(cmd) }, enabled = !running) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Re-run command", tint = NeonCyan, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScriptImportPreviewModal(
    preview: ScriptImportPreview,
    onSaveOnly: (String) -> Unit,
    onSaveAndConfirmRun: (String) -> Unit,
    onClose: () -> Unit
) {
    var category by remember { mutableStateOf("Custom") }
    val statusColor = when {
        !preview.validation.validSyntax -> Danger
        preview.validation.hasDangerousPatterns || preview.validation.requiresRootLikely -> Amber
        else -> Neon
    }
    GlassModal(tint = NeonCyan, onClose = onClose) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Preview Imported Script", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("${preview.name} · ${preview.byteSize} bytes · ${preview.validation.lineCount} lines", color = Color.White, fontSize = 13.sp)
            AccentBadge(preview.validation.summary, statusColor)

            if (preview.validation.issues.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("SYNTAX & SAFETY REPORT", color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    preview.validation.issues.take(6).forEach { issue ->
                        val c = when (issue.severity) {
                            IssueSeverity.ERROR -> Danger
                            IssueSeverity.WARNING -> Amber
                            IssueSeverity.INFO -> NeonCyan
                        }
                        Text("Line ${issue.line} [${issue.severity}]: ${issue.message}", color = c, fontSize = 11.sp)
                    }
                }
            }

            OutlinedTextField(
                value = category,
                onValueChange = { category = it },
                label = { Text("Category / Folder Tag") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                preview.content.take(2500),
                color = Color.White,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(10.dp)
            )
            Text("Scripts are never executed silently. Save to organize or confirm to execute.", color = Dim, fontSize = 11.sp)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Save Script", Modifier.weight(1f), ElectricBlue, icon = Icons.Default.Save) {
                    onSaveOnly(category)
                }
                GlassButton("Save & Run", Modifier.weight(1f), Neon, enabled = preview.validation.validSyntax, icon = Icons.Default.PlayArrow) {
                    onSaveAndConfirmRun(category)
                }
            }
            GlassButton("Close", Modifier.fillMaxWidth(), Danger, icon = Icons.Default.Close, onClick = onClose)
        }
    }
}

@Composable
fun ModuleImportPreviewModal(
    inspection: ModuleInspectionResult,
    onConfirmInstall: () -> Unit,
    onClose: () -> Unit
) {
    val compatColor = when (inspection.compatibility) {
        ModuleCompatibility.COMPATIBLE -> Neon
        ModuleCompatibility.PARTIAL -> Amber
        ModuleCompatibility.INCOMPATIBLE -> Danger
    }
    GlassModal(tint = NeonMagenta, onClose = onClose) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 580.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Module Archive Inspection", color = NeonMagenta, fontFamily = SpaceGroteskFamily, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("${inspection.archiveName} · ${inspection.entryCount} entries · ${inspection.totalBytes / 1024} KB", color = Dim, fontSize = 12.sp)
            AccentBadge(inspection.compatibility.label, compatColor)

            if (!inspection.archiveSafe) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Danger.copy(alpha = 0.16f)).padding(10.dp)) {
                    Text("SECURITY ERRORS (BLOCKED)", color = Danger, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    inspection.securityErrors.forEach { Text("• $it", color = Color.White, fontSize = 12.sp) }
                }
            }

            inspection.manifest?.let { m ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("${m.name}  v${m.version}", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Author: ${m.author} · Format: ${m.format.label}", color = NeonPurple, fontSize = 11.sp)
                    Text(m.description, color = Dim, fontSize = 12.sp)
                    Text("Declared actions: ${m.actions.size} · WebUI: ${if (inspection.hasSafeWebUi) "Safe local webroot" else "None"}", color = NeonCyan, fontSize = 11.sp)
                }
            }

            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(compatColor.copy(alpha = 0.12f)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text("COMPATIBILITY REPORT", color = compatColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                inspection.compatibilityReport.forEach { line ->
                    Text("• $line", color = Color.White, fontSize = 12.sp)
                }
            }

            if (inspection.manifest != null && inspection.manifest.actions.isNotEmpty()) {
                Text("PREVIEW DECLARED ACTIONS", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                inspection.manifest.actions.forEach { a ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.5f)).padding(8.dp)) {
                        Text("${a.title} (${a.type.name})", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(a.commandOn, color = NeonCyan, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
                    }
                }
            }

            if (inspection.includedScripts.isNotEmpty()) {
                Text("INCLUDED SCRIPTS (${inspection.includedScripts.size}) — NOT AUTO-EXECUTED", color = Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                inspection.includedScripts.take(4).forEach { sc ->
                    Text("• ${sc.path}: ${sc.validation.summary}", color = Dim, fontSize = 11.sp)
                }
            }

            if (inspection.canInstall) {
                GlassButton(
                    text = if (inspection.compatibility == ModuleCompatibility.INCOMPATIBLE) "Install for Inspection Only" else "Confirm & Install Module",
                    modifier = Modifier.fillMaxWidth().testTag("confirm_install_module_button"),
                    tint = if (inspection.compatibility == ModuleCompatibility.INCOMPATIBLE) Amber else Neon,
                    icon = Icons.Default.Extension,
                    onClick = onConfirmInstall
                )
            }
            GlassButton("Close", Modifier.fillMaxWidth(), Danger, icon = Icons.Default.Close, onClick = onClose)
        }
    }
}

@Composable
private fun SaveCommandDialog(
    initialCommand: String,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var label by remember { mutableStateOf("") }
    var cmd by remember { mutableStateOf(initialCommand) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF50B0E13),
        title = { Text("Save Shell Command", color = ElectricBlue, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(label, { label = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(cmd, { cmd = it }, label = { Text("Command") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { if (cmd.isNotBlank()) onSave(label, cmd) }) { Text("Save", color = Neon) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Dim) }
        }
    )
}
