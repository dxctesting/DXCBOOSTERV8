package dxcflix.optimizer.com.module

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.quote
import dxcflix.optimizer.com.shell.ShellResult
import dxcflix.optimizer.com.shell.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipInputStream

/**
 * Shizuku Next-style Module Manager.
 * Safely validates and extracts DXC shell modules (and inspects module.prop archives),
 * connects every switch/action directly to declared manifest commands, persists per-module
 * settings, and records real execution logs and action history.
 */
class ModuleManager(
    private val context: Context,
    private val shizuku: ShizukuManager,
    private val log: Logger
) {

    private val prefs = context.getSharedPreferences("dxc_modules", Context.MODE_PRIVATE)
    private val rootDir = File(context.filesDir, "modules").apply { mkdirs() }
    private val logIds = AtomicLong()

    private val _modules = MutableStateFlow(loadModules())
    val modules: StateFlow<List<InstalledModule>> = _modules

    private val _moduleLogs = MutableStateFlow<Map<String, List<ModuleLogEntry>>>(emptyMap())
    val moduleLogs: StateFlow<Map<String, List<ModuleLogEntry>>> = _moduleLogs

    private val _actionHistory = MutableStateFlow(loadHistory())
    val actionHistory: StateFlow<List<ModuleActionHistoryEntry>> = _actionHistory

    suspend fun inspectZipUri(uri: Uri): Result<ModuleInspectionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val name = queryFileName(uri) ?: "module.zip"
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Could not open selected ZIP file.")
            stream.use { ModuleZipValidator.inspect(name, it, Build.VERSION.SDK_INT) }
        }
    }

    /** Safely installs a previously inspected archive without auto-executing any script. */
    suspend fun installFromUri(uri: Uri, inspection: ModuleInspectionResult): Result<InstalledModule> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(inspection.canInstall && inspection.manifest != null) {
                    inspection.securityErrors.firstOrNull() ?: "Archive cannot be installed."
                }
                val manifest = inspection.manifest
                val safeDirName = manifest.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val targetDir = File(rootDir, safeDirName)
                if (targetDir.exists()) targetDir.deleteRecursively()
                targetDir.mkdirs()

                val canonicalRoot = targetDir.canonicalPath + File.separator
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    ZipInputStream(stream).use { zis ->
                        while (true) {
                            val entry = zis.nextEntry ?: break
                            if (!ModuleZipValidator.isSafeEntryPath(entry.name)) {
                                throw SecurityException("Blocked unsafe path during extraction: ${entry.name}")
                            }
                            val outFile = File(targetDir, entry.name)
                            if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                                throw SecurityException("Canonical path escape blocked: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                outFile.outputStream().use { out -> zis.copyTo(out) }
                            }
                            zis.closeEntry()
                        }
                    }
                } ?: error("Failed to re-read module ZIP.")

                val defaults = manifest.settings.associate { it.key to it.defaultValue }
                val installed = InstalledModule(
                    manifest = manifest,
                    compatibility = inspection.compatibility,
                    compatibilityReport = inspection.compatibilityReport,
                    installDir = targetDir.absolutePath,
                    hasSafeWebUi = inspection.hasSafeWebUi,
                    enabled = false,
                    running = false,
                    toggleStates = emptyMap(),
                    settingValues = defaults
                )
                val next = listOf(installed) + _modules.value.filterNot { it.manifest.id == manifest.id }
                _modules.value = next
                persistModules(next)
                log.log(
                    Tag.MODULE,
                    Status.OK,
                    "Installed module '${manifest.name}' v${manifest.version} (${inspection.compatibility.label}). No scripts were auto-executed."
                )
                installed
            }
        }

    fun uninstall(moduleId: String) {
        val target = _modules.value.find { it.manifest.id == moduleId } ?: return
        runCatching { File(target.installDir).deleteRecursively() }
        val next = _modules.value.filterNot { it.manifest.id == moduleId }
        _modules.value = next
        persistModules(next)
        _moduleLogs.update { it - moduleId }
        log.log(Tag.MODULE, Status.OK, "Uninstalled module '${target.manifest.name}'")
    }

    /** Builds the exact shell script preview with safe single-quoted setting env exports. */
    fun buildCommandPreview(module: InstalledModule, rawCommand: String): String {
        val exports = module.settingValues.entries
            .filter { Regex("^[A-Za-z_][A-Za-z0-9_]*$").matches(it.key) }
            .joinToString("\n") { (k, v) -> "export $k=${quote(v)}" }
        val dirExport = "export DXC_MODULE_DIR=${quote(module.installDir)}"
        return listOf(dirExport, exports, rawCommand.trim()).filter { it.isNotBlank() }.joinToString("\n")
    }

    suspend fun setModuleEnabled(moduleId: String, enable: Boolean): ShellResult {
        val mod = _modules.value.find { it.manifest.id == moduleId }
            ?: return ShellResult(1, "", "Module not found")
        if (mod.compatibility == ModuleCompatibility.INCOMPATIBLE) {
            return ShellResult(
                code = 126,
                out = "",
                err = "Incompatible module cannot be enabled under Shizuku shell UID 2000.",
                unsupportedReason = mod.compatibilityReport.firstOrNull()
            )
        }
        val cmd = if (enable) mod.manifest.enableCommand else mod.manifest.disableCommand
        val label = if (enable) "Enable module" else "Disable module"
        if (cmd.isNullOrBlank()) {
            updateModule(moduleId) { it.copy(enabled = enable, running = if (!enable) false else it.running) }
            recordModuleExecution(mod, label, "(no lifecycle command declared)", ShellResult(0, "State updated", ""))
            return ShellResult(0, "$label succeeded", "")
        }
        val script = buildCommandPreview(mod, cmd)
        val result = shizuku.exec(script, 60_000)
        recordModuleExecution(mod, label, cmd, result)
        if (result.ok) {
            updateModule(moduleId) { it.copy(enabled = enable, running = if (!enable) false else it.running) }
        }
        return result
    }

    suspend fun runLifecycle(moduleId: String, start: Boolean): ShellResult {
        val mod = _modules.value.find { it.manifest.id == moduleId }
            ?: return ShellResult(1, "", "Module not found")
        if (mod.compatibility == ModuleCompatibility.INCOMPATIBLE) {
            return ShellResult(126, "", "Incompatible module cannot run under Shizuku shell UID 2000.")
        }
        val cmd = if (start) mod.manifest.startCommand else mod.manifest.stopCommand
        val label = if (start) "Start module" else "Stop module"
        if (cmd.isNullOrBlank()) {
            return ShellResult(127, "", "Module does not declare a ${if (start) "start" else "stop"} command.")
        }
        val script = buildCommandPreview(mod, cmd)
        val result = shizuku.exec(script, 60_000)
        recordModuleExecution(mod, label, cmd, result)
        if (result.ok) {
            updateModule(moduleId) { it.copy(running = start, enabled = if (start) true else it.enabled) }
        }
        return result
    }

    /** Executes a declared module action or switch AFTER explicit user confirmation. */
    suspend fun executeAction(moduleId: String, action: ModuleAction, turnOn: Boolean): ShellResult {
        val mod = _modules.value.find { it.manifest.id == moduleId }
            ?: return ShellResult(1, "", "Module not found")
        if (mod.compatibility == ModuleCompatibility.INCOMPATIBLE) {
            return ShellResult(126, "", "Action blocked: module is marked incompatible.")
        }
        val cmd = if (turnOn) action.commandOn else action.commandOff
        if (cmd.isNullOrBlank()) {
            return ShellResult(127, "", "Action '${action.title}' has no declared ${if (turnOn) "ON" else "OFF"} command.")
        }
        val script = buildCommandPreview(mod, cmd)
        val result = shizuku.exec(script, 60_000)
        val label = if (action.type == ModuleActionType.TOGGLE) "${action.title} (${if (turnOn) "ON" else "OFF"})" else action.title
        recordModuleExecution(mod, label, cmd, result)
        if (result.ok && action.type == ModuleActionType.TOGGLE) {
            updateModule(moduleId) { it.copy(toggleStates = it.toggleStates + (action.id to turnOn)) }
        }
        return result
    }

    fun updateSetting(moduleId: String, key: String, value: String) {
        updateModule(moduleId) { it.copy(settingValues = it.settingValues + (key to value)) }
    }

    fun clearModuleLogs(moduleId: String) {
        _moduleLogs.update { it + (moduleId to emptyList()) }
    }

    fun webUiFile(moduleId: String): File? {
        val mod = _modules.value.find { it.manifest.id == moduleId } ?: return null
        if (!mod.hasSafeWebUi || mod.compatibility == ModuleCompatibility.INCOMPATIBLE) return null
        val rel = mod.manifest.webUiEntry ?: return null
        val root = File(mod.installDir, "webroot")
        val target = File(mod.installDir, rel)
        val canonicalRoot = runCatching { root.canonicalPath + File.separator }.getOrNull() ?: return null
        val canonicalTarget = runCatching { target.canonicalPath }.getOrNull() ?: return null
        if (!canonicalTarget.startsWith(canonicalRoot) || !target.exists()) return null
        return target
    }

    private fun updateModule(moduleId: String, change: (InstalledModule) -> InstalledModule) {
        val next = _modules.value.map { if (it.manifest.id == moduleId) change(it) else it }
        _modules.value = next
        persistModules(next)
    }

    private fun recordModuleExecution(mod: InstalledModule, actionTitle: String, cmd: String, result: ShellResult) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val output = buildString {
            if (result.out.isNotBlank()) append(result.out)
            if (result.err.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append("ERR: ").append(result.err)
            }
            if (!result.unsupportedReason.isNullOrBlank()) {
                if (isNotEmpty()) append('\n')
                append(result.unsupportedReason)
            }
        }.ifBlank { if (result.ok) "Completed (exit 0)" else "Failed (exit ${result.code})" }

        val entry = ModuleLogEntry(
            id = logIds.incrementAndGet(),
            time = time,
            actionTitle = actionTitle,
            command = cmd,
            exitCode = result.code,
            output = output.take(1000),
            ok = result.ok
        )
        _moduleLogs.update { map ->
            val current = map[mod.manifest.id].orEmpty()
            map + (mod.manifest.id to (current + entry).takeLast(100))
        }

        val histEntry = ModuleActionHistoryEntry(
            id = entry.id,
            time = time,
            moduleId = mod.manifest.id,
            moduleName = mod.manifest.name,
            actionTitle = actionTitle,
            exitCode = result.code,
            ok = result.ok
        )
        val nextHist = (listOf(histEntry) + _actionHistory.value).take(100)
        _actionHistory.value = nextHist
        persistHistory(nextHist)

        log.log(
            Tag.MODULE,
            if (result.ok) Status.OK else Status.ERR,
            "[${mod.manifest.name}] $actionTitle -> exit=${result.code}\n${output.take(240)}"
        )
    }

    private fun queryFileName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun loadModules(): List<InstalledModule> = runCatching {
        val arr = JSONArray(prefs.getString("registry", "[]"))
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val installDir = o.getString("installDir")
                if (!File(installDir).exists()) continue
                val mObj = o.getJSONObject("manifest")
                val manifest = decodeManifest(mObj)
                val compat = runCatching { ModuleCompatibility.valueOf(o.getString("compatibility")) }
                    .getOrDefault(ModuleCompatibility.INCOMPATIBLE)
                val report = mutableListOf<String>()
                o.optJSONArray("compatibilityReport")?.let { r ->
                    for (j in 0 until r.length()) report += r.getString(j)
                }
                val toggles = mutableMapOf<String, Boolean>()
                o.optJSONObject("toggleStates")?.let { t ->
                    t.keys().forEach { k -> toggles[k] = t.optBoolean(k, false) }
                }
                val settings = mutableMapOf<String, String>()
                o.optJSONObject("settingValues")?.let { s ->
                    s.keys().forEach { k -> settings[k] = s.optString(k, "") }
                }
                add(
                    InstalledModule(
                        manifest = manifest,
                        compatibility = compat,
                        compatibilityReport = report,
                        installDir = installDir,
                        hasSafeWebUi = o.optBoolean("hasSafeWebUi", false),
                        enabled = o.optBoolean("enabled", false),
                        running = o.optBoolean("running", false),
                        toggleStates = toggles,
                        settingValues = settings,
                        installedAt = o.optLong("installedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistModules(list: List<InstalledModule>) {
        val arr = JSONArray()
        list.forEach { mod ->
            val reportArr = JSONArray().apply { mod.compatibilityReport.forEach { put(it) } }
            val togglesObj = JSONObject().apply { mod.toggleStates.forEach { (k, v) -> put(k, v) } }
            val settingsObj = JSONObject().apply { mod.settingValues.forEach { (k, v) -> put(k, v) } }
            arr.put(
                JSONObject()
                    .put("manifest", encodeManifest(mod.manifest))
                    .put("compatibility", mod.compatibility.name)
                    .put("compatibilityReport", reportArr)
                    .put("installDir", mod.installDir)
                    .put("hasSafeWebUi", mod.hasSafeWebUi)
                    .put("enabled", mod.enabled)
                    .put("running", mod.running)
                    .put("toggleStates", togglesObj)
                    .put("settingValues", settingsObj)
                    .put("installedAt", mod.installedAt)
            )
        }
        prefs.edit().putString("registry", arr.toString()).apply()
    }

    private fun encodeManifest(m: ModuleManifest): JSONObject = JSONObject()
        .put("id", m.id)
        .put("name", m.name)
        .put("version", m.version)
        .put("author", m.author)
        .put("description", m.description)
        .put("format", m.format.name)
        .put("minApi", m.minApi)
        .put("privilege", m.privilege)
        .put("permissions", JSONArray().apply { m.permissions.forEach { put(it) } })
        .put("enableCommand", m.enableCommand.orEmpty())
        .put("disableCommand", m.disableCommand.orEmpty())
        .put("startCommand", m.startCommand.orEmpty())
        .put("stopCommand", m.stopCommand.orEmpty())
        .put("webUiEntry", m.webUiEntry.orEmpty())
        .put(
            "settings",
            JSONArray().apply {
                m.settings.forEach {
                    put(
                        JSONObject()
                            .put("key", it.key)
                            .put("label", it.label)
                            .put("defaultValue", it.defaultValue)
                            .put("description", it.description)
                    )
                }
            }
        )
        .put(
            "actions",
            JSONArray().apply {
                m.actions.forEach { a ->
                    put(
                        JSONObject()
                            .put("id", a.id)
                            .put("title", a.title)
                            .put("description", a.description)
                            .put("type", a.type.name)
                            .put("commandOn", a.commandOn)
                            .put("commandOff", a.commandOff.orEmpty())
                            .put("permissions", JSONArray().apply { a.requiredPermissions.forEach { put(it) } })
                    )
                }
            }
        )

    private fun decodeManifest(o: JSONObject): ModuleManifest {
        val perms = mutableListOf<String>()
        o.optJSONArray("permissions")?.let { a -> for (i in 0 until a.length()) perms += a.getString(i) }
        val settings = buildList {
            o.optJSONArray("settings")?.let { a ->
                for (i in 0 until a.length()) {
                    val s = a.getJSONObject(i)
                    add(ModuleSettingDef(s.getString("key"), s.getString("label"), s.optString("defaultValue"), s.optString("description")))
                }
            }
        }
        val actions = buildList {
            o.optJSONArray("actions")?.let { a ->
                for (i in 0 until a.length()) {
                    val ac = a.getJSONObject(i)
                    val ap = mutableListOf<String>()
                    ac.optJSONArray("permissions")?.let { pa -> for (j in 0 until pa.length()) ap += pa.getString(j) }
                    add(
                        ModuleAction(
                            id = ac.getString("id"),
                            title = ac.getString("title"),
                            description = ac.optString("description"),
                            type = runCatching { ModuleActionType.valueOf(ac.getString("type")) }.getOrDefault(ModuleActionType.BUTTON),
                            commandOn = ac.getString("commandOn"),
                            commandOff = ac.optString("commandOff").takeIf { it.isNotBlank() },
                            requiredPermissions = ap.ifEmpty { listOf("shizuku_shell") }
                        )
                    )
                }
            }
        }
        return ModuleManifest(
            id = o.getString("id"),
            name = o.getString("name"),
            version = o.optString("version", "1.0.0"),
            author = o.optString("author", "Unknown"),
            description = o.optString("description", ""),
            format = runCatching { ModuleFormat.valueOf(o.getString("format")) }.getOrDefault(ModuleFormat.DXC_JSON),
            minApi = o.optInt("minApi", 26),
            privilege = o.optString("privilege", "shell"),
            permissions = perms.ifEmpty { listOf("shizuku_shell") },
            enableCommand = o.optString("enableCommand").takeIf { it.isNotBlank() },
            disableCommand = o.optString("disableCommand").takeIf { it.isNotBlank() },
            startCommand = o.optString("startCommand").takeIf { it.isNotBlank() },
            stopCommand = o.optString("stopCommand").takeIf { it.isNotBlank() },
            webUiEntry = o.optString("webUiEntry").takeIf { it.isNotBlank() },
            settings = settings,
            actions = actions
        )
    }

    private fun loadHistory(): List<ModuleActionHistoryEntry> = runCatching {
        val arr = JSONArray(prefs.getString("history", "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ModuleActionHistoryEntry(
                id = o.getLong("id"),
                time = o.getString("time"),
                moduleId = o.getString("moduleId"),
                moduleName = o.getString("moduleName"),
                actionTitle = o.getString("actionTitle"),
                exitCode = o.getInt("exitCode"),
                ok = o.getBoolean("ok")
            )
        }
    }.getOrDefault(emptyList())

    private fun persistHistory(list: List<ModuleActionHistoryEntry>) {
        val arr = JSONArray()
        list.forEach { h ->
            arr.put(
                JSONObject()
                    .put("id", h.id)
                    .put("time", h.time)
                    .put("moduleId", h.moduleId)
                    .put("moduleName", h.moduleName)
                    .put("actionTitle", h.actionTitle)
                    .put("exitCode", h.exitCode)
                    .put("ok", h.ok)
            )
        }
        prefs.edit().putString("history", arr.toString()).apply()
    }
}
