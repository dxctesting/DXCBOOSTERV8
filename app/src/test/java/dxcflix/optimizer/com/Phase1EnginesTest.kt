package dxcflix.optimizer.com

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dxcflix.optimizer.com.core.AppLanguage
import dxcflix.optimizer.com.core.DeviceCapabilityEngine
import dxcflix.optimizer.com.core.GameProfile
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.Store
import dxcflix.optimizer.com.module.ModuleCompatibility
import dxcflix.optimizer.com.module.ModuleFormat
import dxcflix.optimizer.com.module.ModuleZipValidator
import dxcflix.optimizer.com.shell.ShellScriptValidator
import dxcflix.optimizer.com.shell.ShizukuDiagnostics
import dxcflix.optimizer.com.shell.ShizukuManager
import dxcflix.optimizer.com.shell.ShizukuState
import dxcflix.optimizer.com.ui.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase1EnginesTest {

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun shellValidator_acceptsValidNonRootScript() {
        val script = """
            #!/system/bin/sh
            if [ -n "ok" ]; then
              id
              dumpsys battery
            fi
        """.trimIndent()
        val report = ShellScriptValidator.validate(script)
        assertTrue(report.validSyntax)
        assertTrue(report.hasShebang)
        assertFalse(report.requiresRootLikely)
        assertFalse(report.hasDangerousPatterns)
    }

    @Test
    fun shellValidator_catchesSyntaxErrorsAndRootAndDangerousCommands() {
        val bad = """
            if [ 1 -eq 1 ]; then
              echo "unclosed
              su -c "echo performance > /sys/devices/system/cpu/cpu0/cpufreq/scaling_governor"
              rm -rf /
        """.trimIndent()
        val report = ShellScriptValidator.validate(bad)
        assertFalse(report.validSyntax)
        assertTrue(report.requiresRootLikely)
        assertTrue(report.hasDangerousPatterns)
    }

    @Test
    fun moduleZipValidator_acceptsValidDxcJsonWithSafeWebUi() {
        val manifest = """
            {
              "id": "dxc.sample.helper",
              "name": "Sample Shell Helper",
              "version": "1.0.0",
              "author": "DXCFLIX STUDIO",
              "description": "Applies supported Android shell checks.",
              "privilege": "shell",
              "webUi": "webroot/index.html",
              "actions": [
                {
                  "id": "check_id",
                  "title": "Check UID",
                  "type": "button",
                  "commandOn": "id"
                },
                {
                  "id": "anim_toggle",
                  "title": "Fast Animations",
                  "type": "toggle",
                  "commandOn": "settings put global animator_duration_scale 0.5",
                  "commandOff": "settings put global animator_duration_scale 1.0"
                }
              ]
            }
        """.trimIndent()
        val zip = buildZip(
            mapOf(
                "dxc-module.json" to manifest.toByteArray(),
                "webroot/index.html" to "<html><body>OK</body></html>".toByteArray()
            )
        )
        val result = ModuleZipValidator.inspect("sample.zip", ByteArrayInputStream(zip), currentApi = 35)
        assertTrue(result.archiveSafe)
        assertTrue(result.canInstall)
        assertEquals(ModuleFormat.DXC_JSON, result.format)
        assertEquals(ModuleCompatibility.COMPATIBLE, result.compatibility)
        assertTrue(result.hasSafeWebUi)
        assertEquals(2, result.manifest?.actions?.size)
    }

    @Test
    fun moduleZipValidator_allowsLargeMediaAssetsOver5Mb() {
        val manifest = """
            {
              "id": "dxc.large.media",
              "name": "Gaming Performance Tweak",
              "version": "2.0.0",
              "author": "DXCFLIX STUDIO",
              "description": "Includes a 6 MB banner PNG.",
              "privilege": "shell",
              "actions": [
                { "id": "boost", "title": "Apply", "type": "button", "commandOn": "id" }
              ]
            }
        """.trimIndent()
        val sixMbPng = ByteArray(6 * 1024 * 1024) { (it % 251).toByte() }
        val zip = buildZip(
            mapOf(
                "Ceshmir.png" to sixMbPng,
                "dxc-module.json" to manifest.toByteArray()
            )
        )
        val result = ModuleZipValidator.inspect("Gaming-Performance tweak.zip", ByteArrayInputStream(zip), currentApi = 35)
        assertTrue(result.archiveSafe)
        assertTrue(result.canInstall)
        assertEquals(ModuleCompatibility.COMPATIBLE, result.compatibility)
        assertTrue(result.totalBytes > 6L * 1024L * 1024L)
    }

    @Test
    fun moduleZipValidator_blocksZipSlipPathTraversal() {
        val zip = buildZip(
            mapOf(
                "../escape.sh" to "echo pwned".toByteArray(),
                "dxc-module.json" to """{"id":"bad","name":"Bad"}""".toByteArray()
            )
        )
        val result = ModuleZipValidator.inspect("evil.zip", ByteArrayInputStream(zip), currentApi = 35)
        assertFalse(result.archiveSafe)
        assertFalse(result.canInstall)
        assertTrue(result.securityErrors.any { it.contains("traversal", ignoreCase = true) })
    }

    @Test
    fun moduleZipValidator_blocksExecutableDexAndSoBinaries() {
        val zip = buildZip(
            mapOf(
                "dxc-module.json" to """{"id":"bin","name":"Binary"}""".toByteArray(),
                "lib/arm64-v8a/libhack.so" to byteArrayOf(0x7f, 0x45, 0x4c, 0x46)
            )
        )
        val result = ModuleZipValidator.inspect("bin.zip", ByteArrayInputStream(zip), currentApi = 35)
        assertFalse(result.archiveSafe)
        assertFalse(result.canInstall)
    }

    @Test
    fun moduleZipValidator_marksMagiskModulePropHonestlyAsIncompatible() {
        val prop = """
            id=magisk_tweak
            name=Root Kernel Tweak
            version=v2.1
            author=Someone
            description=Requires root system overlay
        """.trimIndent()
        val zip = buildZip(
            mapOf(
                "module.prop" to prop.toByteArray(),
                "service.sh" to "#!/system/bin/sh\nsu -c id".toByteArray(),
                "system/etc/test.conf" to "x=1".toByteArray()
            )
        )
        val result = ModuleZipValidator.inspect("magisk.zip", ByteArrayInputStream(zip), currentApi = 35)
        assertTrue(result.archiveSafe)
        assertEquals(ModuleFormat.MAGISK_PROP, result.format)
        assertEquals(ModuleCompatibility.INCOMPATIBLE, result.compatibility)
        assertEquals("Root Kernel Tweak", result.manifest?.name)
        assertFalse(result.hasSafeWebUi)
    }

    @Test
    fun shizukuUnsupportedDetection_distinguishesRootFromShellUid() {
        val reason = ShizukuManager.detectUnsupportedReason(
            script = "su -c 'cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_governor'",
            exitCode = 127,
            out = "",
            err = "sh: su: not found",
            isRoot = false
        )
        assertNotNull(reason)
        assertTrue(reason!!.contains("UID 0", ignoreCase = true))
    }

    @Test
    fun deviceCapabilityMatrix_reportsDynamicSupportAccurately() {
        val diag = ShizukuDiagnostics(
            state = ShizukuState.CONNECTED,
            installed = true,
            binderAlive = true,
            permissionGranted = true,
            serverUid = 2000,
            serverVersion = 13,
            userServiceBound = true,
            privilegeSummary = "Android Shell UID 2000",
            guidance = "Ready"
        )
        val features = DeviceCapabilityEngine.buildFeatureMatrix(diag, listOf(60f, 120f), apiLevel = 34)
        assertTrue(features.first { it.id == "game_mode" }.supported)
        assertTrue(features.first { it.id == "high_refresh" }.supported)
        assertFalse(features.first { it.id == "root_kernel" }.supported)
    }

    @Test
    fun store_persistsPerGameProfilesAndLanguageToggle() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = Store(context)
        val profile = GameProfile("com.dts.freefireth", PerformanceMode.PERFORMANCE, renderScale = 80, fpsCap = 90, enabled = true)
        store.upsertGameProfile(profile)
        store.update { it.copy(language = AppLanguage.SI) }

        val reloaded = Store(context).config.value
        assertEquals(AppLanguage.SI, reloaded.language)
        assertEquals(profile, reloaded.gameProfiles["com.dts.freefireth"])
        assertTrue(stringsFor(AppLanguage.SI).shizukuGuideTitle.isNotBlank())
        assertTrue(stringsFor(AppLanguage.EN).shizukuGuideTitle.isNotBlank())
    }
}
