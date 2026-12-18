package dxcflix.optimizer.com.shell

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import dxcflix.optimizer.com.IShellService
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Runs inside Shizuku's process as uid 2000 (adb shell) or uid 0 if user explicitly started Shizuku with root. */
@Keep
class ShellService() : IShellService.Stub() {

    @Keep
    constructor(context: Context) : this()

    private val active = ConcurrentHashMap<String, Process>()
    private val cancelled = ConcurrentHashMap.newKeySet<String>()

    override fun destroy() {
        active.values.forEach { runCatching { it.destroyForcibly() } }
        active.clear()
        exitProcess(0)
    }

    override fun exec(script: String, timeoutMs: Long): Bundle =
        execWithId(UUID.randomUUID().toString(), script, timeoutMs)

    override fun execWithId(opId: String, script: String, timeoutMs: Long): Bundle {
        val out = StringBuffer()
        val err = StringBuffer()
        var code: Int
        var wasCancelled = false
        cancelled.remove(opId)
        try {
            val process = ProcessBuilder("sh", "-c", script).start()
            active[opId] = process
            process.outputStream.close()
            // Drain both pipes in parallel so a chatty command can never deadlock.
            val a = thread { drain(process.inputStream, out) }
            val b = thread { drain(process.errorStream, err) }
            if (process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                code = process.exitValue()
                wasCancelled = cancelled.remove(opId)
                if (wasCancelled && code == 0) code = 130
            } else {
                process.destroyForcibly()
                wasCancelled = cancelled.remove(opId)
                code = if (wasCancelled) 130 else 124
                if (!wasCancelled) err.append("\nTimed out after ${timeoutMs}ms")
            }
            a.join(1500)
            b.join(1500)
        } catch (t: Throwable) {
            wasCancelled = cancelled.remove(opId)
            code = if (wasCancelled) 130 else 126
            if (!wasCancelled) err.append(t.toString())
        } finally {
            active.remove(opId)
            cancelled.remove(opId)
        }
        return Bundle().apply {
            putInt("code", code)
            putString("out", out.toString().trim())
            putString("err", err.toString().trim())
            putBoolean("cancelled", wasCancelled)
        }
    }

    override fun cancel(opId: String): Boolean {
        val proc = active[opId] ?: return false
        cancelled.add(opId)
        return runCatching {
            proc.destroy()
            if (proc.isAlive) proc.destroyForcibly()
            true
        }.getOrDefault(false)
    }

    private fun drain(stream: InputStream, into: StringBuffer) {
        runCatching {
            stream.bufferedReader().use { reader ->
                val buffer = CharArray(4096)
                while (true) {
                    val n = reader.read(buffer)
                    if (n < 0) break
                    // Stay well below the Binder transaction limit.
                    if (into.length < 80_000) into.append(buffer, 0, n)
                }
            }
        }
    }
}
