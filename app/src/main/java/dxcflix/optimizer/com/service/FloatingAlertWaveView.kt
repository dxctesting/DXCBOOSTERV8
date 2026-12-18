package dxcflix.optimizer.com.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator

/**
 * Razor-thin bi-directional sweeping neon wave bar shown inside the Floating Drawer
 * whenever a gameplay alert (Thermal Red, Low Battery Amber, Network Cyan, Boost Green, Focus Purple)
 * is active — zero gameplay interruption, zero onDraw allocations, and smooth 120Hz hardware sweep.
 */
class FloatingAlertWaveView(context: Context) : View(context) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val shaderMatrix = Matrix()
    private val stops = floatArrayOf(0f, 0.30f, 0.50f, 0.70f, 1f)
    private val gradientColors = IntArray(5)

    private var cachedShader: LinearGradient? = null
    private var cachedSegWidth: Float = -1f
    private var cachedColor: Int = Int.MIN_VALUE
    private var accentColor: Int = Color.parseColor("#39FF14")
    private var sweepPhase: Float = 0f
    private var animator: ValueAnimator? = null

    fun setAlertColor(colorInt: Int, animate: Boolean) {
        accentColor = colorInt
        trackPaint.color = Color.argb(46, Color.red(colorInt), Color.green(colorInt), Color.blue(colorInt))
        cachedColor = Int.MIN_VALUE
        if (width > 1) rebuildShader(width.toFloat())
        if (animate) startWave() else stopWave()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 1) rebuildShader(w.toFloat())
    }

    private fun rebuildShader(viewWidth: Float) {
        val segW = (viewWidth * 0.42f).coerceAtLeast(24f)
        if (cachedShader != null && cachedSegWidth == segW && cachedColor == accentColor) return
        val r = Color.red(accentColor)
        val g = Color.green(accentColor)
        val b = Color.blue(accentColor)
        val transparent = Color.argb(0, r, g, b)
        val brightCore = Color.argb(255, r, g, b)
        gradientColors[0] = transparent
        gradientColors[1] = brightCore
        gradientColors[2] = Color.WHITE
        gradientColors[3] = brightCore
        gradientColors[4] = transparent
        cachedSegWidth = segW
        cachedColor = accentColor
        cachedShader = LinearGradient(0f, 0f, segW, 0f, gradientColors, stops, Shader.TileMode.CLAMP)
        wavePaint.shader = cachedShader
    }

    fun startWave() {
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1350L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                sweepPhase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopWave() {
        animator?.cancel()
        animator = null
    }

    override fun onDetachedFromWindow() {
        stopWave()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 1f || h <= 1f) return
        val r = h / 2f

        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, trackPaint)

        val shader = cachedShader ?: return
        val segW = cachedSegWidth
        val startX = (w - segW) * sweepPhase
        shaderMatrix.setTranslate(startX, 0f)
        shader.setLocalMatrix(shaderMatrix)
        rect.set(startX, 0f, startX + segW, h)
        canvas.drawRoundRect(rect, r, r, wavePaint)
    }
}
