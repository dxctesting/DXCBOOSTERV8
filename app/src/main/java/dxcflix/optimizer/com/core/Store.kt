package dxcflix.optimizer.com.core

import android.content.Context
import android.os.Build
import dxcflix.optimizer.com.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

enum class Tier { STANDARD, HIGH, ULTRA }

enum class PerformanceMode { BALANCED, HIGH, PERFORMANCE }

enum class AppLanguage(val code: String, val shortLabel: String) {
    EN("en", "EN"),
    SI("si", "සිං")
}

enum class Dns(val label: String, val host: String?) {
    SYSTEM("System", null),
    CLOUDFLARE("Cloudflare", "one.one.one.one"),
    GOOGLE("Google", "dns.google")
}

/** Per-game optimization overrides applied during Performance Engine runs and Auto Game Session. */
data class GameProfile(
    val pkg: String,
    val mode: PerformanceMode = PerformanceMode.HIGH,
    val renderScale: Int = 100,
    val fpsCap: Int = 0,
    val enabled: Boolean = true
)

data class Config(
    val touch: Boolean = false,
    val tier: Tier = Tier.STANDARD,
    val ram: Boolean = false,
    val deepClean: Boolean = true,
    val perf: Boolean = false,
    val performanceMode: PerformanceMode = PerformanceMode.BALANCED,
    val targetRefreshHz: Float = 0f,
    val net: Boolean = false,
    val pro: Boolean = false,
    val thermal: Boolean = false,
    val autoSession: Boolean = false,
    val dns: Dns = Dns.SYSTEM,
    val renderScale: Int = 100,
    val fpsCap: Int = 0,
    val games: Set<String> = setOf("com.dts.freefireth", "com.dts.freefiremax"),
    val customApp: String = "",
    val added: Set<String> = emptySet(),
    val whitelist: Set<String> = setOf("com.whatsapp"),
    val includeSystem: Boolean = false,
    val language: AppLanguage = AppLanguage.EN,
    val gameProfiles: Map<String, GameProfile> = emptyMap()
)

class Store(context: Context) {

    private val prefs = context.getSharedPreferences("dxc", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<Config> = _config

    private fun load(): Config {
        val d = Config()
        fun bool(k: String, v: Boolean) = prefs.getBoolean(k, v)
        return Config(
            touch = bool("touch", false),
            tier = runCatching { Tier.valueOf(prefs.getString("tier", "")!!) }.getOrDefault(d.tier),
            ram = bool("ram", false),
            deepClean = bool("deep", true),
            perf = bool("perf", false),
            performanceMode = runCatching {
                PerformanceMode.valueOf(prefs.getString("performance_mode", "BALANCED")!!)
            }.getOrDefault(d.performanceMode),
            targetRefreshHz = prefs.getFloat("target_refresh_hz", 0f),
            net = bool("net", false),
            pro = bool("pro", false),
            thermal = bool("thermal", false),
            autoSession = bool("auto", false),
            dns = runCatching { Dns.valueOf(prefs.getString("dns", "")!!) }.getOrDefault(d.dns),
            renderScale = prefs.getInt("scale", 100),
            fpsCap = prefs.getInt("fps", 0),
            games = prefs.getStringSet("games", null)?.toSet() ?: d.games,
            customApp = prefs.getString("custom", "").orEmpty(),
            whitelist = prefs.getStringSet("whitelist", null)?.toSet() ?: d.whitelist,
            added = prefs.getStringSet("added", null)?.toSet() ?: emptySet(),
            includeSystem = bool("system", false),
            language = runCatching {
                AppLanguage.valueOf(prefs.getString("language", "EN")!!)
            }.getOrDefault(AppLanguage.EN),
            gameProfiles = parseGameProfiles(prefs.getString("game_profiles", "{}").orEmpty())
        )
    }

    @Synchronized
    fun update(change: (Config) -> Config) {
        var c = change(_config.value)
        // Every app ever picked with Add App stays protected.
        if (c.customApp.isNotBlank()) c = c.copy(added = c.added + c.customApp)
        prefs.edit()
            .putBoolean("touch", c.touch).putString("tier", c.tier.name)
            .putBoolean("ram", c.ram).putBoolean("deep", c.deepClean)
            .putBoolean("perf", c.perf).putString("performance_mode", c.performanceMode.name)
            .putFloat("target_refresh_hz", c.targetRefreshHz)
            .putBoolean("net", c.net).putBoolean("pro", c.pro)
            .putBoolean("thermal", c.thermal).putBoolean("auto", c.autoSession)
            .putString("dns", c.dns.name).putInt("scale", c.renderScale).putInt("fps", c.fpsCap)
            .putStringSet("games", c.games).putString("custom", c.customApp)
            .putStringSet("whitelist", c.whitelist).putStringSet("added", c.added)
            .putBoolean("system", c.includeSystem)
            .putString("language", c.language.name)
            .putString("game_profiles", serializeGameProfiles(c.gameProfiles))
            .apply()
        _config.value = c
    }

    fun upsertGameProfile(profile: GameProfile) {
        update { it.copy(gameProfiles = it.gameProfiles + (profile.pkg to profile)) }
    }

    fun removeGameProfile(pkg: String) {
        update { it.copy(gameProfiles = it.gameProfiles - pkg) }
    }

    // Commands this ROM rejected. A system or app update clears the list by changing the key.
    private val unsupportedKey = "unsupported:${Build.FINGERPRINT}:${BuildConfig.VERSION_CODE}"
    fun isUnsupported(script: String) = prefs.getStringSet(unsupportedKey, null)?.contains(script) == true

    fun addUnsupported(script: String) {
        val all = prefs.getStringSet(unsupportedKey, null).orEmpty() + script
        prefs.edit().putStringSet(unsupportedKey, all).apply()
    }

    fun forgetUnsupported() = prefs.edit().remove(unsupportedKey).apply()

    // Undo journal. commit() on purpose: it must be on disk before the system is changed.
    fun journal(): String = prefs.getString("journal", "{}")!!
    @android.annotation.SuppressLint("ApplySharedPref")
    fun saveJournal(json: String) {
        prefs.edit().putString("journal", json).commit()
    }

    companion object {
        internal fun parseGameProfiles(raw: String): Map<String, GameProfile> {
            if (raw.isBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(raw)
                buildMap {
                    obj.keys().forEach { pkg ->
                        val item = obj.optJSONObject(pkg) ?: return@forEach
                        val mode = runCatching {
                            PerformanceMode.valueOf(item.optString("mode", "HIGH"))
                        }.getOrDefault(PerformanceMode.HIGH)
                        put(
                            pkg,
                            GameProfile(
                                pkg = pkg,
                                mode = mode,
                                renderScale = item.optInt("renderScale", 100).coerceIn(50, 100),
                                fpsCap = item.optInt("fpsCap", 0).coerceAtLeast(0),
                                enabled = item.optBoolean("enabled", true)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyMap())
        }

        internal fun serializeGameProfiles(map: Map<String, GameProfile>): String {
            val root = JSONObject()
            map.forEach { (pkg, p) ->
                root.put(
                    pkg,
                    JSONObject()
                        .put("mode", p.mode.name)
                        .put("renderScale", p.renderScale)
                        .put("fpsCap", p.fpsCap)
                        .put("enabled", p.enabled)
                )
            }
            return root.toString()
        }
    }
}
