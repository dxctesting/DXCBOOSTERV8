package dxcflix.optimizer.com.phase4

import dxcflix.optimizer.com.core.PerformanceMode

// =============================================================================
// A. AUTOMATION STUDIO & NON-INTRUSIVE FLOATING COLOR ALERT INDICATORS
// =============================================================================
enum class AutomationTrigger(val label: String, val needsThreshold: Boolean = false, val needsGame: Boolean = false) {
    GAME_OPEN("When Selected Game Opens", needsGame = true),
    GAME_CLOSE("When Game Closes", needsGame = true),
    LOW_BATTERY("When Battery Drops Below %", needsThreshold = true),
    THERMAL_HIGH("When Battery Temp Reaches °C", needsThreshold = true),
    NETWORK_UNSTABLE("When Network Instability Detected")
}

enum class AutomationAction(val label: String, val requiredPermissionHint: String) {
    ACTIVATE_SAVED_PROFILE("Activate Saved Game Profile", "Shizuku (optional for shell tweaks)"),
    RESTORE_PREVIOUS_SETTINGS("Restore Saved Previous Settings", "None (restores DXCBOOSTER saved state)"),
    ENABLE_FLOATING_PANEL("Enable Floating Panel for Game", "Display Over Other Apps"),
    ENABLE_GAMING_FOCUS("Enable Gaming Focus (DND)", "Do Not Disturb Policy Access"),
    SELECT_PERFORMANCE_MODE("Select Chosen Performance Mode", "Shizuku (optional for shell mode)"),
    SHOW_LOW_BATTERY_WARNING("Show Low Battery Alert (Amber Wave)", "Notifications (optional)"),
    SHOW_THERMAL_WARNING("Show Thermal Warning (Red Wave)", "Notifications (optional)")
}

data class AutomationRule(
    val id: String,
    val name: String,
    val trigger: AutomationTrigger,
    val action: AutomationAction,
    val targetGamePkg: String? = null,
    val thresholdValue: Int = 20,
    val targetPerformanceMode: PerformanceMode = PerformanceMode.HIGH,
    val enabled: Boolean = true,
    val lastTriggeredMs: Long = 0L
)

data class AutomationHistoryEntry(
    val id: Long,
    val timestampMs: Long,
    val ruleName: String,
    val outcome: String,
    val success: Boolean
)

/**
 * Standardized non-intrusive gameplay alert colors shown on:
 * 1) Floating Edge Slide Bar glow
 * 2) Floating Drawer inner razor-thin bi-directional wave bar
 */
enum class FloatingAlertType(
    val colorHex: String,
    val titleEn: String,
    val titleSi: String,
    val descriptionEn: String,
    val descriptionSi: String
) {
    THERMAL_WARNING(
        colorHex = "#FF3B5C",
        titleEn = "Thermal / Overheat Alert",
        titleSi = "උෂ්ණත්ව අනතුරු ඇඟවීම (Thermal)",
        descriptionEn = "Battery or Android thermal status is elevated. App Cooling Mode reduces overhead safely.",
        descriptionSi = "දුරකථනයේ උෂ්ණත්වය ඉහළ ගොස් ඇත. ආරක්ෂිත App Cooling Mode ක්‍රියාත්මක වේ."
    ),
    LOW_BATTERY(
        colorHex = "#FFB800",
        titleEn = "Low Battery Warning",
        titleSi = "බැටරි අඩු අනතුරු ඇඟවීම (Low Battery)",
        descriptionEn = "Battery dropped below your configured warning threshold.",
        descriptionSi = "ඔබ සැකසූ සීමාවට වඩා බැටරි ප්‍රතිශතය අඩු වී ඇත."
    ),
    NETWORK_ALERT(
        colorHex = "#00F0FF",
        titleEn = "Network Instability / Latency",
        titleSi = "ජාල අස්ථාවරතාව (Network Alert)",
        descriptionEn = "Test endpoint latency spikes, jitter, or offline state detected.",
        descriptionSi = "ජාල ප්‍රමාදය හෝ සම්බන්ධතාවයේ අස්ථාවරතාවක් හඳුනාගෙන ඇත."
    ),
    PROFILE_BOOST_ACTIVE(
        colorHex = "#39FF14",
        titleEn = "Game Profile / Automation Active",
        titleSi = "Game Profile / Automation සක්‍රීයයි",
        descriptionEn = "Your saved game profile, preset, or automation rule was applied.",
        descriptionSi = "ඔබගේ Game Profile හෝ Automation නීතිය සාර්ථකව ක්‍රියාත්මක විය."
    ),
    FOCUS_DND_ACTIVE(
        colorHex = "#C06BFF",
        titleEn = "Gaming Focus (DND) Active",
        titleSi = "Gaming Focus (DND) සක්‍රීයයි",
        descriptionEn = "Do Not Disturb Focus mode is active and will auto-restore after gaming.",
        descriptionSi = "Gaming Focus DND සක්‍රීය කර ඇත; ක්‍රීඩාවෙන් පසු පෙර තත්ත්වයට පත්වේ."
    )
}

data class FloatingAlertSignal(
    val type: FloatingAlertType,
    val message: String,
    val triggeredAtMs: Long = System.currentTimeMillis()
)

// =============================================================================
// D. SAFE MODE & RECOVERY CENTER
// =============================================================================
data class SafeModeState(
    val safeModeActive: Boolean = false,
    val displayChangesBlocked: Boolean = false,
    val lastSafeActionNote: String = ""
)

// =============================================================================
// H. THEME STUDIO (Preserves Loved AMOLED Black + Vivid Neon Defaults!)
// =============================================================================
enum class AccentPreset(val label: String, val colorLong: Long) {
    DEFAULT_AMOLED_NEON("Default Neon Green", 0xFF39FF14),
    ELECTRIC_CYAN("Electric Cyan", 0xFF00F0FF),
    HYPER_PURPLE("Hyper Purple", 0xFFC06BFF),
    SOLAR_ORANGE("Solar Orange", 0xFFFF8A00),
    VOLT_YELLOW("Volt Yellow", 0xFFFFE11A),
    PLASMA_PINK("Plasma Pink", 0xFFFF3B82)
}

enum class CardStyleMode(val label: String) {
    LIQUID_GLASS("Liquid Glass"),
    OUTLINED_AMOLED("Crisp Outline"),
    DEEP_OBSIDIAN("Deep Obsidian")
}

enum class AnimationIntensity(val label: String, val speedMultiplier: Float) {
    SMOOTH("Smooth iOS 27", 1.0f),
    REDUCED("Reduced", 0.5f),
    OFF("Minimal / Battery", 0.0f)
}

enum class SurfaceTone(val label: String) {
    AMOLED_BLACK("AMOLED Black (Default)"),
    MIDNIGHT_SLATE("Midnight Slate"),
    FROST_LIGHT("Soft Light Glass")
}

data class ThemeStudioConfig(
    val accentPreset: AccentPreset = AccentPreset.DEFAULT_AMOLED_NEON,
    val glassTransparency: Float = 0.84f,
    val cardStyle: CardStyleMode = CardStyleMode.LIQUID_GLASS,
    val animationIntensity: AnimationIntensity = AnimationIntensity.SMOOTH,
    val floatingOpacity: Float = 0.92f,
    val surfaceTone: SurfaceTone = SurfaceTone.AMOLED_BLACK
)

// =============================================================================
// I. DXC CLOUD SYNC – OPTIONAL FUTURE MODULE (Privacy-Controlled, Zero Paywall)
// =============================================================================
data class CloudSyncConfig(
    val consentGranted: Boolean = false,
    val syncProfiles: Boolean = true,
    val syncHudLayouts: Boolean = true,
    val syncAutomationRules: Boolean = true,
    val syncThemeSettings: Boolean = true,
    val includeSessionHistory: Boolean = false,
    val lastLocalExportMs: Long = 0L
)

// =============================================================================
// J. DXC PLUGIN ARCHITECTURE – DECLARATIVE SAFE EXTENSIONS (Zero DCL)
// =============================================================================
data class PluginManifest(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val minAppVersionCode: Int,
    val maxAppVersionCode: Int,
    val declaredPermissions: List<String>,
    val approvedByUser: Boolean = false,
    val enabled: Boolean = false,
    val builtIn: Boolean = false
) {
    fun isCompatible(currentVersionCode: Int): Boolean =
        currentVersionCode in minAppVersionCode..maxAppVersionCode
}

data class PluginLogEntry(
    val timestampMs: Long,
    val pluginId: String,
    val message: String
)

// =============================================================================
// K. HYBRID PERFORMANCE ADVISOR (Live Gemini AI + Instant Offline Rule Engine)
// =============================================================================
enum class AdvisorMode(val label: String) {
    AUTO_HYBRID("Auto (Gemini + Offline)"),
    GEMINI_AI("Gemini AI"),
    OFFLINE_RULES("Offline Rule Engine")
}

enum class AdvisorEngineUsed(val badgeLabel: String) {
    GEMINI_AI("Live Gemini AI (Firebase AI Logic)"),
    OFFLINE_RULES("Offline Rule-Based Engine")
}

sealed interface AdvisorUiState {
    data object Idle : AdvisorUiState
    data class Loading(val statusText: String) : AdvisorUiState
    data class Streaming(val engine: AdvisorEngineUsed, val text: String) : AdvisorUiState
    data class Success(
        val engine: AdvisorEngineUsed,
        val headline: String,
        val recommendations: List<String>,
        val detailBody: String,
        val fallbackNote: String? = null
    ) : AdvisorUiState
    data class Error(val message: String) : AdvisorUiState
}
