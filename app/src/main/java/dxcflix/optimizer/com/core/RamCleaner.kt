package dxcflix.optimizer.com.core

import android.content.Context
import android.os.Build
import dxcflix.optimizer.com.shell.ShizukuManager
import kotlinx.coroutines.delay

data class CleanResult(
    val stopped: Int,
    val megabytes: Long,
    val cards: Int,
    val restarted: List<String>,
    val verified: Boolean
) {
    fun text(): String {
        if (!verified) return "Stop commands sent (could not verify)"
        val parts = mutableListOf(if (stopped == 0) "Nothing was running" else "$stopped apps stopped · ~$megabytes MB")
        if (cards > 0) parts += "$cards cards closed"
        if (restarted.isNotEmpty()) parts += "${restarted.size} restarted"
        return parts.joinToString(" · ")
    }
}

/** Closes recent cards, stops background apps and then checks what really stopped. */
class RamCleaner(
    private val context: Context,
    private val shizuku: ShizukuManager,
    private val log: Logger,
    private val packages: Packages
) {

    private val saved get() = context.getSharedPreferences("dxc_ram", Context.MODE_PRIVATE)

    /** package -> resident memory in KB, summed over all of its processes. */
    private suspend fun running(): Map<String, Long>? {
        val r = shizuku.exec("ps -A -o RSS,NAME")
        if (!r.ok) return null
        val result = HashMap<String, Long>()
        r.out.lineSequence().forEach { line ->
            val parts = line.trim().split(Regex("\\s+"), 2)
            val rss = parts.getOrNull(0)?.toLongOrNull()
            if (rss != null && parts.size == 2) {
                val pkg = parts[1].substringBefore(':')
                result[pkg] = (result[pkg] ?: 0L) + rss
            }
        }
        return result
    }

    /** recent task id -> package */
    private suspend fun recentTasks(): Map<Int, String> {
        val r = shizuku.exec("dumpsys activity recents | grep -E 'Recent #|realActivity|cmp=|mActivityComponent'")
        val result = LinkedHashMap<Int, String>()
        var id: Int? = null
        r.out.lineSequence().forEach { line ->
            if (line.contains("Recent #")) {
                id = Regex("\\{[0-9a-f]+ #(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull()
                val affinity = Regex(" A=(?:\\d+:)?([A-Za-z0-9_.]+)").find(line)?.groupValues?.get(1)
                val task = id
                if (task != null && affinity != null) result[task] = affinity
            } else {
                val pkg = Regex("(?:realActivity=\\{?|cmp=|mActivityComponent=)([A-Za-z0-9_.]+)/")
                    .find(line)?.groupValues?.get(1)
                val task = id
                if (task != null && pkg != null) result[task] = pkg
            }
        }
        return result
    }

    private fun bucketName(number: String) = when (number) {
        "10" -> "active"
        "20" -> "working_set"
        "30" -> "frequent"
        "40" -> "rare"
        "45" -> "restricted"
        else -> null
    }

    /** Remembers the current standby bucket and returns the packages that can safely be restricted. */
    private suspend fun rememberBuckets(chunk: List<String>): List<String> {
        if (Build.VERSION.SDK_INT < 28) return emptyList()
        val probe = shizuku.exec(
            "for p in ${chunk.joinToString(" ")}; do echo \"\$p \$(am get-standby-bucket \$p 2>/dev/null)\"; done",
            60_000
        )
        val edit = saved.edit()
        val safe = mutableListOf<String>()
        probe.out.lineSequence().forEach { line ->
            val parts = line.trim().split(" ")
            if (parts.size == 2 && parts[0] in chunk) {
                // Unknown and exempted buckets are never changed: there would be no way back.
                val name = bucketName(parts[1])
                if (name != null) {
                    safe += parts[0]
                    if (!saved.contains(parts[0])) edit.putString(parts[0], name)
                }
            }
        }
        edit.commit()
        return safe
    }

    suspend fun clean(isProtected: (String) -> Boolean, deep: Boolean, includeSystem: Boolean): CleanResult? {
        val listed = shizuku.exec("pm list packages -3")
        if (!listed.ok) {
            log.failure(Tag.RAM, "pm list packages -3", listed.code, listed.message)
            return null
        }
        val user = listed.out.lineSequence().map { it.removePrefix("package:").trim() }.toList()
        val all = if (includeSystem) user + packages.systemLaunchable() else user
        val valid = all.distinct().filter { Packages.valid(it) }
        val (skipped, targets) = valid.partition { isProtected(it) }
        if (skipped.isNotEmpty()) {
            log.log(Tag.RAM, Status.OK, "Protected: " + skipped.joinToString { packages.label(it) })
        }

        val before = running()
        var cards = 0
        if (deep) {
            val remove = recentTasks().filterValues { it in targets }.keys
            for (id in remove) {
                val r = shizuku.exec("am stack remove $id")
                if (r.ok) cards++ else log.failure(Tag.RAM, "am stack remove $id", r.code, r.message)
            }
        }

        for (chunk in targets.chunked(20)) {
            val restrict = rememberBuckets(chunk).toSet()
            val bucket = if (Build.VERSION.SDK_INT >= 30) "restricted" else "rare"
            val stop = if (deep) "am force-stop" else "am kill"
            val script = chunk.joinToString("\n") { p ->
                val limit = if (p in restrict) "\nam set-standby-bucket $p $bucket >/dev/null 2>&1 || echo \"NOBUCKET $p\"" else ""
                "if e=\$($stop $p 2>&1); then echo \"OK $p\"; else echo \"ERR $p \$e\" | head -n 1; fi$limit"
            }
            val r = shizuku.exec(script, 90_000)
            if (!r.ok) log.failure(Tag.RAM, "$stop (${chunk.size} apps)", r.code, r.message)
            r.out.lineSequence().forEach { line ->
                when {
                    line.startsWith("ERR ") -> log.failure(Tag.RAM, "$stop ${line.split(" ")[1]}", 1, line)
                    line.startsWith("NOBUCKET ") -> log.log(Tag.RAM, Status.WARN, "Standby limit not accepted: ${line.substringAfter(' ')}")
                }
            }
        }

        // Give apps a moment to restart themselves, then look again.
        delay(2500)
        val after = running()
        val result = if (before == null || after == null) {
            CleanResult(0, 0, cards, emptyList(), verified = false)
        } else {
            val was = targets.filter { it in before }
            val back = was.filter { it in after }
            val gone = was - back.toSet()
            gone.forEach { log.log(Tag.RAM, Status.OK, "Stopped: ${packages.label(it)}") }
            back.forEach { log.log(Tag.RAM, Status.WARN, "Restarted by itself: ${packages.label(it)}") }
            CleanResult(gone.size, gone.sumOf { before[it] ?: 0L } / 1024, cards, back, verified = true)
        }
        log.log(Tag.RAM, Status.OK, result.text())
        return result
    }
}
