package dxcflix.optimizer.com.phase4

import android.content.Context
import android.util.Base64
import dxcflix.optimizer.com.core.Booster
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Packages
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Store
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.Tier
import dxcflix.optimizer.com.gaming.FloatingGameConfig
import dxcflix.optimizer.com.gaming.FloatingMode
import dxcflix.optimizer.com.gaming.GameLibraryManager
import dxcflix.optimizer.com.gaming.GamingFocusConfig
import dxcflix.optimizer.com.gaming.GamingFocusManager
import dxcflix.optimizer.com.gaming.HudLayoutStore
import dxcflix.optimizer.com.gaming.SensitivityManager
import dxcflix.optimizer.com.gaming.SmartGameEntry
import dxcflix.optimizer.com.module.ModuleManager
import dxcflix.optimizer.com.service.FloatingOverlayService
import dxcflix.optimizer.com.service.GameGuardService
import dxcflix.optimizer.com.service.NetworkMonitorOverlayService
import dxcflix.optimizer.com.shell.ShellEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Combined Phase 4 Sections D (Safe Mode & Recovery Center), E (Backup & Restore),
 * and F (Validated Game Profile Sharing without Script Execution).
 */
class SafeModeBackupShareEngine(
    private val context: Context,
    private val store: Store,
    private val booster: Booster,
    private val library: GameLibraryManager,
    private val hudLayouts: HudLayoutStore,
    private val sensitivity: SensitivityManager,
    private val focus: GamingFocusManager,
    private val automation: AutomationEngine,
    private val shellEngine: ShellEngine,
    private val moduleManager: ModuleManager,
    private val themeStore: ThemeStudioStore,
    private val log: Logger
) {
    private val prefs = context.getSharedPreferences("dxc_safemode_v1", Context.MODE_PRIVATE)

    private val _safeMode = MutableStateFlow(
        SafeModeState(
            safeModeActive = prefs.getBoolean("safe_mode_active", false),
            displayChangesBlocked = prefs.getBoolean("display_blocked", false),
            lastSafeActionNote = prefs.getString("last_note", "") ?: ""
        )
    )
    val safeMode: StateFlow<SafeModeState> = _safeMode

    // =========================================================================
    // D. SAFE MODE & RECOVERY CENTER
    // =========================================================================
    fun enableSafeMode(): String {
        disableAllOverlaysAndServices()
        val next = SafeModeState(
            safeModeActive = true,
            displayChangesBlocked = true,
            lastSafeActionNote = "Safe Mode ON: Floating panels disabled, monitoring services stopped, new display changes blocked."
        )
        persistSafe(next)
        log.log(Tag.SAFE, Status.WARN, next.lastSafeActionNote)
        return next.lastSafeActionNote
    }

    fun disableSafeMode(): String {
        val next = SafeModeState(
            safeModeActive = false,
            displayChangesBlocked = false,
            lastSafeActionNote = "Safe Mode OFF: Normal user-initiated controls resumed."
        )
        persistSafe(next)
        log.log(Tag.SAFE, Status.OK, next.lastSafeActionNote)
        return next.lastSafeActionNote
    }

    fun disableAllOverlaysAndServices() {
        runCatching { FloatingOverlayService.stop(context) }
        runCatching { NetworkMonitorOverlayService.stop(context) }
        runCatching { context.stopService(android.content.Intent(context, GameGuardService::class.java)) }
        store.update { it.copy(autoSession = false, thermal = false) }
        automation.clearAlert()
        log.log(Tag.SAFE, Status.OK, "Disabled floating panels and stopped DXCBOOSTER monitoring services")
    }

    /** Restores ONLY settings for which DXCBOOSTER saved a previous state (never claims arbitrary shell rollback). */
    suspend fun restoreSavedPreviousSettings(): String {
        focus.restorePreviousSettings("Safe Mode Restore")
        val savedJournalCount = booster.modifiedCount()
        if (savedJournalCount > 0) {
            booster.resetAll()
        }
        val msg = "Restored saved previous settings ($savedJournalCount journaled system entry/entries + Gaming Focus). Note: Arbitrary custom shell scripts cannot always be reversed automatically."
        persistSafe(_safeMode.value.copy(lastSafeActionNote = msg))
        log.log(Tag.SAFE, Status.OK, msg)
        return msg
    }

    /** Resets DXCBOOSTER app preferences cleanly without touching unrelated system settings. */
    fun resetAppPreferences(): String {
        disableAllOverlaysAndServices()
        store.update {
            it.copy(
                touch = false,
                ram = false,
                perf = false,
                performanceMode = PerformanceMode.BALANCED,
                net = false,
                pro = false,
                thermal = false,
                autoSession = false,
                renderScale = 100,
                fpsCap = 0
            )
        }
        themeStore.resetToDefault()
        automation.resetToDefaults()
        val msg = "Reset DXCBOOSTER preferences, theme studio, and automation rules to safe defaults."
        persistSafe(_safeMode.value.copy(lastSafeActionNote = msg))
        log.log(Tag.SAFE, Status.OK, msg)
        return msg
    }

    private fun persistSafe(s: SafeModeState) {
        _safeMode.value = s
        prefs.edit()
            .putBoolean("safe_mode_active", s.safeModeActive)
            .putBoolean("display_blocked", s.displayChangesBlocked)
            .putString("last_note", s.lastSafeActionNote)
            .apply()
    }

    // =========================================================================
    // E. BACKUP & RESTORE (Validated JSON, Strictly Zero Private Credentials)
    // =========================================================================
    fun createBackupJson(includeSessionHistory: Boolean): String {
        val cfg = store.config.value
        val games = library.games.value.map { g ->
            if (includeSessionHistory) g else g.copy(sessionHistory = emptyList())
        }
        val root = JSONObject()
            .put("schema", "dxcbooster_backup_v4")
            .put("exportedAtMs", System.currentTimeMillis())
            .put("includeSessionHistory", includeSessionHistory)
            .put(
                "preferences",
                JSONObject()
                    .put("performanceMode", cfg.performanceMode.name)
                    .put("tier", cfg.tier.name)
                    .put("renderScale", cfg.renderScale)
                    .put("fpsCap", cfg.fpsCap)
                    .put("deepClean", cfg.deepClean)
                    .put("dns", cfg.dns.name)
                    .put("language", cfg.language.name)
                    .put("whitelist", JSONArray(cfg.whitelist.toList()))
            )
            .put("games", JSONArray(GameLibraryManager.serializeEntries(games)))
            .put("hudLayouts", JSONArray(HudLayoutStore.serializeLayouts(hudLayouts.layouts.value)))
            .put("sensitivity", JSONObject(sensitivity.exportToJson()))
            .put("automationRules", automation.exportRulesJson())
            .put("themeStudio", themeStore.exportJson())
            .put(
                "scriptMetadata",
                JSONArray().apply {
                    shellEngine.scripts.value.forEach { s ->
                        put(JSONObject().put("name", s.name).put("byteSize", s.byteSize))
                    }
                }
            )
            .put(
                "moduleMetadata",
                JSONArray().apply {
                    moduleManager.modules.value.forEach { m ->
                        put(
                            JSONObject()
                                .put("id", m.manifest.id)
                                .put("name", m.manifest.name)
                                .put("version", m.manifest.version)
                        )
                    }
                }
            )
        log.log(Tag.BACKUP, Status.OK, "Exported validated backup (sessions=$includeSessionHistory, games=${games.size})")
        return root.toString(2)
    }

    fun restoreFromBackupJson(raw: String): Result<String> = runCatching {
        require(raw.length <= 2_500_000) { "Backup file exceeds 2.5 MB safety cap." }
        val root = JSONObject(raw)
        val schema = root.optString("schema")
        require(schema == "dxcbooster_backup_v4") { "Unsupported backup schema '$schema'." }

        var restoredItems = 0
        root.optJSONObject("preferences")?.let { p ->
            val mode = runCatching { PerformanceMode.valueOf(p.optString("performanceMode", "BALANCED")) }
                .getOrDefault(PerformanceMode.BALANCED)
            val tier = runCatching { Tier.valueOf(p.optString("tier", "STANDARD")) }
                .getOrDefault(Tier.STANDARD)
            val wl = buildSet {
                p.optJSONArray("whitelist")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val pkg = arr.optString(i).trim()
                        if (Packages.valid(pkg)) add(pkg)
                    }
                }
            }
            store.update {
                it.copy(
                    performanceMode = mode,
                    tier = tier,
                    renderScale = p.optInt("renderScale", 100).coerceIn(50, 100),
                    fpsCap = p.optInt("fpsCap", 0).coerceAtLeast(0),
                    deepClean = p.optBoolean("deepClean", true),
                    whitelist = if (wl.isNotEmpty()) wl else it.whitelist
                )
            }
            restoredItems++
        }

        root.optJSONArray("games")?.let { arr ->
            val parsedGames = GameLibraryManager.parseEntries(arr.toString())
            parsedGames.forEach { g ->
                if (Packages.valid(g.pkg)) {
                    library.upsert(g)
                    restoredItems++
                }
            }
        }

        root.optJSONArray("hudLayouts")?.let { arr ->
            val parsedLayouts = HudLayoutStore.parseLayouts(arr.toString())
            if (parsedLayouts.isNotEmpty()) {
                parsedLayouts.forEach { hudLayouts.saveLayout(it) }
                restoredItems++
            }
        }

        val sensRaw = root.optJSONObject("sensitivity")?.toString()
            ?: root.optJSONArray("sensitivity")?.toString()
        if (sensRaw != null && sensitivity.importFromJson(sensRaw).isSuccess) {
            restoredItems++
        }

        root.optJSONArray("automationRules")?.let { arr ->
            if (automation.importRulesJson(arr) > 0) restoredItems++
        }

        root.optJSONObject("themeStudio")?.let { t ->
            themeStore.importJson(t)
            restoredItems++
        }

        val summary = "Validated & restored $restoredItems backup section(s). No scripts were executed."
        log.log(Tag.BACKUP, Status.OK, summary)
        summary
    }

    // =========================================================================
    // F. GAME PROFILE SHARING (Validated Share Code / JSON — NEVER Executes Scripts)
    // =========================================================================
    fun exportGameProfileCode(game: SmartGameEntry): String {
        val obj = JSONObject()
            .put("schema", "dxc_profile_v1")
            .put("pkg", game.pkg)
            .put("name", game.name.take(64))
            .put("mode", game.performanceMode.name)
            .put("renderScale", game.renderScale)
            .put("fpsCap", game.fpsCap)
            .put("touchPreset", game.touchPreset.name)
            .put("hudLayoutId", game.hudLayoutId)
            .put("floatingMode", game.floating.mode.name)
            .put("floatingScale", game.floating.scale.toDouble())
            .put("floatingAlpha", game.floating.alpha.toDouble())
            .put("focusDnd", game.focus.dndEnabled)
            .put("sensitivityNotes", game.sensitivityNotes.take(240))
        val encoded = Base64.encodeToString(obj.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "DXCPROFILE1:$encoded"
    }

    /** Validates and imports a shared profile code or JSON while strictly rejecting any script fields. */
    fun importGameProfileCode(rawInput: String): Result<SmartGameEntry> = runCatching {
        val trimmed = rawInput.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= 8_000) { "Invalid profile payload size." }
        val jsonText = if (trimmed.startsWith("DXCPROFILE1:")) {
            val payload = trimmed.removePrefix("DXCPROFILE1:")
            String(Base64.decode(payload, Base64.DEFAULT), Charsets.UTF_8)
        } else {
            trimmed
        }
        val obj = JSONObject(jsonText)
        require(obj.optString("schema") == "dxc_profile_v1") { "Invalid profile schema." }

        // Security guard: NEVER accept or execute scripts from shared profiles
        val forbiddenKeys = listOf("script", "shell", "command", "commands", "exec", "sh", "binary")
        for (key in forbiddenKeys) {
            require(!obj.has(key)) { "Rejected: Shared profiles cannot contain executable '$key' fields." }
        }

        val pkg = obj.optString("pkg").trim()
        require(Packages.valid(pkg)) { "Invalid Android package name '$pkg'." }
        val name = obj.optString("name", pkg).trim().take(64).ifBlank { pkg }
        val mode = runCatching { PerformanceMode.valueOf(obj.optString("mode", "HIGH")) }
            .getOrDefault(PerformanceMode.HIGH)
        val touch = runCatching { Tier.valueOf(obj.optString("touchPreset", "STANDARD")) }
            .getOrDefault(Tier.STANDARD)
        val flMode = runCatching { FloatingMode.valueOf(obj.optString("floatingMode", "FULL")) }
            .getOrDefault(FloatingMode.FULL)

        val existing = library.find(pkg)
        val imported = (existing ?: SmartGameEntry(pkg = pkg, name = name, isCustom = true)).copy(
            name = name,
            performanceMode = mode,
            renderScale = obj.optInt("renderScale", 100).coerceIn(50, 100),
            fpsCap = obj.optInt("fpsCap", 0).coerceIn(0, 240),
            touchPreset = touch,
            hudLayoutId = obj.optString("hudLayoutId", "layout_ff_clean").take(48),
            floating = (existing?.floating ?: FloatingGameConfig(enabled = false)).copy(
                mode = flMode,
                scale = obj.optDouble("floatingScale", 1.0).toFloat().coerceIn(0.75f, 1.35f),
                alpha = obj.optDouble("floatingAlpha", 0.90).toFloat().coerceIn(0.35f, 1.0f)
            ),
            focus = (existing?.focus ?: GamingFocusConfig()).copy(
                dndEnabled = obj.optBoolean("focusDnd", false)
            ),
            sensitivityNotes = obj.optString("sensitivityNotes", "").take(240)
        )
        library.upsert(imported)
        log.log(Tag.BACKUP, Status.OK, "Imported validated game profile for '${imported.name}' ($pkg)")
        imported
    }
}
