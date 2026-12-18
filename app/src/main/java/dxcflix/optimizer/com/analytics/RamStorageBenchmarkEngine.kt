package dxcflix.optimizer.com.analytics

import android.app.ActivityManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Packages
import dxcflix.optimizer.com.core.PermissionManager
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Store
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.readStats
import dxcflix.optimizer.com.shell.ShizukuManager
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RamIntelligenceReport(
    val totalMb: Long,
    val usedMb: Long,
    val freeMb: Long,
    val usedPercent: Int,
    val lowMemoryPressure: Boolean,
    val protectedCount: Int,
    val visibleRunningApps: List<String>,
    val visibilityNote: String,
    val recommendations: List<String>
)

/**
 * Combined Advanced RAM Intelligence, Storage Intelligence (StatFs + UsageStats + SAF),
 * and Real Performance Benchmark Engine.
 * - Zero broad storage permissions (uses StatFs, StorageStatsManager when Usage Access granted, and user-picked SAF folders).
 * - Never fabricates RAM cleaning numbers, FPS, or synthetic benchmark scores.
 */
class RamStorageBenchmarkEngine(
    private val context: Context,
    private val packages: Packages,
    private val permissions: PermissionManager,
    private val store: Store,
    private val shizuku: ShizukuManager,
    private val networkLab: NetworkStabilityEngine,
    private val log: Logger
) {
    private val prefs = context.getSharedPreferences("dxc_benchmark_v1", Context.MODE_PRIVATE)

    private val _storageOverview = MutableStateFlow(readStorageOverview())
    val storageOverview: StateFlow<StorageOverview> = _storageOverview

    private val _appStorageList = MutableStateFlow<List<AppStorageEntry>>(emptyList())
    val appStorageList: StateFlow<List<AppStorageEntry>> = _appStorageList

    private val _safLargeFiles = MutableStateFlow<List<SafLargeFile>>(emptyList())
    val safLargeFiles: StateFlow<List<SafLargeFile>> = _safLargeFiles

    private val _benchmarks = MutableStateFlow(loadBenchmarks())
    val benchmarks: StateFlow<List<BenchmarkRecord>> = _benchmarks

    private val _pendingBaseline = MutableStateFlow<BenchmarkSnapshot?>(null)
    val pendingBaseline: StateFlow<BenchmarkSnapshot?> = _pendingBaseline

    // -------------------------------------------------------------------------
    // G. ADVANCED RAM INTELLIGENCE
    // -------------------------------------------------------------------------
    suspend fun inspectRam(): RamIntelligenceReport = withContext(Dispatchers.IO) {
        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(mem) }
        val totalMb = (mem.totalMem / 1_048_576L).coerceAtLeast(1L)
        val freeMb = (mem.availMem / 1_048_576L).coerceAtLeast(0L)
        val usedMb = (totalMb - freeMb).coerceAtLeast(0L)
        val usedPct = ((usedMb * 100L) / totalMb).toInt().coerceIn(0, 100)

        val visibleApps = mutableSetOf<String>()
        if (shizuku.state.value == ShizukuState.CONNECTED) {
            val out = shizuku.exec("ps -A -o NAME").out
            out.lineSequence()
                .map { it.trim() }
                .filter { it.contains('.') && !it.startsWith("android") && !it.startsWith("com.android.") && it != context.packageName }
                .take(30)
                .forEach { visibleApps += it }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                am?.runningAppProcesses?.forEach { proc ->
                    proc.pkgList?.forEach { p -> if (p != context.packageName) visibleApps += p }
                }
            }
        }

        val note = if (shizuku.state.value == ShizukuState.CONNECTED) {
            "Process list observed via Shizuku (ADB UID 2000)."
        } else {
            "Standard Android restricts cross-app process visibility without Shizuku. Only apps Android exposes are shown."
        }
        val protectedCount = store.config.value.whitelist.size
        val recs = buildList {
            if (mem.lowMemory || usedPct >= 85) {
                add("High memory pressure ($usedPct% used). Use Safe RAM Clean or Deep Force Stop with Protected Apps excluded.")
            } else if (usedPct >= 70) {
                add("Moderate RAM usage ($usedPct%). Closing unused heavy browser/video apps before launching games can reduce reloads.")
            } else {
                add("Healthy free RAM (${freeMb} MB free). Android caches apps in RAM intentionally for fast switching.")
            }
            add("Add messaging, music, or VPN apps to Protected Apps ($protectedCount protected) so Deep Force Stop skips them.")
        }

        RamIntelligenceReport(
            totalMb = totalMb,
            usedMb = usedMb,
            freeMb = freeMb,
            usedPercent = usedPct,
            lowMemoryPressure = mem.lowMemory,
            protectedCount = protectedCount,
            visibleRunningApps = visibleApps.sorted(),
            visibilityNote = note,
            recommendations = recs
        )
    }

    // -------------------------------------------------------------------------
    // H. STORAGE INTELLIGENCE (StatFs + UsageAccess StorageStatsManager + SAF)
    // -------------------------------------------------------------------------
    fun readStorageOverview(): StorageOverview = runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        val total = stat.totalBytes.coerceAtLeast(1L)
        val avail = stat.availableBytes.coerceAtLeast(0L)
        val used = (total - avail).coerceAtLeast(0L)
        val pct = ((used * 100L) / total).toInt().coerceIn(0, 100)
        StorageOverview(total, avail, used, pct)
    }.getOrElse {
        StorageOverview(0L, 0L, 0L, 0)
    }

    suspend fun refreshStorageBreakdown(): StorageOverview = withContext(Dispatchers.IO) {
        val overview = readStorageOverview()
        _storageOverview.value = overview

        if (!permissions.hasUsageStatsAccess()) {
            _appStorageList.value = emptyList()
            return@withContext overview
        }
        val ssm = context.getSystemService(StorageStatsManager::class.java) ?: return@withContext overview
        val user = Process.myUserHandle()
        val apps = runCatching { packages.launchable() }.getOrDefault(emptyList())
        val entries = apps.mapNotNull { info ->
            runCatching {
                val stats = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, info.pkg, user)
                AppStorageEntry(
                    pkg = info.pkg,
                    label = info.label,
                    appBytes = stats.appBytes,
                    dataBytes = stats.dataBytes,
                    cacheBytes = stats.cacheBytes
                )
            }.getOrNull()
        }.sortedByDescending { it.totalBytes }.take(35)
        _appStorageList.value = entries
        overview
    }

    /**
     * Scans ONLY a user-selected folder granted via Android SAF (OpenDocumentTree) for files >= minBytes.
     * Zero broad storage permissions required.
     */
    suspend fun scanSafFolderForLargeFiles(treeUri: Uri, minBytes: Long = 10L * 1024L * 1024L): List<SafLargeFile> =
        withContext(Dispatchers.IO) {
            val found = mutableListOf<SafLargeFile>()
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: return@withContext emptyList()
            scanDocTreeRecursive(treeUri, rootDocId, "", minBytes, found, depth = 0)
            val sorted = found.sortedByDescending { it.sizeBytes }.take(60)
            _safLargeFiles.value = sorted
            log.log(Tag.DIAG, Status.OK, "SAF scan found ${sorted.size} large file(s) ≥ ${minBytes / (1024 * 1024)}MB")
            sorted
        }

    private fun scanDocTreeRecursive(
        treeUri: Uri,
        docId: String,
        prefix: String,
        minBytes: Long,
        out: MutableList<SafLargeFile>,
        depth: Int
    ) {
        if (depth > 4 || out.size >= 120) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val childId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "Unknown" else "Unknown"
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val mod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                    val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        scanDocTreeRecursive(treeUri, childId, rel, minBytes, out, depth + 1)
                    } else if (size >= minBytes) {
                        val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        out += SafLargeFile(fileUri.toString(), name, rel, size, mime, mod)
                    }
                }
            }
        }
    }

    /** Deletes ONLY explicitly selected & confirmed SAF document URIs. */
    suspend fun deleteSelectedSafFiles(uriStrings: Set<String>): Pair<Int, Int> = withContext(Dispatchers.IO) {
        var deleted = 0
        var failed = 0
        uriStrings.forEach { raw ->
            val ok = runCatching {
                DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(raw))
            }.getOrDefault(false)
            if (ok) deleted++ else failed++
        }
        _safLargeFiles.value = _safLargeFiles.value.filterNot { it.uriString in uriStrings }
        _storageOverview.value = readStorageOverview()
        log.log(Tag.DIAG, if (failed == 0) Status.OK else Status.WARN, "SAF cleanup deleted=$deleted failed=$failed")
        deleted to failed
    }

    // -------------------------------------------------------------------------
    // I. REAL PERFORMANCE BENCHMARK (Zero Synthetic Scores, Zero Fake FPS)
    // -------------------------------------------------------------------------
    suspend fun captureBenchmarkSnapshot(includeNetworkProbe: Boolean = true): BenchmarkSnapshot = withContext(Dispatchers.IO) {
        val stats = readStats(context)
        val probe = if (includeNetworkProbe) networkLab.runQuickOverlayProbe() else null
        val totalMb = (stats.totalGb * 1024f).toLong().coerceAtLeast(1L)
        val freeMb = stats.freeMb
        BenchmarkSnapshot(
            timestampMs = System.currentTimeMillis(),
            freeRamMb = freeMb,
            usedRamMb = (totalMb - freeMb).coerceAtLeast(0L),
            totalRamMb = totalMb,
            batteryPercent = stats.batteryPercent,
            batteryTempC = stats.tempC,
            thermalStatus = stats.thermal,
            refreshRateHz = stats.refreshRateHz,
            networkType = stats.networkStatus,
            avgLatencyMs = probe?.avgMs,
            jitterMs = probe?.jitterMs,
            packetLossPercent = probe?.lossPercent,
            cpuCores = stats.cores,
            cpuClockGhz = stats.cpuGhz,
            shizukuConnected = shizuku.state.value == ShizukuState.CONNECTED
        )
    }

    suspend fun startBeforeBaseline(includeNetworkProbe: Boolean = true): BenchmarkSnapshot {
        val snap = captureBenchmarkSnapshot(includeNetworkProbe)
        _pendingBaseline.value = snap
        log.log(Tag.BENCH, Status.OK, "Captured Before baseline (freeRAM=${snap.freeRamMb}MB, temp=${snap.batteryTempC}°C)")
        return snap
    }

    suspend fun completeAfterComparison(label: String = "Before vs After Run", includeNetworkProbe: Boolean = true): BenchmarkRecord {
        val before = _pendingBaseline.value ?: captureBenchmarkSnapshot(includeNetworkProbe)
        val after = captureBenchmarkSnapshot(includeNetworkProbe)
        _pendingBaseline.value = null
        val rec = BenchmarkRecord(
            id = System.currentTimeMillis(),
            label = label.ifBlank { "Before vs After Run" },
            timestampMs = System.currentTimeMillis(),
            before = before,
            after = after
        )
        saveBenchmarkRecord(rec)
        return rec
    }

    suspend fun recordSingleSnapshot(label: String = "System Observation", includeNetworkProbe: Boolean = true): BenchmarkRecord {
        val snap = captureBenchmarkSnapshot(includeNetworkProbe)
        val rec = BenchmarkRecord(
            id = System.currentTimeMillis(),
            label = label.ifBlank { "System Observation" },
            timestampMs = System.currentTimeMillis(),
            before = snap,
            after = null
        )
        saveBenchmarkRecord(rec)
        return rec
    }

    private fun saveBenchmarkRecord(record: BenchmarkRecord) {
        val updated = (listOf(record) + _benchmarks.value).take(25)
        _benchmarks.value = updated
        persistBenchmarks(updated)
        log.log(Tag.BENCH, Status.OK, "Saved benchmark record '${record.label}'")
    }

    fun deleteBenchmark(id: Long) {
        val updated = _benchmarks.value.filterNot { it.id == id }
        _benchmarks.value = updated
        persistBenchmarks(updated)
    }

    fun clearBenchmarks() {
        _benchmarks.value = emptyList()
        _pendingBaseline.value = null
        prefs.edit().remove("benchmarks_json").apply()
    }

    /** Formats a clean, transparent benchmark report for SAF file export. */
    fun exportBenchmarkReportText(record: BenchmarkRecord): String {
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        fun fmtSnap(title: String, s: BenchmarkSnapshot): String = buildString {
            appendLine("--- $title (${df.format(Date(s.timestampMs))}) ---")
            appendLine("Free RAM: ${s.freeRamMb} MB / ${s.totalRamMb} MB (Used: ${s.usedRamMb} MB)")
            appendLine("Battery: ${if (s.batteryPercent >= 0) "${s.batteryPercent}%" else "Unavailable"} · Temp: ${s.batteryTempC}°C")
            appendLine("Thermal Status: ${s.thermalStatus}")
            appendLine("Display Refresh: ${if (s.refreshRateHz > 0f) "${s.refreshRateHz.toInt()} Hz" else "Unavailable"}")
            appendLine("CPU: ${s.cpuCores} cores · Clock: ${if (s.cpuClockGhz > 0f) String.format(Locale.US, "%.2f GHz", s.cpuClockGhz) else "Restricted by Android"}")
            appendLine("Network: ${s.networkType} · Endpoint Latency: ${s.avgLatencyMs?.let { "${it} ms" } ?: "Unavailable"} · Jitter: ${s.jitterMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "N/A"} · Loss: ${s.packetLossPercent?.let { String.format(Locale.US, "%.0f%%", it) } ?: "N/A"}")
            appendLine("Shizuku: ${if (s.shizukuConnected) "Connected" else "Offline"}")
        }
        return buildString {
            appendLine("DXCBOOSTER Real Performance Observation Report")
            appendLine("Label: ${record.label}")
            appendLine("Recorded: ${df.format(Date(record.timestampMs))}")
            appendLine("Transparency Note: ${record.fpsNote}")
            appendLine()
            append(fmtSnap("BEFORE", record.before))
            record.after?.let { aft ->
                appendLine()
                append(fmtSnap("AFTER", aft))
                appendLine()
                appendLine("--- REAL DELTA ---")
                appendLine("Free RAM Delta: ${aft.freeRamMb - record.before.freeRamMb} MB")
                appendLine("Temp Delta: ${String.format(Locale.US, "%+.1f°C", aft.batteryTempC - record.before.batteryTempC)}")
                if (record.before.avgLatencyMs != null && aft.avgLatencyMs != null) {
                    appendLine("Test Endpoint Latency Delta: ${aft.avgLatencyMs - record.before.avgLatencyMs} ms")
                }
            }
        }
    }

    private fun snapToJson(s: BenchmarkSnapshot): JSONObject = JSONObject()
        .put("ts", s.timestampMs)
        .put("freeRamMb", s.freeRamMb)
        .put("usedRamMb", s.usedRamMb)
        .put("totalRamMb", s.totalRamMb)
        .put("bat", s.batteryPercent)
        .put("temp", s.batteryTempC.toDouble())
        .put("thermal", s.thermalStatus)
        .put("hz", s.refreshRateHz.toDouble())
        .put("net", s.networkType)
        .put("cores", s.cpuCores)
        .put("ghz", s.cpuClockGhz.toDouble())
        .put("shizuku", s.shizukuConnected)
        .apply {
            if (s.avgLatencyMs != null) put("lat", s.avgLatencyMs)
            if (s.jitterMs != null) put("jit", s.jitterMs.toDouble())
            if (s.packetLossPercent != null) put("loss", s.packetLossPercent.toDouble())
        }

    private fun jsonToSnap(o: JSONObject): BenchmarkSnapshot = BenchmarkSnapshot(
        timestampMs = o.optLong("ts", 0L),
        freeRamMb = o.optLong("freeRamMb", 0L),
        usedRamMb = o.optLong("usedRamMb", 0L),
        totalRamMb = o.optLong("totalRamMb", 0L),
        batteryPercent = o.optInt("bat", -1),
        batteryTempC = o.optDouble("temp", 0.0).toFloat(),
        thermalStatus = o.optString("thermal", "-"),
        refreshRateHz = o.optDouble("hz", 0.0).toFloat(),
        networkType = o.optString("net", "Unknown"),
        avgLatencyMs = if (o.has("lat")) o.optInt("lat") else null,
        jitterMs = if (o.has("jit")) o.optDouble("jit").toFloat() else null,
        packetLossPercent = if (o.has("loss")) o.optDouble("loss").toFloat() else null,
        cpuCores = o.optInt("cores", 0),
        cpuClockGhz = o.optDouble("ghz", 0.0).toFloat(),
        shizukuConnected = o.optBoolean("shizuku", false)
    )

    private fun loadBenchmarks(): List<BenchmarkRecord> = runCatching {
        val arr = JSONArray(prefs.getString("benchmarks_json", "[]").orEmpty())
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val beforeObj = o.optJSONObject("before") ?: continue
                val afterObj = o.optJSONObject("after")
                add(
                    BenchmarkRecord(
                        id = o.optLong("id", i.toLong()),
                        label = o.optString("label", "Benchmark"),
                        timestampMs = o.optLong("ts", 0L),
                        before = jsonToSnap(beforeObj),
                        after = afterObj?.let { jsonToSnap(it) }
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistBenchmarks(list: List<BenchmarkRecord>) {
        val arr = JSONArray()
        list.forEach { r ->
            val o = JSONObject()
                .put("id", r.id)
                .put("label", r.label)
                .put("ts", r.timestampMs)
                .put("before", snapToJson(r.before))
            if (r.after != null) o.put("after", snapToJson(r.after))
            arr.put(o)
        }
        prefs.edit().putString("benchmarks_json", arr.toString()).apply()
    }
}
