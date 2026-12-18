package dxcflix.optimizer.com.core

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import dxcflix.optimizer.com.shell.ShizukuManager
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

enum class NoticeKind { OK, WARN, ERR }

/** Short status shown under the control that was used. */
data class Notice(val id: Long, val text: String, val kind: NoticeKind)

data class Launch(val pkg: String, val label: String, val step: String, val progress: Float, val logFrom: Long)

/** Single entry point for every feature. All operations are serialised. */
class Booster(
    private val context: Context,
    val shizuku: ShizukuManager,
    val store: Store,
    val log: Logger,
    val packages: Packages
) {

    private val engine = Engine(shizuku, store, log) { id ->
        val kind = id.substringBefore(':')
        (kind == "mode" || kind == "idle") && !packages.installed(id.substringAfter(':'))
    }
    private val lock = Mutex()
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy
    private val config get() = store.config.value

    private val _notices = MutableStateFlow<Map<String, Notice>>(emptyMap())
    val notices: StateFlow<Map<String, Notice>> = _notices
    private val noticeIds = AtomicLong()

    fun notify(key: String, text: String, kind: NoticeKind = NoticeKind.OK) {
        _notices.update { it + (key to Notice(noticeIds.incrementAndGet(), text, kind)) }
    }

    fun dismiss(key: String, id: Long) {
        _notices.update { if (it[key]?.id == id) it - key else it }
    }

    private fun summary(key: String, done: String, failuresBefore: Int, skippedBefore: Int = log.skipped) {
        val failed = log.failures - failuresBefore
        val skipped = log.skipped - skippedBefore
        val note = if (skipped > 0) " ($skipped not supported here)" else ""
        if (failed == 0) notify(key, "✓ $done · Success$note")
        else notify(key, "! $done · $failed failed (see Logs)", NoticeKind.WARN)
    }

    private fun offline(key: String) = notify(key, "✕ Shizuku not connected", NoticeKind.ERR)
    private fun onOff(name: String, on: Boolean) = "$name ${if (on) "ON" else "OFF"}"

    private suspend fun task(name: String, block: suspend () -> Unit) {
        lock.withLock {
            _busy.value = name
            try {
                block()
            } finally {
                _busy.value = null
            }
        }
    }

    private fun ready(tag: Tag): Boolean {
        shizuku.refresh()
        val s = shizuku.state.value
        if (s != ShizukuState.CONNECTED) log.log(tag, Status.WARN, "Shizuku: ${s.label}. Nothing was changed.")
        return s == ShizukuState.CONNECTED
    }

    // ---------------- Feature definitions ----------------

    fun supportedRefreshRates(): List<Float> = runCatching {
        context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
            .supportedModes
            .map { (it.refreshRate * 10f).toInt() / 10f }
            .distinct()
            .sorted()
    }.getOrDefault(listOf(60f)).ifEmpty { listOf(60f) }

    private fun maxRefresh(): Float = supportedRefreshRates().maxOrNull() ?: 60f

    private fun selectedRefresh(): Float {
        val supported = supportedRefreshRates()
        val chosen = config.targetRefreshHz
        return if (chosen > 0f && supported.any { kotlin.math.abs(it - chosen) < 1f }) chosen else maxRefresh()
    }

    private fun refreshTweaks(lockMinimum: Boolean): List<Tweak> {
        val hz = String.format(Locale.US, "%.1f", selectedRefresh())
        return buildList {
            add(Tweak.Value("system", "peak_refresh_rate", hz))
            if (lockMinimum) add(Tweak.Value("system", "min_refresh_rate", hz))
        }
    }

    fun protectedCount(): Int = keepList().size

    fun performanceStatusSummary(): String {
        val activeProfiles = config.gameProfiles.values.count { it.enabled }
        val hz = selectedRefresh().toInt()
        val state = if (config.perf) "${config.performanceMode.name} ACTIVE" else "${config.performanceMode.name} STANDBY"
        return "$state · ${hz}Hz target · $activeProfiles custom game profile(s)"
    }

    private fun animations(scale: String) = listOf(
        "window_animation_scale", "transition_animation_scale", "animator_duration_scale"
    ).map { Tweak.Value("global", it, scale) }

    private fun touchTweaks(tier: Tier): List<Tweak> = buildList {
        val (scale, press, multi) = when (tier) {
            Tier.STANDARD -> Triple("0.75", "350", "300")
            Tier.HIGH -> Triple("0.5", "300", "250")
            Tier.ULTRA -> Triple("0.35", "250", "200")
        }
        addAll(animations(scale))
        add(Tweak.Value("secure", "long_press_timeout", press))
        add(Tweak.Value("secure", "multi_press_timeout", multi))
        // Affects mouse and trackpad pointers, not the touch panel.
        add(
            Tweak.Value(
                "system",
                "pointer_speed",
                when (tier) {
                    Tier.STANDARD -> "2"
                    Tier.HIGH -> "4"
                    Tier.ULTRA -> "7"
                }
            )
        )
        if (tier != Tier.STANDARD) addAll(refreshTweaks(lockMinimum = tier == Tier.ULTRA))
    }

    private fun games(): List<String> = (config.games + config.customApp + config.gameProfiles.keys)
        .filter { Packages.valid(it) && packages.installed(it) }
        .distinct()

    private suspend fun perfTweaks(mode: PerformanceMode = config.performanceMode): List<Tweak> = buildList {
        val games = games()
        add(Tweak.Value("global", "low_power", "0"))
        when (mode) {
            PerformanceMode.BALANCED -> {
                addAll(animations("1.0"))
                addAll(refreshTweaks(lockMinimum = false))
            }

            PerformanceMode.HIGH -> {
                addAll(animations("0.5"))
                addAll(refreshTweaks(lockMinimum = false))
                if (Build.VERSION.SDK_INT >= 30) {
                    add(
                        Tweak.Action(
                            "fixedperf",
                            "cmd power set-fixed-performance-mode-enabled true",
                            "cmd power set-fixed-performance-mode-enabled false"
                        )
                    )
                }
            }

            PerformanceMode.PERFORMANCE -> {
                addAll(animations("0.5"))
                addAll(refreshTweaks(lockMinimum = true))
                if (Build.VERSION.SDK_INT >= 30) {
                    add(
                        Tweak.Action(
                            "fixedperf",
                            "cmd power set-fixed-performance-mode-enabled true",
                            "cmd power set-fixed-performance-mode-enabled false"
                        )
                    )
                }
            }
        }
        if (games.isNotEmpty()) {
            add(Tweak.Value("global", "updatable_driver_production_opt_in_apps", games.joinToString(",")))
        }
        val whitelisted = shizuku.exec("cmd deviceidle whitelist").out
        for (pkg in games) {
            val profile = config.gameProfiles[pkg]?.takeIf { it.enabled }
            val effectiveMode = profile?.mode ?: mode
            val effectiveScale = profile?.renderScale ?: config.renderScale
            val effectiveFps = profile?.fpsCap ?: config.fpsCap

            if (Build.VERSION.SDK_INT >= 33 && packages.isGame(pkg)) {
                // device_config game_overlay is blocked for shell uid on modern Android,
                // so use the supported Android Game Manager command instead.
                val gameModeInt = if (effectiveMode == PerformanceMode.BALANCED) 1 else 2
                var args = "--mode $gameModeInt"
                if (effectiveScale < 100) {
                    args += " --downscale " + String.format(Locale.US, "%.2f", effectiveScale / 100f)
                }
                if (effectiveFps > 0) args += " --fps $effectiveFps"
                add(Tweak.Action("mode:$pkg", "cmd game set $args $pkg", "cmd game reset $pkg"))
            }
            if (engine.holds("idle:$pkg") || !whitelisted.contains(",$pkg,")) {
                add(Tweak.Action("idle:$pkg", "cmd deviceidle whitelist +$pkg", "cmd deviceidle whitelist -$pkg"))
            }
            engine.execute(Tag.PERF, "am set-standby-bucket $pkg active")
        }
        if (games.isEmpty()) log.log(Tag.PERF, Status.WARN, "No target game installed. Add one with Add App.")
    }

    private suspend fun netTweaks(): List<Tweak> = buildList {
        add(Tweak.Value("global", "wifi_scan_always_enabled", "0"))
        add(Tweak.Value("global", "ble_scan_always_enabled", "0"))
        add(Tweak.Value("global", "wifi_scan_throttle_enabled", "1"))
        add(Tweak.Value("global", "mobile_data_always_on", "0"))
        config.dns.host?.let {
            add(Tweak.Value("global", "private_dns_specifier", it))
            add(Tweak.Value("global", "private_dns_mode", "hostname"))
        }
        addAll(backgroundDataLimits())
    }

    /** Everything that must never be stopped, restricted or cut off from the network. */
    private fun keepList(): Set<String> =
        packages.protectedPackages() + config.whitelist + config.games + config.added + config.customApp

    private fun protectedApp(pkg: String, keep: Set<String>) = pkg in keep || Packages.isCore(pkg)

    /**
     * Blocks background mobile data per app, only for unprotected third-party apps.
     * Protected apps are never listed. (Android applies this on metered networks.)
     */
    private suspend fun backgroundDataLimits(): List<Tweak> {
        val listed = shizuku.exec("pm list packages -3")
        if (!listed.ok) {
            log.failure(Tag.NET, "pm list packages -3", listed.code, listed.message)
            return emptyList()
        }
        val keep = keepList()
        // Apps can share a UID, so a UID with any protected member is left alone.
        val keepUids = keep.mapNotNull { packages.uid(it) }.toSet()
        val already = shizuku.exec("cmd netpolicy list restrict-background-blacklist").out
            .split(Regex("\\D+")).toSet()
        return listed.out.lineSequence()
            .map { it.removePrefix("package:").trim() }
            .filter { Packages.valid(it) && !protectedApp(it, keep) }
            .mapNotNull { packages.uid(it) }
            .distinct()
            .filter { it !in keepUids && (engine.holds("bg:$it") || it.toString() !in already) }
            .map {
                Tweak.Action(
                    "bg:$it",
                    "cmd netpolicy add restrict-background-blacklist $it",
                    "cmd netpolicy remove restrict-background-blacklist $it"
                )
            }
            .toList()
    }

    private suspend fun proTweaks(): List<Tweak> = buildList {
        add(Tweak.Value("global", "heads_up_notifications_enabled", "0"))
        add(Tweak.Value("system", "screen_off_timeout", "600000"))
        add(Tweak.Value("system", "screen_brightness_mode", "0"))
        add(Tweak.Value("global", "stay_on_while_plugged_in", "7"))
        // Leave Do Not Disturb alone if the user already has it on.
        if (engine.holds("dnd") || shizuku.exec("settings get global zen_mode").out == "0") {
            add(Tweak.Action("dnd", "cmd notification set_dnd priority", "cmd notification set_dnd off"))
        }
    }

    // ---------------- Toggles ----------------

    suspend fun setTouch(on: Boolean, tier: Tier = config.tier) = task("Touch Speed") {
        if (!ready(Tag.TOUCH)) return@task offline("touch")
        val before = log.failures
        val skippedBefore = log.skipped
        val clean = engine.release("TOUCH", Tag.TOUCH)
        if (on) engine.apply("TOUCH", Tag.TOUCH, touchTweaks(tier))
        store.update { it.copy(touch = on || !clean, tier = tier) }
        summary("touch", onOff("Touch Speed ${tier.name}", on), before, skippedBefore)
    }

    suspend fun setTier(tier: Tier) = task("Touch Speed ${tier.name}") {
        val wasEnabled = config.touch
        if (wasEnabled && !ready(Tag.TOUCH)) return@task offline("touch")
        store.update { it.copy(tier = tier) }
        if (wasEnabled) {
            val before = log.failures
            val skippedBefore = log.skipped
            engine.release("TOUCH", Tag.TOUCH)
            engine.apply("TOUCH", Tag.TOUCH, touchTweaks(tier))
            store.update { it.copy(touch = true, tier = tier) }
            summary("touch", "Touch Speed ${tier.name} applied", before, skippedBefore)
        } else {
            notify("touch", "Touch preset ${tier.name} selected")
        }
    }

    suspend fun setPerf(on: Boolean) = task("Performance & FPS") {
        if (!ready(Tag.PERF)) return@task offline("perf")
        val before = log.failures
        val skippedBefore = log.skipped
        val clean = engine.release("PERF", Tag.PERF)
        if (on) engine.apply("PERF", Tag.PERF, perfTweaks(config.performanceMode))
        store.update { it.copy(perf = on || !clean) }
        summary("perf", "${config.performanceMode.name} ${if (on) "ON" else "OFF"}", before, skippedBefore)
    }

    suspend fun setPerformanceMode(mode: PerformanceMode) = task("${mode.name} preset") {
        val wasEnabled = config.perf
        if (wasEnabled && !ready(Tag.PERF)) return@task offline("perf")
        store.update { it.copy(performanceMode = mode) }
        if (wasEnabled) {
            val before = log.failures
            val skippedBefore = log.skipped
            engine.release("PERF", Tag.PERF)
            engine.apply("PERF", Tag.PERF, perfTweaks(mode))
            store.update { it.copy(perf = true) }
            summary("perf", "${mode.name} preset applied", before, skippedBefore)
        } else {
            notify("perf", "${mode.name} preset selected")
        }
    }

    suspend fun setNet(on: Boolean) = task("Network Stabilizer") {
        if (!ready(Tag.NET)) return@task offline("net")
        val before = log.failures
        val skippedBefore = log.skipped
        val clean = engine.release("NET", Tag.NET)
        if (on) engine.apply("NET", Tag.NET, netTweaks())
        store.update { it.copy(net = on || !clean) }
        summary("net", onOff("Network Stabilizer", on), before, skippedBefore)
    }

    suspend fun setPro(on: Boolean) = task("Pro Gaming Tweaks") {
        if (!ready(Tag.PRO)) return@task offline("pro")
        val before = log.failures
        val skippedBefore = log.skipped
        val clean = engine.release("PRO", Tag.PRO)
        if (on) {
            engine.apply("PRO", Tag.PRO, proTweaks())
            engine.execute(Tag.PRO, "pm trim-caches 999G", 120_000)
        }
        store.update { it.copy(pro = on || !clean) }
        summary("pro", onOff("Pro Tweaks", on), before, skippedBefore)
    }

    suspend fun setThermal(on: Boolean) = task("Thermal override") {
        if (Build.VERSION.SDK_INT < 29) return@task notify("thermal", "✕ Needs Android 10+", NoticeKind.ERR)
        if (!ready(Tag.PERF)) return@task offline("thermal")
        val before = log.failures
        val skippedBefore = log.skipped
        val clean = engine.release("THERMAL", Tag.PERF)
        if (on) {
            engine.apply(
                "THERMAL",
                Tag.PERF,
                listOf(Tweak.Action("thermal", "cmd thermalservice override-status 0", "cmd thermalservice reset"))
            )
        }
        store.update { it.copy(thermal = (on && "THERMAL" in engine.owners()) || !clean) }
        summary("thermal", onOff("Thermal override", on), before, skippedBefore)
    }

    // ---------------- RAM ----------------

    private fun ramJournal() = context.getSharedPreferences("dxc_ram", Context.MODE_PRIVATE)
    private val cleaner = RamCleaner(context, shizuku, log, packages)

    private suspend fun cleanRam(extraKeep: String? = null): String? {
        val keep = keepList() + setOfNotNull(extraKeep)
        return cleaner.clean({ protectedApp(it, keep) }, config.deepClean, config.includeSystem)?.text()
    }

    private suspend fun restoreRam(): Boolean {
        val saved = ramJournal()
        val entries = saved.all.filterKeys { Packages.valid(it) }.toList()
        var clean = true
        for (chunk in entries.chunked(20)) {
            val script = chunk.joinToString("\n") { (pkg, bucket) ->
                // Uninstalled apps are skipped, not reported.
                "if pm path $pkg >/dev/null 2>&1; then am set-standby-bucket $pkg $bucket || echo FAIL $pkg; fi"
            }
            val r = engine.execute(Tag.RAM, script, 90_000, "restore standby buckets (${chunk.size} apps)")
            if (r.ok && !r.out.contains("FAIL")) {
                saved.edit().apply { chunk.forEach { remove(it.first) } }.commit()
            } else clean = false
        }
        return clean
    }

    /** Lifts limits already placed on an app that is now protected. Caller holds the lock. */
    private suspend fun unlimit(pkg: String) {
        if (!Packages.valid(pkg) || !protectedApp(pkg, keepList())) return
        val bucket = ramJournal().getString(pkg, null)
        if (bucket != null && engine.execute(Tag.RAM, "am set-standby-bucket $pkg $bucket").ok) {
            ramJournal().edit().remove(pkg).commit()
        }
        val uid = packages.uid(pkg) ?: return
        for (owner in listOf("NET", "auto:NET")) engine.drop(owner, Tag.NET, "bg:$uid")
    }

    suspend fun protectionChanged(pkg: String) {
        task("Updating protection") {
            if (!ready(Tag.RAM)) return@task
            if (protectedApp(pkg, keepList())) unlimit(pkg)
            else if (config.net) engine.ensure("NET", Tag.NET, netTweaks())
        }
    }

    /** Removes the app picked with Add App: it is no longer a target or protected. */
    suspend fun removeCustomApp(pkg: String) {
        store.update {
            it.copy(
                customApp = if (it.customApp == pkg) "" else it.customApp,
                added = it.added - pkg
            )
        }
        task("Removing app") {
            if (!ready(Tag.PERF)) return@task
            if (pkg !in config.games) {
                for (owner in listOf("PERF", "auto:PERF")) {
                    engine.drop(owner, Tag.PERF, "mode:$pkg")
                    engine.drop(owner, Tag.PERF, "idle:$pkg")
                }
            }
            if (config.net) engine.ensure("NET", Tag.NET, netTweaks())
            notify("launch", "App removed")
        }
    }

    suspend fun boostAll() {
        setTouch(true)
        setRam(true)
        setPerf(true)
        setNet(true)
        setPro(true)
    }

    suspend fun setRam(on: Boolean) = task("RAM Optimizer") {
        if (!ready(Tag.RAM)) return@task offline("ram")
        val before = log.failures
        val clean = if (on) {
            cleanRam()
            true
        } else restoreRam()
        store.update { it.copy(ram = on || !clean) }
        summary("ram", onOff("RAM Optimizer", on), before)
    }

    suspend fun cleanNow() = task("Cleaning RAM") {
        if (!ready(Tag.RAM)) return@task offline("clean")
        val before = log.failures
        val result = cleanRam()
        store.update { it.copy(ram = true) }
        if (result == null) summary("clean", "Clean", before)
        else notify("clean", "✓ $result", if (log.failures == before) NoticeKind.OK else NoticeKind.WARN)
    }

    // ---------------- Tools ----------------

    /** Full ahead-of-time compile: less JIT stutter in the chosen games. */
    suspend fun compileGames() = task("Compiling games (may take minutes)") {
        if (!ready(Tag.PERF)) return@task offline("compile")
        val before = log.failures
        for (pkg in games()) engine.execute(Tag.PERF, "cmd package compile -m speed -f $pkg", 600_000)
        summary("compile", "Compile", before)
    }

    suspend fun resetCompile() = task("Resetting compile") {
        if (!ready(Tag.PERF)) return@task offline("compile")
        val before = log.failures
        for (pkg in games()) engine.execute(Tag.PERF, "cmd package compile --reset $pkg", 600_000)
        summary("compile", "Compile undone", before)
    }

    suspend fun pingTest(): String {
        var result = "Shizuku not connected"
        task("Ping test") {
            if (!ready(Tag.NET)) return@task
            val r = engine.execute(Tag.NET, "ping -c 15 -i 0.3 -W 2 1.1.1.1", 30_000)
            val loss = Regex("([\\d.]+)% packet loss").find(r.out)?.groupValues?.get(1)
            val rtt = Regex("= ([\\d.]+)/([\\d.]+)/([\\d.]+)/([\\d.]+)").find(r.out)?.groupValues
            result = if (rtt != null) "Avg ${rtt[2]} ms · Jitter ${rtt[4]} ms · Loss $loss%" else "Ping failed"
        }
        return result
    }

    /** Re-run enabled features, e.g. after a reboot. */
    suspend fun reapply() {
        store.forgetUnsupported()
        val c = config
        if (c.touch) setTouch(true, c.tier)
        if (c.perf) setPerf(true)
        if (c.net) setNet(true)
        if (c.pro) setPro(true)
        if (c.thermal) setThermal(true)
    }

    suspend fun resetAll() = task("Reset to Default") {
        if (!ready(Tag.RESET)) return@task offline("reset")
        var clean = true
        for (owner in (engine.owners() + Engine.PRIORITY)) {
            if (!engine.release(owner, Tag.RESET)) clean = false
        }
        if (!restoreRam()) clean = false
        store.update {
            it.copy(
                touch = false, tier = Tier.STANDARD, ram = !clean && it.ram, perf = false, net = false,
                pro = false, thermal = false, autoSession = false, dns = Dns.SYSTEM, renderScale = 100, fpsCap = 0
            )
        }
        log.log(
            Tag.RESET,
            if (clean) Status.OK else Status.WARN,
            if (clean) "Everything restored" else "Some items failed. Press Reset again; see Report Log."
        )
        if (clean) notify("reset", "✓ Reset to Default · Success")
        else notify("reset", "! Reset incomplete · press again", NoticeKind.WARN)
    }

    // ---------------- Game session ----------------

    suspend fun foregroundPackage(): String? {
        val r = shizuku.exec("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 1", 8_000)
        return Regex("([A-Za-z0-9_.]+)/").find(r.out)?.groupValues?.get(1)
    }

    suspend fun startSession(pkg: String) = task("Game session") {
        if (!ready(Tag.GUARD)) return@task
        val profile = config.gameProfiles[pkg]?.takeIf { it.enabled }
        val mode = profile?.mode ?: config.performanceMode
        log.log(Tag.GUARD, Status.OK, "Game detected: $pkg (profile: ${mode.name})")
        engine.apply("auto:TOUCH", Tag.GUARD, touchTweaks(config.tier))
        engine.apply("auto:PERF", Tag.GUARD, perfTweaks(mode))
        engine.apply("auto:NET", Tag.GUARD, netTweaks())
        engine.apply("auto:PRO", Tag.GUARD, proTweaks())
    }

    suspend fun endSession() = task("Restoring") {
        val mine = engine.owners().filter { it.startsWith("auto:") }
        if (mine.isEmpty() || !ready(Tag.GUARD)) return@task
        mine.forEach { engine.release(it, Tag.GUARD) }
    }

    // ---------------- Quick launch ----------------

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var launchJob: Job? = null
    private val _launching = MutableStateFlow<Launch?>(null)
    val launching: StateFlow<Launch?> = _launching

    /** Only one launch at a time; further taps are ignored until it ends or is closed. */
    @Synchronized
    fun startLaunch(pkg: String) {
        if (launchJob?.isActive == true) return
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: return notify("launch", "✕ ${packages.label(pkg)} is not installed", NoticeKind.ERR)
        _launching.value = Launch(pkg, packages.label(pkg), "Preparing", 0f, log.lastId)
        launchJob = scope.launch(start = CoroutineStart.LAZY) {
            val me = coroutineContext[Job]
            try {
                prepare(pkg)
                step("Opening ${packages.label(pkg)}", 1f)
                delay(500)
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                notify("launch", "✓ ${packages.label(pkg)} opened")
                delay(1200)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.failure(Tag.GUARD, "launch $pkg", 1, e.toString())
                notify("launch", "✕ Could not open ${packages.label(pkg)}", NoticeKind.ERR)
            } finally {
                if (launchJob === me) _launching.value = null
            }
        }
        launchJob?.start()
    }

    @Synchronized
    fun cancelLaunch(userAction: Boolean) {
        if (launchJob?.isActive != true) return
        launchJob?.cancel()
        _launching.value = null
        if (userAction) notify("launch", "Launch closed", NoticeKind.WARN)
    }

    private fun step(text: String, progress: Float) {
        _launching.update { it?.copy(step = text, progress = progress) }
    }

    private suspend fun prepare(pkg: String) {
        if (pkg !in config.games) store.update { it.copy(customApp = pkg) }
        val c = config
        if (!(c.touch || c.ram || c.perf || c.net || c.pro)) return
        task("Preparing launch") {
            if (!ready(Tag.GUARD)) return@task
            step("Protecting app", 0.1f)
            unlimit(pkg)
            if (c.ram) {
                step("Cleaning RAM", 0.25f)
                cleanRam(pkg)
            }
            if (c.touch) {
                step("Touch Speed", 0.45f)
                engine.ensure("TOUCH", Tag.TOUCH, touchTweaks(c.tier))
            }
            if (c.perf) {
                step("Performance & FPS", 0.6f)
                engine.ensure("PERF", Tag.PERF, perfTweaks(config.performanceMode))
            }
            if (c.net) {
                step("Network", 0.75f)
                engine.ensure("NET", Tag.NET, netTweaks())
            }
            if (c.pro) {
                step("Pro Tweaks", 0.9f)
                engine.ensure("PRO", Tag.PRO, proTweaks())
            }
        }
    }

    /** Exposed for diagnostics: what is currently modified. */
    fun modifiedCount(): Int = JSONObject(store.journal()).optJSONObject("values")?.length() ?: 0
}
