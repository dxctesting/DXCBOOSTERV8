package dxcflix.optimizer.com.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun Phase3Header(
    title: String,
    subtitle: String,
    accent: Color,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    BackHandler(onBack = onBack)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(20.dp, tint = accent, blurEnabled = false)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("phase3_back_button")
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = accent
            )
        }
        Column(Modifier.weight(1f).padding(end = 6.dp)) {
            Text(
                title,
                color = accent,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                color = Dim,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailing?.invoke()
    }
}

/**
 * Real-data Compose Canvas line chart with translucent neon area gradient,
 * gridlines, min/max readout, and an honest empty state when < 2 samples exist.
 */
@Composable
internal fun TelemetryLineChart(
    title: String,
    values: List<Float>,
    unit: String,
    accent: Color,
    minFloor: Float? = null,
    maxCeil: Float? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF050810))
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        val latest = values.lastOrNull()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                text = if (latest != null) String.format(Locale.US, "%.1f%s", latest, unit) else "Collecting…",
                color = accent,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(8.dp))
        if (values.size < 2) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(92.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Waiting for live device samples…",
                    color = Dim,
                    fontSize = 11.sp,
                    fontFamily = JetBrainsMonoFamily
                )
            }
        } else {
            val rawMin = values.minOrNull() ?: 0f
            val rawMax = values.maxOrNull() ?: 1f
            val lo = minFloor ?: (rawMin - 2f).coerceAtLeast(0f)
            val hi = (maxCeil ?: (rawMax + 2f)).coerceAtLeast(lo + 1f)
            val span = (hi - lo).coerceAtLeast(1f)

            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(98.dp)
            ) {
                val w = size.width
                val h = size.height
                // Subtle horizontal reference grid
                for (g in 0..2) {
                    val y = h * (g / 2f)
                    drawLine(
                        color = Color.White.copy(alpha = 0.08f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f
                    )
                }
                val stepX = w / (values.size - 1).coerceAtLeast(1)
                val linePath = Path()
                val fillPath = Path()
                values.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val norm = ((v - lo) / span).coerceIn(0f, 1f)
                    val y = h - (norm * (h - 10f)) - 5f
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                    if (idx == values.lastIndex) {
                        fillPath.lineTo(x, h)
                        fillPath.close()
                    }
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(accent.copy(alpha = 0.30f), Color.Transparent)
                    )
                )
                drawPath(
                    path = linePath,
                    color = accent,
                    style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                // Latest sample dot
                val lastNorm = ((values.last() - lo) / span).coerceIn(0f, 1f)
                val lastY = h - (lastNorm * (h - 10f)) - 5f
                drawCircle(color = accent, radius = 5.5f, center = Offset(w, lastY))
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    String.format(Locale.US, "Min %.1f%s", rawMin, unit),
                    color = Dim,
                    fontSize = 10.sp,
                    fontFamily = JetBrainsMonoFamily
                )
                Text(
                    "${values.size} samples",
                    color = Dim,
                    fontSize = 10.sp,
                    fontFamily = JetBrainsMonoFamily
                )
                Text(
                    String.format(Locale.US, "Max %.1f%s", rawMax, unit),
                    color = Dim,
                    fontSize = 10.sp,
                    fontFamily = JetBrainsMonoFamily
                )
            }
        }
    }
}

@Composable
internal fun SegmentedCapacityBar(
    usedFraction: Float,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val clamped = usedFraction.coerceIn(0f, 1f)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(RoundedCornerShape(8.dp))
    ) {
        drawRoundRect(
            color = Color.White.copy(alpha = 0.10f),
            size = size,
            cornerRadius = CornerRadius(12f, 12f)
        )
        if (clamped > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(accent.copy(alpha = 0.78f), accent)),
                size = Size(size.width * clamped, size.height),
                cornerRadius = CornerRadius(12f, 12f)
            )
        }
    }
}

@Composable
internal fun MetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF060911))
            .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(label, color = Dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(3.dp))
        Text(
            value,
            color = accent,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

internal fun formatBytesShort(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val gb = bytes / 1_073_741_824.0
    if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
    val mb = bytes / 1_048_576.0
    if (mb >= 1.0) return String.format(Locale.US, "%.1f MB", mb)
    val kb = bytes / 1024.0
    return String.format(Locale.US, "%.0f KB", kb)
}

internal fun formatDateTimeShort(ms: Long): String {
    if (ms <= 0L) return "-"
    return SimpleDateFormat("MMM dd, HH:mm", Locale.US).format(Date(ms))
}
