package dxcflix.optimizer.com.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.DeviceCapabilities
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/** Full dynamic Device Capability report (zero hardcoded device specs). */
@Composable
fun DeviceCapabilitySection(
    core: CoreEngine,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()
    val cap by core.deviceCapabilities.capabilities.collectAsStateWithLifecycle()
    var refreshing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    LaunchedEffect(Unit) {
        core.deviceCapabilities.refresh()
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassCard(modifier = Modifier.staggeredReveal(0), tint = NeonOrange, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(s.deviceCapabilities, color = NeonOrange, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("${cap.manufacturer} ${cap.model} (${cap.device})", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                GlassButton(
                    text = if (refreshing) "Scanning" else "Refresh",
                    tint = NeonYellow,
                    icon = Icons.Default.Refresh,
                    loading = refreshing
                ) {
                    scope.launch {
                        refreshing = true
                        try {
                            core.deviceCapabilities.refresh()
                        } finally {
                            refreshing = false
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            CapabilityRow("Android OS", "${cap.androidVersion} (API ${cap.apiLevel}) · Patch ${cap.securityPatch.ifBlank { "-" }}")
            CapabilityRow("SoC / CPU", "${cap.socModel} · ${cap.cpuCores} cores (${cap.cpuAbis.firstOrNull() ?: "-"})")
            CapabilityRow(
                "CPU Clock",
                buildString {
                    append(if (cap.cpuCurGhz > 0f) String.format(Locale.US, "Now %.2f GHz", cap.cpuCurGhz) else "Now restricted")
                    if (cap.cpuMaxGhz > 0f) append(String.format(Locale.US, " · Max %.2f GHz", cap.cpuMaxGhz))
                }
            )
            CapabilityRow("GPU", "${cap.gpuVendor} · ${cap.gpuRenderer}")
            CapabilityRow(
                "RAM",
                String.format(Locale.US, "%.2f / %.2f GB free (%d%%)", cap.ramAvailGb, cap.ramTotalGb, cap.ramFreePercent)
            )
            CapabilityRow(
                "Internal Storage",
                String.format(Locale.US, "%.1f / %.1f GB available", cap.storageAvailGb, cap.storageTotalGb)
            )
            CapabilityRow(
                "Display",
                "${cap.displayWidthPx}x${cap.displayHeightPx} @ ${cap.displayDensityDpi} dpi · Active ${cap.activeRefreshHz.roundToInt()} Hz"
            )
            CapabilityRow(
                "Refresh Rates",
                cap.supportedRefreshRates.joinToString(" · ") { "${it.roundToInt()} Hz" }
            )
            CapabilityRow(
                "Battery",
                "${if (cap.batteryLevel >= 0) "${cap.batteryLevel}%" else "-"} · ${cap.batteryStatus} · ${cap.batteryHealth} · ${cap.batteryTempC}°C · ${cap.batteryVoltageMv} mV"
            )
            CapabilityRow(
                "Thermal",
                buildString {
                    append(cap.thermalStatus)
                    cap.thermalHeadroom?.let { append(String.format(Locale.US, " · Headroom %.0f%%", it * 100f)) }
                }
            )
            CapabilityRow("Shizuku", cap.shizuku?.privilegeSummary ?: "Checking...")
        }

        GlassCard(modifier = Modifier.staggeredReveal(1), tint = NeonYellow, blurEnabled = false) {
            Text("SUPPORTED & UNSUPPORTED FEATURES", color = NeonYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            cap.features.forEach { f ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = if (f.supported) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = if (f.supported) Neon else Amber,
                        modifier = Modifier.size(18.dp).padding(top = 2.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(f.reason, color = Dim, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun PermissionManagerCard(
    core: CoreEngine,
    onRequestNotifications: () -> Unit,
    onOpenGuide: () -> Unit
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val snap by core.permissions.snapshot.collectAsStateWithLifecycle()

    GlassCard(modifier = Modifier.staggeredReveal(2), tint = NeonCyan, blurEnabled = false) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Security, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(s.permissionsTitle, color = NeonCyan, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            GlassButton("Setup Guide", tint = NeonCyan, onClick = onOpenGuide)
        }
        Spacer(Modifier.height(8.dp))
        snap.items.forEach { item ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.5f))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(item.title, color = if (item.granted) Neon else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(item.detail, color = Dim, fontSize = 11.sp)
                }
                if (item.granted) {
                    AccentBadge("OK", Neon)
                } else if (item.actionLabel != null) {
                    GlassButton(item.actionLabel, tint = Amber) {
                        when (item.id) {
                            "shizuku" -> {
                                if (!core.shizuku.requestPermission()) {
                                    core.permissions.openShizukuOrDownload(context)
                                }
                                core.permissions.refresh()
                            }
                            "overlay" -> core.permissions.openOverlaySettings(context)
                            "usage_stats" -> core.permissions.openUsageAccessSettings(context)
                            "dnd_policy" -> core.permissions.openDndPolicySettings(context)
                            "write_settings" -> core.permissions.openWriteSettings(context)
                            "notifications" -> onRequestNotifications()
                            "battery_opt" -> core.permissions.openAppSettings(context)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeviceCapabilityModal(core: CoreEngine, onClose: () -> Unit) {
    val s = LocalStrings.current
    GlassModal(tint = NeonOrange, onClose = onClose) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 580.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DeviceCapabilitySection(core)
            GlassButton(s.close, Modifier.fillMaxWidth(), Danger, icon = Icons.Default.Close, onClick = onClose)
        }
    }
}

@Composable
private fun CapabilityRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(label, color = Dim, fontSize = 12.sp, modifier = Modifier.weight(0.36f))
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.64f))
    }
}
