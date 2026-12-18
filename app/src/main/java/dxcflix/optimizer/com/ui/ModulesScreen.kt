package dxcflix.optimizer.com.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.module.InstalledModule
import dxcflix.optimizer.com.module.ModuleAction
import dxcflix.optimizer.com.module.ModuleActionType
import dxcflix.optimizer.com.module.ModuleCompatibility
import dxcflix.optimizer.com.module.ModuleInspectionResult
import kotlinx.coroutines.launch
import java.io.File

private enum class ModulesSubTab(val label: String) {
    INSTALLED("Installed"),
    HISTORY("Action History")
}

private data class PendingCommandConfirm(
    val title: String,
    val permissions: List<String>,
    val commandPreview: String,
    val onConfirm: suspend () -> Unit
)

@Composable
fun ModulesPage(core: CoreEngine) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val modules by core.moduleManager.modules.collectAsStateWithLifecycle()
    val moduleLogs by core.moduleManager.moduleLogs.collectAsStateWithLifecycle()
    val actionHistory by core.moduleManager.actionHistory.collectAsStateWithLifecycle()

    var subTab by rememberSaveable { mutableStateOf(ModulesSubTab.INSTALLED) }
    var selectedModuleId by rememberSaveable { mutableStateOf<String?>(null) }
    var webUiModuleId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingConfirm by remember { mutableStateOf<PendingCommandConfirm?>(null) }
    var pendingZipUri by remember { mutableStateOf<Uri?>(null) }
    var pendingInspection by remember { mutableStateOf<ModuleInspectionResult?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var runningAction by remember { mutableStateOf(false) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                core.moduleManager.inspectZipUri(uri)
                    .onSuccess {
                        pendingZipUri = uri
                        pendingInspection = it
                    }
                    .onFailure { importError = it.message ?: "Could not inspect module ZIP." }
            }
        }
    }

    val selectedModule = modules.find { it.manifest.id == selectedModuleId }

    if (selectedModule != null) {
        BackHandler { selectedModuleId = null }
        ModuleDetailsView(
            core = core,
            module = selectedModule,
            logs = moduleLogs[selectedModule.manifest.id].orEmpty(),
            busy = runningAction,
            onBack = { selectedModuleId = null },
            onRequestConfirm = { pendingConfirm = it },
            onOpenWebUi = { webUiModuleId = selectedModule.manifest.id },
            onUninstall = {
                core.moduleManager.uninstall(selectedModule.manifest.id)
                selectedModuleId = null
            }
        )
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Shizuku Module Manager", color = NeonPurple, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("${modules.size} installed · DXC JSON manifest & module.prop check", color = Dim, fontSize = 12.sp)
                }
                GlassButton(
                    text = "Import ZIP",
                    tint = NeonMagenta,
                    icon = Icons.Default.Extension,
                    modifier = Modifier.testTag("modules_import_button")
                ) {
                    zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                }
            }

            Segments(
                options = ModulesSubTab.entries.map { it to it.label },
                selected = subTab,
                enabled = true,
                accent = NeonPurple
            ) { subTab = it }

            when (subTab) {
                ModulesSubTab.INSTALLED -> {
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (modules.isEmpty()) {
                            item {
                                GlassCard(tint = NeonPurple, blurEnabled = false) {
                                    Text("No modules installed", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Import a DXC shell module ZIP (dxc-module.json) or inspect a Magisk/Axeron module.prop ZIP for compatibility. Root-only modules are flagged honestly and never silently executed.",
                                        color = Dim,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        items(modules, key = { it.manifest.id }) { mod ->
                            val compatColor = compatColor(mod.compatibility)
                            GlassCard(
                                modifier = Modifier.clickable { selectedModuleId = mod.manifest.id },
                                tint = if (mod.enabled) NeonPurple else compatColor,
                                blurEnabled = false
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(mod.manifest.name, color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                        Text("v${mod.manifest.version} · by ${mod.manifest.author}", color = Dim, fontSize = 11.sp)
                                    }
                                    NeonSwitch(
                                        checked = mod.enabled,
                                        enabled = !runningAction && mod.compatibility != ModuleCompatibility.INCOMPATIBLE,
                                        accent = NeonPurple
                                    ) { wantEnable ->
                                        val cmd = if (wantEnable) mod.manifest.enableCommand else mod.manifest.disableCommand
                                        pendingConfirm = PendingCommandConfirm(
                                            title = "${if (wantEnable) "Enable" else "Disable"} ${mod.manifest.name}",
                                            permissions = mod.manifest.permissions,
                                            commandPreview = if (cmd.isNullOrBlank()) "(No shell command declared — toggles module state)" else core.moduleManager.buildCommandPreview(mod, cmd),
                                            onConfirm = {
                                                val res = core.moduleManager.setModuleEnabled(mod.manifest.id, wantEnable)
                                                Toast.makeText(
                                                    context,
                                                    if (res.ok) "${mod.manifest.name} ${if (wantEnable) "enabled" else "disabled"}" else "Failed (exit ${res.code})",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(mod.manifest.description, color = Dim, fontSize = 12.sp, maxLines = 2)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AccentBadge(mod.compatibility.label, compatColor)
                                    if (mod.running) AccentBadge("Running", Neon)
                                    if (mod.hasSafeWebUi) AccentBadge("WebUI", NeonCyan)
                                }
                            }
                        }
                    }
                }

                ModulesSubTab.HISTORY -> {
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (actionHistory.isEmpty()) {
                            item {
                                GlassCard(tint = NeonMagenta, blurEnabled = false) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.History, contentDescription = null, tint = NeonMagenta)
                                        Spacer(Modifier.width(8.dp))
                                        Text("No module actions recorded yet.", color = Dim, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        items(actionHistory, key = { it.id }) { h ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(GlassDarkSurface.copy(alpha = 0.85f))
                                    .border(1.dp, (if (h.ok) Neon else Danger).copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("${h.moduleName} · ${h.actionTitle}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(h.time, color = Dim, fontSize = 11.sp)
                                }
                                AccentBadge(if (h.ok) "OK (0)" else "ERR (${h.exitCode})", if (h.ok) Neon else Danger)
                            }
                        }
                    }
                }
            }
        }
    }

    pendingConfirm?.let { confirm ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            containerColor = Color(0xF50B0E13),
            title = { Text(confirm.title, color = NeonPurple, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Required permissions: ${confirm.permissions.joinToString()}", color = Amber, fontSize = 12.sp)
                    Text("Command preview:", color = Dim, fontSize = 11.sp)
                    Text(
                        confirm.commandPreview,
                        color = NeonCyan,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val action = confirm.onConfirm
                        pendingConfirm = null
                        runningAction = true
                        scope.launch {
                            try {
                                action()
                            } finally {
                                runningAction = false
                            }
                        }
                    }
                ) { Text("Confirm & Execute", color = Neon) }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) { Text("Cancel", color = Dim) }
            }
        )
    }

    val webId = webUiModuleId
    val webFile = webId?.let { core.moduleManager.webUiFile(it) }
    val webMod = webId?.let { id -> modules.find { it.manifest.id == id } }
    if (webMod != null && webFile != null) {
        ModuleWebUiModal(
            module = webMod,
            htmlFile = webFile,
            onRequestAction = { actionId ->
                val action = webMod.manifest.actions.find { it.id == actionId }
                if (action != null) {
                    val nextOn = !(webMod.toggleStates[action.id] ?: false)
                    val cmd = if (nextOn) action.commandOn else action.commandOff
                    if (!cmd.isNullOrBlank()) {
                        pendingConfirm = PendingCommandConfirm(
                            title = "WebUI Action: ${action.title}",
                            permissions = action.requiredPermissions,
                            commandPreview = core.moduleManager.buildCommandPreview(webMod, cmd),
                            onConfirm = { core.moduleManager.executeAction(webMod.manifest.id, action, nextOn) }
                        )
                    }
                }
            },
            onClose = { webUiModuleId = null }
        )
    }

    val insp = pendingInspection
    val uri = pendingZipUri
    if (insp != null && uri != null) {
        ModuleImportPreviewModal(
            inspection = insp,
            onConfirmInstall = {
                scope.launch {
                    core.moduleManager.installFromUri(uri, insp)
                        .onSuccess {
                            pendingInspection = null
                            pendingZipUri = null
                            selectedModuleId = it.manifest.id
                        }
                        .onFailure {
                            pendingInspection = null
                            pendingZipUri = null
                            importError = it.message ?: "Install failed."
                        }
                }
            },
            onClose = {
                pendingInspection = null
                pendingZipUri = null
            }
        )
    }

    importError?.let { err ->
        AlertDialog(
            onDismissRequest = { importError = null },
            containerColor = Color(0xF50B0E13),
            title = { Text("Module Error", color = Danger, fontWeight = FontWeight.Bold) },
            text = { Text(err, color = Color.White, fontSize = 13.sp) },
            confirmButton = { TextButton(onClick = { importError = null }) { Text("OK", color = NeonPurple) } }
        )
    }
}

@Composable
private fun ModuleDetailsView(
    core: CoreEngine,
    module: InstalledModule,
    logs: List<dxcflix.optimizer.com.module.ModuleLogEntry>,
    busy: Boolean,
    onBack: () -> Unit,
    onRequestConfirm: (PendingCommandConfirm) -> Unit,
    onOpenWebUi: () -> Unit,
    onUninstall: () -> Unit
) {
    val context = LocalContext.current
    val compatColor = compatColor(module.compatibility)
    val canRun = module.compatibility != ModuleCompatibility.INCOMPATIBLE && !busy

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to modules", tint = NeonPurple)
            }
            Column(Modifier.weight(1f)) {
                Text(module.manifest.name, color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("v${module.manifest.version} · ${module.manifest.author}", color = Dim, fontSize = 12.sp)
            }
            IconButton(onClick = onUninstall) {
                Icon(Icons.Default.Delete, contentDescription = "Uninstall module", tint = Danger)
            }
        }

        GlassCard(tint = compatColor, blurEnabled = false) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AccentBadge(module.compatibility.label, compatColor)
                AccentBadge(module.manifest.format.name, NeonPurple)
            }
            Spacer(Modifier.height(8.dp))
            Text(module.manifest.description, color = Color.White, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Text("Permissions: ${module.manifest.permissions.joinToString()}", color = NeonCyan, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            module.compatibilityReport.forEach { r ->
                Text("• $r", color = Dim, fontSize = 12.sp)
            }
        }

        // Lifecycle controls (Enable/Disable, Start/Stop, WebUI)
        GlassCard(tint = NeonPurple, blurEnabled = false) {
            ToggleHeader(
                title = "Module Enabled",
                subtitle = if (module.enabled) "Active" else "Disabled",
                checked = module.enabled,
                enabled = canRun,
                accent = NeonPurple
            ) { wantEnable ->
                val cmd = if (wantEnable) module.manifest.enableCommand else module.manifest.disableCommand
                onRequestConfirm(
                    PendingCommandConfirm(
                        title = "${if (wantEnable) "Enable" else "Disable"} ${module.manifest.name}",
                        permissions = module.manifest.permissions,
                        commandPreview = if (cmd.isNullOrBlank()) "(No shell command declared)" else core.moduleManager.buildCommandPreview(module, cmd),
                        onConfirm = {
                            val res = core.moduleManager.setModuleEnabled(module.manifest.id, wantEnable)
                            Toast.makeText(context, if (res.ok) "Done" else "Failed (${res.code})", Toast.LENGTH_SHORT).show()
                        }
                    )
                )
            }
            if (module.manifest.startCommand != null || module.manifest.stopCommand != null) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(
                        text = "Start",
                        modifier = Modifier.weight(1f),
                        tint = Neon,
                        enabled = canRun && module.manifest.startCommand != null,
                        icon = Icons.Default.PlayArrow
                    ) {
                        val cmd = module.manifest.startCommand ?: return@GlassButton
                        onRequestConfirm(
                            PendingCommandConfirm(
                                title = "Start ${module.manifest.name}",
                                permissions = module.manifest.permissions,
                                commandPreview = core.moduleManager.buildCommandPreview(module, cmd),
                                onConfirm = { core.moduleManager.runLifecycle(module.manifest.id, true) }
                            )
                        )
                    }
                    GlassButton(
                        text = "Stop",
                        modifier = Modifier.weight(1f),
                        tint = Danger,
                        enabled = canRun && module.manifest.stopCommand != null,
                        icon = Icons.Default.Stop
                    ) {
                        val cmd = module.manifest.stopCommand ?: return@GlassButton
                        onRequestConfirm(
                            PendingCommandConfirm(
                                title = "Stop ${module.manifest.name}",
                                permissions = module.manifest.permissions,
                                commandPreview = core.moduleManager.buildCommandPreview(module, cmd),
                                onConfirm = { core.moduleManager.runLifecycle(module.manifest.id, false) }
                            )
                        )
                    }
                }
            }
            if (module.hasSafeWebUi) {
                Spacer(Modifier.height(10.dp))
                GlassButton(
                    text = "Open Sandboxed WebUI",
                    modifier = Modifier.fillMaxWidth(),
                    tint = NeonCyan,
                    enabled = canRun,
                    icon = Icons.Default.Language,
                    onClick = onOpenWebUi
                )
            }
        }

        // Declared Actions — wired directly to real manifest commands with confirmation
        if (module.manifest.actions.isNotEmpty()) {
            GlassCard(tint = NeonMagenta, blurEnabled = false) {
                Text("DECLARED MODULE ACTIONS", color = NeonMagenta, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    module.manifest.actions.forEach { action ->
                        ModuleActionRow(
                            module = module,
                            action = action,
                            enabled = canRun,
                            onTrigger = { turnOn ->
                                val cmd = if (turnOn) action.commandOn else action.commandOff
                                if (cmd.isNullOrBlank()) {
                                    Toast.makeText(context, "No command declared for this state", Toast.LENGTH_SHORT).show()
                                } else {
                                    onRequestConfirm(
                                        PendingCommandConfirm(
                                            title = "${action.title}${if (action.type == ModuleActionType.TOGGLE) if (turnOn) " (ON)" else " (OFF)" else ""}",
                                            permissions = action.requiredPermissions,
                                            commandPreview = core.moduleManager.buildCommandPreview(module, cmd),
                                            onConfirm = {
                                                val r = core.moduleManager.executeAction(module.manifest.id, action, turnOn)
                                                Toast.makeText(context, if (r.ok) "Action succeeded" else "Failed (exit ${r.code})", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }

        // Module Settings
        if (module.manifest.settings.isNotEmpty()) {
            GlassCard(tint = ElectricBlue, blurEnabled = false) {
                Text("MODULE SETTINGS", color = ElectricBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                module.manifest.settings.forEach { def ->
                    var current by remember(module.manifest.id, def.key) {
                        mutableStateOf(module.settingValues[def.key] ?: def.defaultValue)
                    }
                    OutlinedTextField(
                        value = current,
                        onValueChange = {
                            current = it
                            core.moduleManager.updateSetting(module.manifest.id, def.key, it)
                        },
                        label = { Text("${def.label} (${def.key})") },
                        supportingText = if (def.description.isNotBlank()) ({ Text(def.description, color = Dim, fontSize = 11.sp) }) else null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                }
            }
        }

        // Per-module Logs
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("MODULE LOGS (${logs.size})", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (logs.isNotEmpty()) {
                    TextButton(onClick = { core.moduleManager.clearModuleLogs(module.manifest.id) }) {
                        Text("Clear", color = Amber, fontSize = 12.sp)
                    }
                }
            }
            if (logs.isEmpty()) {
                Text("No commands run for this module yet.", color = Dim, fontSize = 12.sp)
            } else {
                logs.reversed().take(15).forEach { entry ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(8.dp)
                    ) {
                        Text(
                            "[${entry.time}] ${entry.actionTitle} · exit=${entry.exitCode}",
                            color = if (entry.ok) Neon else Danger,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(entry.output, color = Color.White, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun ModuleActionRow(
    module: InstalledModule,
    action: ModuleAction,
    enabled: Boolean,
    onTrigger: (Boolean) -> Unit
) {
    val checked = module.toggleStates[action.id] ?: false
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.5f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(action.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (action.description.isNotBlank()) Text(action.description, color = Dim, fontSize = 11.sp)
            Text(action.commandOn, color = NeonCyan, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, maxLines = 1)
        }
        if (action.type == ModuleActionType.TOGGLE) {
            NeonSwitch(checked = checked, enabled = enabled, accent = NeonMagenta, onChange = onTrigger)
        } else {
            GlassButton("Run", tint = NeonMagenta, enabled = enabled, icon = Icons.Default.PlayArrow) { onTrigger(true) }
        }
    }
}

/** Sandboxed WebUI modal strictly restricted to validated local module webroot/ files. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ModuleWebUiModal(
    module: InstalledModule,
    htmlFile: File,
    onRequestAction: (String) -> Unit,
    onClose: () -> Unit
) {
    val allowedRoot = remember(module.installDir) {
        runCatching { File(module.installDir, "webroot").canonicalPath }.getOrDefault("")
    }

    GlassModal(tint = NeonCyan, onClose = onClose) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${module.manifest.name} · WebUI", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold)
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Close WebUI", tint = Danger)
            }
        }
        Text("Sandboxed local WebUI · Actions always require native confirmation.", color = Dim, fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 340.dp, max = 460.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.allowFileAccess = true
                        @Suppress("DEPRECATION")
                        settings.allowFileAccessFromFileURLs = false
                        @Suppress("DEPRECATION")
                        settings.allowUniversalAccessFromFileURLs = false
                        settings.allowContentAccess = false
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val u = request?.url ?: return true
                                if (u.scheme != "file") return true
                                val target = runCatching { File(u.path.orEmpty()).canonicalPath }.getOrDefault("")
                                return !target.startsWith(allowedRoot)
                            }
                        }
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun requestAction(actionId: String) {
                                    post { onRequestAction(actionId) }
                                }
                            },
                            "DxcModuleBridge"
                        )
                        loadUrl(Uri.fromFile(htmlFile).toString())
                    }
                }
            )
        }
    }
}

private fun compatColor(c: ModuleCompatibility): Color = when (c) {
    ModuleCompatibility.COMPATIBLE -> Neon
    ModuleCompatibility.PARTIAL -> Amber
    ModuleCompatibility.INCOMPATIBLE -> Danger
}
