package dxcflix.optimizer.com.core

import android.content.Context
import dxcflix.optimizer.com.module.ModuleManager
import dxcflix.optimizer.com.shell.ShellEngine
import dxcflix.optimizer.com.shell.ShizukuManager

/**
 * Central modular application engine wiring independent subsystems with clean separation
 * between UI, business logic, system services, and local storage.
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

    fun refreshRuntimeStatus() {
        shizuku.refresh()
        permissions.refresh()
    }
}
