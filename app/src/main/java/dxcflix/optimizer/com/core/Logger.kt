package dxcflix.optimizer.com.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Status { OK, WARN, ERR }

enum class Tag { TOUCH, RAM, PERF, NET, PRO, SHELL, MODULE, DEVICE, PERM, RESET, SHIZUKU, GUARD, GAME, HUD, FLOAT, FOCUS, NETLAB, THERM, DIAG, BENCH, SCAN, AUTO, SAFE, BACKUP, REPORT, PLUGIN, ADVISOR }

data class LogEntry(val id: Long, val time: String, val tag: Tag, val status: Status, val message: String)

class Logger(private val context: Context) {

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries

    private val dir = File(context.filesDir, "reports").apply { mkdirs() }
    private val failedFile = File(dir, "failed.log")
    private var counter = 0L

    /** Id of the newest entry and number of failures so far: used to summarise one operation. */
    val lastId: Long get() = counter

    @Volatile var failures = 0
        private set

    @Volatile var skipped = 0
        private set

    /** A command this phone does not offer: reported once, then skipped. */
    fun unsupported(tag: Tag, script: String, code: Int, error: String) {
        val before = failures
        failure(tag, script, code, error)
        failures = before
        skip(tag, script)
    }

    fun skip(tag: Tag, script: String) {
        skipped++
        log(tag, Status.WARN, "Not supported on this phone, skipped: ${script.take(100)}")
    }

    private fun now(pattern: String) = SimpleDateFormat(pattern, Locale.US).format(Date())

    @Synchronized
    fun log(tag: Tag, status: Status, message: String) {
        val entry = LogEntry(++counter, now("HH:mm:ss.SSS"), tag, status, message.take(600))
        _entries.update { (it + entry).takeLast(500) }
    }

    /** Only failures are ever written to disk. */
    @Synchronized
    fun failure(tag: Tag, script: String, code: Int, error: String) {
        failures++
        log(tag, Status.ERR, "exit=$code  ${script.lineSequence().first().take(120)}\n${error.take(300)}")
        runCatching {
            if (failedFile.length() > 200_000) {
                failedFile.writeText(failedFile.readText().takeLast(100_000))
            }
            failedFile.appendText(
                "---- ${now("yyyy-MM-dd HH:mm:ss.SSS")} [$tag] exit=$code\n" +
                    "cmd: ${script.take(400)}\nerr: ${error.take(600)}\n"
            )
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }

    private fun header(shizukuStatus: String) = "DXCBOOSTER Report Log\n" +
        "Device: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
        "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
        "Shizuku: $shizukuStatus\n" +
        "Generated: ${now("yyyy-MM-dd HH:mm:ss")}\n\n"

    fun reportText(shizukuStatus: String): String {
        val failures = if (failedFile.exists()) failedFile.readText() else ""
        return header(shizukuStatus) + failures.ifBlank { "No failed commands recorded." }
    }

    private fun sendIntent(shizukuStatus: String): Intent {
        val text = reportText(shizukuStatus)
        val report = File(dir, "dxcbooster-report.txt")
        report.writeText(text)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", report)
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT))
            putExtra(Intent.EXTRA_SUBJECT, SUBJECT)
            // Keep the body small; the full log travels as the attachment.
            putExtra(Intent.EXTRA_TEXT, text.take(400) + "\n" + text.takeLast(5000))
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("report", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun tryStart(from: Context, intent: Intent) = runCatching { from.startActivity(intent) }.isSuccess

    /** Opens an e-mail app directly (Gmail first), then falls back to mailto and the share sheet. */
    fun email(from: Context, shizukuStatus: String): Boolean {
        val mailApps = context.packageManager
            .queryIntentActivities(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .sortedByDescending { it == "com.google.android.gm" }
        for (pkg in mailApps) {
            if (tryStart(from, sendIntent(shizukuStatus).setPackage(pkg))) return true
        }
        val body = reportText(shizukuStatus).takeLast(5000)
        val mailto = Uri.parse("mailto:$SUPPORT?subject=${Uri.encode(SUBJECT)}&body=${Uri.encode(body)}")
        if (tryStart(from, Intent(Intent.ACTION_SENDTO, mailto))) return true
        return share(from, shizukuStatus)
    }

    fun share(from: Context, shizukuStatus: String): Boolean =
        tryStart(from, Intent.createChooser(sendIntent(shizukuStatus), "Send report"))

    fun copy(shizukuStatus: String) = runCatching {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("report", reportText(shizukuStatus).takeLast(60_000)))
    }.isSuccess

    /** Android 10+: writes to the public Downloads folder without any storage permission. */
    fun saveToDownloads(shizukuStatus: String): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "dxcbooster-report-${now("yyyyMMdd-HHmmss")}.txt")
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
            resolver.openOutputStream(uri)!!.use { it.write(reportText(shizukuStatus).toByteArray()) }
        }.isSuccess
    }

    private companion object {
        const val SUPPORT = "dxcflixstudio@gmail.com"
        const val SUBJECT = "DXCBOOSTER - Report Log"
    }
}
