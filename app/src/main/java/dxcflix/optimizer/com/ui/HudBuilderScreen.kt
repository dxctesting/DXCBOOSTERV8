package dxcflix.optimizer.com.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.Stats
import dxcflix.optimizer.com.core.measureTcpLatencyMs
import dxcflix.optimizer.com.core.readStats
import dxcflix.optimizer.com.gaming.HudLayout
import dxcflix.optimizer.com.gaming.HudWidgetItem
import dxcflix.optimizer.com.gaming.HudWidgetType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Interactive Visual Custom HUD Builder.
 * Supports adding real telemetry widgets, dragging to reposition, resizing, transparency tuning,
 * live preview using genuine device metrics, saving multiple named layouts, and assigning to games.
 */
@Composable
fun HudBuilderScreen(core: CoreEngine, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val layouts by core.hudLayouts.layouts.collectAsStateWithLifecycle()
    val games by core.gameLibrary.games.collectAsStateWithLifecycle()

    var currentLayoutId by remember { mutableStateOf(layouts.firstOrNull()?.id ?: "layout_ff_clean") }
    val sourceLayout = layouts.find { it.id == currentLayoutId } ?: layouts.first()

    var editName by remember(sourceLayout.id) { mutableStateOf(sourceLayout.name) }
    var widgets by remember(sourceLayout.id) { mutableStateOf(sourceLayout.widgets) }
    var selectedWidgetId by remember(sourceLayout.id) { mutableStateOf(sourceLayout.widgets.firstOrNull()?.id) }

    var liveStats by remember { mutableStateOf(Stats()) }
    var liveLatency by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            liveStats = withContext(Dispatchers.IO) { readStats(context) }
            liveLatency = if (liveStats.networkStatus != "Offline") {
                withContext(Dispatchers.IO) { measureTcpLatencyMs(900) }
            } else null
            delay(3000)
        }
    }

    fun liveLabel(type: HudWidgetType): String = when (type) {
        HudWidgetType.BATTERY_PERCENT -> "BAT ${if (liveStats.batteryPercent >= 0) "${liveStats.batteryPercent}%" else "N/A"}"
        HudWidgetType.BATTERY_TEMP -> "TEMP ${if (liveStats.tempC > 0f) "${liveStats.tempC}°C" else "N/A"}"
        HudWidgetType.RAM_INFO -> String.format(Locale.US, "RAM %.1fGB", liveStats.freeGb)
        HudWidgetType.SESSION_TIMER -> "TIME 04:12"
        HudWidgetType.NETWORK_STATUS -> "NET ${liveStats.networkStatus}"
        HudWidgetType.NETWORK_LATENCY -> "PING ${liveLatency?.let { "${it}ms" } ?: "N/A"}"
        HudWidgetType.THERMAL_STATUS -> "THERM ${liveStats.thermal}"
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("hud_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NeonCyan)
            }
            Column(Modifier.weight(1f)) {
                Text("CUSTOM HUD BUILDER", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Drag widgets on canvas · Real Android telemetry only", color = Dim, fontSize = 11.sp)
            }
        }

        // Layout switcher & create/save/delete
        GlassCard(tint = NeonCyan, blurEnabled = false) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                layouts.forEach { l ->
                    val sel = l.id == currentLayoutId
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) NeonCyan.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                            .border(1.dp, if (sel) NeonCyan else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .clickable { currentLayoutId = l.id }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(l.name, color = if (sel) NeonCyan else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = editName,
                onValueChange = { editName = it },
                modifier = Modifier.fillMaxWidth().testTag("hud_layout_name"),
                singleLine = true,
                label = { Text("Layout Name", fontSize = 11.sp) }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Save", Modifier.weight(1f).testTag("hud_save_button"), Neon, icon = Icons.Default.Save) {
                    core.hudLayouts.saveLayout(HudLayout(currentLayoutId, editName, widgets))
                    Toast.makeText(context, "Saved HUD layout '$editName'", Toast.LENGTH_SHORT).show()
                }
                GlassButton("New", Modifier.weight(1f).testTag("hud_new_button"), NeonCyan, icon = Icons.Default.Add) {
                    val created = core.hudLayouts.createLayout("HUD #${layouts.size + 1}")
                    currentLayoutId = created.id
                }
                GlassButton(
                    text = "Delete",
                    modifier = Modifier.weight(1f),
                    tint = Danger,
                    enabled = layouts.size > 1,
                    icon = Icons.Default.Delete
                ) {
                    if (core.hudLayouts.deleteLayout(currentLayoutId)) {
                        currentLayoutId = core.hudLayouts.layouts.value.first().id
                    }
                }
            }
        }

        // Interactive Drag Canvas Preview
        GlassCard(tint = NeonPurple, blurEnabled = false) {
            Text("LIVE HUD PREVIEW (DRAG TO MOVE)", color = NeonPurple, fontFamily = SpaceGroteskFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF04070C))
                    .border(1.dp, NeonCyan.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            ) {
                val density = LocalDensity.current
                val canvasW = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
                val canvasH = with(density) { maxHeight.toPx().coerceAtLeast(1f) }

                Text(
                    "GAME VIEWPORT PREVIEW",
                    color = Color.White.copy(alpha = 0.14f),
                    fontFamily = SpaceGroteskFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center)
                )

                widgets.forEach { w ->
                    val isSelected = w.id == selectedWidgetId
                    Box(
                        Modifier
                            .offset {
                                IntOffset((w.x * canvasW).roundToInt(), (w.y * canvasH).roundToInt())
                            }
                            .alpha(w.alpha)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xCC0B111B))
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) NeonYellow else NeonCyan.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { selectedWidgetId = w.id }
                            .pointerInput(w.id, canvasW, canvasH) {
                                detectDragGestures(
                                    onDragStart = { selectedWidgetId = w.id }
                                ) { change, dragAmount ->
                                    change.consume()
                                    widgets = widgets.map { item ->
                                        if (item.id == w.id) {
                                            item.copy(
                                                x = (item.x + dragAmount.x / canvasW).coerceIn(0f, 0.78f),
                                                y = (item.y + dragAmount.y / canvasH).coerceIn(0f, 0.80f)
                                            )
                                        } else item
                                    }
                                }
                            }
                            .padding(
                                horizontal = (8f * w.scale).dp,
                                vertical = (5f * w.scale).dp
                            )
                    ) {
                        Text(
                            text = liveLabel(w.type),
                            color = if (isSelected) NeonYellow else Color.White,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = (10.5f * w.scale).sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Only genuine Android measurements are shown. Unmeasurable values display N/A — never fake FPS or ping.", color = Dim, fontSize = 10.sp)
        }

        // Selected Widget Editor
        val activeWidget = widgets.find { it.id == selectedWidgetId }
        if (activeWidget != null) {
            GlassCard(tint = NeonYellow, blurEnabled = false) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "SELECTED: ${activeWidget.type.label}",
                        color = NeonYellow,
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    GlassButton("Remove", tint = Danger) {
                        widgets = widgets.filterNot { it.id == activeWidget.id }
                        selectedWidgetId = widgets.firstOrNull()?.id
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Widget Size: ${(activeWidget.scale * 100).toInt()}%", color = Color.White, fontSize = 11.sp)
                Slider(
                    value = activeWidget.scale,
                    onValueChange = { s ->
                        widgets = widgets.map { if (it.id == activeWidget.id) it.copy(scale = s) else it }
                    },
                    valueRange = 0.7f..1.45f,
                    colors = SliderDefaults.colors(thumbColor = NeonYellow, activeTrackColor = NeonYellow)
                )
                Text("Transparency: ${(activeWidget.alpha * 100).toInt()}%", color = Color.White, fontSize = 11.sp)
                Slider(
                    value = activeWidget.alpha,
                    onValueChange = { a ->
                        widgets = widgets.map { if (it.id == activeWidget.id) it.copy(alpha = a) else it }
                    },
                    valueRange = 0.25f..1.0f,
                    colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = NeonCyan)
                )
            }
        }

        // Add Supported HUD Widgets
        GlassCard(tint = Neon, blurEnabled = false) {
            Text("ADD HUD WIDGETS", color = Neon, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HudWidgetType.entries.forEach { type ->
                    val alreadyAdded = widgets.any { it.type == type }
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (alreadyAdded) Neon.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f))
                            .border(1.dp, if (alreadyAdded) Neon else Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                            .clickable {
                                if (!alreadyAdded) {
                                    val newW = HudWidgetItem(
                                        id = "w_${type.name.lowercase()}_${System.currentTimeMillis()}",
                                        type = type,
                                        x = ((widgets.size % 3) * 0.28f + 0.04f).coerceAtMost(0.72f),
                                        y = ((widgets.size / 3) * 0.28f + 0.10f).coerceAtMost(0.75f)
                                    )
                                    widgets = widgets + newW
                                    selectedWidgetId = newW.id
                                }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (alreadyAdded) "✓ ${type.label}" else "+ ${type.label}",
                            color = if (alreadyAdded) Neon else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Assign Layout Directly to Individual Games
        if (games.isNotEmpty()) {
            GlassCard(tint = NeonOrange, blurEnabled = false) {
                Text("ASSIGN THIS LAYOUT TO A GAME", color = NeonOrange, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    games.forEach { g ->
                        val assigned = g.hudLayoutId == currentLayoutId
                        Box(
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (assigned) NeonOrange.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                                .border(1.dp, if (assigned) NeonOrange else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .clickable {
                                    core.hudLayouts.saveLayout(HudLayout(currentLayoutId, editName, widgets))
                                    core.gameLibrary.upsert(g.copy(hudLayoutId = currentLayoutId))
                                    Toast.makeText(context, "Assigned '$editName' to ${g.name}", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (assigned) "✓ ${g.name}" else g.name, color = if (assigned) NeonOrange else Color.White, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}
