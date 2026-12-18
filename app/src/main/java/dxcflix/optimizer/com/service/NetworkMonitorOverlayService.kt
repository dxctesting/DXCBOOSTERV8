package dxcflix.optimizer.com.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dxcflix.optimizer.com.App
import dxcflix.optimizer.com.R
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/**
 * Phase 3 Section D: Floating Network Monitor Widget.
 * - Strictly touch-through: uses ONLY FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL (NEVER FLAG_BLUR_BEHIND)
 *   and tight exact bounds so touches outside the pill ALWAYS pass through to the active game/app.
 * - Defaults to OFF; user configures size (scale), transparency (alpha), and draggable saved position.
 * - Displays ONLY real available measurements: network type, connection status, measured endpoint latency,
 *   jitter, and packet loss when measured.
 */
class NetworkMonitorOverlayService : Service() {

    private val core by lazy { (application as App).core }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wm: WindowManager? = null
    private var rootView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var probeJob: Job? = null

    private var headerText: TextView? = null
    private var metricsText: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                core.networkLab.updateOverlayConfig { it.copy(enabled = false) }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                applyStyleFromConfig()
                return START_NOT_STICKY
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            core.logger.log(Tag.NETLAB, Status.WARN, "Floating Network Monitor requires Overlay permission.")
            core.networkLab.updateOverlayConfig { it.copy(enabled = false) }
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundCompat()
        if (rootView == null) {
            attachWidget()
        } else {
            applyStyleFromConfig()
        }
        startProbingLoop()
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Floating Network Monitor", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val stopPending = PendingIntent.getService(
            this, 42,
            Intent(this, NetworkMonitorOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("DXC Network Monitor")
            .setContentText("Live endpoint latency, jitter & loss overlay active")
            .addAction(0, "Stop", stopPending)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachWidget() {
        val manager = getSystemService(WindowManager::class.java) ?: return
        wm = manager
        val cfg = core.networkLab.overlayConfig.value

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padH = dp(11)
            val padV = dp(7)
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#EC05080F"))
                setStroke(dp(1), Color.parseColor("#8800F0FF"))
            }
            alpha = cfg.alpha
            scaleX = cfg.scale
            scaleY = cfg.scale
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "NET · Checking…"
            setTextColor(Color.parseColor("#00F0FF"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerText = title

        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FF5277"))
            textSize = 12f
            setPadding(dp(10), dp(2), dp(2), dp(2))
            contentDescription = "Close Network Monitor"
            setOnClickListener {
                core.networkLab.updateOverlayConfig { it.copy(enabled = false) }
                stopSelf()
            }
        }

        topRow.addView(title)
        topRow.addView(closeBtn)

        val metrics = TextView(this).apply {
            text = "Lat: --  Jit: --  Loss: --"
            setTextColor(Color.parseColor("#E6F1FF"))
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(3), 0, 0)
        }
        metricsText = metrics

        container.addView(topRow)
        container.addView(metrics)

        val overlayType = if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = cfg.lastX
            y = cfg.lastY
        }

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x
                    startY = lp.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 6 || abs(dy) > 6) dragging = true
                    if (dragging) {
                        lp.x = (startX + dx).coerceAtLeast(0)
                        lp.y = (startY + dy).coerceAtLeast(0)
                        runCatching { manager.updateViewLayout(container, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        core.networkLab.updateOverlayConfig { it.copy(lastX = lp.x, lastY = lp.y) }
                    }
                    true
                }
                else -> false
            }
        }

        rootView = container
        params = lp
        runCatching { manager.addView(container, lp) }
        core.logger.log(Tag.NETLAB, Status.OK, "Floating Network Monitor started")
    }

    private fun applyStyleFromConfig() {
        val view = rootView ?: return
        val cfg = core.networkLab.overlayConfig.value
        view.alpha = cfg.alpha
        view.scaleX = cfg.scale
        view.scaleY = cfg.scale
        params?.let { lp ->
            runCatching { wm?.updateViewLayout(view, lp) }
        }
    }

    private fun startProbingLoop() {
        probeJob?.cancel()
        probeJob = scope.launch {
            while (isActive) {
                val snap = withContext(Dispatchers.IO) { core.networkLab.refreshSnapshot() }
                val endpoint = core.networkLab.selectedEndpoint()
                if (!snap.connected) {
                    headerText?.text = "OFFLINE · No Network"
                    headerText?.setTextColor(Color.parseColor("#FF5277"))
                    metricsText?.text = "Endpoint probes paused while offline"
                } else {
                    val stats = core.networkLab.runQuickOverlayProbe(endpoint)
                    stats.avgMs?.let { core.sessionDetector.recordSessionLatency(it) }
                    val statusColor = when {
                        stats.succeeded == 0 || stats.lossPercent >= 25f -> Color.parseColor("#FF5277")
                        (stats.avgMs ?: 999) > 130 || (stats.jitterMs ?: 99f) > 25f -> Color.parseColor("#FFB800")
                        else -> Color.parseColor("#00FF87")
                    }
                    headerText?.text = "${snap.transportType} · ${stats.stabilityLabel}"
                    headerText?.setTextColor(statusColor)
                    val latStr = stats.avgMs?.let { "${it}ms" } ?: "N/A"
                    val jitStr = stats.jitterMs?.let { String.format(Locale.US, "%.1fms", it) } ?: "N/A"
                    val lossStr = String.format(Locale.US, "%.0f%%", stats.lossPercent)
                    metricsText?.text = "Lat $latStr · Jit $jitStr · Loss $lossStr"
                }
                // Respect App Cooling Mode cadence automatically
                val intervalMs = if (core.telemetryThermal.thermalState.value.appCoolingModeActive) 8_000L else 3_500L
                delay(intervalMs)
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        probeJob?.cancel()
        rootView?.let { v -> runCatching { wm?.removeView(v) } }
        rootView = null
        params = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "dxc_net_overlay"
        private const val NOTIF_ID = 310
        private const val ACTION_STOP = "dxc.net.overlay.STOP"
        private const val ACTION_REFRESH = "dxc.net.overlay.REFRESH"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, NetworkMonitorOverlayService::class.java))
        }

        fun refreshStyle(context: Context) {
            runCatching {
                context.startService(Intent(context, NetworkMonitorOverlayService::class.java).setAction(ACTION_REFRESH))
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, NetworkMonitorOverlayService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}
