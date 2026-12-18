package dxcflix.optimizer.com.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator

/**
 * Razor-thin bi-directional sweeping neon wave bar shown inside the Floating Drawer
 * whenever a gameplay alert (Thermal Red, Low Battery Amber, Network Cyan, Boost Green, Focus Purple)
 * is active — zero gameplay interruption and smooth low-CPU hardware-accelerated sweep.
 */
class FloatingAlertWaveView(context: Context) : View(context) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var accentColor: Int = Color.parseColor("#39FF14")
    private var sweepPhase: Float = 0f
    private var animator: ValueAnimator? = null

    fun setAlertColor(colorInt: Int, animate: Boolean) {
        accentColor = colorInt
        trackPaint.color = Color.argb(46, Color.red(colorInt), Color.green(colorInt), Color.blue(colorInt))
        if (animate) startWave() else stopWave()
        invalidate()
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

        // Bi-directional glowing wave segment sweeping back and forth across the slim bar
        val segW = (w * 0.42f).coerceAtLeast(24f)
        val startX = (w - segW) * sweepPhase
        val endX = startX + segW
        val transparent = Color.argb(0, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        val brightCore = Color.argb(255, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))

        wavePaint.shader = LinearGradient(
            startX, 0f, endX, 0f,
            intArrayOf(transparent, brightCore, Color.WHITE, brightCore, transparent),
            floatArrayOf(0f, 0.30f, 0.50f, 0.70f, 1f),
            Shader.TileMode.CLAMP
        )
        rect.set(startX, 0f, endX, h)
        canvas.drawRoundRect(rect, r, r, wavePaint)
    }
}
