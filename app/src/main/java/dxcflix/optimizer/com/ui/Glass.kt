package dxcflix.optimizer.com.ui

import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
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
 * Fluid multi-neon liquid aurora field on pure AMOLED black.
 * Smoothly morphs colors per active tab with low-overhead GPU radial gradients.
 */
@Composable
fun Backdrop(
    layer: GraphicsLayer,
    primaryAccent: Color = Neon,
    secondaryAccent: Color = NeonCyan,
    tertiaryAccent: Color = NeonPurple
) {
    val c1 by animateColorAsState(primaryAccent, tween(480, easing = FastOutSlowInEasing), label = "c1")
    val c2 by animateColorAsState(secondaryAccent, tween(480, easing = FastOutSlowInEasing), label = "c2")
    val c3 by animateColorAsState(tertiaryAccent, tween(480, easing = FastOutSlowInEasing), label = "c3")

    val infinite = rememberInfiniteTransition(label = "bg")
    val t1 by infinite.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(14_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "t1"
    )
    val t2 by infinite.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(19_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "t2"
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
        blob(c1.copy(alpha = 0.38f), 0.10f + 0.30f * t1, 0.08f + 0.09f * t2, 0.68f)
        blob(c2.copy(alpha = 0.32f), 0.92f - 0.28f * t2, 0.42f - 0.10f * t1, 0.72f)
        blob(c3.copy(alpha = 0.28f), 0.20f + 0.38f * t1, 0.86f - 0.12f * t2, 0.76f)
        blob(c1.copy(alpha = 0.18f), 0.78f - 0.22f * t1, 0.92f - 0.06f * t1, 0.56f)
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
    col.r = content.eval(c + o * 1.12).r;
    col.b = content.eval(c + o * 0.88).b;
    return col;
}
"""

/** Android 13+: cached AGSL edge refraction layered on top of backdrop blur for buttery 60/120fps scrolling. */
@RequiresApi(33)
private class Lens {
    private val shader = RuntimeShader(LENS)
    private var lastW = -1f
    private var lastH = -1f
    private var lastR = -1f
    private var cached: ComposeRenderEffect? = null

    fun effect(w: Float, h: Float, radius: Float, depth: Float, blur: Float): ComposeRenderEffect {
        val current = cached
        if (current != null && w == lastW && h == lastH && radius == lastR) return current
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("depth", depth)
        val created = AndroidRenderEffect.createChainEffect(
            AndroidRenderEffect.createRuntimeShaderEffect(shader, "content"),
            AndroidRenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        ).asComposeRenderEffect()
        lastW = w
        lastH = h
        lastR = radius
        cached = created
        return created
    }
}

/**
 * Liquid Glass surface inspired by iOS 26/27:
 * Cached real backdrop blur (Android 12+), AGSL chromatic edge refraction (Android 13+),
 * luminous top specular glass rim, and ultra-smooth AMOLED translucent fallback.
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
    val blurPx = with(density) { 26.dp.toPx() }
    val cornerPx = with(density) { corner.toPx() }
    val depthPx = with(density) { 18.dp.toPx() }
    val fallbackBlurEffect = remember(blurEnabled, blurPx) {
        if (blurEnabled && Build.VERSION.SDK_INT in 31..32) {
            AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
        } else {
            null
        }
    }

    return this
        .onGloballyPositioned { position = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            if (blurEnabled && backdrop != null && Build.VERSION.SDK_INT >= 31 && size.minDimension >= 1f) {
                layer.renderEffect = if (Build.VERSION.SDK_INT >= 33 && lens != null) {
                    lens.effect(size.width, size.height, cornerPx, depthPx, blurPx)
                } else {
                    fallbackBlurEffect
                }
                layer.record(IntSize(size.width.toInt(), size.height.toInt())) {
                    drawRect(AmoledBlack)
                    translate(-position.x, -position.y) { drawLayer(backdrop) }
                }
                drawLayer(layer)
                // Subtle translucent dark frost so bright aurora stays crisp & readable
                drawRect(Color(0xFF070C14).copy(alpha = 0.28f))
            } else {
                // Translucent frosted crystal glass surface so aurora orbs glow visibly through every card
                drawRect(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF142236).copy(alpha = 0.54f),
                            Color(0xFF0A1220).copy(alpha = 0.44f),
                            Color(0xFF060A13).copy(alpha = 0.58f)
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
            }
            // Layered translucent tint refraction wash
            drawRect(
                Brush.verticalGradient(
                    listOf(
                        tint.copy(alpha = 0.18f),
                        tint.copy(alpha = 0.06f),
                        Color.Black.copy(alpha = 0.10f)
                    )
                )
            )
            // Luminous top specular liquid reflection sheen
            val sheenHeight = (size.height * 0.46f).coerceAtMost(72f)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.24f),
                        Color.White.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = sheenHeight
                ),
                size = Size(size.width, sheenHeight),
                cornerRadius = CornerRadius(cornerPx, cornerPx)
            )
            // Subtle diagonal crystal light catch across upper-left facet
            drawRect(
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.12f),
                        Color.Transparent,
                        tint.copy(alpha = 0.08f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width * 0.85f, size.height * 0.85f)
                )
            )
        }
        .border(
            1.25.dp,
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.64f),
                    tint.copy(alpha = 0.40f),
                    Color.White.copy(alpha = 0.12f),
                    tint.copy(alpha = 0.50f)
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
            .liquidGlass(corner = 24.dp, tint = tint, blurEnabled = blurEnabled)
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
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "press"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.24f else 0.0f,
        animationSpec = tween(140),
        label = "glow"
    )
    val fg = if (!enabled) Dim else if (tint == Color.White) Color.White else tint
    Box(
        modifier
            .heightIn(min = 48.dp)
            .scale(scale)
            .liquidGlass(16.dp, tint)
            .background(tint.copy(alpha = glowAlpha))
            .clickable(
                interactionSource = source,
                indication = ripple(color = tint.copy(alpha = 0.42f)),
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
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val track by animateColorAsState(
        if (checked) accent else Color.White.copy(alpha = 0.16f),
        tween(220),
        label = "track"
    )
    val thumbWidth by animateDpAsState(
        if (pressed) 31.dp else 26.dp,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "thumbW"
    )
    val x by animateDpAsState(
        if (checked) (49.dp - thumbWidth) else 3.dp,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "thumbX"
    )
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled
            ) { onChange(!checked) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(52.dp, 32.dp)
                .clip(CircleShape)
                .background(track)
                .border(
                    1.dp,
                    if (checked) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.22f),
                    CircleShape
                )
        ) {
            Box(
                Modifier
                    .offset(x = x, y = 3.dp)
                    .size(thumbWidth, 26.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White, Color(0xFFE6EEF6))
                        )
                    )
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
    val titleColor by animateColorAsState(if (checked) accent else Color.White, tween(220), label = "titleColor")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                title,
                color = titleColor,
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
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.42f), RoundedCornerShape(10.dp))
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
    if (options.isEmpty()) return
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(Color.Black.copy(alpha = 0.56f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(15.dp))
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / options.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(
                dampingRatio = 0.76f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "segOffset"
        )
        // Liquid sliding active capsule
        Box(
            Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(11.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(accent, accent.copy(alpha = 0.82f))
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.40f), RoundedCornerShape(11.dp))
        )
        Row(Modifier.fillMaxSize()) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val textColor by animateColorAsState(
                    if (isSelected) Color.Black else Color.White.copy(alpha = 0.88f),
                    tween(180),
                    label = "segText"
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(11.dp))
                        .clickable(enabled = enabled) { onSelect(value) }
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = textColor,
                        fontFamily = PlusJakartaFamily,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
