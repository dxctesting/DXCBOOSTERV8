package dxcflix.optimizer.com.core

import dxcflix.optimizer.com.shell.ShellResult
import dxcflix.optimizer.com.shell.ShizukuManager
import org.json.JSONObject

sealed interface Tweak {
    /** A value in `settings` (system/secure/global) or `device_config` ("cfg:<namespace>"). */
    data class Value(val ns: String, val key: String, val value: String) : Tweak

    /** A command with an explicit undo command. */
    data class Action(val id: String, val apply: String, val revert: String) : Tweak
}

fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"

/**
 * Transactional tweak engine.
 *
 * The first time a value is touched its original is journalled. Several owners may claim the
 * same value; the original comes back only when the last claim is released, so turning one
 * feature off never breaks another and never "restores" an already boosted value.
 */
class Engine(
    private val shizuku: ShizukuManager,
    private val store: Store,
    private val log: Logger,
    /** True when an action can no longer be undone because its app was uninstalled. */
    private val obsolete: (String) -> Boolean
) {

    private fun read() = JSONObject(store.journal()).apply {
        if (!has("values")) put("values", JSONObject())
        if (!has("actions")) put("actions", JSONObject())
    }

    private fun save(j: JSONObject) = store.saveJournal(j.toString())

    suspend fun execute(tag: Tag, script: String, timeoutMs: Long = 30_000, label: String = script): ShellResult {
        if (store.isUnsupported(script)) {
            log.skip(tag, script)
            return ShellResult(UNSUPPORTED_CODE, "", "not supported")
        }
        val r = shizuku.exec(script, timeoutMs)
        // Many Android "cmd" tools print errors but still exit 0.
        val text = r.out + "\n" + r.err
        val soft = r.ok && listOf("Exception", "Unknown command", "Permission denial").any { text.contains(it) }
        if (r.ok && !soft) {
            log.log(tag, Status.OK, label.take(160) + if (r.out.isBlank()) "" else "\n" + r.out.take(200))
            return r
        }
        val code = if (soft) 1 else r.code
        if (UNSUPPORTED.containsMatchIn(text)) {
            store.addUnsupported(script)
            log.unsupported(tag, script, code, r.message)
            return r.copy(code = UNSUPPORTED_CODE)
        }
        log.failure(tag, script, code, r.message)
        if (text.contains("WRITE_SECURE_SETTINGS") || text.contains("WRITE_SETTINGS")) {
            log.log(tag, Status.WARN, "Xiaomi/Oppo: enable 'USB debugging (Security settings)' in Developer options")
        }
        return r.copy(code = code)
    }

    private fun getCmd(ns: String, key: String) =
        if (ns.startsWith("cfg:")) "device_config get ${ns.drop(4)} ${quote(key)}"
        else "settings get $ns ${quote(key)}"

    private fun setCmd(ns: String, key: String, value: String?): String {
        if (ns.startsWith("cfg:")) {
            val space = ns.drop(4)
            return if (value == null) "device_config delete $space ${quote(key)}"
            else "device_config put $space ${quote(key)} ${quote(value)}"
        }
        return if (value == null) "settings delete $ns ${quote(key)}"
        else "settings put $ns ${quote(key)} ${quote(value)}"
    }

    private fun effective(claims: JSONObject): String? =
        PRIORITY.lastOrNull { claims.has(it) }?.let { claims.getString(it) }

    suspend fun apply(owner: String, tag: Tag, tweaks: List<Tweak>) {
        for (t in tweaks) {
            when (t) {
                is Tweak.Value -> applyValue(owner, tag, t)
                is Tweak.Action -> applyAction(owner, tag, t)
            }
        }
    }

    private suspend fun applyValue(owner: String, tag: Tag, t: Tweak.Value) {
        val j = read()
        val values = j.getJSONObject("values")
        val id = "${t.ns}|${t.key}"
        val entry = values.optJSONObject(id) ?: run {
            val current = shizuku.exec(getCmd(t.ns, t.key))
            if (!current.ok) {
                log.failure(tag, getCmd(t.ns, t.key), current.code, current.message)
                return
            }
            JSONObject().put("claims", JSONObject()).also {
                if (current.out != "null") it.put("original", current.out)
            }
        }
        entry.getJSONObject("claims").put(owner, t.value)
        values.put(id, entry)
        save(j)

        val wanted = effective(entry.getJSONObject("claims")) ?: return
        val set = execute(tag, setCmd(t.ns, t.key, wanted), label = "${t.key} = $wanted")
        if (set.ok) {
            val now = shizuku.exec(getCmd(t.ns, t.key)).out
            if (now != wanted) log.log(tag, Status.WARN, "${t.key}: ROM kept '$now' (not supported on this device)")
        } else {
            // The change never happened, so do not keep a claim that Reset can never undo.
            val back = read()
            val vs = back.getJSONObject("values")
            val e = vs.optJSONObject(id)
            if (e != null) {
                val c = e.getJSONObject("claims")
                c.remove(owner)
                if (c.length() == 0) vs.remove(id)
                save(back)
            }
        }
    }

    private suspend fun applyAction(owner: String, tag: Tag, t: Tweak.Action) {
        var j = read()
        var mine = j.getJSONObject("actions").optJSONObject(owner) ?: JSONObject()
        mine.put(t.id, t.revert)
        j.getJSONObject("actions").put(owner, mine)
        save(j)
        if (!execute(tag, t.apply).ok) {
            j = read()
            mine = j.getJSONObject("actions").optJSONObject(owner) ?: return
            mine.remove(t.id)
            save(j)
        }
    }

    /** Applies only what is not already in place, so repeating it is fast. */
    suspend fun ensure(owner: String, tag: Tag, tweaks: List<Tweak>) {
        for (t in tweaks) {
            val j = read()
            when (t) {
                is Tweak.Value -> {
                    val entry = j.getJSONObject("values").optJSONObject("${t.ns}|${t.key}")
                    val claims = entry?.getJSONObject("claims")
                    if (claims != null && claims.optString(owner) == t.value &&
                        shizuku.exec(getCmd(t.ns, t.key)).out == effective(claims)
                    ) continue
                    applyValue(owner, tag, t)
                }

                is Tweak.Action -> {
                    val done = j.getJSONObject("actions").optJSONObject(owner)?.has(t.id) == true
                    if (done && t.id !in VOLATILE) continue
                    applyAction(owner, tag, t)
                }
            }
        }
    }

    /** Undoes one action for one owner, e.g. when an app becomes protected. */
    suspend fun drop(owner: String, tag: Tag, id: String) {
        val mine = read().getJSONObject("actions").optJSONObject(owner) ?: return
        if (!mine.has(id)) return
        val all = read().getJSONObject("actions")
        val shared = all.keys().asSequence().any { it != owner && all.getJSONObject(it).has(id) }
        if (shared || execute(tag, mine.getString(id)).ok) {
            val j = read()
            j.getJSONObject("actions").optJSONObject(owner)?.remove(id)
            save(j)
        }
    }

    /** @return true when everything this owner changed has been restored. */
    suspend fun release(owner: String, tag: Tag): Boolean {
        var clean = true
        val actions = read().getJSONObject("actions").optJSONObject(owner)
        if (actions != null) {
            for (id in actions.keys().asSequence().toList().reversed()) {
                // Two owners may hold the same action; only the last one undoes it.
                val all = read().getJSONObject("actions")
                val shared = all.keys().asSequence().any { it != owner && all.getJSONObject(it).has(id) }
                if (shared || obsolete(id) || execute(tag, actions.getString(id)).ok) {
                    val j = read()
                    j.getJSONObject("actions").optJSONObject(owner)?.remove(id)
                    save(j)
                } else clean = false
            }
        }
        val ids = read().getJSONObject("values").keys().asSequence().toList()
        for (id in ids) {
            val j = read()
            val values = j.getJSONObject("values")
            val entry = values.getJSONObject(id)
            val claims = entry.getJSONObject("claims")
            // An entry without claims is a restore that failed earlier: retry it.
            if (!claims.has(owner) && claims.length() > 0) continue
            claims.remove(owner)
            save(j)
            val (ns, key) = id.split("|", limit = 2)
            // Old versions journalled game_overlay writes that were never allowed. Nothing to undo.
            if (ns == "cfg:game_overlay") {
                if (claims.length() == 0) {
                    val again = read()
                    again.getJSONObject("values").remove(id)
                    save(again)
                }
                continue
            }
            val original = if (entry.has("original")) entry.getString("original") else null
            val target = effective(claims) ?: original
            val r = execute(tag, setCmd(ns, key, target), label = "restore $key = ${target ?: "(default)"}")
            if (!r.ok && r.code == UNSUPPORTED_CODE) {
                // The ROM refuses this key, so it was never changed. Forget it instead of retrying forever.
                if (claims.length() == 0) {
                    val again = read()
                    again.getJSONObject("values").remove(id)
                    save(again)
                }
            } else if (!r.ok) clean = false
            else if (claims.length() == 0) {
                val again = read()
                again.getJSONObject("values").remove(id)
                save(again)
            }
        }
        return clean
    }

    /** True when some owner already holds this action, so a new owner must claim it too. */
    fun holds(id: String): Boolean {
        val actions = read().getJSONObject("actions")
        return actions.keys().asSequence().any { actions.getJSONObject(it).has(id) }
    }

    fun owners(): Set<String> {
        val j = read()
        val result = mutableSetOf<String>()
        val values = j.getJSONObject("values")
        values.keys().forEach { id ->
            values.getJSONObject(id).getJSONObject("claims").keys().forEach { result += it }
        }
        val actions = j.getJSONObject("actions")
        actions.keys().forEach { if (actions.getJSONObject(it).length() > 0) result += it }
        return result
    }

    companion object {
        private const val UNSUPPORTED_CODE = 78
        private val UNSUPPORTED = Regex(
            "not supported|does not have access|Unknown command|such command doesn't exist|" +
                "Can't find service|Permission denial|must add flag to the allowlist|" +
                "SecurityException|is not of game type"
        )

        /** Actions that do not survive a reboot are always re-sent. */
        private val VOLATILE = setOf("lowlat", "hiperf", "fixedperf", "thermal")

        /** Later entries win when two features want different values. */
        val PRIORITY = listOf("auto:PRO", "auto:NET", "auto:PERF", "auto:TOUCH", "PRO", "NET", "PERF", "TOUCH", "THERMAL")
    }
}
