package dxcflix.optimizer.com.shell

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

data class TerminalEntry(
    val id: Long,
    val opId: String,
    val time: String,
    val command: String,
    val stdout: String = "",
    val stderr: String = "",
    val exitCode: Int? = null,
    val durationMs: Long = 0L,
    val cancelled: Boolean = false,
    val unsupportedReason: String? = null,
    val running: Boolean = false
) {
    val succeeded: Boolean get() = exitCode == 0 && !cancelled && !running
}

data class SavedCommand(
    val id: String,
    val label: String,
    val command: String
)

data class ImportedScript(
    val id: String,
    val name: String,
    val category: String,
    val byteSize: Int,
    val filePath: String,
    val preview: String,
    val validation: ScriptValidationReport,
    val lastExitCode: Int? = null,
    val lastRunSummary: String? = null
)

data class ScriptImportPreview(
    val name: String,
    val byteSize: Int,
    val content: String,
    val validation: ScriptValidationReport
)

/**
 * Independent aSHELL Engine managing interactive Shizuku command execution, process cancellation,
 * command history, saved snippets, and safe imported .sh script management.
 */
class ShellEngine(
    private val context: Context,
    private val shizuku: ShizukuManager,
    private val log: Logger
) {

    private val prefs = context.getSharedPreferences("dxc_shell", Context.MODE_PRIVATE)
    private val scriptsDir = File(context.filesDir, "scripts").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val idGen = AtomicLong()

    private val _entries = MutableStateFlow<List<TerminalEntry>>(emptyList())
    val entries: StateFlow<List<TerminalEntry>> = _entries

    private val _runningOpId = MutableStateFlow<String?>(null)
    val runningOpId: StateFlow<String?> = _runningOpId

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<String>> = _history

    private val _savedCommands = MutableStateFlow(loadSavedCommands())
    val savedCommands: StateFlow<List<SavedCommand>> = _savedCommands

    private val _scripts = MutableStateFlow(loadScripts())
    val scripts: StateFlow<List<ImportedScript>> = _scripts

    fun executeAsync(command: String, timeoutMs: Long = 60_000) {
        val trimmed = command.trim()
        if (trimmed.isEmpty() || _runningOpId.value != null) return
        scope.launch { execute(trimmed, timeoutMs) }
    }

    suspend fun execute(command: String, timeoutMs: Long = 60_000): ShellResult {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return ShellResult(1, "", "Empty command")
        recordHistory(trimmed)

        val opId = UUID.randomUUID().toString()
        val entryId = idGen.incrementAndGet()
        val startEntry = TerminalEntry(
            id = entryId,
            opId = opId,
            time = now(),
            command = trimmed,
            running = true
        )
        _runningOpId.value = opId
        _entries.update { (it + startEntry).takeLast(120) }

        val result = try {
            shizuku.execCancellable(opId, trimmed, timeoutMs)
        } finally {
            if (_runningOpId.value == opId) _runningOpId.value = null
        }

        val completed = startEntry.copy(
            stdout = result.out,
            stderr = result.err,
            exitCode = result.code,
            durationMs = result.durationMs,
            cancelled = result.cancelled,
            unsupportedReason = result.unsupportedReason,
            running = false
        )
        _entries.update { list -> list.map { if (it.id == entryId) completed else it } }

        val logStatus = when {
            result.ok -> Status.OK
            result.cancelled -> Status.WARN
            else -> Status.ERR
        }
        val summary = buildString {
            append("$ ${trimmed.lineSequence().first().take(120)} -> exit=${result.code} (${result.durationMs}ms)")
            if (result.cancelled) append(" [CANCELLED]")
            if (!result.unsupportedReason.isNullOrBlank()) append("\n${result.unsupportedReason}")
            else if (!result.ok && result.message.isNotBlank()) append("\n${result.message.take(220)}")
        }
        log.log(Tag.SHELL, logStatus, summary)
        return result
    }

    fun stopActive() {
        val opId = _runningOpId.value ?: return
        scope.launch {
            val stopped = shizuku.cancel(opId)
            log.log(
                Tag.SHELL,
                if (stopped) Status.WARN else Status.ERR,
                if (stopped) "Stop requested for running shell command" else "Could not signal active shell process"
            )
        }
    }

    fun clearConsole() {
        _entries.value = emptyList()
    }

    fun copyConsoleOutput(): Boolean = runCatching {
        val text = _entries.value.joinToString("\n\n") { e ->
            buildString {
                append("[${e.time}] $ ${e.command}\n")
                if (e.stdout.isNotBlank()) append(e.stdout).append('\n')
                if (e.stderr.isNotBlank()) append("ERR: ").append(e.stderr).append('\n')
                if (!e.unsupportedReason.isNullOrBlank()) append("NOTE: ").append(e.unsupportedReason).append('\n')
                append("status: ${if (e.running) "running" else if (e.cancelled) "cancelled (130)" else "exit ${e.exitCode}"}")
            }
        }
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("aSHELL output", text.ifBlank { "No terminal output." }))
    }.isSuccess

    fun addSavedCommand(label: String, command: String) {
        val cleanLabel = label.trim().ifBlank { command.trim().take(24) }
        val cleanCmd = command.trim()
        if (cleanCmd.isEmpty()) return
        val item = SavedCommand(UUID.randomUUID().toString(), cleanLabel, cleanCmd)
        val next = _savedCommands.value + item
        _savedCommands.value = next
        persistSavedCommands(next)
    }

    fun deleteSavedCommand(id: String) {
        val next = _savedCommands.value.filterNot { it.id == id }
        _savedCommands.value = next
        persistSavedCommands(next)
    }

    /** Reads a .sh script via Android SAF and validates its syntax statically WITHOUT executing. */
    suspend fun inspectScriptUri(uri: Uri): Result<ScriptImportPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var name = "script.sh"
            var size = -1
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = c.getString(nameIdx).orEmpty().ifBlank { name }
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                }
            }
            val bytes = resolver.openInputStream(uri)?.use { stream ->
                val raw = stream.readBytes()
                if (raw.size > MAX_SCRIPT_BYTES) error("Script exceeds 256 KB safety limit (${raw.size} bytes).")
                raw
            } ?: error("Could not read selected file.")
            val actualSize = if (size > 0) size else bytes.size
            val content = bytes.toString(Charsets.UTF_8)
            val validation = ShellScriptValidator.validate(content)
            ScriptImportPreview(name = name, byteSize = actualSize, content = content, validation = validation)
        }
    }

    fun saveImportedScript(preview: ScriptImportPreview, category: String = "General"): ImportedScript {
        val id = UUID.randomUUID().toString().take(12)
        val safeName = preview.name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "script_$id.sh" }
        val file = File(scriptsDir, "${id}_$safeName")
        file.writeText(preview.content, Charsets.UTF_8)
        val script = ImportedScript(
            id = id,
            name = preview.name,
            category = category.trim().ifBlank { "General" },
            byteSize = preview.byteSize,
            filePath = file.absolutePath,
            preview = preview.content,
            validation = preview.validation
        )
        val next = listOf(script) + _scripts.value.filterNot { it.id == id }
        _scripts.value = next
        persistScripts(next)
        log.log(Tag.SHELL, Status.OK, "Saved script '${script.name}' (${script.byteSize} bytes, ${script.category})")
        return script
    }

    fun deleteScript(id: String) {
        val target = _scripts.value.find { it.id == id }
        if (target != null) runCatching { File(target.filePath).delete() }
        val next = _scripts.value.filterNot { it.id == id }
        _scripts.value = next
        persistScripts(next)
    }

    /** Executes a previously previewed and user-confirmed .sh script via Shizuku. */
    suspend fun executeScript(script: ImportedScript, timeoutMs: Long = 90_000): ShellResult {
        val content = runCatching { File(script.filePath).readText(Charsets.UTF_8) }.getOrElse { script.preview }
        val result = execute(content, timeoutMs)
        val summary = when {
            result.cancelled -> "Cancelled by user"
            result.ok -> "Exit 0 (${result.durationMs}ms)"
            else -> "Failed · exit ${result.code}"
        }
        val next = _scripts.value.map {
            if (it.id == script.id) it.copy(lastExitCode = result.code, lastRunSummary = summary) else it
        }
        _scripts.value = next
        persistScripts(next)
        return result
    }

    private fun recordHistory(command: String) {
        val next = (listOf(command) + _history.value.filterNot { it == command }).take(50)
        _history.value = next
        val arr = JSONArray()
        next.forEach { arr.put(it) }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun loadHistory(): List<String> = runCatching {
        val arr = JSONArray(prefs.getString("history", "[]"))
        List(arr.length()) { arr.getString(it) }
    }.getOrDefault(emptyList())

    private fun loadSavedCommands(): List<SavedCommand> {
        val raw = prefs.getString("saved_commands", null)
        if (raw == null) return DEFAULT_COMMANDS
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                SavedCommand(o.getString("id"), o.getString("label"), o.getString("command"))
            }
        }.getOrDefault(DEFAULT_COMMANDS)
    }

    private fun persistSavedCommands(list: List<SavedCommand>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("label", it.label).put("command", it.command))
        }
        prefs.edit().putString("saved_commands", arr.toString()).apply()
    }

    private fun loadScripts(): List<ImportedScript> = runCatching {
        val arr = JSONArray(prefs.getString("scripts", "[]"))
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val path = o.getString("filePath")
                val file = File(path)
                if (!file.exists()) continue
                val content = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
                add(
                    ImportedScript(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        category = o.optString("category", "General"),
                        byteSize = o.optInt("byteSize", content.length),
                        filePath = path,
                        preview = content,
                        validation = ShellScriptValidator.validate(content),
                        lastExitCode = if (o.has("lastExitCode") && !o.isNull("lastExitCode")) o.getInt("lastExitCode") else null,
                        lastRunSummary = o.optString("lastRunSummary").takeIf { it.isNotBlank() }
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistScripts(list: List<ImportedScript>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("category", s.category)
                    .put("byteSize", s.byteSize)
                    .put("filePath", s.filePath)
                    .put("lastExitCode", s.lastExitCode ?: JSONObject.NULL)
                    .put("lastRunSummary", s.lastRunSummary.orEmpty())
            )
        }
        prefs.edit().putString("scripts", arr.toString()).apply()
    }

    private fun now() = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    companion object {
        private const val MAX_SCRIPT_BYTES = 256 * 1024

        private val DEFAULT_COMMANDS = listOf(
            SavedCommand("uid", "Check UID", "id"),
            SavedCommand("display", "Display Info", "wm size && wm density"),
            SavedCommand("battery", "Battery Dump", "dumpsys battery"),
            SavedCommand("thermal", "Thermal Status", "dumpsys thermalservice | head -n 30"),
            SavedCommand("games", "Game Manager", "dumpsys game | head -n 40"),
            SavedCommand("mem", "Memory Summary", "cat /proc/meminfo | head -n 8")
        )
    }
}
