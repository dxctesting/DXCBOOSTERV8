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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import android.graphics.RenderEffect as AndroidRenderEffect
import kotlinx.coroutines.delay

val LocalBackdrop = compositionLocalOf<GraphicsLayer?> { null }
val LocalThemeStudio = compositionLocalOf { dxcflix.optimizer.com.phase4.ThemeStudioConfig() }

/**
 * Fluid multi-neon liquid aurora field on pure AMOLED black.
 * Smoothly morphs colors per active tab with low-overhead GPU radial gradients.
 * Respects Theme Studio surface tone and animation intensity.
 */
@Composable
fun Backdrop(
    layer: GraphicsLayer,
    primaryAccent: Color = Neon,
    secondaryAccent: Color = NeonCyan,
    tertiaryAccent: Color = NeonPurple
) {
    val themeCfg = LocalThemeStudio.current
    val baseBg = when (themeCfg.surfaceTone) {
        dxcflix.optimizer.com.phase4.SurfaceTone.AMOLED_BLACK -> AmoledBlack
        dxcflix.optimizer.com.phase4.SurfaceTone.MIDNIGHT_SLATE -> Color(0xFF070B14)
        dxcflix.optimizer.com.phase4.SurfaceTone.FROST_LIGHT -> Color(0xFF141B29)
    }
    val effectivePrimary = if (themeCfg.accentPreset == dxcflix.optimizer.com.phase4.AccentPreset.DEFAULT_AMOLED_NEON) {
        primaryAccent
    } else {
        Color(themeCfg.accentPreset.colorLong)
    }
    val animMult = themeCfg.animationIntensity.speedMultiplier
    val colorDur = if (animMult <= 0f) 1 else (480 / animMult).toInt().coerceIn(200, 900)
    val c1 by animateColorAsState(effectivePrimary, tween(colorDur, easing = FastOutSlowInEasing), label = "c1")
    val c2 by animateColorAsState(secondaryAccent, tween(colorDur, easing = FastOutSlowInEasing), label = "c2")
    val c3 by animateColorAsState(tertiaryAccent, tween(colorDur, easing = FastOutSlowInEasing), label = "c3")

    val t1: Float
    val t2: Float
    if (animMult > 0f) {
        val infinite = rememberInfiniteTransition(label = "bg")
        val a1 by infinite.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween((14_000 / animMult).toInt(), easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "t1"
        )
        val a2 by infinite.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween((19_000 / animMult).toInt(), easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "t2"
        )
        t1 = a1
        t2 = a2
    } else {
        t1 = 0.35f
        t2 = 0.45f
    }

    Canvas(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
    ) {
        drawRect(baseBg)
        fun blob(color: Color, x: Float, y: Float, r: Float) {
            val c = Offset(size.width * x, size.height * y)
            val radius = size.width * r
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), c, radius), radius, c)
        }
        blob(c1.copy(alpha = 0.34f), 0.12f + 0.28f * t1, 0.08f + 0.08f * t2, 0.62f)
        blob(c2.copy(alpha = 0.25f), 0.90f - 0.26f * t2, 0.44f - 0.10f * t1, 0.64f)
        blob(c3.copy(alpha = 0.22f), 0.22f + 0.36f * t1, 0.88f - 0.10f * t2, 0.68f)
        blob(c1.copy(alpha = 0.16f), 0.78f - 0.20f * t1, 0.90f - 0.06f * t1, 0.48f)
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
 * Lightweight GPU-accelerated iOS 27 staggered card entrance animation.
 * Uses pure graphicsLayer transforms (zero re-layout) and respects Theme Studio animation intensity.
 */
fun Modifier.staggeredReveal(index: Int): Modifier = composed {
    val animMult = LocalThemeStudio.current.animationIntensity.speedMultiplier
    if (animMult <= 0f) return@composed this
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val staggerMs = ((index.coerceIn(0, 8) * 26L) / animMult).toLong().coerceAtMost(180L)
        if (staggerMs > 0L) delay(staggerMs)
        visible = true
    }
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = (460f * animMult).coerceIn(280f, 700f)
        ),
        label = "stagger_$index"
    )
    this.graphicsLayer {
        alpha = progress.coerceIn(0f, 1f)
        translationY = (1f - progress) * 28f
        val sc = 0.972f + (0.028f * progress)
        scaleX = sc
        scaleY = sc
    }
}

/**
 * Liquid Glass surface inspired by iOS 26/27:
 * Cached real backdrop blur (Android 12+), AGSL chromatic edge refraction (Android 13+),
 * luminous top specular glass rim, and ultra-smooth AMOLED translucent fallback.
 * Skips GraphicsLayer allocation and per-frame onGloballyPositioned when blur is disabled.
 */
@Composable
fun Modifier.liquidGlass(
    corner: Dp = 22.dp,
    tint: Color = Color.White,
    blurEnabled: Boolean = true
): Modifier {
    val backdrop = LocalBackdrop.current
    val themeCfg = LocalThemeStudio.current
    val shape = remember(corner) { RoundedCornerShape(corner) }
    val density = LocalDensity.current
    val effectiveBlur = blurEnabled &&
        backdrop != null &&
        Build.VERSION.SDK_INT >= 31 &&
        themeCfg.cardStyle == dxcflix.optimizer.com.phase4.CardStyleMode.LIQUID_GLASS
    val glassAlphaScale = (themeCfg.glassTransparency / 0.84f).coerceIn(0.55f, 1.15f)
    val cornerPx = with(density) { corner.toPx() }
    val lipHeightPx = with(density) { 14.dp.toPx() }
    val borderWidth = when (themeCfg.cardStyle) {
        dxcflix.optimizer.com.phase4.CardStyleMode.OUTLINED_AMOLED -> 1.35.dp
        else -> 0.95.dp
    }
    val borderBrush = remember(tint) {
        Brush.linearGradient(
            listOf(
                if (tint == Color.White) Color.White.copy(alpha = 0.30f) else tint.copy(alpha = 0.58f),
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.05f),
                if (tint == Color.White) Color.White.copy(alpha = 0.16f) else tint.copy(alpha = 0.34f)
            )
        )
    }

    if (!effectiveBlur) {
        val baseTop = if (themeCfg.cardStyle == dxcflix.optimizer.com.phase4.CardStyleMode.DEEP_OBSIDIAN) {
            Color(0xFF06080E)
        } else {
            Color(0xFF0B101A)
        }
        val bgBrush = remember(baseTop, glassAlphaScale) {
            Brush.verticalGradient(
                colors = listOf(
                    baseTop.copy(alpha = (0.84f * glassAlphaScale).coerceIn(0.55f, 0.96f)),
                    Color(0xFF060910).copy(alpha = (0.78f * glassAlphaScale).coerceIn(0.50f, 0.94f)),
                    Color(0xFF030509).copy(alpha = (0.90f * glassAlphaScale).coerceIn(0.60f, 0.98f))
                )
            )
        }
        return this
            .clip(shape)
            .drawBehind {
                drawRect(bgBrush)
                if (tint != Color.White) {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(
                                tint.copy(alpha = 0.16f),
                                tint.copy(alpha = 0.04f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.22f, 0f),
                            radius = (size.width * 0.88f).coerceAtLeast(1f)
                        )
                    )
                }
                val lipH = lipHeightPx.coerceAtMost(size.height * 0.24f)
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.13f),
                            Color.White.copy(alpha = 0.02f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = lipH
                    ),
                    size = Size(size.width, lipH),
                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                )
            }
            .border(borderWidth, borderBrush, shape)
    }

    val layer = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    val lens = remember {
        if (Build.VERSION.SDK_INT >= 33) runCatching { Lens() }.getOrNull() else null
    }
    val blurPx = with(density) { 24.dp.toPx() }
    val depthPx = with(density) { 16.dp.toPx() }
    val fallbackBlurEffect = remember(blurPx) {
        if (Build.VERSION.SDK_INT in 31..32) {
            AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
        } else {
            null
        }
    }

    return this
        .onGloballyPositioned { position = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            if (size.minDimension >= 1f) {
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
                // Smoked obsidian dark glass core so vivid neon colors pop without milky wash
                drawRect(Color(0xFF04060B).copy(alpha = (0.54f * glassAlphaScale).coerceIn(0.32f, 0.88f)))
            }
            if (tint != Color.White) {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(
                            tint.copy(alpha = 0.16f),
                            tint.copy(alpha = 0.04f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.22f, 0f),
                        radius = (size.width * 0.88f).coerceAtLeast(1f)
                    )
                )
            }
            val lipH = lipHeightPx.coerceAtMost(size.height * 0.24f)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.13f),
                        Color.White.copy(alpha = 0.02f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = lipH
                ),
                size = Size(size.width, lipH),
                cornerRadius = CornerRadius(cornerPx, cornerPx)
            )
        }
        .border(borderWidth, borderBrush, shape)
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
            .liquidGlass(corner = 26.dp, tint = tint, blurEnabled = blurEnabled)
            .padding(16.dp),
        content = content
    )
}

/**
 * Bi-directional sweeping neon wave bar used both in Automation/Help previews
 * and as the sleek slim progress loader underneath active GlassButtons.
 */
@Composable
fun NeonWavePreviewBar(
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp
) {
    val animMult = LocalThemeStudio.current.animationIntensity.speedMultiplier
    val phase: Float = if (animMult > 0f) {
        val infinite = rememberInfiniteTransition(label = "waveBar")
        val p by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween((1050 / animMult).toInt().coerceIn(550, 1800), easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wavePhase"
        )
        p
    } else {
        0.5f
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
    ) {
        val h = size.height
        val w = size.width
        drawRoundRect(
            color = color.copy(alpha = 0.22f),
            cornerRadius = CornerRadius(h / 2f, h / 2f)
        )
        val segW = (w * 0.40f).coerceAtLeast(h * 3f)
        val left = (w - segW) * phase
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, color, Color.White.copy(alpha = 0.90f), color, Color.Transparent),
                startX = left,
                endX = left + segW
            ),
            topLeft = Offset(left, 0f),
            size = Size(segW, h),
            cornerRadius = CornerRadius(h / 2f, h / 2f)
        )
    }
}

@Composable
fun GlassButton(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    loading: Boolean = false,
    onClick: () -> Unit
) {
    val themeCfg = LocalThemeStudio.current
    val animMult = themeCfg.animationIntensity.speedMultiplier
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animMult > 0f) 0.955f else 1f,
        animationSpec = spring(
            dampingRatio = 0.66f,
            stiffness = 520f
        ),
        label = "press"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (pressed || loading) 0.30f else 0.12f,
        animationSpec = tween(140),
        label = "glow"
    )
    val wavePhase = if (loading && animMult > 0f) {
        val infinite = rememberInfiniteTransition(label = "btnWave")
        val p by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween((980 / animMult).toInt().coerceIn(520, 1600), easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "btnWavePhase"
        )
        p
    } else {
        0.5f
    }

    val fg = if (!enabled && !loading) Dim else if (tint == Color.White) Color(0xFFF5F8FC) else tint
    val loaderColor = if (tint == Color.White) Neon else tint
    val btnShape = remember { RoundedCornerShape(18.dp) }
    val baseBg = remember {
        Brush.verticalGradient(
            listOf(
                Color(0xFF0E1420).copy(alpha = 0.92f),
                Color(0xFF06090F).copy(alpha = 0.95f)
            )
        )
    }
    val borderBrush = remember(tint) {
        Brush.linearGradient(
            listOf(
                if (tint == Color.White) Color.White.copy(alpha = 0.34f) else tint.copy(alpha = 0.72f),
                Color.White.copy(alpha = 0.16f),
                if (tint == Color.White) Color.White.copy(alpha = 0.14f) else tint.copy(alpha = 0.42f)
            )
        )
    }

    Box(
        modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(btnShape)
            .background(baseBg)
            .background(
                Brush.verticalGradient(
                    listOf(
                        tint.copy(alpha = glowAlpha),
                        tint.copy(alpha = glowAlpha * 0.32f)
                    )
                )
            )
            .border(1.dp, borderBrush, btnShape)
            .drawWithContent {
                drawContent()
                if (loading) {
                    val barH = 3.dp.toPx()
                    val padH = 12.dp.toPx().coerceAtMost(size.width * 0.14f)
                    val trackW = (size.width - padH * 2f).coerceAtLeast(12f)
                    val y = size.height - barH - 2.dp.toPx()
                    drawRoundRect(
                        color = loaderColor.copy(alpha = 0.22f),
                        topLeft = Offset(padH, y),
                        size = Size(trackW, barH),
                        cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                    )
                    val segW = (trackW * 0.42f).coerceAtLeast(barH * 3f)
                    val left = padH + (trackW - segW) * wavePhase
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, loaderColor, Color.White.copy(alpha = 0.92f), loaderColor, Color.Transparent),
                            startX = left,
                            endX = left + segW
                        ),
                        topLeft = Offset(left, y),
                        size = Size(segW, barH),
                        cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                    )
                }
            }
            .clickable(
                interactionSource = source,
                indication = ripple(color = tint.copy(alpha = 0.45f)),
                enabled = enabled && !loading,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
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
        if (checked) accent else Color(0xFF0A0F18),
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
                    if (checked) Color.White.copy(alpha = 0.38f) else Color.White.copy(alpha = 0.16f),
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
                            if (checked) listOf(Color.White, Color(0xFFEAF7EE))
                            else listOf(Color(0xFFC5D0DC), Color(0xFF8B99AA))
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
    val titleColor by animateColorAsState(if (checked) accent else Color(0xFFF4F7FB), tween(220), label = "titleColor")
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
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF06090F))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.56f), RoundedCornerShape(10.dp))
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
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF05070C))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / options.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(
                dampingRatio = 0.74f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "segOffset"
        )
        // Vivid neon gliding capsule
        Box(
            Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(accent, accent.copy(alpha = 0.86f))
                    )
                )
                .border(0.8.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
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
