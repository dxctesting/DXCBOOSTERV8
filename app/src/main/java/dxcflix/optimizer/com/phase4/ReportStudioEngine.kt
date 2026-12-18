package dxcflix.optimizer.com.phase4

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import dxcflix.optimizer.com.BuildConfig
import dxcflix.optimizer.com.analytics.DiagnosticsSensorsControllerEngine
import dxcflix.optimizer.com.analytics.NetworkStabilityEngine
import dxcflix.optimizer.com.analytics.RamStorageBenchmarkEngine
import dxcflix.optimizer.com.analytics.TelemetryAndThermalEngine
import dxcflix.optimizer.com.core.DeviceCapabilityEngine
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.gaming.GameLibraryManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReportExportResult(
    val file: File,
    val shareUri: Uri,
    val mimeType: String,
    val summary: String
)

/**
 * Phase 4 Section G: DXC Report Studio.
 * Compiles real recorded gaming sessions, benchmarks, network tests, battery observations,
 * thermal history, and health scans into native PDF documents and AMOLED shareable PNG cards.
 * Never invents missing metrics; unavailable measurements are explicitly marked as unavailable.
 */
class ReportStudioEngine(
    private val context: Context,
    private val capabilities: DeviceCapabilityEngine,
    private val gameLibrary: GameLibraryManager,
    private val telemetryThermal: TelemetryAndThermalEngine,
    private val networkLab: NetworkStabilityEngine,
    private val ramStorageBenchmark: RamStorageBenchmarkEngine,
    private val diagnostics: DiagnosticsSensorsControllerEngine,
    private val log: Logger
) {
    private val reportsDir: File
        get() = File(context.filesDir, "reports").apply { mkdirs() }

    private val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    private val fileFmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    /** Builds plain structured report lines from ONLY real recorded device observations. */
    fun buildReportLines(): List<String> {
        val cap = capabilities.capabilities.value
        val bat = telemetryThermal.battery.value
        val thermState = telemetryThermal.thermalState.value
        val net = networkLab.snapshot.value
        val sessions = gameLibrary.games.value
            .flatMap { g -> g.sessionHistory.map { g.name to it } }
            .sortedByDescending { it.second.startedAtMs }
        val benches = ramStorageBenchmark.benchmarks.value
        val netHist = networkLab.history.value
        val thermHist = telemetryThermal.thermalHistory.value
        val health = diagnostics.scanHistory.value.firstOrNull()

        return buildList {
            add("DXCBOOSTER · DXCFLIX STUDIO · DEVICE & GAMING REPORT")
            add("Generated: ${timeFmt.format(Date())} · App v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})")
            add("Honesty Notice: All metrics come strictly from accessible Android APIs. Unavailable sensors are marked explicitly.")
            add("")
            add("1. DEVICE PROFILE")
            add("  Model: ${cap.manufacturer} ${cap.model} (Android ${cap.androidVersion}, API ${cap.apiLevel})")
            add("  SoC / ABI: ${cap.socModel.ifBlank { "Unavailable" }} · ${cap.cpuAbis.firstOrNull() ?: "Unavailable"}")
            add("  RAM: ${String.format(Locale.US, "%.2f", cap.ramAvailGb)} GB free / ${String.format(Locale.US, "%.2f", cap.ramTotalGb)} GB total (${cap.ramFreePercent}% free)")
            add("  Refresh Rate: ${String.format(Locale.US, "%.0f Hz", cap.activeRefreshHz)} (Supported: ${cap.supportedRefreshRates.joinToString { "${it.toInt()}Hz" }})")
            add("")
            add("2. BATTERY & THERMAL OBSERVATIONS")
            add("  Battery Level: ${if (bat.percent >= 0) "${bat.percent}%" else "Unavailable"} (${bat.chargingStatus} · ${bat.pluggedSource})")
            add("  Battery Temp: ${if (bat.tempC > 0f) String.format(Locale.US, "%.1f °C", bat.tempC) else "Unavailable on this device"}")
            add("  Voltage: ${if (bat.voltageMv > 0) "${bat.voltageMv} mV" else "Unavailable"}")
            add("  Android Thermal Status: ${thermState.thermalStatus.ifBlank { cap.thermalStatus }}")
            add("  Thermal Samples Recorded: ${thermHist.size}")
            if (thermHist.isNotEmpty()) {
                val maxT = thermHist.map { it.batteryTempC }.filter { it > 0f }.maxOrNull()
                add("  Peak Recorded Battery Temp: ${maxT?.let { String.format(Locale.US, "%.1f °C", it) } ?: "Unavailable"}")
            }
            add("")
            add("3. NETWORK STABILITY LAB")
            add("  Current Connection: ${net.transportType} (${if (net.connected) "Online" else "Offline"})")
            add("  Test Endpoint Note: Latency reflects selected test endpoint, NOT game server ping.")
            if (netHist.isEmpty()) {
                add("  Recorded Network Tests: None recorded yet.")
            } else {
                val latest = netHist.first()
                add("  Latest Test (${latest.endpointHost}): Avg ${latest.avgLatencyMs?.let { "$it ms" } ?: "Unavailable"}, Jitter ${latest.jitterMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "Unavailable"}, Loss ${String.format(Locale.US, "%.0f%%", latest.packetLossPercent)}")
                add("  Total Network Tests Logged: ${netHist.size}")
            }
            add("")
            add("4. GAMING SESSION HISTORY (${sessions.size} recorded)")
            if (sessions.isEmpty()) {
                add("  No gaming sessions recorded yet.")
            } else {
                sessions.take(6).forEach { (gameName, s) ->
                    val totalSec = (s.durationMs / 1000L).coerceAtLeast(0L)
                    val mins = totalSec / 60L
                    val secs = totalSec % 60L
                    val peakT = if (s.peakTempC > 0f) String.format(Locale.US, "%.1f°C", s.peakTempC) else "N/A"
                    val batStr = if (s.batteryBeforePercent >= 0 && s.batteryAfterPercent >= 0) "${s.batteryBeforePercent}%->${s.batteryAfterPercent}%" else "N/A"
                    add("  - $gameName · ${mins}m ${secs}s · Mode: ${s.performanceMode.name} · Bat: $batStr · Peak: $peakT")
                }
            }
            add("")
            add("5. REAL BENCHMARK SUITE (${benches.size} recorded)")
            if (benches.isEmpty()) {
                add("  No benchmark snapshots recorded yet.")
            } else {
                benches.take(4).forEach { b ->
                    add("  - ${b.label}: Free RAM ${b.before.freeRamMb} MB · Temp ${String.format(Locale.US, "%.1f°C", b.before.batteryTempC)} · Hz ${b.before.refreshRateHz.toInt()}")
                }
            }
            add("")
            add("6. DEVICE HEALTH SCAN")
            if (health == null) {
                add("  No health scan executed yet.")
            } else {
                add("  Status: ${health.status.label} — ${health.summary}")
                health.checks.take(6).forEach { item ->
                    add("  - ${item.title}: ${item.value} [${item.severity.label}]")
                }
            }
        }
    }

    /** Generates a clean multi-line PDF report using Android's native PdfDocument API (with safe PDF 1.4 fallback). */
    fun generatePdfBytes(): ByteArray {
        val lines = buildReportLines()
        return runCatching {
            val doc = PdfDocument()
            try {
                val pageWidth = 595
                val pageHeight = 842
                val marginX = 36f
                val lineHeight = 16f
                val maxLinesPerPage = 46

                val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#0D1B2A")
                    textSize = 14f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#0B7285")
                    textSize = 11.5f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1E293B")
                    textSize = 10f
                }
                val barPaint = Paint().apply {
                    color = Color.parseColor("#39FF14")
                }

                val chunks = lines.chunked(maxLinesPerPage).ifEmpty { listOf(listOf("No report data.")) }
                chunks.forEachIndexed { pageIndex, pageLines ->
                    val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
                    val page = doc.startPage(pageInfo)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    canvas.drawRect(0f, 0f, pageWidth.toFloat(), 6f, barPaint)

                    var y = 42f
                    pageLines.forEachIndexed { lineIdx, raw ->
                        val text = raw.take(94)
                        val paint = when {
                            pageIndex == 0 && lineIdx == 0 -> headerPaint
                            text.matches(Regex("^\\d+\\..*")) -> sectionPaint
                            else -> bodyPaint
                        }
                        canvas.drawText(text, marginX, y, paint)
                        y += lineHeight
                    }
                    doc.finishPage(page)
                }

                val out = ByteArrayOutputStream()
                doc.writeTo(out)
                val bytes = out.toByteArray()
                check(bytes.size >= 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "%PDF")
                bytes
            } finally {
                runCatching { doc.close() }
            }
        }.getOrElse {
            buildFallbackPdf14Bytes(lines)
        }
    }

    /** Standards-compliant minimal PDF 1.4 generator used if native PdfDocument is unavailable. */
    private fun buildFallbackPdf14Bytes(lines: List<String>): ByteArray {
        val escaped = lines.take(45).map { line ->
            line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)").replace(Regex("[^\\x20-\\x7E]"), " ")
        }
        val streamBody = buildString {
            append("BT\n/F1 10 Tf\n36 800 Td\n15 TL\n")
            escaped.forEach { l -> append("($l) Tj T*\n") }
            append("ET\n")
        }
        val objects = listOf(
            "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
            "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n",
            "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >> endobj\n",
            "4 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n",
            "5 0 obj << /Length ${streamBody.length} >> stream\n${streamBody}endstream endobj\n"
        )
        val out = StringBuilder("%PDF-1.4\n")
        val offsets = mutableListOf<Int>()
        objects.forEach { obj ->
            offsets += out.length
            out.append(obj)
        }
        val xrefPos = out.length
        out.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { off -> out.append(String.format(Locale.US, "%010d 00000 n \n", off)) }
        out.append("trailer << /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
        return out.toString().toByteArray(Charsets.US_ASCII)
    }

    /** Saves the PDF report to FileProvider reports directory and returns a shareable URI. */
    fun exportPdfFile(): Result<ReportExportResult> = runCatching {
        val bytes = generatePdfBytes()
        val file = File(reportsDir, "DXCBOOSTER_Report_${fileFmt.format(Date())}.pdf")
        file.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        log.log(Tag.REPORT, Status.OK, "Generated PDF report: ${file.name} (${bytes.size / 1024} KB)")
        ReportExportResult(file, uri, "application/pdf", "PDF report ready (${bytes.size / 1024} KB)")
    }

    /** Renders a sleek AMOLED Glass PNG summary card of real measurements for sharing. */
    fun exportSummaryPngCard(): Result<ReportExportResult> = runCatching {
        val cap = capabilities.capabilities.value
        val bat = telemetryThermal.battery.value
        val thermState = telemetryThermal.thermalState.value
        val net = networkLab.snapshot.value
        val sessions = gameLibrary.games.value
            .flatMap { g -> g.sessionHistory.map { g.name to it } }
            .sortedByDescending { it.second.startedAtMs }
        val benches = ramStorageBenchmark.benchmarks.value
        val netLatest = networkLab.history.value.firstOrNull()
        val latestHealth = diagnostics.scanHistory.value.firstOrNull()

        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.parseColor("#000000"))

        val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#11131A")
            style = Paint.Style.FILL
        }
        val neonGreen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#39FF14")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val neonCyan = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00F0FF")
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#39FF14")
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#9DA8B8")
            textSize = 24f
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8B95A5")
            textSize = 21f
        }

        c.drawRoundRect(RectF(40f, 40f, w - 40f, h - 40f), 44f, 44f, cardBg)
        c.drawRoundRect(RectF(40f, 40f, w - 40f, h - 40f), 44f, 44f, neonGreen)

        c.drawText("DXCBOOSTER", 86f, 130f, titlePaint)
        c.drawText("DXCFLIX STUDIO · REAL TELEMETRY SUMMARY", 86f, 174f, accentPaint)
        c.drawText("${cap.manufacturer} ${cap.model} · Android ${cap.androidVersion} · ${timeFmt.format(Date())}", 86f, 218f, smallPaint)

        fun drawTile(x: Float, y: Float, tw: Float, th: Float, title: String, value: String, sub: String) {
            val rect = RectF(x, y, x + tw, y + th)
            val tileBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#181B24") }
            c.drawRoundRect(rect, 28f, 28f, tileBg)
            c.drawRoundRect(rect, 28f, 28f, neonCyan)
            c.drawText(title, x + 28f, y + 48f, labelPaint)
            c.drawText(value.take(22), x + 28f, y + 102f, valPaint)
            c.drawText(sub.take(36), x + 28f, y + 144f, smallPaint)
        }

        val tileW = 440f
        val tileH = 180f
        drawTile(
            86f, 265f, tileW, tileH,
            "MEMORY & DISPLAY",
            String.format(Locale.US, "%.1f / %.1f GB", cap.ramAvailGb, cap.ramTotalGb),
            "Refresh: ${cap.activeRefreshHz.toInt()} Hz · API ${cap.apiLevel}"
        )
        drawTile(
            554f, 265f, tileW, tileH,
            "BATTERY & THERMAL",
            "${if (bat.percent >= 0) "${bat.percent}%" else "N/A"} · ${if (bat.tempC > 0f) String.format(Locale.US, "%.1f°C", bat.tempC) else "Temp N/A"}",
            "Thermal: ${thermState.thermalStatus.ifBlank { cap.thermalStatus }}"
        )
        drawTile(
            86f, 475f, tileW, tileH,
            "NETWORK STABILITY",
            net.transportType,
            netLatest?.avgLatencyMs?.let {
                "Test RTT: ${it}ms · Loss ${netLatest.packetLossPercent.toInt()}%"
            } ?: "No endpoint test run yet"
        )
        drawTile(
            554f, 475f, tileW, tileH,
            "GAMING SESSIONS",
            "${sessions.size} Recorded",
            sessions.firstOrNull()?.let { "Last: ${it.first.take(22)}" } ?: "Launch a game to record"
        )

        val benchRect = RectF(86f, 690f, w - 86f, 1080f)
        val benchBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#161922") }
        c.drawRoundRect(benchRect, 30f, 30f, benchBg)
        c.drawRoundRect(benchRect, 30f, 30f, neonGreen)
        c.drawText("RECORDED BENCHMARK & HEALTH SNAPSHOT", 118f, 748f, accentPaint)

        val b = benches.firstOrNull()
        val benchLine1 = if (b != null) {
            "Snapshot: ${b.label} · Free RAM ${b.before.freeRamMb} MB"
        } else {
            "Benchmark: Not run yet (open Benchmark Suite to measure)"
        }
        val benchLine2 = if (b != null) {
            "Temp ${String.format(Locale.US, "%.1f°C", b.before.batteryTempC)} · Refresh ${b.before.refreshRateHz.toInt()} Hz · ${b.before.networkType}"
        } else {
            "Thermal Samples: ${telemetryThermal.thermalHistory.value.size} recorded"
        }
        val healthLine = latestHealth?.let { "Health Scan: ${it.status.label} — ${it.summary}" }
            ?: "Health Scan: Not run yet"

        c.drawText(benchLine1.take(54), 118f, 822f, valPaint.apply { textSize = 27f })
        c.drawText(benchLine2.take(62), 118f, 882f, labelPaint)
        c.drawText(healthLine.take(62), 118f, 940f, labelPaint)
        c.drawText("All readings verified from Android system APIs (no fake FPS/ping).", 118f, 1020f, smallPaint)

        c.drawText("DXCBOOSTER v${BuildConfig.VERSION_NAME} · Free & Unlocked · DXCFLIX STUDIO", 86f, 1260f, smallPaint)

        val file = File(reportsDir, "DXCBOOSTER_Summary_${fileFmt.format(Date())}.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        bmp.recycle()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        log.log(Tag.REPORT, Status.OK, "Generated PNG summary card: ${file.name}")
        ReportExportResult(file, uri, "image/png", "PNG summary card ready (${file.length() / 1024} KB)")
    }

    fun buildShareIntent(result: ReportExportResult): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = result.mimeType
            putExtra(Intent.EXTRA_STREAM, result.shareUri)
            putExtra(Intent.EXTRA_SUBJECT, "DXCBOOSTER Performance Report")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
}
