package dxcflix.optimizer.com.phase4

import android.content.Context
import dxcflix.optimizer.com.analytics.TelemetryAndThermalEngine
import dxcflix.optimizer.com.core.Booster
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.PermissionManager
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.gaming.GameLibraryManager
import dxcflix.optimizer.com.gaming.GamingFocusManager
import dxcflix.optimizer.com.shell.ShizukuManager
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Phase 4 Section A: User-Controlled Automation Studio & Non-Intrusive Gameplay Alert Bus.
 * - Full CRUD (Create, Edit, Enable/Disable, Delete), History, Permission Checks, and Manual Testing.
 * - Publishes live color-coded FloatingAlertSignal events so FloatingOverlayService highlights the
 *   Edge Slide Bar and animates the inner razor-thin bi-directional wave bar without interrupting gameplay.
 * - Never silently modifies sensitive settings without checking Android permission state & saving previous values.
 */
class AutomationEngine(
    private val context: Context,
    private val permissions: PermissionManager,
    private val shizuku: ShizukuManager,
    private val library: GameLibraryManager,
    private val focus: GamingFocusManager,
    private val booster: Booster,
    private val telemetry: TelemetryAndThermalEngine,
    private val log: Logger
) {
    private val prefs = context.getSharedPreferences("dxc_automation_v1", Context.MODE_PRIVATE)

    private val _rules = MutableStateFlow(loadRules())
    val rules: StateFlow<List<AutomationRule>> = _rules

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<AutomationHistoryEntry>> = _history

    private val _activeAlert = MutableStateFlow<FloatingAlertSignal?>(null)
    val activeAlert: StateFlow<FloatingAlertSignal?> = _activeAlert

    fun emitAlert(type: FloatingAlertType, message: String) {
        _activeAlert.value = FloatingAlertSignal(type, message, System.currentTimeMillis())
    }

    fun clearAlert() {
        _activeAlert.value = null
    }

    /** Checks whether Android permissions needed by a rule's action are currently granted. */
    fun permissionStatusFor(action: AutomationAction): Pair<Boolean, String> = when (action) {
        AutomationAction.ENABLE_FLOATING_PANEL ->
            permissions.canDrawOverlays() to if (permissions.canDrawOverlays()) "Overlay permission granted" else "Requires Display Over Other Apps permission"
        AutomationAction.ENABLE_GAMING_FOCUS ->
            permissions.hasDndPolicyAccess() to if (permissions.hasDndPolicyAccess()) "DND access granted" else "Requires Do Not Disturb Policy Access"
        AutomationAction.ACTIVATE_SAVED_PROFILE, AutomationAction.SELECT_PERFORMANCE_MODE ->
            (shizuku.state.value == ShizukuState.CONNECTED) to if (shizuku.state.value == ShizukuState.CONNECTED) "Shizuku connected (UID 2000)" else "Shizuku offline (non-shell profile settings still apply)"
        AutomationAction.RESTORE_PREVIOUS_SETTINGS -> true to "Ready (restores DXCBOOSTER saved state only)"
        AutomationAction.SHOW_LOW_BATTERY_WARNING, AutomationAction.SHOW_THERMAL_WARNING ->
            true to if (permissions.snapshot.value.notificationsGranted) "Floating wave + notifications ready" else "Floating wave active (grant Notifications for tray alerts)"
    }

    @Synchronized
    fun createOrUpdateRule(rule: AutomationRule): AutomationRule {
        val normalized = rule.copy(
            id = rule.id.ifBlank { "rule_${UUID.randomUUID().toString().take(8)}" },
            name = rule.name.trim().ifBlank { "${rule.trigger.label} → ${rule.action.label}" },
            thresholdValue = rule.thresholdValue.coerceIn(5, 50)
        )
        val updated = _rules.value.filterNot { it.id == normalized.id } + normalized
        _rules.value = updated
        persistRules(updated)
        log.log(Tag.AUTO, Status.OK, "Saved automation rule '${normalized.name}'")
        return normalized
    }

    @Synchronized
    fun toggleRule(id: String, enabled: Boolean) {
        val updated = _rules.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        _rules.value = updated
        persistRules(updated)
        log.log(Tag.AUTO, Status.OK, "Automation rule $id -> ${if (enabled) "ON" else "OFF"}")
    }

    @Synchronized
    fun deleteRule(id: String) {
        val updated = _rules.value.filterNot { it.id == id }
        _rules.value = updated
        persistRules(updated)
        log.log(Tag.AUTO, Status.OK, "Deleted automation rule $id")
    }

    fun clearHistory() {
        _history.value = emptyList()
        prefs.edit().remove("history_json").apply()
    }

    /** Manually tests a rule safely, checks permissions, records history, and triggers floating color indicator. */
    suspend fun testRuleManually(rule: AutomationRule, safeModeBlocked: Boolean = false): AutomationHistoryEntry {
        if (safeModeBlocked) {
            return recordHistory(rule, "Blocked because Safe Mode is active.", false)
        }
        val (permOk, permNote) = permissionStatusFor(rule.action)
        val outcome = when (rule.action) {
            AutomationAction.ACTIVATE_SAVED_PROFILE -> {
                val game = rule.targetGamePkg?.let { library.find(it) }
                if (game != null && shizuku.state.value == ShizukuState.CONNECTED) {
                    booster.setPerformanceMode(game.performanceMode)
                }
                emitAlert(FloatingAlertType.PROFILE_BOOST_ACTIVE, "Profile applied: ${game?.name ?: "Saved Profile"}")
                "Activated profile for ${game?.name ?: "selected game"} ($permNote)"
            }
            AutomationAction.RESTORE_PREVIOUS_SETTINGS -> {
                focus.restorePreviousSettings("Automation rule '${rule.name}'")
                clearAlert()
                "Restored saved previous Gaming Focus / DXCBOOSTER settings."
            }
            AutomationAction.ENABLE_FLOATING_PANEL -> {
                if (!permOk) return recordHistory(rule, "Skipped: $permNote", false)
                rule.targetGamePkg?.let { pkg ->
                    library.updateFloatingConfig(pkg) { it.copy(enabled = true) }
                }
                emitAlert(FloatingAlertType.PROFILE_BOOST_ACTIVE, "Floating panel enabled by automation")
                "Enabled floating panel for ${rule.targetGamePkg ?: "game"}."
            }
            AutomationAction.ENABLE_GAMING_FOCUS -> {
                if (!permOk) return recordHistory(rule, "Skipped: $permNote", false)
                val game = rule.targetGamePkg?.let { library.find(it) }
                if (game != null) focus.applyForGame(game.copy(focus = game.focus.copy(dndEnabled = true)))
                emitAlert(FloatingAlertType.FOCUS_DND_ACTIVE, "Gaming Focus (DND) active")
                "Enabled Gaming Focus (previous DND state stored for restore)."
            }
            AutomationAction.SELECT_PERFORMANCE_MODE -> {
                if (shizuku.state.value == ShizukuState.CONNECTED) {
                    booster.setPerformanceMode(rule.targetPerformanceMode)
                } else {
                    booster.store.update { it.copy(performanceMode = rule.targetPerformanceMode) }
                }
                emitAlert(FloatingAlertType.PROFILE_BOOST_ACTIVE, "Mode: ${rule.targetPerformanceMode.name}")
                "Selected ${rule.targetPerformanceMode.name} mode ($permNote)"
            }
            AutomationAction.SHOW_LOW_BATTERY_WARNING -> {
                emitAlert(FloatingAlertType.LOW_BATTERY, "Low Battery Alert (≤ ${rule.thresholdValue}%)")
                "Triggered Low Battery Amber Wave indicator (threshold ${rule.thresholdValue}%)."
            }
            AutomationAction.SHOW_THERMAL_WARNING -> {
                emitAlert(FloatingAlertType.THERMAL_WARNING, "Thermal Warning (≥ ${rule.thresholdValue}°C)")
                "Triggered Thermal Red Wave indicator (threshold ${rule.thresholdValue}°C)."
            }
        }
        markRuleTriggered(rule.id)
        return recordHistory(rule, outcome, true)
    }

    /** Evaluates live battery, thermal, and network telemetry against enabled rules and drives FloatingAlertSignal. */
    fun evaluateLiveConditions(
        batteryPercent: Int,
        tempC: Float,
        networkUnstable: Boolean,
        safeModeActive: Boolean
    ): FloatingAlertSignal? {
        if (safeModeActive) return null
        val enabled = _rules.value.filter { it.enabled }

        // Highest priority: Thermal Warning (Red Wave)
        val thermRule = enabled.firstOrNull {
            it.trigger == AutomationTrigger.THERMAL_HIGH && tempC > 0f && tempC >= it.thresholdValue
        }
        if (thermRule != null || telemetry.thermalState.value.isOverheating) {
            val sig = FloatingAlertSignal(
                FloatingAlertType.THERMAL_WARNING,
                "Thermal Alert · ${"%.1f".format(tempC)}°C"
            )
            _activeAlert.value = sig
            return sig
        }

        // Second priority: Low Battery Warning (Amber Wave)
        val batRule = enabled.firstOrNull {
            it.trigger == AutomationTrigger.LOW_BATTERY && batteryPercent in 1..it.thresholdValue
        }
        if (batRule != null || telemetry.lowBatteryBanner.value != null) {
            val sig = FloatingAlertSignal(
                FloatingAlertType.LOW_BATTERY,
                "Low Battery · $batteryPercent%"
            )
            _activeAlert.value = sig
            return sig
        }

        // Third priority: Network Instability (Cyan Wave)
        val netRule = enabled.firstOrNull {
            it.trigger == AutomationTrigger.NETWORK_UNSTABLE && networkUnstable
        }
        if (netRule != null || networkUnstable) {
            val sig = FloatingAlertSignal(
                FloatingAlertType.NETWORK_ALERT,
                "Network Instability Detected"
            )
            _activeAlert.value = sig
            return sig
        }

        // Fourth priority: Focus DND Active (Purple Wave)
        if (focus.active.value) {
            val sig = FloatingAlertSignal(FloatingAlertType.FOCUS_DND_ACTIVE, "Gaming Focus (DND) Active")
            _activeAlert.value = sig
            return sig
        }

        return _activeAlert.value
    }

    /** Evaluates GAME_OPEN rules when a tracked game launches. */
    suspend fun onGameOpened(pkg: String, safeModeActive: Boolean) {
        if (safeModeActive) return
        val matching = _rules.value.filter {
            it.enabled && it.trigger == AutomationTrigger.GAME_OPEN &&
                (it.targetGamePkg.isNullOrBlank() || it.targetGamePkg == pkg)
        }
        matching.forEach { rule ->
            testRuleManually(rule.copy(targetGamePkg = rule.targetGamePkg ?: pkg), safeModeBlocked = false)
        }
    }

    /** Evaluates GAME_CLOSE rules when a tracked game exits. */
    suspend fun onGameClosed(pkg: String, safeModeActive: Boolean) {
        if (safeModeActive) return
        val matching = _rules.value.filter {
            it.enabled && it.trigger == AutomationTrigger.GAME_CLOSE &&
                (it.targetGamePkg.isNullOrBlank() || it.targetGamePkg == pkg)
        }
        matching.forEach { rule ->
            testRuleManually(rule.copy(targetGamePkg = rule.targetGamePkg ?: pkg), safeModeBlocked = false)
        }
        clearAlert()
    }

    private fun markRuleTriggered(id: String) {
        val now = System.currentTimeMillis()
        val updated = _rules.value.map { if (it.id == id) it.copy(lastTriggeredMs = now) else it }
        _rules.value = updated
        persistRules(updated)
    }

    private fun recordHistory(rule: AutomationRule, outcome: String, success: Boolean): AutomationHistoryEntry {
        val entry = AutomationHistoryEntry(
            id = System.currentTimeMillis(),
            timestampMs = System.currentTimeMillis(),
            ruleName = rule.name,
            outcome = outcome,
            success = success
        )
        val updated = (listOf(entry) + _history.value).take(40)
        _history.value = updated
        persistHistory(updated)
        log.log(Tag.AUTO, if (success) Status.OK else Status.WARN, "[${rule.name}] $outcome")
        return entry
    }

    fun exportRulesJson(): JSONArray = serializeRules(_rules.value)

    @Synchronized
    fun importRulesJson(arr: JSONArray): Int {
        val parsed = parseRules(arr)
        if (parsed.isEmpty()) return 0
        _rules.value = parsed
        persistRules(parsed)
        return parsed.size
    }

    @Synchronized
    fun resetToDefaults() {
        val defaults = defaultStarterRules()
        _rules.value = defaults
        persistRules(defaults)
        clearAlert()
    }

    private fun loadRules(): List<AutomationRule> {
        val raw = prefs.getString("rules_json", null)
        if (raw.isNullOrBlank()) return defaultStarterRules().also { persistRules(it) }
        val parsed = runCatching { parseRules(JSONArray(raw)) }.getOrDefault(emptyList())
        return parsed.ifEmpty { defaultStarterRules() }
    }

    private fun persistRules(list: List<AutomationRule>) {
        prefs.edit().putString("rules_json", serializeRules(list).toString()).apply()
    }

    private fun loadHistory(): List<AutomationHistoryEntry> = runCatching {
        val arr = JSONArray(prefs.getString("history_json", "[]").orEmpty())
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    AutomationHistoryEntry(
                        id = o.optLong("id", i.toLong()),
                        timestampMs = o.optLong("ts", 0L),
                        ruleName = o.optString("rule", "Rule"),
                        outcome = o.optString("outcome", ""),
                        success = o.optBoolean("ok", true)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistHistory(list: List<AutomationHistoryEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("ts", e.timestampMs)
                    .put("rule", e.ruleName)
                    .put("outcome", e.outcome)
                    .put("ok", e.success)
            )
        }
        prefs.edit().putString("history_json", arr.toString()).apply()
    }

    companion object {
        fun defaultStarterRules(): List<AutomationRule> = listOf(
            AutomationRule(
                id = "default_game_open",
                name = "Auto Apply Game Profile",
                trigger = AutomationTrigger.GAME_OPEN,
                action = AutomationAction.ACTIVATE_SAVED_PROFILE,
                targetGamePkg = GameLibraryManager.FREE_FIRE_PKG,
                enabled = true
            ),
            AutomationRule(
                id = "default_game_close",
                name = "Restore Previous Settings on Exit",
                trigger = AutomationTrigger.GAME_CLOSE,
                action = AutomationAction.RESTORE_PREVIOUS_SETTINGS,
                targetGamePkg = null,
                enabled = true
            ),
            AutomationRule(
                id = "default_thermal_warn",
                name = "Thermal Red Wave Alert (41°C)",
                trigger = AutomationTrigger.THERMAL_HIGH,
                action = AutomationAction.SHOW_THERMAL_WARNING,
                thresholdValue = 41,
                enabled = true
            ),
            AutomationRule(
                id = "default_low_bat_warn",
                name = "Low Battery Amber Wave (20%)",
                trigger = AutomationTrigger.LOW_BATTERY,
                action = AutomationAction.SHOW_LOW_BATTERY_WARNING,
                thresholdValue = 20,
                enabled = true
            )
        )

        internal fun serializeRules(list: List<AutomationRule>): JSONArray = JSONArray().apply {
            list.forEach { r ->
                put(
                    JSONObject()
                        .put("id", r.id)
                        .put("name", r.name)
                        .put("trigger", r.trigger.name)
                        .put("action", r.action.name)
                        .put("pkg", r.targetGamePkg.orEmpty())
                        .put("threshold", r.thresholdValue)
                        .put("mode", r.targetPerformanceMode.name)
                        .put("enabled", r.enabled)
                        .put("lastTriggeredMs", r.lastTriggeredMs)
                )
            }
        }

        internal fun parseRules(arr: JSONArray): List<AutomationRule> = buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim().ifBlank { "rule_$i" }
                val trig = runCatching { AutomationTrigger.valueOf(o.optString("trigger")) }.getOrNull() ?: continue
                val act = runCatching { AutomationAction.valueOf(o.optString("action")) }.getOrNull() ?: continue
                val mode = runCatching { PerformanceMode.valueOf(o.optString("mode", "HIGH")) }
                    .getOrDefault(PerformanceMode.HIGH)
                add(
                    AutomationRule(
                        id = id,
                        name = o.optString("name", "${trig.label} → ${act.label}").take(80),
                        trigger = trig,
                        action = act,
                        targetGamePkg = o.optString("pkg").takeIf { it.isNotBlank() },
                        thresholdValue = o.optInt("threshold", 20).coerceIn(5, 50),
                        targetPerformanceMode = mode,
                        enabled = o.optBoolean("enabled", true),
                        lastTriggeredMs = o.optLong("lastTriggeredMs", 0L)
                    )
                )
            }
        }
    }
}
