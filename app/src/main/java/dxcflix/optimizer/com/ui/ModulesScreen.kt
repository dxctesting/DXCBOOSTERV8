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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.module.InstalledModule
import dxcflix.optimizer.com.module.ModuleAction
import dxcflix.optimizer.com.module.ModuleActionType
import dxcflix.optimizer.com.module.ModuleCompatibility
import dxcflix.optimizer.com.module.ModuleInspectionResult
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class ModulesSubTab(val label: String) {
    OVERVIEW("Installed"),
    QUICK_PACKS("Quick Packs"),
    HISTORY("History")
}

private data class BuiltInQuickPack(
    val id: String,
    val title: String,
    val badge: String,
    val accent: Color,
    val description: String,
    val permissions: List<String>,
    val primaryLabel: String,
    val primaryCmd: String,
    val restoreLabel: String? = null,
    val restoreCmd: String? = null
)

private val BUILT_IN_QUICK_PACKS = listOf(
    BuiltInQuickPack(
        id = "anim_scale_pack",
        title = "Fluid Animation Scale Pack",
        badge = "SHIZUKU SAFE",
        accent = NeonCyan,
        description = "Applies snappy 0.5x window, transition & animator duration scales via standard Android Settings API (or restores 1.0x stock).",
        permissions = listOf("Shizuku Shell (UID 2000)", "WRITE_SECURE_SETTINGS via shell"),
        primaryLabel = "Set 0.5x",
        primaryCmd = "settings put global window_animation_scale 0.5 && settings put global transition_animation_scale 0.5 && settings put global animator_duration_scale 0.5",
        restoreLabel = "Stock 1.0x",
        restoreCmd = "settings put global window_animation_scale 1.0 && settings put global transition_animation_scale 1.0 && settings put global animator_duration_scale 1.0"
    ),
    BuiltInQuickPack(
        id = "thermal_display_probe",
        title = "Thermal & Display Telemetry Pack",
        badge = "READ-ONLY",
        accent = NeonOrange,
        description = "Inspects Android thermal service status, current display refresh mode, and surface flinger frame latency budget with zero system changes.",
        permissions = listOf("Shizuku Shell (UID 2000)", "Read-only dumpsys"),
        primaryLabel = "Run Probe",
        primaryCmd = "dumpsys thermalservice | head -n 22"
    ),
    BuiltInQuickPack(
        id = "standby_audit_pack",
        title = "Background Standby Audit Pack",
        badge = "READ-ONLY",
        accent = Neon,
        description = "Checks active App Standby bucket policy and trim-memory readiness for installed games without killing protected system services.",
        permissions = listOf("Shizuku Shell (UID 2000)", "Read-only am query"),
        primaryLabel = "Audit Now",
        primaryCmd = "am get-standby-bucket && dumpsys meminfo | head -n 18"
    ),
    BuiltInQuickPack(
        id = "gpu_driver_audit",
        title = "GPU & Vulkan Driver Inspector",
        badge = "READ-ONLY",
        accent = NeonYellow,
        description = "Reads hardware OpenGL ES, Vulkan, and SurfaceFlinger renderer properties directly from Android system properties.",
        permissions = listOf("Shizuku Shell (UID 2000)", "Read-only getprop"),
        primaryLabel = "Inspect GPU",
        primaryCmd = "getprop ro.hardware.egl && getprop ro.hardware.vulkan && getprop debug.hwui.renderer && getprop ro.surface_flinger.use_content_detection_for_refresh_rate"
    )
)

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
    val shizukuState by core.shizuku.state.collectAsStateWithLifecycle()
    val plugins by core.plugins.plugins.collectAsStateWithLifecycle()

    var subTab by rememberSaveable { mutableStateOf(ModulesSubTab.OVERVIEW) }
    var selectedModuleId by rememberSaveable { mutableStateOf<String?>(null) }
    var webUiModuleId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingConfirm by remember { mutableStateOf<PendingCommandConfirm?>(null) }
    var pendingZipUri by remember { mutableStateOf<Uri?>(null) }
    var pendingInspection by remember { mutableStateOf<ModuleInspectionResult?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var runningActionId by remember { mutableStateOf<String?>(null) }
    var inspectingZip by remember { mutableStateOf(false) }
    var quickCheckBusy by remember { mutableStateOf(false) }
    var lastPackOutput by remember { mutableStateOf<Pair<String, String>?>(null) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                inspectingZip = true
                try {
                    core.moduleManager.inspectZipUri(uri)
                        .onSuccess {
                            pendingZipUri = uri
                            pendingInspection = it
                        }
                        .onFailure { importError = it.message ?: "Could not inspect module ZIP." }
                } finally {
                    inspectingZip = false
                }
            }
        }
    }

    fun launchZipImport() {
        zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
    }

    fun triggerBuiltInPack(pack: BuiltInQuickPack, cmd: String, label: String) {
        pendingConfirm = PendingCommandConfirm(
            title = "${pack.title} · $label",
            permissions = pack.permissions,
            commandPreview = cmd,
            onConfirm = {
                runningActionId = pack.id
                try {
                    if (core.shizuku.state.value != ShizukuState.CONNECTED) {
                        val msg = "Shizuku is offline (${core.shizuku.state.value.name}). Connect Shizuku in Top Bar to run shell packs."
                        lastPackOutput = "${pack.title} ($label)" to msg
                        core.logger.log(Tag.MODULE, Status.WARN, msg)
                        Toast.makeText(context, "Connect Shizuku first", Toast.LENGTH_SHORT).show()
                        return@PendingCommandConfirm
                    }
                    val res = withContext(Dispatchers.IO) { core.shizuku.exec(cmd, 12_000L) }
                    val output = buildString {
                        if (res.out.isNotBlank()) append(res.out.trim())
                        if (res.err.isNotBlank()) {
                            if (isNotEmpty()) append("\n")
                            append("ERR: ").append(res.err.trim())
                        }
                        if (isEmpty()) append(if (res.ok) "Command completed cleanly (exit 0)." else "Command exited with code ${res.code}.")
                    }
                    lastPackOutput = "${pack.title} · $label (exit ${res.code})" to output
                    core.logger.log(Tag.MODULE, if (res.ok) Status.OK else Status.ERR, "${pack.title} [$label]: exit=${res.code}")
                    Toast.makeText(
                        context,
                        if (res.ok) "${pack.title} applied" else "Failed (exit ${res.code})",
                        Toast.LENGTH_SHORT
                    ).show()
                } finally {
                    runningActionId = null
                }
            }
        )
    }

    val selectedModule = modules.find { it.manifest.id == selectedModuleId }

    if (selectedModule != null) {
        BackHandler { selectedModuleId = null }
        ModuleDetailsView(
            core = core,
            module = selectedModule,
            logs = moduleLogs[selectedModule.manifest.id].orEmpty(),
            busy = runningActionId != null,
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
            // Top Action Bar (Clean top-aligned buttons + vivid status strip — zero squashing)
            GlassCard(
                modifier = Modifier.staggeredReveal(0),
                tint = NeonPurple,
                blurEnabled = false
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            "SHIZUKU MODULE MANAGER",
                            color = NeonPurple,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${modules.size} ZIP · ${BUILT_IN_QUICK_PACKS.size} Quick Packs · ${plugins.size} Plugins",
                            color = Dim,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    AccentBadge(
                        text = if (shizukuState == ShizukuState.CONNECTED) "UID 2000 OK" else "SHIZUKU OFF",
                        color = if (shizukuState == ShizukuState.CONNECTED) Neon else Amber
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(
                        text = if (inspectingZip) "Inspecting…" else "Import Module ZIP",
                        tint = NeonMagenta,
                        icon = Icons.Default.Extension,
                        loading = inspectingZip,
                        modifier = Modifier.weight(1f).testTag("modules_import_button"),
                        onClick = ::launchZipImport
                    )
                    GlassButton(
                        text = if (quickCheckBusy) "Checking…" else "Env Check",
                        tint = NeonCyan,
                        icon = Icons.Default.VerifiedUser,
                        loading = quickCheckBusy,
                        modifier = Modifier.weight(0.72f).testTag("modules_env_check_button")
                    ) {
                        scope.launch {
                            quickCheckBusy = true
                            try {
                                val diag = withContext(Dispatchers.IO) { core.shizuku.refresh() }
                                val summary = "Shizuku: ${diag.state.name}\nPrivilege: ${diag.privilegeSummary}\n" +
                                    "Installed ZIP Modules: ${modules.size}\nBuilt-in Quick Packs: ${BUILT_IN_QUICK_PACKS.size}\n" +
                                    "Declarative Plugins: ${plugins.size}\nSecurity: Zero-DCL policy enforced (no .dex/.jar/.so loading)."
                                lastPackOutput = "Environment Compatibility Check" to summary
                                core.logger.log(Tag.MODULE, Status.OK, "Module environment check completed (${diag.state.name})")
                            } finally {
                                quickCheckBusy = false
                            }
                        }
                    }
                }
            }

            Segments(
                options = ModulesSubTab.entries.map { it to it.label },
                selected = subTab,
                enabled = true,
                accent = NeonPurple
            ) { subTab = it }

            AnimatedVisibility(
                visible = lastPackOutput != null,
                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                lastPackOutput?.let { (title, output) ->
                    GlassCard(tint = NeonCyan, blurEnabled = false) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                title,
                                color = NeonCyan,
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { lastPackOutput = null }) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss output", tint = Dim, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            output,
                            color = Color.White,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.5.sp,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(8.dp)
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = subTab,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    (slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 440f)) { dir * (it / 6) } +
                        fadeIn(tween(180, easing = FastOutSlowInEasing)))
                        .togetherWith(
                            slideOutHorizontally(tween(150)) { -dir * (it / 8) } + fadeOut(tween(130))
                        )
                },
                label = "modulesSubTab"
            ) { tab ->
                when (tab) {
                    ModulesSubTab.OVERVIEW -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (modules.isNotEmpty()) {
                                item(key = "header_installed") {
                                    Text(
                                        "INSTALLED ZIP MODULES (${modules.size})",
                                        color = NeonPurple,
                                        fontFamily = SpaceGroteskFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                                itemsIndexed(modules, key = { _, m -> m.manifest.id }) { idx, mod ->
                                    val compatColor = compatColor(mod.compatibility)
                                    GlassCard(
                                        modifier = Modifier
                                            .staggeredReveal(idx)
                                            .clickable { selectedModuleId = mod.manifest.id },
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
                                                enabled = runningActionId == null && mod.compatibility != ModuleCompatibility.INCOMPATIBLE,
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
                            } else {
                                item(key = "zero_zip_guide") {
                                    GlassCard(
                                        modifier = Modifier.staggeredReveal(0),
                                        tint = NeonMagenta,
                                        blurEnabled = false
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Default.Extension, contentDescription = null, tint = NeonMagenta, modifier = Modifier.size(20.dp))
                                            Text(
                                                "Ready for Custom ZIP Modules",
                                                color = Color.White,
                                                fontFamily = SpaceGroteskFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "No external ZIP imported yet. Tap 'Import Module ZIP' above to inspect dxc-module.json or Magisk/Axeron module.prop archives, or run the built-in Shizuku Quick Packs below right away.",
                                            color = Dim,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }

                            // Built-in Safe Quick Packs right below so there is NEVER empty background space
                            item(key = "quick_packs_heading") {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "BUILT-IN SAFE QUICK MODULES",
                                        color = NeonCyan,
                                        fontFamily = SpaceGroteskFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                    AccentBadge("TRANSPARENT", NeonCyan)
                                }
                            }

                            itemsIndexed(BUILT_IN_QUICK_PACKS, key = { _, p -> "ov_${p.id}" }) { idx, pack ->
                                QuickPackCard(
                                    pack = pack,
                                    index = idx + 1,
                                    busy = runningActionId == pack.id,
                                    anyBusy = runningActionId != null,
                                    onRunPrimary = { triggerBuiltInPack(pack, pack.primaryCmd, pack.primaryLabel) },
                                    onRunRestore = pack.restoreCmd?.let { rc ->
                                        { triggerBuiltInPack(pack, rc, pack.restoreLabel ?: "Restore") }
                                    }
                                )
                            }

                            item(key = "compat_guide_card") {
                                ModuleCompatibilityGuideCard(index = 5, pluginCount = plugins.size)
                            }
                        }
                    }

                    ModulesSubTab.QUICK_PACKS -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "qp_intro") {
                                GlassCard(modifier = Modifier.staggeredReveal(0), tint = NeonCyan, blurEnabled = false) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Default.Speed, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                                        Text(
                                            "Verified Shizuku Quick Packs",
                                            color = Color.White,
                                            fontFamily = SpaceGroteskFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Every Quick Pack shows its exact Android shell command and requires explicit confirmation before execution. Safe on non-root Android devices via Shizuku.",
                                        color = Dim,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            itemsIndexed(BUILT_IN_QUICK_PACKS, key = { _, p -> "qp_${p.id}" }) { idx, pack ->
                                QuickPackCard(
                                    pack = pack,
                                    index = idx + 1,
                                    busy = runningActionId == pack.id,
                                    anyBusy = runningActionId != null,
                                    onRunPrimary = { triggerBuiltInPack(pack, pack.primaryCmd, pack.primaryLabel) },
                                    onRunRestore = pack.restoreCmd?.let { rc ->
                                        { triggerBuiltInPack(pack, rc, pack.restoreLabel ?: "Restore") }
                                    }
                                )
                            }
                            item(key = "qp_guide") {
                                ModuleCompatibilityGuideCard(index = 5, pluginCount = plugins.size)
                            }
                        }
                    }

                    ModulesSubTab.HISTORY -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "history_summary") {
                                GlassCard(modifier = Modifier.staggeredReveal(0), tint = NeonMagenta, blurEnabled = false) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Default.History, contentDescription = null, tint = NeonMagenta, modifier = Modifier.size(20.dp))
                                            Column {
                                                Text(
                                                    "Module Execution Audit Trail",
                                                    color = Color.White,
                                                    fontFamily = SpaceGroteskFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp
                                                )
                                                Text(
                                                    "${actionHistory.size} recorded · ${actionHistory.count { it.ok }} succeeded",
                                                    color = Dim,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                        AccentBadge("AUDITED", NeonMagenta)
                                    }
                                }
                            }

                            if (actionHistory.isEmpty()) {
                                item(key = "history_empty_actions") {
                                    GlassCard(modifier = Modifier.staggeredReveal(1), tint = NeonPurple, blurEnabled = false) {
                                        Text(
                                            "No Custom Module Actions Yet",
                                            color = Color.White,
                                            fontFamily = SpaceGroteskFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "Every enable, disable, start, stop, WebUI trigger, or declared module command is logged here with exact exit codes and timestamps.",
                                            color = Dim,
                                            fontSize = 12.sp
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            GlassButton(
                                                text = "Run Telemetry Probe",
                                                tint = NeonOrange,
                                                icon = Icons.Default.PlayArrow,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                val probe = BUILT_IN_QUICK_PACKS[1]
                                                triggerBuiltInPack(probe, probe.primaryCmd, probe.primaryLabel)
                                            }
                                            GlassButton(
                                                text = "Import ZIP",
                                                tint = NeonMagenta,
                                                icon = Icons.Default.Extension,
                                                modifier = Modifier.weight(0.8f),
                                                onClick = ::launchZipImport
                                            )
                                        }
                                    }
                                }
                                item(key = "history_guide") {
                                    ModuleCompatibilityGuideCard(index = 2, pluginCount = plugins.size)
                                }
                            } else {
                                items(actionHistory, key = { it.id }) { h ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(GlassDarkSurface.copy(alpha = 0.88f))
                                            .border(1.dp, (if (h.ok) Neon else Danger).copy(alpha = 0.34f), RoundedCornerShape(14.dp))
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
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
                        runningActionId = "confirm_action"
                        scope.launch {
                            try {
                                action()
                            } finally {
                                runningActionId = null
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
private fun QuickPackCard(
    pack: BuiltInQuickPack,
    index: Int,
    busy: Boolean,
    anyBusy: Boolean,
    onRunPrimary: () -> Unit,
    onRunRestore: (() -> Unit)?
) {
    GlassCard(
        modifier = Modifier.staggeredReveal(index),
        tint = pack.accent,
        blurEnabled = false
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                pack.title,
                color = Color.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            AccentBadge(pack.badge, pack.accent)
        }
        Spacer(Modifier.height(5.dp))
        Text(pack.description, color = Dim, fontSize = 11.5.sp)
        Spacer(Modifier.height(7.dp))
        Text(
            pack.primaryCmd,
            color = pack.accent.copy(alpha = 0.92f),
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.65f))
                .border(1.dp, pack.accent.copy(alpha = 0.24f), RoundedCornerShape(10.dp))
                .padding(horizontal = 9.dp, vertical = 6.dp)
        )
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(
                text = if (busy) "Running…" else pack.primaryLabel,
                tint = pack.accent,
                icon = Icons.Default.PlayArrow,
                enabled = !anyBusy,
                loading = busy,
                modifier = Modifier.weight(1f).testTag("quick_pack_${pack.id}"),
                onClick = onRunPrimary
            )
            if (onRunRestore != null && pack.restoreLabel != null) {
                GlassButton(
                    text = pack.restoreLabel,
                    tint = Color.White,
                    icon = Icons.Default.Build,
                    enabled = !anyBusy,
                    modifier = Modifier.weight(0.85f),
                    onClick = onRunRestore
                )
            }
        }
    }
}

@Composable
private fun ModuleCompatibilityGuideCard(index: Int, pluginCount: Int) {
    GlassCard(
        modifier = Modifier.staggeredReveal(index),
        tint = ElectricBlue,
        blurEnabled = false
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Security, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(19.dp))
            Text(
                "SUPPORTED FORMATS & SAFETY SPEC",
                color = ElectricBlue,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        SpecBullet(Icons.Default.CheckCircle, Neon, "DXC Shell Modules (dxc-module.json)", "Full support for declared actions, toggles, parameters & sandboxed local webroot/ WebUI.")
        Spacer(Modifier.height(6.dp))
        SpecBullet(Icons.Default.Info, Amber, "Magisk / Axeron Archives (module.prop)", "Automatically inspected for compatibility. Root-only /system or binary overlays are flagged honestly.")
        Spacer(Modifier.height(6.dp))
        SpecBullet(Icons.Default.VerifiedUser, NeonPurple, "Declarative Plugins ($pluginCount registered)", "Zero dynamic code loading (.dex/.jar/.so strictly blocked). Manage JSON packs in Tools → Cloud & Plugins.")
    }
}

@Composable
private fun SpecBullet(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, title: String, detail: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp).padding(top = 2.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Text(detail, color = Dim, fontSize = 11.sp)
        }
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
        verticalArrangement = Arrangement.spacedBy(10.dp)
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

        GlassCard(modifier = Modifier.staggeredReveal(0), tint = compatColor, blurEnabled = false) {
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

        GlassCard(modifier = Modifier.staggeredReveal(1), tint = NeonPurple, blurEnabled = false) {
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
                        loading = busy,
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

        if (module.manifest.actions.isNotEmpty()) {
            GlassCard(modifier = Modifier.staggeredReveal(2), tint = NeonMagenta, blurEnabled = false) {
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

        if (module.manifest.settings.isNotEmpty()) {
            GlassCard(modifier = Modifier.staggeredReveal(3), tint = ElectricBlue, blurEnabled = false) {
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

        GlassCard(modifier = Modifier.staggeredReveal(4), tint = NeonCyan, blurEnabled = false) {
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
