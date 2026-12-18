package dxcflix.optimizer.com.module

import dxcflix.optimizer.com.shell.ShellScriptValidator
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Validates module ZIP archives before extraction:
 * - Blocks Zip Slip path traversal, absolute paths, drive letters, and NUL bytes.
 * - Blocks dynamic executable binaries (.dex, .jar, .so) for Play & runtime safety.
 * - Enforces file-count and uncompressed-byte limits against zip bombs.
 * - Parses DXC JSON manifest (`dxc-module.json`) and Magisk/KernelSU/Axeron `module.prop`.
 * - Produces an honest compatibility report without auto-executing any script.
 */
object ModuleZipValidator {

    private const val MAX_ENTRIES = 1000
    private const val MAX_SINGLE_FILE_BYTES = 50L * 1024L * 1024L
    private const val MAX_TOTAL_BYTES = 150L * 1024L * 1024L
    private const val MAX_TEXT_CAPTURE_BYTES = 1L * 1024L * 1024L

    private val FORBIDDEN_BINARIES = listOf(".dex", ".jar", ".so", ".apk", ".elf")
    private val ROOT_MAGISK_MARKERS = setOf(
        "customize.sh", "post-fs-data.sh", "service.sh", "uninstall.sh", "sepolicy.rule", "system.prop"
    )

    fun isSafeEntryPath(rawPath: String): Boolean {
        if (rawPath.isBlank()) return false
        if (rawPath.contains('\u0000')) return false
        if (rawPath.startsWith("/") || rawPath.startsWith("\\")) return false
        if (Regex("^[A-Za-z]:").containsMatchIn(rawPath)) return false
        val normalized = rawPath.replace('\\', '/')
        val segments = normalized.split('/')
        if (segments.any { it == ".." }) return false
        return true
    }

    fun inspect(archiveName: String, inputStream: InputStream, currentApi: Int = 36): ModuleInspectionResult {
        val securityErrors = mutableListOf<String>()
        val compatibilityReport = mutableListOf<String>()
        val scripts = mutableListOf<ModuleScriptPreview>()
        val fileMap = LinkedHashMap<String, ByteArray>()
        val webrootPaths = LinkedHashSet<String>()

        var entryCount = 0
        var totalBytes = 0L
        var foundRootOverlay = false
        val rootMarkersFound = mutableListOf<String>()
        val blockedBinaries = mutableListOf<String>()

        try {
            ZipInputStream(inputStream).use { zis ->
                val chunk = ByteArray(16 * 1024)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryCount++
                    if (entryCount > MAX_ENTRIES) {
                        securityErrors += "Archive exceeds maximum allowed entry count ($MAX_ENTRIES)."
                        break
                    }
                    val rawName = entry.name
                    if (!isSafeEntryPath(rawName)) {
                        securityErrors += "Blocked unsafe path traversal entry: '$rawName'"
                        zis.closeEntry()
                        continue
                    }
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }

                    val cleanKey = rawName.replace('\\', '/')
                    val lower = cleanKey.lowercase()
                    if (FORBIDDEN_BINARIES.any { lower.endsWith(it) }) {
                        blockedBinaries += rawName
                    }
                    if (lower.startsWith("system/") || lower.startsWith("vendor/") || lower.startsWith("zygisk/")) {
                        foundRootOverlay = true
                    }
                    val baseName = lower.substringAfterLast('/')
                    if (baseName in ROOT_MAGISK_MARKERS) {
                        rootMarkersFound += rawName
                    }
                    if (lower.startsWith("webroot/")) {
                        webrootPaths += cleanKey
                    }

                    val shouldCaptureText = lower.endsWith("dxc-module.json") ||
                        lower.endsWith("module.prop") ||
                        lower.endsWith(".sh")
                    val buffer = if (shouldCaptureText) ByteArrayOutputStream() else null
                    var fileBytes = 0L
                    while (true) {
                        val read = zis.read(chunk)
                        if (read < 0) break
                        fileBytes += read
                        totalBytes += read
                        if (fileBytes > MAX_SINGLE_FILE_BYTES) {
                            securityErrors += "Entry '$rawName' exceeds 50 MB file size limit."
                            break
                        }
                        if (totalBytes > MAX_TOTAL_BYTES) {
                            securityErrors += "Archive exceeds 150 MB uncompressed safety limit."
                            break
                        }
                        if (buffer != null && buffer.size() < MAX_TEXT_CAPTURE_BYTES) {
                            val remaining = (MAX_TEXT_CAPTURE_BYTES - buffer.size()).toInt().coerceAtMost(read)
                            if (remaining > 0) buffer.write(chunk, 0, remaining)
                        }
                    }
                    zis.closeEntry()
                    if (securityErrors.isNotEmpty()) break

                    if (buffer != null) {
                        val bytes = buffer.toByteArray()
                        fileMap[cleanKey] = bytes
                        if (lower.endsWith(".sh")) {
                            val text = bytes.toString(Charsets.UTF_8)
                            scripts += ModuleScriptPreview(
                                path = cleanKey,
                                content = text,
                                validation = ShellScriptValidator.validate(text)
                            )
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            securityErrors += "Invalid or corrupted ZIP archive: ${t.message ?: t.javaClass.simpleName}"
        }

        if (blockedBinaries.isNotEmpty()) {
            securityErrors += "Contains blocked executable/native binaries (${blockedBinaries.take(3).joinToString()}). Dynamic code binaries are not permitted."
        }

        if (securityErrors.isNotEmpty()) {
            return ModuleInspectionResult(
                archiveName = archiveName,
                archiveSafe = false,
                securityErrors = securityErrors,
                format = ModuleFormat.UNKNOWN,
                compatibility = ModuleCompatibility.INCOMPATIBLE,
                compatibilityReport = listOf("Archive rejected due to security/integrity errors."),
                manifest = null,
                includedScripts = scripts,
                hasSafeWebUi = false,
                entryCount = entryCount,
                totalBytes = totalBytes
            )
        }

        val dxcJsonEntry = fileMap.entries.firstOrNull {
            it.key.equals("dxc-module.json", true) || it.key.endsWith("/dxc-module.json", true)
        }
        val propEntry = fileMap.entries.firstOrNull {
            it.key.equals("module.prop", true) || it.key.endsWith("/module.prop", true)
        }

        var manifest: ModuleManifest? = null
        val format: ModuleFormat
        var compatibility: ModuleCompatibility

        if (dxcJsonEntry != null) {
            format = ModuleFormat.DXC_JSON
            val parsed = runCatching { parseDxcJson(dxcJsonEntry.value.toString(Charsets.UTF_8)) }.getOrNull()
            if (parsed == null) {
                compatibility = ModuleCompatibility.INCOMPATIBLE
                compatibilityReport += "Found dxc-module.json but failed to parse valid JSON manifest fields (id, name)."
            } else {
                manifest = parsed
                val rootPrivilege = parsed.privilege.equals("root", true)
                val apiTooLow = currentApi < parsed.minApi
                val rootScripts = scripts.any { it.validation.requiresRootLikely }
                val syntaxErrors = scripts.any { !it.validation.validSyntax }

                compatibility = when {
                    rootPrivilege || apiTooLow || foundRootOverlay -> ModuleCompatibility.INCOMPATIBLE
                    rootScripts || syntaxErrors -> ModuleCompatibility.PARTIAL
                    else -> ModuleCompatibility.COMPATIBLE
                }

                if (rootPrivilege) compatibilityReport += "Manifest declares root (UID 0) privilege; Shizuku runs as shell UID 2000."
                if (apiTooLow) compatibilityReport += "Requires Android API ${parsed.minApi}+ (this device is API $currentApi)."
                if (foundRootOverlay) compatibilityReport += "Contains /system, /vendor, or Zygisk overlay directories requiring root."
                if (rootScripts) compatibilityReport += "One or more included scripts reference root-only commands or kernel sysfs paths."
                if (syntaxErrors) compatibilityReport += "One or more included .sh scripts have shell syntax warnings/errors."
                if (compatibility == ModuleCompatibility.COMPATIBLE) {
                    compatibilityReport += "Valid DXC shell manifest with ${parsed.actions.size} declared action(s)."
                    compatibilityReport += "No installation script will run automatically; every action asks confirmation."
                }
            }
        } else if (propEntry != null) {
            format = ModuleFormat.MAGISK_PROP
            manifest = parseModuleProp(propEntry.value.toString(Charsets.UTF_8), archiveName)
            compatibility = ModuleCompatibility.INCOMPATIBLE
            compatibilityReport += "Detected Magisk / KernelSU / Axeron-style module.prop without a DXC shell adapter (dxc-module.json)."
            if (foundRootOverlay) {
                compatibilityReport += "Uses root filesystem overlays (/system, /vendor, or Zygisk) that Shizuku UID 2000 cannot mount."
            }
            if (rootMarkersFound.isNotEmpty()) {
                compatibilityReport += "Contains root lifecycle scripts (${rootMarkersFound.joinToString()}) that are NOT automatically compatible with Shizuku."
            }
            compatibilityReport += "Can be installed for inspection/log review only; actions are disabled unless converted to a supported DXC shell manifest."
        } else {
            format = ModuleFormat.UNKNOWN
            compatibility = ModuleCompatibility.INCOMPATIBLE
            compatibilityReport += "No dxc-module.json or module.prop manifest found in archive."
            compatibilityReport += "Only documented DXC shell modules (or module.prop archives for compatibility inspection) are supported."
        }

        val webUiRel = manifest?.webUiEntry?.replace('\\', '/')?.trimStart('/')
        val hasSafeWebUi = compatibility != ModuleCompatibility.INCOMPATIBLE &&
            webUiRel != null &&
            webUiRel.startsWith("webroot/") &&
            isSafeEntryPath(webUiRel) &&
            webrootPaths.any { it.equals(webUiRel, true) }

        if (manifest?.webUiEntry != null && !hasSafeWebUi) {
            compatibilityReport += "Declared WebUI '${manifest.webUiEntry}' was disabled (must be a local file under webroot/ in a compatible module)."
        }

        return ModuleInspectionResult(
            archiveName = archiveName,
            archiveSafe = true,
            securityErrors = emptyList(),
            format = format,
            compatibility = compatibility,
            compatibilityReport = compatibilityReport,
            manifest = manifest,
            includedScripts = scripts,
            hasSafeWebUi = hasSafeWebUi,
            entryCount = entryCount,
            totalBytes = totalBytes
        )
    }

    internal fun parseDxcJson(raw: String): ModuleManifest {
        val obj = JSONObject(raw)
        val id = obj.getString("id").trim()
        val name = obj.getString("name").trim()
        require(id.isNotBlank() && name.isNotBlank()) { "id and name are required" }

        val perms = mutableListOf<String>()
        val permsArr = obj.optJSONArray("permissions")
        if (permsArr != null) {
            for (i in 0 until permsArr.length()) {
                permsArr.optString(i).takeIf { it.isNotBlank() }?.let { perms += it }
            }
        }
        if (perms.isEmpty()) perms += "shizuku_shell"

        val settings = parseSettings(obj.optJSONArray("settings"))
        val actions = parseActions(obj.optJSONArray("actions"))

        return ModuleManifest(
            id = id.replace(Regex("[^A-Za-z0-9._-]"), "_"),
            name = name,
            version = obj.optString("version", "1.0.0").ifBlank { "1.0.0" },
            author = obj.optString("author", "Unknown").ifBlank { "Unknown" },
            description = obj.optString("description", "No description provided."),
            format = ModuleFormat.DXC_JSON,
            minApi = obj.optInt("minApi", 26),
            privilege = obj.optString("privilege", "shell").ifBlank { "shell" },
            permissions = perms,
            enableCommand = obj.optString("enableCommand").takeIf { it.isNotBlank() },
            disableCommand = obj.optString("disableCommand").takeIf { it.isNotBlank() },
            startCommand = obj.optString("startCommand").takeIf { it.isNotBlank() },
            stopCommand = obj.optString("stopCommand").takeIf { it.isNotBlank() },
            webUiEntry = obj.optString("webUi").takeIf { it.isNotBlank() },
            settings = settings,
            actions = actions
        )
    }

    private fun parseSettings(arr: JSONArray?): List<ModuleSettingDef> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val key = o.optString("key").trim()
                if (!Regex("^[A-Za-z_][A-Za-z0-9_]*$").matches(key)) continue
                add(
                    ModuleSettingDef(
                        key = key,
                        label = o.optString("label", key).ifBlank { key },
                        defaultValue = o.optString("defaultValue", ""),
                        description = o.optString("description", "")
                    )
                )
            }
        }
    }

    private fun parseActions(arr: JSONArray?): List<ModuleAction> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim().ifBlank { "action_$i" }
                val title = o.optString("title").trim().ifBlank { id }
                val cmdOn = o.optString("commandOn").trim().ifBlank { o.optString("command").trim() }
                if (cmdOn.isBlank()) continue
                val typeStr = o.optString("type", "button").lowercase()
                val type = if (typeStr == "toggle" || typeStr == "switch") ModuleActionType.TOGGLE else ModuleActionType.BUTTON
                val cmdOff = o.optString("commandOff").trim().takeIf { it.isNotBlank() }
                val perms = mutableListOf<String>()
                o.optJSONArray("permissions")?.let { p ->
                    for (j in 0 until p.length()) p.optString(j).takeIf { it.isNotBlank() }?.let { perms += it }
                }
                add(
                    ModuleAction(
                        id = id,
                        title = title,
                        description = o.optString("description", ""),
                        type = type,
                        commandOn = cmdOn,
                        commandOff = cmdOff,
                        requiredPermissions = perms.ifEmpty { listOf("shizuku_shell") }
                    )
                )
            }
        }
    }

    internal fun parseModuleProp(raw: String, fallbackName: String): ModuleManifest {
        val props = LinkedHashMap<String, String>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                props[trimmed.substring(0, eq).trim()] = trimmed.substring(eq + 1).trim()
            }
        }
        val rawId = props["id"].orEmpty().ifBlank { fallbackName.substringBeforeLast('.') }
        return ModuleManifest(
            id = rawId.replace(Regex("[^A-Za-z0-9._-]"), "_"),
            name = props["name"].orEmpty().ifBlank { rawId },
            version = props["version"].orEmpty().ifBlank { props["versionCode"].orEmpty().ifBlank { "Unknown" } },
            author = props["author"].orEmpty().ifBlank { "Unknown" },
            description = props["description"].orEmpty().ifBlank { "Imported from module.prop (root/Magisk format)." },
            format = ModuleFormat.MAGISK_PROP,
            privilege = "root",
            permissions = listOf("root_uid_0 (unavailable in Shizuku shell mode)")
        )
    }
}
