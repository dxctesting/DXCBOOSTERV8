package dxcflix.optimizer.com.shell

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import dxcflix.optimizer.com.IShellService
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Runs inside Shizuku's process as uid 2000 (adb shell). */
@Keep
class ShellService() : IShellService.Stub() {

    @Keep
    constructor(context: Context) : this()

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(script: String, timeoutMs: Long): Bundle {
        val out = StringBuffer()
        val err = StringBuffer()
        var code: Int
        try {
            val process = ProcessBuilder("sh", "-c", script).start()
            process.outputStream.close()
            // Drain both pipes in parallel so a chatty command can never deadlock.
            val a = thread { drain(process.inputStream, out) }
            val b = thread { drain(process.errorStream, err) }
            if (process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                code = process.exitValue()
            } else {
                process.destroyForcibly()
                code = 124
                err.append("\nTimed out after ${timeoutMs}ms")
            }
            a.join(1500)
            b.join(1500)
        } catch (t: Throwable) {
            code = 126
            err.append(t.toString())
        }
        return Bundle().apply {
            putInt("code", code)
            putString("out", out.toString().trim())
            putString("err", err.toString().trim())
        }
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
