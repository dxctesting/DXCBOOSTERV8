package dxcflix.optimizer.com.gaming

import android.content.Context
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists multiple Custom HUD Layouts (widgets, normalized canvas positions, sizes, transparency).
 * Only supports real Android telemetry widget types.
 */
class HudLayoutStore(context: Context, private val log: Logger) {

    private val prefs = context.getSharedPreferences("dxc_hud_layouts", Context.MODE_PRIVATE)
    private val _layouts = MutableStateFlow(load())
    val layouts: StateFlow<List<HudLayout>> = _layouts

    fun find(id: String): HudLayout =
        _layouts.value.find { it.id == id } ?: _layouts.value.firstOrNull() ?: defaultLayouts().first()

    @Synchronized
    fun saveLayout(layout: HudLayout) {
        val clamped = layout.copy(
            name = layout.name.trim().ifBlank { "Custom HUD" },
            widgets = layout.widgets.map { w ->
                w.copy(
                    x = w.x.coerceIn(0f, 0.85f),
                    y = w.y.coerceIn(0f, 0.85f),
                    scale = w.scale.coerceIn(0.7f, 1.5f),
                    alpha = w.alpha.coerceIn(0.25f, 1.0f)
                )
            }
        )
        val next = _layouts.value.filterNot { it.id == clamped.id } + clamped
        persist(next)
        _layouts.value = next
        log.log(Tag.HUD, Status.OK, "Saved HUD layout '${clamped.name}' (${clamped.widgets.size} widgets)")
    }

    @Synchronized
    fun createLayout(name: String, baseWidgets: List<HudWidgetItem> = defaultCleanWidgets()): HudLayout {
        val id = "layout_${System.currentTimeMillis()}"
        val created = HudLayout(id = id, name = name.trim().ifBlank { "Custom HUD" }, widgets = baseWidgets)
        saveLayout(created)
        return created
    }

    @Synchronized
    fun deleteLayout(id: String): Boolean {
        if (_layouts.value.size <= 1) return false
        val next = _layouts.value.filterNot { it.id == id }
        persist(next)
        _layouts.value = next
        log.log(Tag.HUD, Status.OK, "Deleted HUD layout '$id'")
        return true
    }

    private fun load(): List<HudLayout> {
        val raw = prefs.getString("layouts", null) ?: return defaultLayouts().also { persist(it) }
        val parsed = parseLayouts(raw)
        return parsed.ifEmpty { defaultLayouts().also { persist(it) } }
    }

    private fun persist(list: List<HudLayout>) {
        prefs.edit().putString("layouts", serializeLayouts(list)).apply()
    }

    companion object {
        fun defaultCleanWidgets(): List<HudWidgetItem> = listOf(
            HudWidgetItem("w_bat_temp", HudWidgetType.BATTERY_TEMP, x = 0.04f, y = 0.06f, scale = 1.0f, alpha = 0.88f),
            HudWidgetItem("w_ram", HudWidgetType.RAM_INFO, x = 0.36f, y = 0.06f, scale = 1.0f, alpha = 0.88f),
            HudWidgetItem("w_timer", HudWidgetType.SESSION_TIMER, x = 0.68f, y = 0.06f, scale = 1.0f, alpha = 0.88f),
            HudWidgetItem("w_net", HudWidgetType.NETWORK_STATUS, x = 0.04f, y = 0.78f, scale = 0.95f, alpha = 0.85f)
        )

        fun defaultFullWidgets(): List<HudWidgetItem> = listOf(
            HudWidgetItem("w_bat", HudWidgetType.BATTERY_PERCENT, x = 0.04f, y = 0.05f, scale = 0.95f, alpha = 0.90f),
            HudWidgetItem("w_temp", HudWidgetType.BATTERY_TEMP, x = 0.34f, y = 0.05f, scale = 0.95f, alpha = 0.90f),
            HudWidgetItem("w_therm", HudWidgetType.THERMAL_STATUS, x = 0.65f, y = 0.05f, scale = 0.95f, alpha = 0.90f),
            HudWidgetItem("w_ram", HudWidgetType.RAM_INFO, x = 0.04f, y = 0.42f, scale = 0.95f, alpha = 0.86f),
            HudWidgetItem("w_lat", HudWidgetType.NETWORK_LATENCY, x = 0.65f, y = 0.42f, scale = 0.95f, alpha = 0.86f),
            HudWidgetItem("w_net", HudWidgetType.NETWORK_STATUS, x = 0.04f, y = 0.78f, scale = 0.95f, alpha = 0.86f),
            HudWidgetItem("w_time", HudWidgetType.SESSION_TIMER, x = 0.65f, y = 0.78f, scale = 0.95f, alpha = 0.86f)
        )

        fun defaultLayouts(): List<HudLayout> = listOf(
            HudLayout("layout_ff_clean", "Free Fire Clean", defaultCleanWidgets()),
            HudLayout("layout_full_telemetry", "Full Telemetry", defaultFullWidgets())
        )

        internal fun serializeLayouts(list: List<HudLayout>): String {
            val arr = JSONArray()
            list.forEach { l ->
                val wArr = JSONArray().apply {
                    l.widgets.forEach { w ->
                        put(
                            JSONObject()
                                .put("id", w.id)
                                .put("type", w.type.name)
                                .put("x", w.x.toDouble())
                                .put("y", w.y.toDouble())
                                .put("scale", w.scale.toDouble())
                                .put("alpha", w.alpha.toDouble())
                                .put("visible", w.visible)
                        )
                    }
                }
                arr.put(
                    JSONObject()
                        .put("id", l.id)
                        .put("name", l.name)
                        .put("widgets", wArr)
                )
            }
            return arr.toString()
        }

        internal fun parseLayouts(raw: String): List<HudLayout> = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val name = o.optString("name").trim()
                    if (id.isBlank()) continue
                    val widgets = buildList {
                        o.optJSONArray("widgets")?.let { wArr ->
                            for (j in 0 until wArr.length()) {
                                val w = wArr.optJSONObject(j) ?: continue
                                val type = runCatching { HudWidgetType.valueOf(w.optString("type")) }.getOrNull() ?: continue
                                add(
                                    HudWidgetItem(
                                        id = w.optString("id", "w_${i}_$j"),
                                        type = type,
                                        x = w.optDouble("x", 0.05).toFloat().coerceIn(0f, 0.85f),
                                        y = w.optDouble("y", 0.08).toFloat().coerceIn(0f, 0.85f),
                                        scale = w.optDouble("scale", 1.0).toFloat().coerceIn(0.7f, 1.5f),
                                        alpha = w.optDouble("alpha", 0.88).toFloat().coerceIn(0.25f, 1.0f),
                                        visible = w.optBoolean("visible", true)
                                    )
                                )
                            }
                        }
                    }
                    add(HudLayout(id = id, name = name.ifBlank { "HUD Layout" }, widgets = widgets))
                }
            }
        }.getOrDefault(emptyList())
    }
}
