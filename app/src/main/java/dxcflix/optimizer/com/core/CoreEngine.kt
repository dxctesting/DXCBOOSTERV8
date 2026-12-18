package dxcflix.optimizer.com.core

import android.content.Context
import dxcflix.optimizer.com.analytics.DiagnosticsSensorsControllerEngine
import dxcflix.optimizer.com.analytics.NetworkStabilityEngine
import dxcflix.optimizer.com.analytics.RamStorageBenchmarkEngine
import dxcflix.optimizer.com.analytics.TelemetryAndThermalEngine
import dxcflix.optimizer.com.gaming.GameLibraryManager
import dxcflix.optimizer.com.gaming.GameSessionDetector
import dxcflix.optimizer.com.gaming.GamingFocusManager
import dxcflix.optimizer.com.gaming.HudLayoutStore
import dxcflix.optimizer.com.gaming.SensitivityManager
import dxcflix.optimizer.com.module.ModuleManager
import dxcflix.optimizer.com.phase4.AutomationEngine
import dxcflix.optimizer.com.phase4.CloudSyncArchitectureStore
import dxcflix.optimizer.com.phase4.HybridPerformanceAdvisor
import dxcflix.optimizer.com.phase4.PluginRegistryEngine
import dxcflix.optimizer.com.phase4.ReportStudioEngine
import dxcflix.optimizer.com.phase4.SafeModeBackupShareEngine
import dxcflix.optimizer.com.phase4.ThemeStudioStore
import dxcflix.optimizer.com.shell.ShellEngine
import dxcflix.optimizer.com.shell.ShizukuManager

/**
 * Central modular application engine wiring Phase 1, Phase 2, Phase 3 & Phase 4 independent subsystems
 * with clean separation between UI, business logic, system services, and local storage.
 */
class CoreEngine(context: Context) {
    val logger = Logger(context)
    val store = Store(context)
    val packages = Packages(context)
    val shizuku = ShizukuManager(context)
    val permissions = PermissionManager(context, shizuku, logger)
    val deviceCapabilities = DeviceCapabilityEngine(context, shizuku, logger)
    val shellEngine = ShellEngine(context, shizuku, logger)
    val moduleManager = ModuleManager(context, shizuku, logger)
    val performanceEngine = Booster(context, shizuku, store, logger, packages)

    // Phase 2 modular subsystems
    val gameLibrary = GameLibraryManager(context, packages, store, shizuku, logger)
    val hudLayouts = HudLayoutStore(context, logger)
    val sensitivity = SensitivityManager(context, logger)
    val gamingFocus = GamingFocusManager(context, permissions, logger)
    val sessionDetector = GameSessionDetector(context, shizuku, permissions, gameLibrary, gamingFocus, logger)

    // Phase 3 analytics, network, thermal, storage, benchmark & diagnostics subsystems
    val telemetryThermal = TelemetryAndThermalEngine(context, permissions, sessionDetector, logger)
    val networkLab = NetworkStabilityEngine(context, logger)
    val ramStorageBenchmark = RamStorageBenchmarkEngine(
        context, packages, permissions, store, shizuku, networkLab, logger
    )
    val diagnostics = DiagnosticsSensorsControllerEngine(
        context, deviceCapabilities, permissions, shizuku, telemetryThermal, networkLab, ramStorageBenchmark, logger
    )

    // Phase 4 automation, safe mode, backup/share, reports, theme studio, cloud/plugins & hybrid advisor
    val themeStudio = ThemeStudioStore(context, logger)
    val automation = AutomationEngine(
        context, permissions, shizuku, gameLibrary, gamingFocus, performanceEngine, telemetryThermal, logger
    )
    val safeBackupShare = SafeModeBackupShareEngine(
        context, store, performanceEngine, gameLibrary, hudLayouts, sensitivity,
        gamingFocus, automation, shellEngine, moduleManager, themeStudio, logger
    )
    val reportStudio = ReportStudioEngine(
        context, deviceCapabilities, gameLibrary, telemetryThermal, networkLab, ramStorageBenchmark, diagnostics, logger
    )
    val cloudSync = CloudSyncArchitectureStore(context, logger)
    val plugins = PluginRegistryEngine(context, logger)
    val advisor = HybridPerformanceAdvisor(
        deviceCapabilities, telemetryThermal, networkLab, ramStorageBenchmark, logger
    )

    fun refreshRuntimeStatus() {
        shizuku.refresh()
        permissions.refresh()
        networkLab.refreshSnapshot()
    }
}
