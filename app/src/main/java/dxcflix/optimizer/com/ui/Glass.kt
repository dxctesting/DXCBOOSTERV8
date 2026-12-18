package dxcflix.optimizer.com.ui

import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.RenderEffect as AndroidRenderEffect

val LocalBackdrop = compositionLocalOf<GraphicsLayer?> { null }

/**
 * Restrained multi-neon ambient light field on pure AMOLED black.
 * Adapts smoothly to the active section accent without heavy overdraw.
 */
@Composable
fun Backdrop(
    layer: GraphicsLayer,
    primaryAccent: Color = Neon,
    secondaryAccent: Color = NeonCyan,
    tertiaryAccent: Color = NeonPurple
) {
    val c1 by animateColorAsState(primaryAccent, tween(320), label = "c1")
    val c2 by animateColorAsState(secondaryAccent, tween(320), label = "c2")
    val c3 by animateColorAsState(tertiaryAccent, tween(320), label = "c3")

    val t by rememberInfiniteTransition(label = "bg").animateFloat(
        0f, 1f, infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Reverse), label = "t"
    )
    Canvas(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
    ) {
        drawRect(AmoledBlack)
        fun blob(color: Color, x: Float, y: Float, r: Float) {
            val c = Offset(size.width * x, size.height * y)
            val radius = size.width * r
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), c, radius), radius, c)
        }
        blob(c1.copy(alpha = 0.24f), 0.08f + 0.28f * t, 0.10f + 0.06f * t, 0.58f)
        blob(c2.copy(alpha = 0.18f), 0.94f - 0.24f * t, 0.48f - 0.08f * t, 0.64f)
        blob(c3.copy(alpha = 0.16f), 0.22f + 0.34f * t, 0.90f - 0.10f * t, 0.68f)
    }
}

private const val LENS = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float depth;

float box(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 c) {
    float2 h = size * 0.5;
    float2 p = c - h;
    float inside = -box(p, h, radius);
    float t = 1.0 - clamp(inside / depth, 0.0, 1.0);
    float2 o = -normalize(p / h + 0.0001) * t * t * depth;
    half4 col = content.eval(c + o);
    col.r = content.eval(c + o * 1.10).r;
    col.b = content.eval(c + o * 0.90).b;
    return col;
}
"""

/** Android 13+: subtle AGSL edge refraction layered on top of backdrop blur. */
@RequiresApi(33)
private class Lens {
    private val shader = RuntimeShader(LENS)

    fun effect(w: Float, h: Float, radius: Float, depth: Float, blur: Float): AndroidRenderEffect {
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("depth", depth)
        return AndroidRenderEffect.createChainEffect(
            AndroidRenderEffect.createRuntimeShaderEffect(shader, "content"),
            AndroidRenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        )
    }
}

/**
 * Liquid Glass surface inspired by iOS 26/27:
 * Real backdrop blur (Android 12+), subtle edge refraction (Android 13+),
 * and lightweight translucent AMOLED fallback (Android 8-11 or when blurEnabled=false).
 */
@Composable
fun Modifier.liquidGlass(
    corner: Dp = 22.dp,
    tint: Color = Color.White,
    blurEnabled: Boolean = true
): Modifier {
    val backdrop = LocalBackdrop.current
    val shape = RoundedCornerShape(corner)
    val layer = rememberGraphicsLayer()
    val density = LocalDensity.current
    var position by remember { mutableStateOf(Offset.Zero) }
    val lens = remember(blurEnabled) {
        if (blurEnabled && Build.VERSION.SDK_INT >= 33) runCatching { Lens() }.getOrNull() else null
    }

    return this
        .onGloballyPositioned { position = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            if (blurEnabled && backdrop != null && Build.VERSION.SDK_INT >= 31 && size.minDimension >= 1f) {
                val blur = with(density) { 20.dp.toPx() }
                val effect = if (Build.VERSION.SDK_INT >= 33 && lens != null) {
                    lens.effect(
                        size.width, size.height, with(density) { corner.toPx() },
                        with(density) { 14.dp.toPx() }, blur
                    )
                } else {
                    AndroidRenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
                }
                layer.renderEffect = effect.asComposeRenderEffect()
                layer.record(IntSize(size.width.toInt(), size.height.toInt())) {
                    drawRect(AmoledBlack)
                    translate(-position.x, -position.y) { drawLayer(backdrop) }
                }
                drawLayer(layer)
            } else {
                drawRect(GlassDarkSurface.copy(alpha = 0.84f))
            }
            drawRect(Brush.verticalGradient(listOf(tint.copy(alpha = 0.12f), tint.copy(alpha = 0.03f))))
        }
        .border(
            1.dp,
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.36f),
                    tint.copy(alpha = 0.24f),
                    Color.White.copy(alpha = 0.05f),
                    tint.copy(alpha = 0.34f)
                )
            ),
            shape
        )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    blurEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .fillMaxWidth()
            .liquidGlass(corner = 22.dp, tint = tint, blurEnabled = blurEnabled)
            .padding(16.dp),
        content = content
    )
}

@Composable
fun GlassButton(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.55f), label = "press")
    val fg = if (!enabled) Dim else if (tint == Color.White) Color.White else tint
    Box(
        modifier
            .heightIn(min = 48.dp)
            .scale(scale)
            .liquidGlass(16.dp, tint)
            .clickable(
                interactionSource = source,
                indication = ripple(color = tint.copy(alpha = 0.35f)),
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = text,
                color = fg,
                fontFamily = PlusJakartaFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun NeonSwitch(
    checked: Boolean,
    enabled: Boolean,
    accent: Color = Neon,
    onChange: (Boolean) -> Unit
) {
    val track by animateColorAsState(if (checked) accent else Color.White.copy(alpha = 0.16f), label = "track")
    val x by animateDpAsState(if (checked) 23.dp else 3.dp, spring(dampingRatio = 0.6f), label = "thumb")
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(enabled = enabled) { onChange(!checked) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(52.dp, 32.dp)
                .clip(CircleShape)
                .background(track)
        ) {
            Box(
                Modifier
                    .offset(x = x, y = 3.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
fun ToggleHeader(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    accent: Color = Neon,
    onChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                title,
                color = if (checked) accent else Color.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Text(subtitle, color = Dim, fontFamily = PlusJakartaFamily, fontSize = 12.sp)
        }
        NeonSwitch(checked = checked, enabled = enabled, accent = accent, onChange = onChange)
    }
}

@Composable
fun AccentBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = color,
        fontFamily = PlusJakartaFamily,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    )
}

@Composable
fun <T> Segments(
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean,
    accent: Color = Neon,
    onSelect: (T) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(4.dp)
    ) {
        options.forEach { (value, label) ->
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (value == selected) accent else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(value) }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (value == selected) Color.Black else Color.White,
                    fontFamily = PlusJakartaFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
