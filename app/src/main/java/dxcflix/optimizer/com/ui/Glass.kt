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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.RenderEffect as AndroidRenderEffect

val Neon = Color(0xFF39FF14)
val Mint = Color(0xFF00E676)
val Danger = Color(0xFFFF3B30)
val Amber = Color(0xFFFFB020)
val Dim = Color(0xFF9AA39A)

val LocalBackdrop = compositionLocalOf<GraphicsLayer?> { null }

/** Animated neon light field on pure black. Recorded into a layer that the glass samples. */
@Composable
fun Backdrop(layer: GraphicsLayer) {
    val t by rememberInfiniteTransition(label = "bg").animateFloat(
        0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse), label = "t"
    )
    Canvas(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
    ) {
        drawRect(Color.Black)
        fun blob(color: Color, x: Float, y: Float, r: Float) {
            val c = Offset(size.width * x, size.height * y)
            val radius = size.width * r
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), c, radius), radius, c)
        }
        blob(Neon.copy(alpha = 0.34f), 0.05f + 0.35f * t, 0.12f + 0.08f * t, 0.62f)
        blob(Mint.copy(alpha = 0.24f), 1.0f - 0.3f * t, 0.48f - 0.1f * t, 0.70f)
        blob(Color(0xFF007AFF).copy(alpha = 0.18f), 0.2f + 0.4f * t, 0.92f - 0.12f * t, 0.75f)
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

/** Android 13+: AGSL lens refraction on top of the blur. */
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
 * Liquid glass surface: real backdrop blur (12+), edge refraction (13+),
 * and a translucent fallback on older versions.
 */
@Composable
fun Modifier.liquidGlass(corner: Dp = 24.dp, tint: Color = Color.White): Modifier {
    val backdrop = LocalBackdrop.current
    val shape = RoundedCornerShape(corner)
    val layer = rememberGraphicsLayer()
    val density = LocalDensity.current
    var position by remember { mutableStateOf(Offset.Zero) }
    val lens = remember {
        if (Build.VERSION.SDK_INT >= 33) runCatching { Lens() }.getOrNull() else null
    }

    return this
        .onGloballyPositioned { position = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            if (backdrop != null && Build.VERSION.SDK_INT >= 31 && size.minDimension >= 1f) {
                val blur = with(density) { 26.dp.toPx() }
                val effect = if (Build.VERSION.SDK_INT >= 33 && lens != null) {
                    lens.effect(
                        size.width, size.height, with(density) { corner.toPx() },
                        with(density) { 18.dp.toPx() }, blur
                    )
                } else {
                    AndroidRenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
                }
                layer.renderEffect = effect.asComposeRenderEffect()
                layer.record(IntSize(size.width.toInt(), size.height.toInt())) {
                    drawRect(Color.Black)
                    translate(-position.x, -position.y) { drawLayer(backdrop) }
                }
                drawLayer(layer)
            } else {
                drawRect(Color(0xFF0D120D).copy(alpha = 0.82f))
            }
            drawRect(Brush.verticalGradient(listOf(tint.copy(alpha = 0.11f), tint.copy(alpha = 0.03f))))
        }
        .border(
            1.dp,
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.45f), tint.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.04f), tint.copy(alpha = 0.30f)
                )
            ),
            shape
        )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier.fillMaxWidth().liquidGlass(tint = tint).padding(16.dp),
        content = content
    )
}

@Composable
fun GlassButton(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.45f), label = "press")
    Box(
        modifier
            .scale(scale)
            .liquidGlass(16.dp, tint)
            .clickable(source, null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (!enabled) Dim else if (tint == Color.White) Color.White else tint,
            fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1
        )
    }
}

@Composable
fun NeonSwitch(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val track by animateColorAsState(if (checked) Neon else Color.White.copy(alpha = 0.16f), label = "track")
    val x by animateDpAsState(if (checked) 23.dp else 3.dp, spring(dampingRatio = 0.6f), label = "thumb")
    Box(
        Modifier
            .size(52.dp, 32.dp)
            .clip(CircleShape)
            .background(track)
            .clickable(enabled = enabled) { onChange(!checked) }
    ) {
        Box(Modifier.offset(x = x, y = 3.dp).size(26.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
fun ToggleHeader(title: String, subtitle: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = if (checked) Neon else Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(subtitle, color = Dim, fontSize = 12.sp)
        }
        NeonSwitch(checked, enabled, onChange)
    }
}
