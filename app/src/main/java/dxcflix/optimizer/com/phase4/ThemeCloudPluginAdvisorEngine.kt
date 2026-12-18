package dxcflix.optimizer.com.phase4

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import dxcflix.optimizer.com.BuildConfig
import dxcflix.optimizer.com.analytics.NetworkStabilityEngine
import dxcflix.optimizer.com.analytics.RamStorageBenchmarkEngine
import dxcflix.optimizer.com.analytics.TelemetryAndThermalEngine
import dxcflix.optimizer.com.core.DeviceCapabilityEngine
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

// =============================================================================
// H. THEME STUDIO STORE (Preserves AMOLED Black + Vivid Neon Defaults!)
// =============================================================================
class ThemeStudioStore(context: Context, private val log: Logger) {
    private val prefs = context.getSharedPreferences("dxc_theme_studio_v1", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<ThemeStudioConfig> = _config

    fun update(transform: (ThemeStudioConfig) -> ThemeStudioConfig) {
        val raw = transform(_config.value)
        val clamped = raw.copy(
            glassTransparency = raw.glassTransparency.coerceIn(0.45f, 0.96f),
            floatingOpacity = raw.floatingOpacity.coerceIn(0.40f, 1.0f)
        )
        _config.value = clamped
        prefs.edit().putString("theme_json", exportJson(clamped).toString()).apply()
    }

    fun resetToDefault() {
        val def = ThemeStudioConfig()
        _config.value = def
        prefs.edit().putString("theme_json", exportJson(def).toString()).apply()
        log.log(Tag.DEVICE, Status.OK, "Theme Studio reset to default AMOLED Black + Vivid Neon")
    }

    fun exportJson(cfg: ThemeStudioConfig = _config.value): JSONObject = JSONObject()
        .put("accentPreset", cfg.accentPreset.name)
        .put("glassTransparency", cfg.glassTransparency.toDouble())
        .put("cardStyle", cfg.cardStyle.name)
        .put("animationIntensity", cfg.animationIntensity.name)
        .put("floatingOpacity", cfg.floatingOpacity.toDouble())
        .put("surfaceTone", cfg.surfaceTone.name)

    fun importJson(obj: JSONObject) {
        val accent = runCatching { AccentPreset.valueOf(obj.optString("accentPreset")) }
            .getOrDefault(AccentPreset.DEFAULT_AMOLED_NEON)
        val card = runCatching { CardStyleMode.valueOf(obj.optString("cardStyle")) }
            .getOrDefault(CardStyleMode.LIQUID_GLASS)
        val anim = runCatching { AnimationIntensity.valueOf(obj.optString("animationIntensity")) }
            .getOrDefault(AnimationIntensity.SMOOTH)
        val surface = runCatching { SurfaceTone.valueOf(obj.optString("surfaceTone")) }
            .getOrDefault(SurfaceTone.AMOLED_BLACK)
        update {
            ThemeStudioConfig(
                accentPreset = accent,
                glassTransparency = obj.optDouble("glassTransparency", 0.84).toFloat(),
                cardStyle = card,
                animationIntensity = anim,
                floatingOpacity = obj.optDouble("floatingOpacity", 0.92).toFloat(),
                surfaceTone = surface
            )
        }
    }

    private fun load(): ThemeStudioConfig = runCatching {
        val raw = prefs.getString("theme_json", null) ?: return ThemeStudioConfig()
        val o = JSONObject(raw)
        ThemeStudioConfig(
            accentPreset = runCatching { AccentPreset.valueOf(o.optString("accentPreset")) }
                .getOrDefault(AccentPreset.DEFAULT_AMOLED_NEON),
            glassTransparency = o.optDouble("glassTransparency", 0.84).toFloat().coerceIn(0.45f, 0.96f),
            cardStyle = runCatching { CardStyleMode.valueOf(o.optString("cardStyle")) }
                .getOrDefault(CardStyleMode.LIQUID_GLASS),
            animationIntensity = runCatching { AnimationIntensity.valueOf(o.optString("animationIntensity")) }
                .getOrDefault(AnimationIntensity.SMOOTH),
            floatingOpacity = o.optDouble("floatingOpacity", 0.92).toFloat().coerceIn(0.40f, 1.0f),
            surfaceTone = runCatching { SurfaceTone.valueOf(o.optString("surfaceTone")) }
                .getOrDefault(SurfaceTone.AMOLED_BLACK)
        )
    }.getOrDefault(ThemeStudioConfig())
}

// =============================================================================
// I. DXC CLOUD SYNC – OPTIONAL PRIVACY-CONTROLLED ARCHITECTURE (Zero Paywall)
// =============================================================================
class CloudSyncArchitectureStore(context: Context, private val log: Logger) {
    private val prefs = context.getSharedPreferences("dxc_cloud_sync_v1", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<CloudSyncConfig> = _config

    fun update(transform: (CloudSyncConfig) -> CloudSyncConfig) {
        val next = transform(_config.value)
        _config.value = next
        prefs.edit()
            .putBoolean("consent", next.consentGranted)
            .putBoolean("profiles", next.syncProfiles)
            .putBoolean("hud", next.syncHudLayouts)
            .putBoolean("auto", next.syncAutomationRules)
            .putBoolean("theme", next.syncThemeSettings)
            .putBoolean("sessions", next.includeSessionHistory)
            .putLong("last_export", next.lastLocalExportMs)
            .apply()
        log.log(Tag.BACKUP, Status.OK, "Cloud Sync preferences updated (opt-in consent=${next.consentGranted})")
    }

    fun markLocalBundlePrepared() {
        update { it.copy(lastLocalExportMs = System.currentTimeMillis()) }
    }

    private fun load(): CloudSyncConfig = CloudSyncConfig(
        consentGranted = prefs.getBoolean("consent", false),
        syncProfiles = prefs.getBoolean("profiles", true),
        syncHudLayouts = prefs.getBoolean("hud", true),
        syncAutomationRules = prefs.getBoolean("auto", true),
        syncThemeSettings = prefs.getBoolean("theme", true),
        includeSessionHistory = prefs.getBoolean("sessions", false),
        lastLocalExportMs = prefs.getLong("last_export", 0L)
    )
}

// =============================================================================
// J. DXC PLUGIN ARCHITECTURE – DECLARATIVE SAFE EXTENSIONS (Strictly Zero DCL)
// =============================================================================
class PluginRegistryEngine(context: Context, private val log: Logger) {
    private val prefs = context.getSharedPreferences("dxc_plugins_v1", Context.MODE_PRIVATE)
    private val _plugins = MutableStateFlow(loadPlugins())
    val plugins: StateFlow<List<PluginManifest>> = _plugins

    private val _logs = MutableStateFlow<List<PluginLogEntry>>(emptyList())
    val logs: StateFlow<List<PluginLogEntry>> = _logs

    fun approveAndEnable(pluginId: String): Result<String> = runCatching {
        val target = _plugins.value.find { it.id == pluginId } ?: error("Plugin not found.")
        require(target.isCompatible(BuildConfig.VERSION_CODE)) {
            "Incompatible plugin '${target.name}' (requires app code ${target.minAppVersionCode}..${target.maxAppVersionCode})."
        }
        val next = _plugins.value.map {
            if (it.id == pluginId) it.copy(approvedByUser = true, enabled = true) else it
        }
        persist(next)
        appendLog(pluginId, "User approved declared permissions (${target.declaredPermissions.joinToString()}) & enabled plugin.")
        "Enabled '${target.name}'"
    }

    fun setEnabled(pluginId: String, enabled: Boolean): Result<String> = runCatching {
        val target = _plugins.value.find { it.id == pluginId } ?: error("Plugin not found.")
        if (enabled) {
            require(target.approvedByUser) { "Explicit user permission approval required before enabling." }
            require(target.isCompatible(BuildConfig.VERSION_CODE)) { "Plugin is incompatible with app version ${BuildConfig.VERSION_CODE}." }
        }
        val next = _plugins.value.map { if (it.id == pluginId) it.copy(enabled = enabled) else it }
        persist(next)
        appendLog(pluginId, if (enabled) "Plugin enabled." else "Plugin disabled.")
        "${target.name} ${if (enabled) "ON" else "OFF"}"
    }

    /** Registers a declarative JSON plugin manifest (NEVER loads .dex, .jar, .so, or executable code). */
    fun registerManifestJson(rawJson: String): Result<PluginManifest> = runCatching {
        require(rawJson.length <= 32_000) { "Manifest exceeds 32 KB limit." }
        val o = JSONObject(rawJson)
        val forbidden = listOf("dex", "jar", "so", "apk", "binary", "url", "script", "shell", "command")
        for (k in forbidden) {
            require(!o.has(k)) { "Rejected: Declarative plugins cannot include executable field '$k'." }
        }
        val id = o.getString("id").trim()
        require(Regex("^[a-z0-9._-]{3,48}$").matches(id)) { "Invalid plugin id '$id'." }
        val name = o.getString("name").trim().take(60)
        require(name.isNotBlank()) { "Plugin name required." }
        val perms = buildList {
            o.optJSONArray("declaredPermissions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val p = arr.optString(i).trim()
                    if (p.isNotBlank()) add(p.take(40))
                }
            }
        }.ifEmpty { listOf("read_telemetry_summary") }

        val manifest = PluginManifest(
            id = id,
            name = name,
            version = o.optString("version", "1.0.0").take(20),
            author = o.optString("author", "Community").take(40),
            description = o.optString("description", "Declarative DXC extension").take(200),
            minAppVersionCode = o.optInt("minAppVersionCode", 1).coerceAtLeast(1),
            maxAppVersionCode = o.optInt("maxAppVersionCode", 999).coerceAtLeast(1),
            declaredPermissions = perms,
            approvedByUser = false,
            enabled = false,
            builtIn = false
        )
        val next = _plugins.value.filterNot { it.id == id } + manifest
        persist(next)
        appendLog(id, "Registered declarative manifest v${manifest.version} (pending user approval).")
        manifest
    }

    fun uninstall(pluginId: String): Boolean {
        val target = _plugins.value.find { it.id == pluginId } ?: return false
        val next = _plugins.value.filterNot { it.id == pluginId }
        persist(next)
        appendLog(pluginId, "Uninstalled plugin '${target.name}'.")
        return true
    }

    private fun appendLog(pluginId: String, msg: String) {
        _logs.value = (listOf(PluginLogEntry(System.currentTimeMillis(), pluginId, msg)) + _logs.value).take(50)
        log.log(Tag.PLUGIN, Status.OK, "[$pluginId] $msg")
    }

    private fun persist(list: List<PluginManifest>) {
        _plugins.value = list
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("version", p.version)
                    .put("author", p.author)
                    .put("description", p.description)
                    .put("minAppVersionCode", p.minAppVersionCode)
                    .put("maxAppVersionCode", p.maxAppVersionCode)
                    .put("declaredPermissions", JSONArray(p.declaredPermissions))
                    .put("approvedByUser", p.approvedByUser)
                    .put("enabled", p.enabled)
                    .put("builtIn", p.builtIn)
            )
        }
        prefs.edit().putString("plugins_json", arr.toString()).apply()
    }

    private fun loadPlugins(): List<PluginManifest> {
        val raw = prefs.getString("plugins_json", null)
        if (raw.isNullOrBlank()) return defaultBuiltInPlugins()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val perms = buildList {
                        o.optJSONArray("declaredPermissions")?.let { pa ->
                            for (j in 0 until pa.length()) add(pa.optString(j))
                        }
                    }
                    add(
                        PluginManifest(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            version = o.optString("version", "1.0.0"),
                            author = o.optString("author", "DXCFLIX STUDIO"),
                            description = o.optString("description", ""),
                            minAppVersionCode = o.optInt("minAppVersionCode", 1),
                            maxAppVersionCode = o.optInt("maxAppVersionCode", 999),
                            declaredPermissions = perms,
                            approvedByUser = o.optBoolean("approvedByUser", false),
                            enabled = o.optBoolean("enabled", false),
                            builtIn = o.optBoolean("builtIn", false)
                        )
                    )
                }
            }.ifEmpty { defaultBuiltInPlugins() }
        }.getOrDefault(defaultBuiltInPlugins())
    }

    companion object {
        fun defaultBuiltInPlugins(): List<PluginManifest> = listOf(
            PluginManifest(
                id = "dxc.telemetry.thermal_guard_pack",
                name = "Thermal Guard Alert Pack",
                version = "1.0.0",
                author = "DXCFLIX STUDIO",
                description = "Declarative rule pack tuning thermal color-wave sensitivity & safe cooling notifications.",
                minAppVersionCode = 8,
                maxAppVersionCode = 99,
                declaredPermissions = listOf("read_battery_temp", "read_thermal_status", "floating_color_wave"),
                approvedByUser = true,
                enabled = true,
                builtIn = true
            ),
            PluginManifest(
                id = "dxc.hud.esports_presets",
                name = "Esports HUD Presets Pack",
                version = "1.0.0",
                author = "DXCFLIX STUDIO",
                description = "Declarative HUD widget positioning presets for clean 4-finger & 2-finger screen layouts.",
                minAppVersionCode = 8,
                maxAppVersionCode = 99,
                declaredPermissions = listOf("hud_layout_presets"),
                approvedByUser = false,
                enabled = false,
                builtIn = true
            )
        )
    }
}

// =============================================================================
// K. HYBRID PERFORMANCE ADVISOR (Live Gemini AI via Firebase AI Logic + Instant Offline Rule Engine)
// =============================================================================
class HybridPerformanceAdvisor(
    private val capabilities: DeviceCapabilityEngine,
    private val telemetryThermal: TelemetryAndThermalEngine,
    private val networkLab: NetworkStabilityEngine,
    private val ramStorageBenchmark: RamStorageBenchmarkEngine,
    private val log: Logger
) {
    private val _mode = MutableStateFlow(AdvisorMode.AUTO_HYBRID)
    val mode: StateFlow<AdvisorMode> = _mode

    private val _state = MutableStateFlow<AdvisorUiState>(AdvisorUiState.Idle)
    val state: StateFlow<AdvisorUiState> = _state

    // Lazy Firebase AI Logic models — never initialized eagerly at app start
    private val primaryModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    fun setMode(next: AdvisorMode) {
        _mode.value = next
    }

    suspend fun analyze(customQuestion: String = "") {
        val currentMode = _mode.value
        if (currentMode == AdvisorMode.OFFLINE_RULES) {
            _state.value = runOfflineRuleAdvisor(customQuestion, fallbackNote = null)
            log.log(Tag.ADVISOR, Status.OK, "Generated Offline Rule-Based recommendations")
            return
        }

        _state.value = AdvisorUiState.Loading("Collecting real device telemetry & contacting Gemini AI…")
        val prompt = buildRealTelemetryPrompt(customQuestion)

        try {
            val aiText = runGeminiWithFailover(prompt) { streamed ->
                _state.value = AdvisorUiState.Streaming(AdvisorEngineUsed.GEMINI_AI, streamed)
            }
            val parsedBullets = aiText.lines()
                .map { it.trim() }
                .filter { it.startsWith("-") || it.startsWith("•") || it.matches(Regex("^\\d+\\..*")) }
                .map { it.removePrefix("-").removePrefix("•").trim() }
                .take(6)

            _state.value = AdvisorUiState.Success(
                engine = AdvisorEngineUsed.GEMINI_AI,
                headline = "Gemini AI Performance Analysis",
                recommendations = parsedBullets.ifEmpty { listOf("See full live Gemini analysis below.") },
                detailBody = aiText.trim(),
                fallbackNote = null
            )
            log.log(Tag.ADVISOR, Status.OK, "Gemini AI Performance Advisor completed (${aiText.length} chars)")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = e.message?.take(120) ?: e.javaClass.simpleName
            log.log(Tag.ADVISOR, Status.WARN, "Gemini AI unavailable ($reason)")
            if (currentMode == AdvisorMode.AUTO_HYBRID) {
                _state.value = runOfflineRuleAdvisor(
                    customQuestion,
                    fallbackNote = "Auto-switched to Offline Rule Engine (Gemini unavailable: $reason)"
                )
            } else {
                _state.value = AdvisorUiState.Error(
                    "Gemini AI unavailable ($reason). Tap 'Offline Rule Engine' or 'Auto' for instant local analysis."
                )
            }
        }
    }

    private suspend fun runGeminiWithFailover(
        prompt: String,
        onPartial: (String) -> Unit
    ): String {
        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                val acc = StringBuilder()
                primaryModel.generateContentStream(prompt).collect { chunk ->
                    val piece = chunk.text ?: return@collect
                    acc.append(piece)
                    onPartial(acc.toString())
                }
                acc.toString().also { if (it.isBlank()) error("Empty Gemini response") }
            }
        } catch (e: TimeoutCancellationException) {
            streamFallbackModel(prompt, onPartial)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isTransientFailure(e)) {
                streamFallbackModel(prompt, onPartial)
            } else {
                throw e
            }
        }
    }

    private suspend fun streamFallbackModel(
        prompt: String,
        onPartial: (String) -> Unit
    ): String = withTimeout(FALLBACK_TIMEOUT_MS) {
        val acc = StringBuilder()
        fallbackModel.generateContentStream(prompt).collect { chunk ->
            val piece = chunk.text ?: return@collect
            acc.append(piece)
            onPartial(acc.toString())
        }
        acc.toString().also { if (it.isBlank()) error("Empty fallback Gemini response") }
    }

    private fun isTransientFailure(e: Throwable): Boolean = when (e) {
        is TimeoutCancellationException,
        is RequestTimeoutException,
        is QuotaExceededException -> true
        is ServerException -> {
            val msg = e.message.orEmpty()
            listOf("429", "503", "504", "UNAVAILABLE", "RESOURCE_EXHAUSTED", "overloaded")
                .any { msg.contains(it, ignoreCase = true) }
        }
        else -> false
    }

    private fun buildRealTelemetryPrompt(customQuestion: String): String {
        val cap = capabilities.capabilities.value
        val bat = telemetryThermal.battery.value
        val thermState = telemetryThermal.thermalState.value
        val net = networkLab.snapshot.value
        val storage = ramStorageBenchmark.storageOverview.value
        val lastNet = networkLab.history.value.firstOrNull()
        val extra = customQuestion.trim().take(240)
        val thermalLabel = thermState.thermalStatus.ifBlank { cap.thermalStatus }

        return buildString {
            appendLine("You are the DXCBOOSTER safe non-root Android gaming performance advisor.")
            appendLine("Rules: Be 100% honest. Never claim root hacks, thermal bypasses, fake FPS boosts, or carrier ping hacks.")
            appendLine("Give 4 to 6 short, actionable bullet points based strictly on these real measurements:")
            appendLine("- Device: ${cap.manufacturer} ${cap.model}, Android ${cap.androidVersion} (API ${cap.apiLevel})")
            appendLine("- RAM: ${String.format(Locale.US, "%.2f", cap.ramAvailGb)} GB free / ${String.format(Locale.US, "%.2f", cap.ramTotalGb)} GB total (${cap.ramFreePercent}% free)")
            appendLine("- Refresh Rate: ${cap.activeRefreshHz.toInt()} Hz (max ${cap.supportedRefreshRates.maxOrNull()?.toInt() ?: 60} Hz)")
            appendLine("- Battery: ${if (bat.percent >= 0) "${bat.percent}%" else "Unavailable"} (${bat.chargingStatus}), Temp: ${if (bat.tempC > 0f) String.format(Locale.US, "%.1f°C", bat.tempC) else "Unavailable"}, Thermal: $thermalLabel")
            appendLine("- Storage: ${String.format(Locale.US, "%.1f", storage.availableGb)} GB free / ${String.format(Locale.US, "%.1f", storage.totalGb)} GB total")
            appendLine("- Network: ${net.transportType} (${if (net.connected) "Online" else "Offline"})" +
                (lastNet?.avgLatencyMs?.let { ", Endpoint Test RTT: ${it}ms, Loss: ${lastNet.packetLossPercent.toInt()}%" } ?: ""))
            if (extra.isNotBlank()) {
                appendLine("- User Question: $extra")
            }
        }
    }

    /** Deterministic, instant, 100% honest offline rule engine (explicitly badged as Offline Rule-Based). */
    fun runOfflineRuleAdvisor(customQuestion: String = "", fallbackNote: String? = null): AdvisorUiState.Success {
        val cap = capabilities.capabilities.value
        val bat = telemetryThermal.battery.value
        val thermState = telemetryThermal.thermalState.value
        val net = networkLab.snapshot.value
        val storage = ramStorageBenchmark.storageOverview.value
        val lastNet = networkLab.history.value.firstOrNull()
        val tips = mutableListOf<String>()

        val freeRamRatio = if (cap.ramTotalGb > 0f) cap.ramAvailGb / cap.ramTotalGb else 0.5f
        val availGbStr = String.format(Locale.US, "%.2f GB", cap.ramAvailGb)
        val totalGbStr = String.format(Locale.US, "%.2f GB", cap.ramTotalGb)
        when {
            freeRamRatio < 0.22f -> tips += "RAM Pressure High ($availGbStr free): Run Deep Force Stop before launching heavy games and prefer Balanced Gaming preset."
            freeRamRatio < 0.38f -> tips += "Moderate RAM Headroom ($availGbStr free): Close unused social/browser apps and protect only essential messaging apps in Whitelist."
            else -> tips += "Healthy RAM Headroom ($availGbStr free / $totalGbStr): Ready for High Gaming or Performance Gaming preset."
        }

        val temp = bat.tempC
        val thermalLabel = thermState.thermalStatus.ifBlank { cap.thermalStatus }
        when {
            temp >= 42.0f -> tips += "Elevated Battery Temp (${String.format(Locale.US, "%.1f°C", temp)}): Avoid charging while gaming, remove thick case, and keep Balanced preset with App Cooling Mode active."
            temp >= 38.5f -> tips += "Warm Thermal Envelope (${String.format(Locale.US, "%.1f°C", temp)}): Lower screen brightness slightly and avoid sustained Performance preset if device warms further."
            thermState.thermalCode >= 2 || thermState.isOverheating -> tips += "Android Thermal Status is '$thermalLabel': Allow a 5-minute cooldown; DXCBOOSTER never bypasses Android thermal protection."
            else -> tips += "Thermal Status Normal (${if (temp > 0f) String.format(Locale.US, "%.1f°C", temp) else thermalLabel}): Safe to use High or Performance preset."
        }

        val isCharging = bat.chargingStatus.contains("Charging", ignoreCase = true)
        if (bat.percent in 1..20 && !isCharging) {
            tips += "Low Battery (${bat.percent}%): Enable Balanced Gaming preset and Low Battery Amber Wave alert to prevent sudden power throttling."
        } else if (isCharging && temp >= 38f) {
            tips += "Charging While Gaming: Fast charging adds heat; unplug during ranked matches if battery is above 60%."
        }

        val maxHz = cap.supportedRefreshRates.maxOrNull() ?: 60f
        if (maxHz > 60f && cap.activeRefreshHz < maxHz) {
            tips += "Display Refresh Rate (${cap.activeRefreshHz.toInt()} Hz vs ${maxHz.toInt()} Hz max): Use High Gaming preset to request ${maxHz.toInt()} Hz when Shizuku is active."
        }

        if (storage.availableGb < 5.0f) {
            tips += "Low Free Storage (${String.format(Locale.US, "%.1f GB", storage.availableGb)} free): Keep at least 10% storage free to prevent shader-cache stalls."
        }

        if (!net.connected) {
            tips += "Network Offline: Connect to stable 5 GHz Wi-Fi or strong 4G/5G before online matches."
        } else if (lastNet != null && ((lastNet.avgLatencyMs ?: 0) > 120 || lastNet.packetLossPercent > 3f)) {
            tips += "Endpoint Stability Warning (${lastNet.avgLatencyMs ?: 0}ms, ${lastNet.packetLossPercent.toInt()}% loss): Switch closer to router or toggle Airplane Mode briefly. Note: Test endpoint RTT differs from game servers."
        }

        val detail = buildString {
            appendLine("Analyzed Real Device Snapshot:")
            appendLine("• Device: ${cap.manufacturer} ${cap.model} (Android ${cap.androidVersion})")
            appendLine("• RAM: $availGbStr free / $totalGbStr (${cap.ramFreePercent}% free)")
            appendLine("• Battery: ${if (bat.percent >= 0) "${bat.percent}%" else "N/A"} · Temp: ${if (temp > 0f) String.format(Locale.US, "%.1f°C", temp) else "N/A"} · Thermal: $thermalLabel")
            appendLine("• Network: ${net.transportType} · Storage Free: ${String.format(Locale.US, "%.1f GB", storage.availableGb)}")
            if (customQuestion.isNotBlank()) {
                appendLine("• Note: Offline Rule Engine uses deterministic local telemetry rules. Switch to Gemini AI when online for custom Q&A.")
            }
        }

        return AdvisorUiState.Success(
            engine = AdvisorEngineUsed.OFFLINE_RULES,
            headline = "Offline Smart Performance Report",
            recommendations = tips,
            detailBody = detail.trim(),
            fallbackNote = fallbackNote
        )
    }

    companion object {
        private const val PRIMARY_MODEL = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
    }
}
