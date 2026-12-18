package dxcflix.optimizer.com.module

import dxcflix.optimizer.com.shell.ScriptValidationReport

enum class ModuleFormat(val label: String) {
    DXC_JSON("DXC Module Manifest (dxc-module.json)"),
    MAGISK_PROP("Magisk / Root Module (module.prop)"),
    UNKNOWN("Unrecognized Archive")
}

enum class ModuleCompatibility(val label: String) {
    COMPATIBLE("Compatible (Shizuku Shell)"),
    PARTIAL("Partially Compatible"),
    INCOMPATIBLE("Incompatible (Root / Unsupported)")
}

enum class ModuleActionType { TOGGLE, BUTTON }

data class ModuleSettingDef(
    val key: String,
    val label: String,
    val defaultValue: String,
    val description: String = ""
)

data class ModuleAction(
    val id: String,
    val title: String,
    val description: String,
    val type: ModuleActionType,
    val commandOn: String,
    val commandOff: String? = null,
    val requiredPermissions: List<String> = listOf("shizuku_shell")
)

data class ModuleManifest(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val format: ModuleFormat,
    val minApi: Int = 26,
    val privilege: String = "shell",
    val permissions: List<String> = listOf("shizuku_shell"),
    val enableCommand: String? = null,
    val disableCommand: String? = null,
    val startCommand: String? = null,
    val stopCommand: String? = null,
    val webUiEntry: String? = null,
    val settings: List<ModuleSettingDef> = emptyList(),
    val actions: List<ModuleAction> = emptyList()
)

data class ModuleScriptPreview(
    val path: String,
    val content: String,
    val validation: ScriptValidationReport
)

data class ModuleInspectionResult(
    val archiveName: String,
    val archiveSafe: Boolean,
    val securityErrors: List<String>,
    val format: ModuleFormat,
    val compatibility: ModuleCompatibility,
    val compatibilityReport: List<String>,
    val manifest: ModuleManifest?,
    val includedScripts: List<ModuleScriptPreview>,
    val hasSafeWebUi: Boolean,
    val entryCount: Int,
    val totalBytes: Long
) {
    val canInstall: Boolean get() = archiveSafe && manifest != null
}

data class InstalledModule(
    val manifest: ModuleManifest,
    val compatibility: ModuleCompatibility,
    val compatibilityReport: List<String>,
    val installDir: String,
    val hasSafeWebUi: Boolean,
    val enabled: Boolean = false,
    val running: Boolean = false,
    val toggleStates: Map<String, Boolean> = emptyMap(),
    val settingValues: Map<String, String> = emptyMap(),
    val installedAt: Long = System.currentTimeMillis()
)

data class ModuleLogEntry(
    val id: Long,
    val time: String,
    val actionTitle: String,
    val command: String,
    val exitCode: Int,
    val output: String,
    val ok: Boolean
)

data class ModuleActionHistoryEntry(
    val id: Long,
    val time: String,
    val moduleId: String,
    val moduleName: String,
    val actionTitle: String,
    val exitCode: Int,
    val ok: Boolean
)
