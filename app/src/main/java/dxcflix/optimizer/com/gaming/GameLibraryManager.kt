package dxcflix.optimizer.com.gaming

import android.content.Context
import dxcflix.optimizer.com.core.GameProfile
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Packages
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Store
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.Tier
import dxcflix.optimizer.com.core.measureTcpLatencyMs
import dxcflix.optimizer.com.core.readStats
import dxcflix.optimizer.com.shell.ShizukuManager
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Gaming Library 2.0 & Smart Game Profile Manager.
 * Auto-detects installed Android games (prioritizing Free Fire & Free Fire MAX),
 * supports custom entries, favorites, search/sort, per-game profiles, session history,
 * and pre-game health checks.
 */
class GameLibraryManager(
    private val context: Context,
    private val packages: Packages,
    private val store: Store,
    private val shizuku: ShizukuManager,
    private val log: Logger
) {

    private val prefs = context.getSharedPreferences("dxc_games_v2", Context.MODE_PRIVATE)
    private val _games = MutableStateFlow<List<SmartGameEntry>>(emptyList())
    val games: StateFlow<List<SmartGameEntry>> = _games

    private val _preGameCheckEnabled = MutableStateFlow(prefs.getBoolean("pre_game_check", true))
    val preGameCheckEnabled: StateFlow<Boolean> = _preGameCheckEnabled

    init {
        refreshLibrary()
    }

    fun setPreGameCheckEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("pre_game_check", enabled).apply()
        _preGameCheckEnabled.value = enabled
    }

    /** Scans installed games safely, merges with persisted Smart Game Profiles, and prioritizes Free Fire titles. */
    @Synchronized
    fun refreshLibrary(): List<SmartGameEntry> {
        val persisted = loadPersisted().associateBy { it.pkg }.toMutableMap()
        val launchable = runCatching { packages.launchable() }.getOrDefault(emptyList())
        val installedMap = launchable.associateBy { it.pkg }

        // 1) Auto-detect installed games (CATEGORY_GAME, FLAG_IS_GAME, or curated known gaming packages)
        launchable.forEach { app ->
            val detected = packages.isGame(app.pkg) || app.pkg in KNOWN_GAMES || app.pkg in store.config.value.games
            if (detected && !persisted.containsKey(app.pkg)) {
                val legacy = store.config.value.gameProfiles[app.pkg]
                persisted[app.pkg] = SmartGameEntry(
                    pkg = app.pkg,
                    name = app.label,
                    isCustom = false,
                    isFavorite = app.pkg in PRIORITY_PACKAGES,
                    isPriorityTitle = app.pkg in PRIORITY_PACKAGES,
                    installed = true,
                    performanceMode = legacy?.mode ?: PerformanceMode.HIGH,
                    renderScale = legacy?.renderScale ?: 100,
                    fpsCap = legacy?.fpsCap ?: 0,
                    floating = FloatingGameConfig(enabled = false, mode = FloatingMode.FULL)
                )
            }
        }

        // 2) Update installed status & priority flags for all saved entries
        val merged = persisted.values.map { entry ->
            val isInst = installedMap.containsKey(entry.pkg) || packages.installed(entry.pkg)
            val resolvedName = if (entry.isCustom && entry.name.isNotBlank()) entry.name
            else installedMap[entry.pkg]?.label ?: entry.name.ifBlank { packages.label(entry.pkg) }
            entry.copy(
                name = resolvedName,
                installed = isInst,
                isPriorityTitle = entry.pkg in PRIORITY_PACKAGES
            )
        }.sortedWith(priorityComparator())

        persist(merged)
        _games.value = merged
        return merged
    }

    fun addInstalledGame(pkg: String, label: String? = null): SmartGameEntry? {
        if (!Packages.valid(pkg)) return null
        val existing = _games.value.find { it.pkg == pkg }
        if (existing != null) return existing
        val name = label?.takeIf { it.isNotBlank() } ?: packages.label(pkg)
        val entry = SmartGameEntry(
            pkg = pkg,
            name = name,
            isCustom = false,
            isFavorite = pkg in PRIORITY_PACKAGES,
            isPriorityTitle = pkg in PRIORITY_PACKAGES,
            installed = packages.installed(pkg),
            floating = FloatingGameConfig(enabled = false, mode = FloatingMode.FULL)
        )
        upsert(entry)
        store.update { it.copy(games = it.games + pkg) }
        log.log(Tag.GAME, Status.OK, "Added '$name' ($pkg) to Gaming Library")
        return entry
    }

    fun addCustomGame(displayName: String, rawPkg: String): Result<SmartGameEntry> {
        val name = displayName.trim()
        val pkg = rawPkg.trim()
        if (name.isBlank()) return Result.failure(IllegalArgumentException("Game name is required."))
        if (!Packages.valid(pkg)) return Result.failure(IllegalArgumentException("Invalid package name (e.g. com.studio.game)."))
        val entry = SmartGameEntry(
            pkg = pkg,
            name = name,
            isCustom = true,
            isPriorityTitle = pkg in PRIORITY_PACKAGES,
            installed = packages.installed(pkg),
            floating = FloatingGameConfig(enabled = false, mode = FloatingMode.FULL)
        )
        upsert(entry)
        store.update { it.copy(games = it.games + pkg) }
        log.log(Tag.GAME, Status.OK, "Added custom game '$name' ($pkg)")
        return Result.success(entry)
    }

    fun removeGame(pkg: String) {
        val next = _games.value.filterNot { it.pkg == pkg }
        persist(next)
        _games.value = next
        store.removeGameProfile(pkg)
        log.log(Tag.GAME, Status.OK, "Removed $pkg from Gaming Library")
    }

    fun toggleFavorite(pkg: String) {
        val target = _games.value.find { it.pkg == pkg } ?: return
        upsert(target.copy(isFavorite = !target.isFavorite))
    }

    fun find(pkg: String): SmartGameEntry? = _games.value.find { it.pkg == pkg }

    fun allTrackedPackages(): Set<String> =
        (_games.value.map { it.pkg } + store.config.value.games + PRIORITY_PACKAGES).toSet()

    @Synchronized
    fun upsert(entry: SmartGameEntry) {
        val updated = (_games.value.filterNot { it.pkg == entry.pkg } + entry).sortedWith(priorityComparator())
        persist(updated)
        _games.value = updated
        // Keep Phase 1 Performance Engine GameProfile in sync
        store.upsertGameProfile(
            GameProfile(
                pkg = entry.pkg,
                mode = entry.performanceMode,
                renderScale = entry.renderScale,
                fpsCap = entry.fpsCap,
                enabled = true
            )
        )
    }

    fun updateFloatingConfig(pkg: String, transform: (FloatingGameConfig) -> FloatingGameConfig) {
        val current = find(pkg) ?: return
        upsert(current.copy(floating = transform(current.floating)))
    }

    fun recordSession(
        pkg: String,
        startedAtMs: Long,
        endedAtMs: Long,
        peakTempC: Float,
        batteryBeforePercent: Int = -1,
        batteryAfterPercent: Int = -1,
        startTempC: Float = 0f,
        thermalStatus: String = "-",
        ramFreeBeforeMb: Long = 0L,
        ramFreeAfterMb: Long = 0L,
        networkStatus: String = "Unknown",
        avgLatencyMs: Int? = null,
        floatingUsed: Boolean = false
    ) {
        val current = find(pkg) ?: return
        val duration = (endedAtMs - startedAtMs).coerceAtLeast(1_000L)
        val record = GameSessionRecord(
            id = endedAtMs,
            startedAtMs = startedAtMs,
            endedAtMs = endedAtMs,
            durationMs = duration,
            peakTempC = peakTempC,
            performanceMode = current.performanceMode,
            gameName = current.name,
            pkg = current.pkg,
            batteryBeforePercent = batteryBeforePercent,
            batteryAfterPercent = batteryAfterPercent,
            startTempC = startTempC,
            thermalStatus = thermalStatus,
            ramFreeBeforeMb = ramFreeBeforeMb,
            ramFreeAfterMb = ramFreeAfterMb,
            networkStatus = networkStatus,
            avgLatencyMs = avgLatencyMs,
            floatingUsed = floatingUsed
        )
        val nextHistory = (listOf(record) + current.sessionHistory).take(40)
        upsert(
            current.copy(
                lastPlayedAtMs = endedAtMs,
                lastSessionDurationMs = duration,
                sessionHistory = nextHistory
            )
        )
    }

    /** Returns all recorded gaming sessions across the entire library, newest first. */
    fun allSessionRecords(): List<GameSessionRecord> = _games.value
        .flatMap { game ->
            game.sessionHistory.map { rec ->
                if (rec.gameName.isBlank() || rec.pkg.isBlank()) {
                    rec.copy(gameName = game.name, pkg = game.pkg)
                } else rec
            }
        }
        .sortedByDescending { it.endedAtMs }

    /** Deletes a single gaming session record by package and session id. */
    @Synchronized
    fun deleteSessionRecord(pkg: String, sessionId: Long) {
        val target = find(pkg) ?: return
        val remaining = target.sessionHistory.filterNot { it.id == sessionId }
        val latest = remaining.firstOrNull()
        upsert(
            target.copy(
                sessionHistory = remaining,
                lastPlayedAtMs = latest?.endedAtMs ?: 0L,
                lastSessionDurationMs = latest?.durationMs ?: 0L
            )
        )
        log.log(Tag.GAME, Status.OK, "Deleted session #$sessionId for ${target.name}")
    }

    /** Clears all recorded gaming session history across all games. */
    @Synchronized
    fun clearAllSessionHistory() {
        val cleared = _games.value.map {
            it.copy(
                sessionHistory = emptyList(),
                lastPlayedAtMs = 0L,
                lastSessionDurationMs = 0L
            )
        }
        persist(cleared)
        _games.value = cleared
        log.log(Tag.GAME, Status.OK, "Cleared all gaming session history records")
    }

    fun filterAndSort(query: String, sort: GameSort): List<SmartGameEntry> {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) _games.value else _games.value.filter {
            it.name.lowercase().contains(q) || it.pkg.lowercase().contains(q)
        }
        return when (sort) {
            GameSort.PRIORITY -> filtered.sortedWith(priorityComparator())
            GameSort.RECENT -> filtered.sortedWith(
                compareByDescending<SmartGameEntry> { it.lastPlayedAtMs }
                    .then(priorityComparator())
            )
            GameSort.FAVORITES -> filtered.sortedWith(
                compareByDescending<SmartGameEntry> { it.isFavorite }
                    .then(priorityComparator())
            )
            GameSort.NAME -> filtered.sortedBy { it.name.lowercase() }
        }
    }

    suspend fun runPreGameHealthCheck(game: SmartGameEntry): PreGameHealthReport = withContext(Dispatchers.IO) {
        val stats = readStats(context)
        val latency = if (stats.networkStatus != "Offline" && stats.networkStatus != "Unavailable") {
            measureTcpLatencyMs()
        } else null
        val shizukuReady = shizuku.state.value == ShizukuState.CONNECTED
        val warnings = buildList {
            if (stats.tempC >= 40f) add("Battery temperature is elevated (${stats.tempC}°C). Let device cool for best thermal stability.")
            if (stats.batteryPercent in 0..15) add("Battery level is low (${stats.batteryPercent}%).")
            if (stats.freePercent in 1..15) add("Free RAM is low (${stats.freePercent}%). Consider running RAM Optimizer first.")
            if (stats.networkStatus == "Offline") add("No active network connection detected.")
            if (!shizukuReady) add("Shizuku is offline: shell-level profile tweaks will be skipped (launcher, Focus & HUD still work).")
        }
        PreGameHealthReport(
            gameName = game.name,
            freeRamGb = stats.freeGb,
            freeRamPercent = stats.freePercent,
            batteryPercent = stats.batteryPercent,
            batteryTempC = stats.tempC,
            thermalStatus = stats.thermal,
            networkStatus = stats.networkStatus,
            measuredLatencyMs = latency,
            shizukuReady = shizukuReady,
            warnings = warnings
        )
    }

    private fun priorityComparator(): Comparator<SmartGameEntry> =
        compareBy<SmartGameEntry> { priorityRank(it.pkg) }
            .thenByDescending { it.isFavorite }
            .thenByDescending { it.installed }
            .thenBy { it.name.lowercase() }

    private fun priorityRank(pkg: String): Int = when (pkg) {
        FREE_FIRE_PKG -> 0
        FREE_FIRE_MAX_PKG -> 1
        else -> 2
    }

    private fun loadPersisted(): List<SmartGameEntry> = parseEntries(prefs.getString("library_json", "[]").orEmpty())

    private fun persist(list: List<SmartGameEntry>) {
        prefs.edit().putString("library_json", serializeEntries(list)).apply()
    }

    companion object {
        const val FREE_FIRE_PKG = "com.dts.freefireth"
        const val FREE_FIRE_MAX_PKG = "com.dts.freefiremax"
        val PRIORITY_PACKAGES = setOf(FREE_FIRE_PKG, FREE_FIRE_MAX_PKG)

        val KNOWN_GAMES = setOf(
            FREE_FIRE_PKG,
            FREE_FIRE_MAX_PKG,
            "com.tencent.ig",
            "com.pubg.imobile",
            "com.pubg.krmobile",
            "com.activision.callofduty.shooter",
            "com.garena.game.codm",
            "com.mobile.legends",
            "com.miHoYo.GenshinImpact",
            "com.supercell.clashofclans",
            "com.supercell.brawlstars",
            "com.roblox.client",
            "com.mojang.minecraftpe",
            "com.ea.gp.fifamobile",
            "jp.konami.pesam",
            "com.kiloo.subwaysurf"
        )

        internal fun serializeEntries(list: List<SmartGameEntry>): String {
            val arr = JSONArray()
            list.forEach { g ->
                val f = g.floating
                val fo = g.focus
                val hist = JSONArray().apply {
                    g.sessionHistory.forEach { r ->
                        val obj = JSONObject()
                            .put("id", r.id)
                            .put("startedAtMs", r.startedAtMs)
                            .put("endedAtMs", r.endedAtMs)
                            .put("durationMs", r.durationMs)
                            .put("peakTempC", r.peakTempC.toDouble())
                            .put("mode", r.performanceMode.name)
                            .put("gameName", r.gameName.ifBlank { g.name })
                            .put("pkg", r.pkg.ifBlank { g.pkg })
                            .put("batteryBefore", r.batteryBeforePercent)
                            .put("batteryAfter", r.batteryAfterPercent)
                            .put("startTempC", r.startTempC.toDouble())
                            .put("thermalStatus", r.thermalStatus)
                            .put("ramFreeBeforeMb", r.ramFreeBeforeMb)
                            .put("ramFreeAfterMb", r.ramFreeAfterMb)
                            .put("networkStatus", r.networkStatus)
                            .put("floatingUsed", r.floatingUsed)
                        if (r.avgLatencyMs != null) obj.put("avgLatencyMs", r.avgLatencyMs)
                        put(obj)
                    }
                }
                arr.put(
                    JSONObject()
                        .put("pkg", g.pkg)
                        .put("name", g.name)
                        .put("isCustom", g.isCustom)
                        .put("isFavorite", g.isFavorite)
                        .put("isPriorityTitle", g.isPriorityTitle)
                        .put("lastPlayedAtMs", g.lastPlayedAtMs)
                        .put("lastSessionDurationMs", g.lastSessionDurationMs)
                        .put("performanceMode", g.performanceMode.name)
                        .put("renderScale", g.renderScale)
                        .put("fpsCap", g.fpsCap)
                        .put("targetRefreshHz", g.targetRefreshHz.toDouble())
                        .put(
                            "floating",
                            JSONObject()
                                .put("enabled", f.enabled)
                                .put("mode", f.mode.name)
                                .put("scale", f.scale.toDouble())
                                .put("alpha", f.alpha.toDouble())
                                .put("positionLocked", f.positionLocked)
                                .put("autoClose5s", f.autoClose5s)
                                .put("lastX", f.lastX)
                                .put("lastY", f.lastY)
                                .put("edgeRight", f.edgeRight)
                                .put("edgeY", f.edgeY)
                        )
                        .put("hudLayoutId", g.hudLayoutId)
                        .put(
                            "focus",
                            JSONObject()
                                .put("dndEnabled", fo.dndEnabled)
                                .put("suppressNotifications", fo.suppressNotifications)
                                .put("restoreAfterSession", fo.restoreAfterSession)
                        )
                        .put("touchPreset", g.touchPreset.name)
                        .put("sensitivityProfileId", g.sensitivityProfileId.orEmpty())
                        .put("sensitivityNotes", g.sensitivityNotes)
                        .put("sessionHistory", hist)
                )
            }
            return arr.toString()
        }

        internal fun parseEntries(raw: String): List<SmartGameEntry> = runCatching {
            val arr = JSONArray(raw.ifBlank { "[]" })
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pkg = o.optString("pkg").trim()
                    if (pkg.isBlank()) continue
                    val foObj = o.optJSONObject("floating")
                    val fl = FloatingGameConfig(
                        enabled = foObj?.optBoolean("enabled", false) ?: false,
                        mode = runCatching { FloatingMode.valueOf(foObj?.optString("mode", "FULL") ?: "FULL") }
                            .getOrDefault(FloatingMode.FULL),
                        scale = (foObj?.optDouble("scale", 1.0)?.toFloat() ?: 1f).coerceIn(0.75f, 1.35f),
                        alpha = (foObj?.optDouble("alpha", 0.90)?.toFloat() ?: 0.90f).coerceIn(0.35f, 1.0f),
                        positionLocked = foObj?.optBoolean("positionLocked", false) ?: false,
                        autoClose5s = foObj?.optBoolean("autoClose5s", false) ?: false,
                        lastX = foObj?.optInt("lastX", 24) ?: 24,
                        lastY = foObj?.optInt("lastY", 180) ?: 180,
                        edgeRight = foObj?.optBoolean("edgeRight", true) ?: true,
                        edgeY = foObj?.optInt("edgeY", 260) ?: 260
                    )
                    val focusObj = o.optJSONObject("focus")
                    val focus = GamingFocusConfig(
                        dndEnabled = focusObj?.optBoolean("dndEnabled", false) ?: false,
                        suppressNotifications = focusObj?.optBoolean("suppressNotifications", false) ?: false,
                        restoreAfterSession = focusObj?.optBoolean("restoreAfterSession", true) ?: true
                    )
                    val history = buildList {
                        o.optJSONArray("sessionHistory")?.let { hArr ->
                            for (j in 0 until hArr.length()) {
                                val r = hArr.optJSONObject(j) ?: continue
                                add(
                                    GameSessionRecord(
                                        id = r.optLong("id", j.toLong()),
                                        startedAtMs = r.optLong("startedAtMs", 0L),
                                        endedAtMs = r.optLong("endedAtMs", 0L),
                                        durationMs = r.optLong("durationMs", 0L),
                                        peakTempC = r.optDouble("peakTempC", 0.0).toFloat(),
                                        performanceMode = runCatching {
                                            PerformanceMode.valueOf(r.optString("mode", "HIGH"))
                                        }.getOrDefault(PerformanceMode.HIGH),
                                        gameName = r.optString("gameName", o.optString("name", pkg)),
                                        pkg = r.optString("pkg", pkg),
                                        batteryBeforePercent = r.optInt("batteryBefore", -1),
                                        batteryAfterPercent = r.optInt("batteryAfter", -1),
                                        startTempC = r.optDouble("startTempC", 0.0).toFloat(),
                                        thermalStatus = r.optString("thermalStatus", "-"),
                                        ramFreeBeforeMb = r.optLong("ramFreeBeforeMb", 0L),
                                        ramFreeAfterMb = r.optLong("ramFreeAfterMb", 0L),
                                        networkStatus = r.optString("networkStatus", "Unknown"),
                                        avgLatencyMs = if (r.has("avgLatencyMs")) r.optInt("avgLatencyMs") else null,
                                        floatingUsed = r.optBoolean("floatingUsed", false)
                                    )
                                )
                            }
                        }
                    }
                    add(
                        SmartGameEntry(
                            pkg = pkg,
                            name = o.optString("name", pkg),
                            isCustom = o.optBoolean("isCustom", false),
                            isFavorite = o.optBoolean("isFavorite", false),
                            isPriorityTitle = pkg in PRIORITY_PACKAGES,
                            lastPlayedAtMs = o.optLong("lastPlayedAtMs", 0L),
                            lastSessionDurationMs = o.optLong("lastSessionDurationMs", 0L),
                            performanceMode = runCatching {
                                PerformanceMode.valueOf(o.optString("performanceMode", "HIGH"))
                            }.getOrDefault(PerformanceMode.HIGH),
                            renderScale = o.optInt("renderScale", 100).coerceIn(50, 100),
                            fpsCap = o.optInt("fpsCap", 0).coerceAtLeast(0),
                            targetRefreshHz = o.optDouble("targetRefreshHz", 0.0).toFloat(),
                            floating = fl,
                            hudLayoutId = o.optString("hudLayoutId", "layout_ff_clean").ifBlank { "layout_ff_clean" },
                            focus = focus,
                            touchPreset = runCatching {
                                Tier.valueOf(o.optString("touchPreset", "STANDARD"))
                            }.getOrDefault(Tier.STANDARD),
                            sensitivityProfileId = o.optString("sensitivityProfileId").takeIf { it.isNotBlank() },
                            sensitivityNotes = o.optString("sensitivityNotes", ""),
                            sessionHistory = history
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
