package dxcflix.optimizer.com.gaming

import android.content.Context
import android.net.Uri
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Sensitivity Studio profile manager.
 * Stores user-editable aim sensitivity reference profiles (General, Red Dot, 2x, 4x, Sniper)
 * with personal notes, per-game linking, and zero-permission SAF JSON export/import.
 * Note: These are personal reference profiles and never claim to modify game memory directly.
 */
class SensitivityManager(private val context: Context, private val log: Logger) {

    private val prefs = context.getSharedPreferences("dxc_sensitivity", Context.MODE_PRIVATE)
    private val _profiles = MutableStateFlow(load())
    val profiles: StateFlow<List<SensitivityProfile>> = _profiles

    fun find(id: String?): SensitivityProfile? = id?.let { target -> _profiles.value.find { it.id == target } }

    fun forGame(pkg: String): SensitivityProfile? = _profiles.value.find { it.linkedGamePkg == pkg }

    @Synchronized
    fun saveProfile(profile: SensitivityProfile) {
        val clean = profile.copy(
            name = profile.name.trim().ifBlank { "My Sensitivity" },
            general = profile.general.coerceIn(0, 200),
            redDot = profile.redDot.coerceIn(0, 200),
            scope2x = profile.scope2x.coerceIn(0, 200),
            scope4x = profile.scope4x.coerceIn(0, 200),
            sniperScope = profile.sniperScope.coerceIn(0, 200)
        )
        val next = listOf(clean) + _profiles.value.filterNot { it.id == clean.id }
        persist(next)
        _profiles.value = next
        log.log(Tag.TOUCH, Status.OK, "Saved sensitivity profile '${clean.name}'")
    }

    @Synchronized
    fun deleteProfile(id: String) {
        val next = _profiles.value.filterNot { it.id == id }
        persist(next)
        _profiles.value = next
        log.log(Tag.TOUCH, Status.OK, "Deleted sensitivity profile '$id'")
    }

    fun exportToJson(): String = serializeProfiles(_profiles.value)

    fun exportToUri(uri: Uri): Result<Int> = runCatching {
        val json = exportToJson()
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
        } ?: error("Could not open destination file for export.")
        log.log(Tag.TOUCH, Status.OK, "Exported ${_profiles.value.size} sensitivity profile(s)")
        _profiles.value.size
    }

    fun importFromJson(raw: String): Result<Int> = runCatching {
        val parsed = parseProfilesStrict(raw)
        require(parsed.isNotEmpty()) { "No valid sensitivity profiles found in JSON." }
        val merged = (parsed + _profiles.value).distinctBy { it.id }
        persist(merged)
        _profiles.value = merged
        log.log(Tag.TOUCH, Status.OK, "Imported ${parsed.size} sensitivity profile(s)")
        parsed.size
    }

    fun importFromUri(uri: Uri): Result<Int> = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
            ?: error("Could not read selected JSON file.")
        importFromJson(text).getOrThrow()
    }

    private fun load(): List<SensitivityProfile> {
        val raw = prefs.getString("profiles", null)
            ?: return defaultProfiles().also { persist(it) }
        return runCatching { parseProfilesStrict(raw) }.getOrDefault(defaultProfiles())
            .ifEmpty { defaultProfiles() }
    }

    private fun persist(list: List<SensitivityProfile>) {
        prefs.edit().putString("profiles", serializeProfiles(list)).apply()
    }

    companion object {
        fun defaultProfiles(): List<SensitivityProfile> = listOf(
            SensitivityProfile(
                id = "sens_ff_balanced",
                name = "Free Fire Balanced",
                general = 115,
                redDot = 105,
                scope2x = 95,
                scope4x = 85,
                sniperScope = 60,
                notes = "Starter reference for smooth close-to-mid tracking. Adjust in Free Fire Settings -> Sensitivity.",
                linkedGamePkg = GameLibraryManager.FREE_FIRE_PKG
            ),
            SensitivityProfile(
                id = "sens_ffmax_onetap",
                name = "Free Fire MAX High Control",
                general = 140,
                redDot = 120,
                scope2x = 105,
                scope4x = 90,
                sniperScope = 65,
                notes = "Higher swipe speed reference for Free Fire MAX.",
                linkedGamePkg = GameLibraryManager.FREE_FIRE_MAX_PKG
            )
        )

        internal fun serializeProfiles(list: List<SensitivityProfile>): String {
            val root = JSONObject().put("schema", "dxc_sensitivity_v1")
            val arr = JSONArray()
            list.forEach { p ->
                arr.put(
                    JSONObject()
                        .put("id", p.id)
                        .put("name", p.name)
                        .put("general", p.general)
                        .put("redDot", p.redDot)
                        .put("scope2x", p.scope2x)
                        .put("scope4x", p.scope4x)
                        .put("sniperScope", p.sniperScope)
                        .put("notes", p.notes)
                        .put("linkedGamePkg", p.linkedGamePkg.orEmpty())
                )
            }
            return root.put("profiles", arr).toString(2)
        }

        internal fun parseProfilesStrict(raw: String): List<SensitivityProfile> {
            val trimmed = raw.trim()
            val arr = if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed).getJSONArray("profiles")
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("name").trim()
                    if (name.isBlank()) continue
                    add(
                        SensitivityProfile(
                            id = o.optString("id").trim().ifBlank { "sens_${System.currentTimeMillis()}_$i" },
                            name = name,
                            general = o.optInt("general", 95).coerceIn(0, 200),
                            redDot = o.optInt("redDot", 90).coerceIn(0, 200),
                            scope2x = o.optInt("scope2x", 85).coerceIn(0, 200),
                            scope4x = o.optInt("scope4x", 78).coerceIn(0, 200),
                            sniperScope = o.optInt("sniperScope", 55).coerceIn(0, 200),
                            notes = o.optString("notes", ""),
                            linkedGamePkg = o.optString("linkedGamePkg").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }
    }
}
