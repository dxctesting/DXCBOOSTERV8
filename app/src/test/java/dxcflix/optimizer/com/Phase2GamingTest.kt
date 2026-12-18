package dxcflix.optimizer.com

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.Tier
import dxcflix.optimizer.com.gaming.FloatingMode
import dxcflix.optimizer.com.gaming.GameLibraryManager
import dxcflix.optimizer.com.gaming.GameSort
import dxcflix.optimizer.com.gaming.HudLayout
import dxcflix.optimizer.com.gaming.HudLayoutStore
import dxcflix.optimizer.com.gaming.HudWidgetItem
import dxcflix.optimizer.com.gaming.HudWidgetType
import dxcflix.optimizer.com.gaming.SensitivityManager
import dxcflix.optimizer.com.gaming.SensitivityProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2GamingTest {

    @Test
    fun gameLibrary_prioritizesFreeFireAndPersistsSmartProfiles() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)

        assertTrue(core.gameLibrary.addCustomGame("Random Racer", "com.studio.racer").isSuccess)
        assertTrue(core.gameLibrary.addCustomGame("Free Fire MAX", GameLibraryManager.FREE_FIRE_MAX_PKG).isSuccess)
        assertTrue(core.gameLibrary.addCustomGame("Free Fire", GameLibraryManager.FREE_FIRE_PKG).isSuccess)
        assertTrue(core.gameLibrary.addCustomGame("Bad Pkg", "not_a_pkg").isFailure)

        val sorted = core.gameLibrary.filterAndSort("", GameSort.PRIORITY)
        assertEquals(GameLibraryManager.FREE_FIRE_PKG, sorted[0].pkg)
        assertEquals(GameLibraryManager.FREE_FIRE_MAX_PKG, sorted[1].pkg)

        // Default floating must strictly be OFF, and default mode FULL when enabled
        assertFalse(sorted[0].floating.enabled)
        assertEquals(FloatingMode.FULL, sorted[0].floating.mode)

        // Persist per-game Smart Profile changes across reload
        core.gameLibrary.upsert(
            sorted[0].copy(
                isFavorite = true,
                performanceMode = PerformanceMode.PERFORMANCE,
                touchPreset = Tier.ULTRA,
                sensitivityNotes = "120Hz smooth aim"
            )
        )
        val reloaded = CoreEngine(ctx).gameLibrary.find(GameLibraryManager.FREE_FIRE_PKG)
        assertNotNull(reloaded)
        assertTrue(reloaded!!.isFavorite)
        assertEquals(PerformanceMode.PERFORMANCE, reloaded.performanceMode)
        assertEquals(Tier.ULTRA, reloaded.touchPreset)
        assertEquals("120Hz smooth aim", reloaded.sensitivityNotes)
    }

    @Test
    fun hudLayoutStore_clampsBoundsPersistsLayoutsAndAssignsToGame() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)

        val custom = HudLayout(
            id = "layout_test_pro",
            name = "Pro Esports HUD",
            widgets = listOf(
                HudWidgetItem("w1", HudWidgetType.BATTERY_TEMP, x = 2.5f, y = -1.0f, scale = 5.0f, alpha = 0.05f),
                HudWidgetItem("w2", HudWidgetType.NETWORK_LATENCY, x = 0.4f, y = 0.5f, scale = 1.1f, alpha = 0.9f)
            )
        )
        core.hudLayouts.saveLayout(custom)

        val reloaded = HudLayoutStore(ctx, core.logger).find("layout_test_pro")
        assertEquals("Pro Esports HUD", reloaded.name)
        assertEquals(2, reloaded.widgets.size)
        assertTrue(reloaded.widgets[0].x in 0f..0.85f)
        assertTrue(reloaded.widgets[0].y in 0f..0.85f)
        assertTrue(reloaded.widgets[0].scale in 0.7f..1.5f)
        assertTrue(reloaded.widgets[0].alpha in 0.25f..1.0f)
    }

    @Test
    fun floatingActivation_enforcesDefaultOffAndPermissionAndGameScope() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)

        // Non-game package must always be blocked
        val nonGame = core.sessionDetector.checkFloatingEligibility("com.android.settings")
        assertFalse(nonGame.allowed)

        // Tracked game with default OFF must be blocked
        core.gameLibrary.addCustomGame("Free Fire", GameLibraryManager.FREE_FIRE_PKG)
        val defaultOff = core.sessionDetector.checkFloatingEligibility(GameLibraryManager.FREE_FIRE_PKG)
        assertFalse(defaultOff.allowed)
        assertTrue(defaultOff.reason.contains("OFF", ignoreCase = true))

        // Enabling floating without Overlay permission must still be blocked cleanly (never crash)
        core.gameLibrary.updateFloatingConfig(GameLibraryManager.FREE_FIRE_PKG) { it.copy(enabled = true) }
        val noOverlayPerm = core.sessionDetector.checkFloatingEligibility(GameLibraryManager.FREE_FIRE_PKG)
        assertFalse(noOverlayPerm.allowed)
        assertTrue(noOverlayPerm.reason.contains("permission", ignoreCase = true))
    }

    @Test
    fun gamingFocus_blocksSilentlyChangingDndWithoutPermission() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)

        val res = core.gamingFocus.enableDnd(GameLibraryManager.FREE_FIRE_PKG, "Free Fire", strictAlarmsOnly = true)
        assertFalse(res.applied)
        assertTrue(res.permissionMissing)
    }

    @Test
    fun sensitivityStudio_exportsAndImportsJsonCleanly() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)

        val profile = SensitivityProfile(
            id = "sens_ff_custom",
            name = "OneTap Rush",
            general = 165,
            redDot = 140,
            scope2x = 120,
            scope4x = 100,
            sniperScope = 70,
            notes = "Fast close range",
            linkedGamePkg = GameLibraryManager.FREE_FIRE_PKG
        )
        core.sensitivity.saveProfile(profile)
        val exported = core.sensitivity.exportToJson()

        val manager2 = SensitivityManager(ctx, core.logger)
        val importRes = manager2.importFromJson(exported)
        assertTrue(importRes.isSuccess)
        val loaded = manager2.find("sens_ff_custom")
        assertNotNull(loaded)
        assertEquals(165, loaded!!.general)
        assertEquals(70, loaded.sniperScope)

        // Malformed JSON rejected safely
        assertTrue(manager2.importFromJson("{invalid json").isFailure)
    }

    @Test
    fun gameSessionDetector_recordsRealSessionDurationAndPeakTemp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)

        core.gameLibrary.addCustomGame("Free Fire", GameLibraryManager.FREE_FIRE_PKG)
        val session = core.sessionDetector.startTrackedSession(GameLibraryManager.FREE_FIRE_PKG)
        assertEquals(GameLibraryManager.FREE_FIRE_PKG, session.pkg)
        core.sessionDetector.updatePeakTemp(41.5f)

        val record = core.sessionDetector.endTrackedSession("Test complete")
        assertNotNull(record)
        assertEquals(41.5f, record!!.peakTempC, 0.01f)
        assertTrue(record.durationMs >= 1_000L)
    }

    @Test
    fun edgeTabConfig_persistsSideAndVerticalAnchorSafely() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)

        core.gameLibrary.addCustomGame("Free Fire", GameLibraryManager.FREE_FIRE_PKG)
        core.gameLibrary.updateFloatingConfig(GameLibraryManager.FREE_FIRE_PKG) {
            it.copy(enabled = true, mode = FloatingMode.FULL, edgeRight = false, edgeY = 410)
        }

        val reloaded = CoreEngine(ctx).gameLibrary.find(GameLibraryManager.FREE_FIRE_PKG)
        assertNotNull(reloaded)
        assertTrue(reloaded!!.floating.enabled)
        assertEquals(FloatingMode.FULL, reloaded.floating.mode)
        assertFalse(reloaded.floating.edgeRight)
        assertEquals(410, reloaded.floating.edgeY)

        // Backwards compatibility: legacy JSON missing edgeRight / edgeY loads safe defaults
        val legacyJson = """[{"pkg":"com.dts.freefiremax","name":"Free Fire MAX","floating":{"enabled":true,"mode":"COMPACT"}}]"""
        val parsed = GameLibraryManager.parseEntries(legacyJson)
        assertEquals(1, parsed.size)
        assertTrue(parsed[0].floating.edgeRight)
        assertEquals(260, parsed[0].floating.edgeY)
        assertEquals(FloatingMode.EDGE_HIDDEN.label, "Edge Tab")
    }
}
