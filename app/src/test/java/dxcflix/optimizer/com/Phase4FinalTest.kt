package dxcflix.optimizer.com

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.gaming.SmartGameEntry
import dxcflix.optimizer.com.phase4.AccentPreset
import dxcflix.optimizer.com.phase4.AdvisorEngineUsed
import dxcflix.optimizer.com.phase4.AdvisorMode
import dxcflix.optimizer.com.phase4.AdvisorUiState
import dxcflix.optimizer.com.phase4.AutomationAction
import dxcflix.optimizer.com.phase4.AutomationRule
import dxcflix.optimizer.com.phase4.AutomationTrigger
import dxcflix.optimizer.com.phase4.FloatingAlertType
import dxcflix.optimizer.com.phase4.SurfaceTone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE])
class Phase4FinalTest {

    private fun core(): CoreEngine {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        return CoreEngine(ctx)
    }

    @Test
    fun automationStudioCrudAndFloatingColorAlertPriorityWork() = runBlocking {
        val engine = core()
        val rule = AutomationRule(
            id = "test_rule_1",
            name = "Thermal Red Alert",
            trigger = AutomationTrigger.THERMAL_HIGH,
            action = AutomationAction.SHOW_THERMAL_WARNING,
            thresholdValue = 40
        )
        engine.automation.createOrUpdateRule(rule)
        assertTrue(engine.automation.rules.value.any { it.id == "test_rule_1" })

        val testOutcome = engine.automation.testRuleManually(rule)
        assertTrue(testOutcome.outcome.isNotBlank())
        assertTrue(engine.automation.history.value.isNotEmpty())

        // Thermal Red must take top priority over Low Battery Amber and Network Cyan
        engine.automation.evaluateLiveConditions(
            batteryPercent = 15,
            tempC = 43.0f,
            networkUnstable = true,
            safeModeActive = false
        )
        assertEquals(FloatingAlertType.THERMAL_WARNING, engine.automation.activeAlert.value?.type)

        // When thermal cools, Low Battery Amber takes priority
        engine.automation.evaluateLiveConditions(
            batteryPercent = 15,
            tempC = 34.0f,
            networkUnstable = true,
            safeModeActive = false
        )
        assertEquals(FloatingAlertType.LOW_BATTERY, engine.automation.activeAlert.value?.type)

        engine.automation.deleteRule("test_rule_1")
        assertFalse(engine.automation.rules.value.any { it.id == "test_rule_1" })
    }

    @Test
    fun safeModeBlocksChangesAndResetsPreferencesCleanly() {
        val engine = core()
        val msg = engine.safeBackupShare.enableSafeMode()
        assertTrue(engine.safeBackupShare.safeMode.value.safeModeActive)
        assertTrue(engine.safeBackupShare.safeMode.value.displayChangesBlocked)
        assertTrue(msg.contains("Safe Mode ON"))

        engine.safeBackupShare.resetAppPreferences()
        assertEquals(PerformanceMode.BALANCED, engine.store.config.value.performanceMode)
        assertEquals(AccentPreset.DEFAULT_AMOLED_NEON, engine.themeStudio.config.value.accentPreset)

        engine.safeBackupShare.disableSafeMode()
        assertFalse(engine.safeBackupShare.safeMode.value.safeModeActive)
    }

    @Test
    fun backupExportRestoreAndProfileShareRejectExecutableScripts() {
        val engine = core()
        engine.store.update { it.copy(performanceMode = PerformanceMode.HIGH, renderScale = 90) }
        val backupJson = engine.safeBackupShare.createBackupJson(includeSessionHistory = false)
        assertTrue(backupJson.contains("dxcbooster_backup_v4"))

        val restored = engine.safeBackupShare.restoreFromBackupJson(backupJson)
        assertTrue(restored.isSuccess)

        val badRestore = engine.safeBackupShare.restoreFromBackupJson("""{"schema":"unknown_v0"}""")
        assertTrue(badRestore.isFailure)

        // Validated Profile Sharing round-trip
        val sampleGame = SmartGameEntry(
            pkg = "com.dts.freefireth",
            name = "Free Fire",
            performanceMode = PerformanceMode.HIGH,
            renderScale = 85,
            sensitivityNotes = "Gen 120, Red Dot 105"
        )
        val shareCode = engine.safeBackupShare.exportGameProfileCode(sampleGame)
        assertTrue(shareCode.startsWith("DXCPROFILE1:"))
        val imported = engine.safeBackupShare.importGameProfileCode(shareCode)
        assertTrue(imported.isSuccess)
        assertEquals(85, imported.getOrThrow().renderScale)

        // Security guard: strictly reject any shared profile containing script/shell fields
        val maliciousJson = """{"schema":"dxc_profile_v1","pkg":"com.dts.freefireth","script":"rm -rf /"}"""
        val blocked = engine.safeBackupShare.importGameProfileCode(maliciousJson)
        assertTrue(blocked.isFailure)
    }

    @Test
    fun reportStudioGeneratesValidPdfAndPng() {
        val engine = core()
        val pdfBytes = engine.reportStudio.generatePdfBytes()
        assertTrue(pdfBytes.size > 200)
        assertEquals("%PDF", String(pdfBytes.copyOfRange(0, 4), Charsets.US_ASCII))

        val pngRes = engine.reportStudio.exportSummaryPngCard()
        assertTrue(pngRes.isSuccess)
        assertTrue(pngRes.getOrThrow().file.exists())
        assertTrue(pngRes.getOrThrow().file.length() > 1000)
    }

    @Test
    fun themeStudioCloudSyncAndZeroDclPluginsWorkSafely() {
        val engine = core()
        // Default AMOLED Black + Neon Green preserved
        assertEquals(SurfaceTone.AMOLED_BLACK, engine.themeStudio.config.value.surfaceTone)
        assertEquals(AccentPreset.DEFAULT_AMOLED_NEON, engine.themeStudio.config.value.accentPreset)

        // Cloud Sync defaults to explicit opt-in OFF
        assertFalse(engine.cloudSync.config.value.consentGranted)

        // Plugin Architecture strictly rejects executable fields
        val maliciousManifest = """{"id":"bad.plug","name":"Bad","dex":"evil.dex"}"""
        assertTrue(engine.plugins.registerManifestJson(maliciousManifest).isFailure)

        // Valid declarative manifest requires user approval before enabling
        val goodManifest = """{"id":"dxc.custom.pack","name":"Custom HUD Pack","version":"1.0.0","declaredPermissions":["hud_layout_presets"]}"""
        assertTrue(engine.plugins.registerManifestJson(goodManifest).isSuccess)
        assertTrue(engine.plugins.setEnabled("dxc.custom.pack", true).isFailure)
        assertTrue(engine.plugins.approveAndEnable("dxc.custom.pack").isSuccess)
        assertTrue(engine.plugins.uninstall("dxc.custom.pack"))
    }

    @Test
    fun hybridAdvisorOfflineRuleEngineProvidesHonestBadgedOutput() = runBlocking {
        val engine = core()
        engine.advisor.setMode(AdvisorMode.OFFLINE_RULES)
        engine.advisor.analyze("Check thermal and RAM")
        val state = engine.advisor.state.value
        assertTrue(state is AdvisorUiState.Success)
        val ok = state as AdvisorUiState.Success
        assertEquals(AdvisorEngineUsed.OFFLINE_RULES, ok.engine)
        assertTrue(ok.recommendations.isNotEmpty())
        assertNotNull(ok.detailBody)
    }
}
