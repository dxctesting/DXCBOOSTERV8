package dxcflix.optimizer.com

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dxcflix.optimizer.com.analytics.NetworkStabilityEngine
import dxcflix.optimizer.com.analytics.OverallHealthStatus
import dxcflix.optimizer.com.analytics.TelemetryAndThermalEngine
import dxcflix.optimizer.com.core.BatterySnapshot
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.gaming.GameLibraryManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3AnalyticsTest {

    @Test
    fun liveTimeline_capturesRealSamplesAndCapsRingBuffer() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)

        repeat(TelemetryAndThermalEngine.MAX_TIMELINE_POINTS + 5) {
            core.telemetryThermal.captureSample()
        }
        val samples = core.telemetryThermal.timeline.value
        assertEquals(TelemetryAndThermalEngine.MAX_TIMELINE_POINTS, samples.size)
        assertTrue(samples.last().cores >= 1)
        assertTrue(samples.last().ramUsedPercent in 0..100)
    }

    @Test
    fun sessionHistory2_recordsBeforeAfterPersistsDeletesAndClears() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)
        val pkg = GameLibraryManager.FREE_FIRE_PKG
        assertTrue(core.gameLibrary.addCustomGame("Free Fire", pkg).isSuccess)

        core.gameLibrary.recordSession(
            pkg = pkg,
            startedAtMs = 1_000_000L,
            endedAtMs = 1_120_000L,
            peakTempC = 41.2f,
            batteryBeforePercent = 82,
            batteryAfterPercent = 76,
            startTempC = 36.5f,
            thermalStatus = "Warm",
            ramFreeBeforeMb = 2400L,
            ramFreeAfterMb = 2100L,
            networkStatus = "Wi-Fi",
            avgLatencyMs = 34,
            floatingUsed = true
        )
        core.gameLibrary.recordSession(
            pkg = pkg,
            startedAtMs = 2_000_000L,
            endedAtMs = 2_060_000L,
            peakTempC = 39.0f,
            batteryBeforePercent = 75,
            batteryAfterPercent = 73,
            startTempC = 36.0f,
            thermalStatus = "Cool",
            ramFreeBeforeMb = 2500L,
            ramFreeAfterMb = 2300L,
            networkStatus = "Mobile Data",
            avgLatencyMs = null,
            floatingUsed = false
        )

        // Reload from SharedPreferences to verify full JSON persistence
        val reloaded = CoreEngine(ctx)
        val all = reloaded.gameLibrary.allSessionRecords()
        assertEquals(2, all.size)
        val latest = all.first()
        assertEquals("Free Fire", latest.gameName)
        assertEquals(75, latest.batteryBeforePercent)
        assertEquals(73, latest.batteryAfterPercent)
        assertFalse(latest.floatingUsed)

        val older = all.last()
        assertEquals(34, older.avgLatencyMs)
        assertTrue(older.floatingUsed)
        assertEquals(2400L, older.ramFreeBeforeMb)

        // Delete individual record
        reloaded.gameLibrary.deleteSessionRecord(pkg, older.id)
        assertEquals(1, reloaded.gameLibrary.allSessionRecords().size)

        // Clear all session history
        reloaded.gameLibrary.clearAllSessionHistory()
        assertTrue(reloaded.gameLibrary.allSessionRecords().isEmpty())
    }

    @Test
    fun networkStabilityMath_computesAccurateJitterAndPacketLoss() {
        val stable = NetworkStabilityEngine.computeJitterAndLoss(listOf(20, 22, 24, 20))
        assertEquals(4, stable.sent)
        assertEquals(4, stable.succeeded)
        assertEquals(20, stable.minMs)
        assertEquals(24, stable.maxMs)
        assertEquals(21, stable.avgMs)
        // diffs: |22-20|=2, |24-22|=2, |20-24|=4 -> avg = 8/3 = 2.666...
        assertEquals(8f / 3f, stable.jitterMs ?: -1f, 0.01f)
        assertEquals(0f, stable.lossPercent, 0.01f)
        assertEquals("Very Stable", stable.stabilityLabel)

        val lossy = NetworkStabilityEngine.computeJitterAndLoss(listOf(40, null, 60, null))
        assertEquals(4, lossy.sent)
        assertEquals(2, lossy.succeeded)
        assertEquals(50f, lossy.lossPercent, 0.01f)
        assertEquals(20f, lossy.jitterMs ?: -1f, 0.01f)
        assertEquals("Unstable (Packet Loss)", lossy.stabilityLabel)

        val offline = NetworkStabilityEngine.computeJitterAndLoss(listOf(null, null, null))
        assertEquals(0, offline.succeeded)
        assertNull(offline.avgMs)
        assertEquals(100f, offline.lossPercent, 0.01f)
        assertEquals("Unreachable", offline.stabilityLabel)
    }

    @Test
    fun networkOverlayConfig_defaultsOffAndPersistsCustomization() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)

        assertFalse(core.networkLab.overlayConfig.value.enabled)
        core.networkLab.updateOverlayConfig { it.copy(scale = 1.2f, alpha = 0.72f, lastX = 110, lastY = 260) }

        val reloaded = CoreEngine(ctx)
        assertFalse(reloaded.networkLab.overlayConfig.value.enabled)
        assertEquals(1.2f, reloaded.networkLab.overlayConfig.value.scale, 0.01f)
        assertEquals(0.72f, reloaded.networkLab.overlayConfig.value.alpha, 0.01f)
        assertEquals(110, reloaded.networkLab.overlayConfig.value.lastX)
        assertEquals(260, reloaded.networkLab.overlayConfig.value.lastY)
    }

    @Test
    fun safeThermalControl_triggersAppCoolingModeAndLowBatteryAlertSafely() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)
        core.telemetryThermal.updateAlertConfig {
            it.copy(
                monitoringEnabled = true,
                lowBatteryAlertPercent = 20,
                thermalAlertTempC = 40.0f,
                autoCoolingModeEnabled = true,
                notificationsEnabled = false
            )
        }

        // Cool & healthy
        val cool = core.telemetryThermal.evaluateBatteryAndThermal(
            bat = BatterySnapshot(75, 34.0f, 4120, "Discharging", "Unplugged", "Good"),
            thermalStatus = "Cool",
            thermalCode = 0
        )
        assertFalse(cool.isOverheating)
        assertFalse(cool.appCoolingModeActive)
        assertEquals(2_000L, core.telemetryThermal.recommendedPollIntervalMs())
        assertNull(core.telemetryThermal.lowBatteryBanner.value)

        // Overheating + low battery
        val hot = core.telemetryThermal.evaluateBatteryAndThermal(
            bat = BatterySnapshot(14, 42.5f, 3720, "Discharging", "Unplugged", "Good"),
            thermalStatus = "Hot",
            thermalCode = 3
        )
        assertTrue(hot.isOverheating)
        assertTrue(hot.appCoolingModeActive)
        assertNotNull(hot.activeAlertBanner)
        assertEquals(6_000L, core.telemetryThermal.recommendedPollIntervalMs())
        assertNotNull(core.telemetryThermal.lowBatteryBanner.value)
        assertTrue(hot.recommendations.isNotEmpty())
    }

    @Test
    fun storageBenchmarkDiagnosticsSensorsControllersAndHealthScan_workHonestly() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val core = CoreEngine(ctx)

        // Storage overview
        val storage = core.ramStorageBenchmark.readStorageOverview()
        assertTrue(storage.totalBytes >= 0L)
        assertTrue(storage.usedPercent in 0..100)

        // Real Performance Benchmark Before/After + export text (no fake FPS/score)
        core.ramStorageBenchmark.startBeforeBaseline(includeNetworkProbe = false)
        assertNotNull(core.ramStorageBenchmark.pendingBaseline.value)
        val record = core.ramStorageBenchmark.completeAfterComparison("Test Run", includeNetworkProbe = false)
        assertNull(core.ramStorageBenchmark.pendingBaseline.value)
        assertNotNull(record.after)
        assertTrue(record.fpsNote.contains("never fabricates FPS", ignoreCase = true))

        val exported = core.ramStorageBenchmark.exportBenchmarkReportText(record)
        assertTrue(exported.contains("BEFORE"))
        assertTrue(exported.contains("AFTER"))
        assertTrue(exported.contains("REAL DELTA"))

        // Reload benchmark persistence
        val reloaded = CoreEngine(ctx)
        assertTrue(reloaded.ramStorageBenchmark.benchmarks.value.any { it.id == record.id })

        // Sensor Lab lists all 4 primary sensors (marking missing ones honestly as unavailable)
        val sensors = core.diagnostics.enumerateSensors()
        assertEquals(4, sensors.count { it.isPrimary })

        // Controller Center returns real list without crashing
        val controllers = core.diagnostics.refreshControllers()
        assertNotNull(controllers)

        // One-Tap Health Scan produces qualitative status & persists history
        val scan = core.diagnostics.runOneTapHealthScan()
        assertTrue(scan.status in OverallHealthStatus.entries)
        assertTrue(scan.checks.size >= 8)
        assertTrue(CoreEngine(ctx).diagnostics.scanHistory.value.any { it.id == scan.id })
    }
}
