package dxcflix.optimizer.com.service

import android.animation.LayoutTransition
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import dxcflix.optimizer.com.App
import dxcflix.optimizer.com.R
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.Stats
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.Tier
import dxcflix.optimizer.com.core.measureTcpLatencyMs
import dxcflix.optimizer.com.core.readStats
import dxcflix.optimizer.com.gaming.FloatingGameConfig
import dxcflix.optimizer.com.gaming.FloatingMode
import dxcflix.optimizer.com.gaming.HudWidgetType
import dxcflix.optimizer.com.gaming.SmartGameEntry
import dxcflix.optimizer.com.shell.ShizukuState
import dxcflix.optimizer.com.ui.MainActivity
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
 * Crash-proof Universal Floating System (MINI / COMPACT / FULL / EDGE_HIDDEN).
 * Features authentic Liquid Glass multi-layer frost + API 31+ hardware WindowManager blur,
 * spring button click animations, inline expanding multi-option pickers, per-button slim neon
 * loading progress bars, uninterrupted live telemetry across actions & rotations, and non-destructive
 * Hide-to-Edge + Close-with-Notification-Reopen.
 */
class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wm: WindowManager? = null
    private var rootView: View? = null
    private var scrollView: ScrollView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var tickerJob: Job? = null
    private var autoCloseJob: Job? = null

    private var activePkg: String = ""
    private var activePreview: Boolean = false
    private var currentMode: FloatingMode = FloatingMode.FULL
    private var lastExpandedMode: FloatingMode = FloatingMode.FULL
    private var isClosedStandby: Boolean = false
    private var sessionStartMs: Long = System.currentTimeMillis()

    // Cached live stats so telemetry NEVER blanks out across rebuilds, mode switches, or screen rotations
    private var latestStats: Stats? = null
    private var lastLatencyMs: Int? = null
    private var lastLatencyCheckAt: Long = 0L

    // Live UI references updated in-place on telemetry ticks & button taps
    private var tvTimer: TextView? = null
    private var tvCompactLine: TextView? = null
    private var tvRamLine: TextView? = null
    private var hudValueViews: MutableMap<HudWidgetType, TextView> = mutableMapOf()

    private enum class InlinePicker { NONE, PERF, TOUCH, HUD }
    private var openPicker: InlinePicker = InlinePicker.NONE

    private val core: CoreEngine get() = (application as App).core

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isClosedStandby = false
                stopTelemetryAndDetach()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_HIDE_EDGE -> {
                if (activePkg.isNotBlank() && Settings.canDrawOverlays(this)) {
                    hideToEdge(showHint = false)
                    return START_NOT_STICKY
                }
            }
            ACTION_CLOSE_STANDBY -> {
                if (activePkg.isNotBlank()) {
                    closeToStandby(showHint = false)
                    return START_NOT_STICKY
                }
            }
            ACTION_SHOW -> {
                val requestedPkg = intent.getStringExtra(EXTRA_GAME_PKG).orEmpty().ifBlank { activePkg }
                val requestedPreview = intent.getBooleanExtra(EXTRA_PREVIEW, activePreview)
                if (requestedPkg.isNotBlank() && Settings.canDrawOverlays(this)) {
                    val game = core.gameLibrary.find(requestedPkg)
                    activePkg = requestedPkg
                    activePreview = requestedPreview
                    isClosedStandby = false
                    openPicker = InlinePicker.NONE
                    val restoreTarget = if (lastExpandedMode == FloatingMode.EDGE_HIDDEN) FloatingMode.FULL else lastExpandedMode
                    currentMode = restoreTarget
                    ensureForegroundNotification(game?.name ?: "Game Session")
                    attachOrRebuildOverlay(game)
                    ensureTelemetryRunning()
                    scheduleAutoCloseIfNeeded(game?.floating)
                    return START_NOT_STICKY
                }
            }
        }

        val pkg = intent?.getStringExtra(EXTRA_GAME_PKG).orEmpty().ifBlank { activePkg }
        val preview = intent?.getBooleanExtra(EXTRA_PREVIEW, false) ?: false

        if (!Settings.canDrawOverlays(this)) {
            core.logger.log(Tag.FLOAT, Status.WARN, "Floating panel blocked: Overlay permission not granted.")
            stopSelf()
            return START_NOT_STICKY
        }

        val game = core.gameLibrary.find(pkg)
        if (!preview) {
            val check = core.sessionDetector.checkFloatingEligibility(pkg)
            if (!check.allowed || game == null) {
                core.logger.log(Tag.FLOAT, Status.WARN, "Floating panel skipped: ${check.reason}")
                stopSelf()
                return START_NOT_STICKY
            }
        }

        activePkg = pkg
        activePreview = preview
        isClosedStandby = false
        openPicker = InlinePicker.NONE
        val savedMode = game?.floating?.mode ?: FloatingMode.FULL
        currentMode = if (savedMode == FloatingMode.EDGE_HIDDEN) FloatingMode.FULL else savedMode
        if (currentMode == FloatingMode.FULL || currentMode == FloatingMode.COMPACT) {
            lastExpandedMode = currentMode
        }
        sessionStartMs = core.sessionDetector.activeSession.value?.startedAtMs ?: System.currentTimeMillis()

        ensureForegroundNotification(game?.name ?: "Game Session")
        attachOrRebuildOverlay(game)
        ensureTelemetryRunning()
        scheduleAutoCloseIfNeeded(game?.floating)
        return START_NOT_STICKY
    }

    /**
     * Handle Portrait <-> Landscape rotation smoothly (e.g. launching Free Fire):
     * keeps panel clamped inside new display bounds, adapts scroll height for landscape,
     * and preserves live telemetry without dropping or blanking device info.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isClosedStandby || rootView == null) return
        val lp = layoutParams ?: return
        val screenW = resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1)

        if (currentMode == FloatingMode.EDGE_HIDDEN) {
            lp.y = lp.y.coerceIn(dp(32), (screenH - dp(96)).coerceAtLeast(dp(40)))
        } else {
            lp.x = lp.x.coerceIn(0, (screenW - dp(80)).coerceAtLeast(0))
            lp.y = lp.y.coerceIn(0, (screenH - dp(80)).coerceAtLeast(0))
        }
        scrollView?.let { sv ->
            val maxBodyH = computeFullScrollHeightPx()
            val curLp = sv.layoutParams
            if (curLp != null && curLp.height != maxBodyH) {
                curLp.height = maxBodyH
                sv.layoutParams = curLp
            }
        }
        runCatching { rootView?.let { wm?.updateViewLayout(it, lp) } }
        applyCachedTelemetryToViews()
        ensureTelemetryRunning()
    }

    private fun computeFullScrollHeightPx(): Int {
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(dp(360))
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val target = if (isLandscape) (screenH * 0.62f).toInt() else dp(330)
        return target.coerceIn(dp(180), (screenH - dp(110)).coerceAtLeast(dp(180)))
    }

    private fun ensureForegroundNotification(gameName: String) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Floating Game Panel", NotificationManager.IMPORTANCE_LOW)
            )
            val notif = buildOverlayNotification(gameName)
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }
    }

    private fun refreshNotification() {
        runCatching {
            val gameName = core.gameLibrary.find(activePkg)?.name ?: "Game Session"
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, buildOverlayNotification(gameName))
        }
    }

    private fun buildOverlayNotification(gameName: String): Notification {
        val open = PendingIntent.getActivity(
            this, 10, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val showIntent = PendingIntent.getService(
            this,
            12,
            Intent(this, FloatingOverlayService::class.java).apply {
                action = ACTION_SHOW
                putExtra(EXTRA_GAME_PKG, activePkg)
                putExtra(EXTRA_PREVIEW, activePreview)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val hideEdgeIntent = PendingIntent.getService(
            this,
            13,
            Intent(this, FloatingOverlayService::class.java).setAction(ACTION_HIDE_EDGE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val closeStandbyIntent = PendingIntent.getService(
            this,
            14,
            Intent(this, FloatingOverlayService::class.java).setAction(ACTION_CLOSE_STANDBY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, FloatingOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val contentText = when {
            isClosedStandby -> "Panel closed for $gameName · Tap Show Panel to reopen"
            currentMode == FloatingMode.EDGE_HIDDEN -> "Hidden on screen edge · Tap tab or Show Panel"
            else -> "Active for $gameName (${currentMode.label}) · Hide or Close anytime"
        }

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("DXCBOOSTER Floating Panel")
            .setContentText(contentText)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)

        when {
            isClosedStandby -> {
                builder.addAction(Notification.Action.Builder(null, "Show Panel", showIntent).build())
                builder.addAction(Notification.Action.Builder(null, "End", stopIntent).build())
            }
            currentMode == FloatingMode.EDGE_HIDDEN -> {
                builder.addAction(Notification.Action.Builder(null, "Show Panel", showIntent).build())
                builder.addAction(Notification.Action.Builder(null, "Close", closeStandbyIntent).build())
            }
            else -> {
                builder.addAction(Notification.Action.Builder(null, "Hide", hideEdgeIntent).build())
                builder.addAction(Notification.Action.Builder(null, "Close", closeStandbyIntent).build())
            }
        }
        return builder.build()
    }

    private fun attachOrRebuildOverlay(game: SmartGameEntry?) {
        detachOverlayViewOnly()
        val windowManager = getSystemService(WindowManager::class.java) ?: return
        wm = windowManager

        val cfg = game?.floating ?: FloatingGameConfig(enabled = true, mode = currentMode)
        val isEdge = currentMode == FloatingMode.EDGE_HIDDEN
        val screenW = resources.displayMetrics.widthPixels.coerceAtLeast(dp(320))
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(dp(320))

        var windowFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        // Enable real hardware frosted glass blur behind the floating window on Android 12+ where OEM permits
        val useHardwareBlur = Build.VERSION.SDK_INT >= 31 && runCatching { windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)
        if (useHardwareBlur) {
            windowFlags = windowFlags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            windowFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= 31 && useHardwareBlur) {
                runCatching { blurBehindRadius = dp(if (isEdge) 16 else 28) }
            }
            if (isEdge) {
                gravity = Gravity.TOP or if (cfg.edgeRight) Gravity.END else Gravity.START
                x = 0
                y = cfg.edgeY.coerceIn(dp(36), (screenH - dp(96)).coerceAtLeast(dp(48)))
            } else {
                gravity = Gravity.TOP or Gravity.START
                x = cfg.lastX.coerceIn(0, (screenW - dp(80)).coerceAtLeast(0))
                y = cfg.lastY.coerceIn(0, (screenH - dp(80)).coerceAtLeast(0))
            }
        }
        layoutParams = params

        val built = when (currentMode) {
            FloatingMode.MINI -> buildMiniBubble(cfg)
            FloatingMode.COMPACT -> buildCompactBar(game, cfg)
            FloatingMode.FULL -> buildFullPanel(game, cfg)
            FloatingMode.EDGE_HIDDEN -> buildEdgeTab(cfg)
        }
        built.alpha = if (isEdge) cfg.alpha.coerceIn(0.55f, 0.90f) else cfg.alpha.coerceIn(0.45f, 1f)
        rootView = built

        runCatching {
            windowManager.addView(built, params)
            // Subtle pop-in spring entrance for liquid glass feel
            built.scaleX = 0.94f
            built.scaleY = 0.94f
            built.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(190L)
                .setInterpolator(OvershootInterpolator(1.4f))
                .start()
            refreshNotification()
            // Immediately paint cached stats so UI NEVER flashes "--" after rebuild!
            applyCachedTelemetryToViews()
            if (!isEdge && !isClosedStandby) ensureTelemetryRunning()
            core.logger.log(Tag.FLOAT, Status.OK, "Floating overlay active (${currentMode.label}) for ${game?.name ?: activePkg}")
        }.onFailure { e ->
            core.logger.log(Tag.FLOAT, Status.ERR, "Failed to attach overlay: ${e.message}")
            rootView = null
            stopSelf()
        }
    }

    /** Sleek translucent crystal pull-tab docked flush on the left or right screen edge; 1 tap restores panel. */
    private fun buildEdgeTab(cfg: FloatingGameConfig): View {
        val rightEdge = cfg.edgeRight
        val tabW = dp(28)
        val tabH = dp(72)
        val outerR = dp(16).toFloat()
        val radii = if (rightEdge) {
            floatArrayOf(outerR, outerR, 0f, 0f, 0f, 0f, outerR, outerR)
        } else {
            floatArrayOf(0f, 0f, outerR, outerR, outerR, outerR, 0f, 0f)
        }
        val base = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#8C0E1B2E"), Color.parseColor("#78070C16"))
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = radii
            setStroke(dp(1), Color.parseColor("#AA00E5FF"))
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#44FFFFFF"), Color.parseColor("#00FFFFFF"))
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = radii
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = LayerDrawable(arrayOf(base, sheen))
            layoutParams = LinearLayout.LayoutParams(tabW, tabH)
            minimumWidth = tabW
            minimumHeight = tabH
            contentDescription = "Show DXCBOOSTER Floating Panel"
        }

        container.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(3), dp(20)).apply { bottomMargin = dp(4) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(2).toFloat()
                setColor(Color.parseColor("#39FF14"))
            }
        })

        container.addView(TextView(this).apply {
            text = if (rightEdge) "❮" else "❯"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })

        attachEdgeTabDragAndTap(container, rightEdge, cfg.positionLocked) {
            restoreFromEdge()
        }
        return container
    }

    private fun buildMiniBubble(cfg: FloatingGameConfig): View {
        val sizePx = dp((54f * cfg.scale).toInt().coerceIn(44, 76))
        return TextView(this).apply {
            text = "DXC"
            setTextColor(Color.parseColor("#39FF14"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * cfg.scale.coerceIn(0.85f, 1.25f))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = liquidGlassPanelDrawable(cornerDp = 28f, accentHex = "#00E5FF", bodyTopHex = "#990D1A2B", bodyBotHex = "#80060B14")
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            minWidth = sizePx
            minHeight = sizePx
            attachDragAndTap(
                view = this,
                locked = cfg.positionLocked,
                onTap = { switchMode(FloatingMode.FULL) },
                onLongPress = { hideToEdge(showHint = true) }
            )
        }
    }

    private fun buildCompactBar(game: SmartGameEntry?, cfg: FloatingGameConfig): View {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = liquidGlassPanelDrawable(cornerDp = 22f, accentHex = "#00E5FF")
            layoutTransition = createSmoothTransition()
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val info = TextView(this).apply {
            text = "DXC · --°C · RAM --% · 00:00"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * cfg.scale.coerceIn(0.85f, 1.2f))
            typeface = Typeface.MONOSPACE
        }
        tvCompactLine = info
        row.addView(info)

        val compactLoader = createSlimLoader("#39FF14")

        row.addView(pillButton("RAM", "#39FF14") {
            resetAutoClose(cfg)
            scope.launch {
                compactLoader.visibility = View.VISIBLE
                core.performanceEngine.cleanNow()
                refreshStatsOnce()
                delay(300)
                compactLoader.visibility = View.GONE
                toast("RAM Optimizer triggered")
            }
        })
        row.addView(pillButton("FULL", "#FFD600") { switchMode(FloatingMode.FULL) })
        row.addView(pillButton("HIDE", "#00E5FF") { hideToEdge(showHint = true) })
        row.addView(pillButton("✕", "#FF3B30") { closeToStandby(showHint = true) })

        outer.addView(row)
        outer.addView(compactLoader)
        attachDragAndTap(outer, cfg.positionLocked, onTap = null)
        return outer
    }

    private fun buildFullPanel(game: SmartGameEntry?, cfg: FloatingGameConfig): View {
        hudValueViews.clear()
        val widthPx = dp((314f * cfg.scale).toInt().coerceIn(264, 376))
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
            background = liquidGlassPanelDrawable(cornerDp = 24f, accentHex = "#9900E5FF")
            layoutParams = LinearLayout.LayoutParams(widthPx, LinearLayout.LayoutParams.WRAP_CONTENT)
            layoutTransition = createSmoothTransition()
        }

        // 1) Draggable Liquid Glass Header Bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = game?.name ?: "DXCBOOSTER Game Panel"
            setTextColor(Color.parseColor("#FFD600"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        })
        val timerTv = TextView(this).apply {
            text = "Session 00:00 · Live"
            setTextColor(Color.parseColor("#BFD2E4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.MONOSPACE
        }
        tvTimer = timerTv
        titleCol.addView(timerTv)
        header.addView(titleCol)

        var lockedState = cfg.positionLocked
        lateinit var lockBtn: TextView
        lockBtn = pillButton(if (lockedState) "🔒" else "🔓", "#00E5FF") {
            resetAutoClose(cfg)
            lockedState = !lockedState
            lockBtn.text = if (lockedState) "🔒" else "🔓"
            core.gameLibrary.updateFloatingConfig(activePkg) { it.copy(positionLocked = lockedState) }
            attachDragAndTap(header, lockedState, onTap = null)
            toast(if (lockedState) "Panel position locked" else "Panel unlocked · Drag header to move")
        }
        header.addView(lockBtn)
        header.addView(pillButton("CMP", "#FFD600") { switchMode(FloatingMode.COMPACT) })
        header.addView(pillButton("MIN", "#39FF14") { switchMode(FloatingMode.MINI) })
        header.addView(pillButton("HIDE", "#00E5FF") { hideToEdge(showHint = true) })
        header.addView(pillButton("✕", "#FF3B30") { closeToStandby(showHint = true) })
        attachDragAndTap(header, lockedState, onTap = null)
        outer.addView(header)

        // Subtle glass divider line
        outer.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                topMargin = dp(8)
                bottomMargin = dp(2)
            }
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.TRANSPARENT, Color.parseColor("#55FFFFFF"), Color.TRANSPARENT)
            )
        })

        // Scrollable controls body (adapts height for landscape vs portrait)
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(widthPx - dp(24), computeFullScrollHeightPx())
            isVerticalScrollBarEnabled = false
        }
        scrollView = scroll

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            layoutTransition = createSmoothTransition()
        }

        // 2) Live HUD Widgets + Inline HUD Layout Selector
        val currentLayout = core.hudLayouts.find(game?.hudLayoutId ?: "layout_ff_clean")
        val hudHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        }
        val hudHeaderLabel = TextView(this).apply {
            text = "HUD · ${currentLayout.name.uppercase(Locale.US)} ▾"
            setTextColor(Color.parseColor("#B8D4EA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(2), dp(4), dp(4), dp(4))
        }
        val hudPickerTray = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = liquidGlassSubCardDrawable("#6600E5FF")
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4); bottomMargin = dp(4) }
        }
        val hudGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun renderHudGrid(layoutId: String) {
            val l = core.hudLayouts.find(layoutId)
            hudHeaderLabel.text = "HUD · ${l.name.uppercase(Locale.US)} ▾"
            hudGrid.removeAllViews()
            hudValueViews.clear()
            l.widgets.filter { it.visible }.chunked(2).forEach { pair ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(5) }
                }
                pair.forEach { w ->
                    val chip = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(9), dp(7), dp(9), dp(7))
                        background = liquidGlassSubCardDrawable("#44FFFFFF")
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = dp(5)
                        }
                    }
                    chip.addView(TextView(this).apply {
                        text = w.type.shortLabel
                        setTextColor(Color.parseColor("#00E5FF"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                        typeface = Typeface.DEFAULT_BOLD
                    })
                    val valTv = TextView(this).apply {
                        text = "--"
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        typeface = Typeface.MONOSPACE
                    }
                    hudValueViews[w.type] = valTv
                    chip.addView(valTv)
                    row.addView(chip)
                }
                hudGrid.addView(row)
            }
            applyCachedTelemetryToViews()
        }

        renderHudGrid(currentLayout.id)

        // Multi-option inline tray references (mutual exclusion so UI stays crisp & tidy)
        lateinit var modePickerTray: LinearLayout
        fun toggleInlinePicker(target: InlinePicker, onPopulate: () -> Unit = {}) {
            resetAutoClose(cfg)
            openPicker = if (openPicker == target) InlinePicker.NONE else target
            hudPickerTray.visibility = if (openPicker == InlinePicker.HUD) View.VISIBLE else View.GONE
            modePickerTray.visibility = if (openPicker == InlinePicker.PERF || openPicker == InlinePicker.TOUCH) View.VISIBLE else View.GONE
            if (openPicker != InlinePicker.NONE) onPopulate()
        }

        attachPressAnimation(hudHeaderLabel)
        hudHeaderLabel.setOnClickListener {
            toggleInlinePicker(InlinePicker.HUD) {
                hudPickerTray.removeAllViews()
                hudPickerTray.addView(TextView(this).apply {
                    text = "SELECT HUD LAYOUT"
                    setTextColor(Color.parseColor("#00E5FF"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, 0, 0, dp(5))
                })
                val activeId = core.gameLibrary.find(activePkg)?.hudLayoutId ?: currentLayout.id
                core.hudLayouts.layouts.value.forEach { layoutOpt ->
                    val selected = layoutOpt.id == activeId
                    val btn = pickerOptionButton(
                        label = if (selected) "✓ ${layoutOpt.name}" else layoutOpt.name,
                        accentHex = "#00E5FF",
                        selected = selected
                    ) {
                        resetAutoClose(cfg)
                        core.gameLibrary.find(activePkg)?.let {
                            core.gameLibrary.upsert(it.copy(hudLayoutId = layoutOpt.id))
                        }
                        renderHudGrid(layoutOpt.id)
                        openPicker = InlinePicker.NONE
                        hudPickerTray.visibility = View.GONE
                        toast("HUD switched: ${layoutOpt.name}")
                    }
                    (btn.layoutParams as? LinearLayout.LayoutParams)?.apply {
                        width = LinearLayout.LayoutParams.MATCH_PARENT
                        weight = 0f
                        marginEnd = 0
                        bottomMargin = dp(4)
                    }
                    hudPickerTray.addView(btn)
                }
            }
        }
        hudHeaderRow.addView(hudHeaderLabel)
        body.addView(hudHeaderRow)
        body.addView(hudPickerTray)
        body.addView(hudGrid)

        // 3) Quick Controls (All with click animation + slim neon loading progress bar + in-place updates!)
        body.addView(sectionLabel("QUICK CONTROLS"))
        val ramTv = TextView(this).apply {
            text = "RAM: reading live telemetry..."
            setTextColor(Color.parseColor("#39FF14"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.MONOSPACE
        }
        tvRamLine = ramTv
        body.addView(ramTv)

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        lateinit var ramChip: ActionChipView
        ramChip = createActionChip("Clean RAM", "#39FF14") {
            resetAutoClose(cfg)
            scope.launch {
                ramChip.setLoading(true, "Cleaning...")
                core.performanceEngine.cleanNow()
                refreshStatsOnce()
                delay(350)
                ramChip.setLoading(false, "Clean RAM")
                toast("RAM clean complete")
            }
        }
        row1.addView(ramChip.container)

        lateinit var focusChip: ActionChipView
        val initFocusOn = core.gamingFocus.active.value
        focusChip = createActionChip(
            label = if (initFocusOn) "Focus: ON" else "Focus: OFF",
            colorHex = if (initFocusOn) "#FFD600" else "#B8C8D8"
        ) {
            resetAutoClose(cfg)
            scope.launch {
                focusChip.setLoading(true, "Applying...")
                val latestGame = core.gameLibrary.find(activePkg)
                val res = if (core.gamingFocus.active.value) {
                    core.gamingFocus.restorePreviousSettings("Overlay toggle")
                } else {
                    core.gamingFocus.enableDnd(activePkg, latestGame?.name ?: "Game", latestGame?.focus?.suppressNotifications ?: false)
                }
                delay(320)
                val nowOn = core.gamingFocus.active.value
                focusChip.updateAccent(if (nowOn) "#FFD600" else "#B8C8D8")
                focusChip.setLoading(false, if (nowOn) "Focus: ON" else "Focus: OFF")
                toast(res.message)
            }
        }
        row1.addView(focusChip.container)
        body.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        lateinit var rotChip: ActionChipView
        val initRotLocked = isRotationLocked()
        rotChip = createActionChip(
            label = if (initRotLocked) "Rot: Locked" else "Rot: Auto",
            colorHex = "#00E5FF"
        ) {
            resetAutoClose(cfg)
            scope.launch {
                rotChip.setLoading(true, "Updating...")
                toggleRotationLock()
                delay(300)
                val nowLocked = isRotationLocked()
                rotChip.setLoading(false, if (nowLocked) "Rot: Locked" else "Rot: Auto")
            }
        }
        row2.addView(rotChip.container)

        lateinit var shotChip: ActionChipView
        shotChip = createActionChip("Screenshot", "#FF2E88") {
            resetAutoClose(cfg)
            scope.launch {
                shotChip.setLoading(true, "Capturing...")
                takeSupportedScreenshotSuspend()
                shotChip.setLoading(false, "Screenshot")
            }
        }
        row2.addView(shotChip.container)
        body.addView(row2)

        // 4) Multi-Option Mode Selectors (Perf Mode & Touch Preset) with Inline Expanding Glass Tray!
        var activePerfMode = game?.performanceMode ?: core.store.config.value.performanceMode
        var activeTouchTier = game?.touchPreset ?: core.store.config.value.tier

        val row3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        modePickerTray = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = liquidGlassSubCardDrawable("#66B366FF")
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        lateinit var perfChip: ActionChipView
        lateinit var touchChip: ActionChipView

        perfChip = createActionChip("Perf: ${activePerfMode.name} ▾", "#FF7A00") {
            toggleInlinePicker(InlinePicker.PERF) {
                modePickerTray.removeAllViews()
                modePickerTray.background = liquidGlassSubCardDrawable("#77FF7A00")
                modePickerTray.addView(TextView(this).apply {
                    text = "PERFORMANCE PROFILE"
                    setTextColor(Color.parseColor("#FF7A00"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, 0, 0, dp(6))
                })
                val optRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                PerformanceMode.entries.forEach { modeOpt ->
                    val sel = modeOpt == activePerfMode
                    optRow.addView(pickerOptionButton(
                        label = if (sel) "● ${modeOpt.name}" else modeOpt.name,
                        accentHex = "#FF7A00",
                        selected = sel
                    ) {
                        resetAutoClose(cfg)
                        activePerfMode = modeOpt
                        openPicker = InlinePicker.NONE
                        modePickerTray.visibility = View.GONE
                        scope.launch {
                            perfChip.setLoading(true, "Applying...")
                            core.gameLibrary.find(activePkg)?.let {
                                core.gameLibrary.upsert(it.copy(performanceMode = modeOpt))
                            }
                            core.performanceEngine.setPerformanceMode(modeOpt)
                            delay(320)
                            perfChip.setLoading(false, "Perf: ${modeOpt.name} ▾")
                            toast("Performance profile: ${modeOpt.name}")
                        }
                    })
                }
                modePickerTray.addView(optRow)
            }
        }
        row3.addView(perfChip.container)

        touchChip = createActionChip("Touch: ${activeTouchTier.name} ▾", "#B366FF") {
            toggleInlinePicker(InlinePicker.TOUCH) {
                modePickerTray.removeAllViews()
                modePickerTray.background = liquidGlassSubCardDrawable("#77B366FF")
                modePickerTray.addView(TextView(this).apply {
                    text = "TOUCH PRESET (APP/SYSTEM TIMING)"
                    setTextColor(Color.parseColor("#D099FF"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, 0, 0, dp(6))
                })
                val optRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                Tier.entries.forEach { tierOpt ->
                    val sel = tierOpt == activeTouchTier
                    optRow.addView(pickerOptionButton(
                        label = if (sel) "● ${tierOpt.name}" else tierOpt.name,
                        accentHex = "#B366FF",
                        selected = sel
                    ) {
                        resetAutoClose(cfg)
                        activeTouchTier = tierOpt
                        openPicker = InlinePicker.NONE
                        modePickerTray.visibility = View.GONE
                        scope.launch {
                            touchChip.setLoading(true, "Applying...")
                            core.gameLibrary.find(activePkg)?.let {
                                core.gameLibrary.upsert(it.copy(touchPreset = tierOpt))
                            }
                            core.performanceEngine.setTier(tierOpt)
                            delay(320)
                            touchChip.setLoading(false, "Touch: ${tierOpt.name} ▾")
                            toast("Touch preset: ${tierOpt.name}")
                        }
                    })
                }
                modePickerTray.addView(optRow)
            }
        }
        row3.addView(touchChip.container)
        body.addView(row3)
        body.addView(modePickerTray)

        // 5) Brightness Slider (WRITE_SETTINGS gated)
        body.addView(sectionLabel("BRIGHTNESS"))
        val canWrite = Settings.System.canWrite(this)
        if (canWrite) {
            val curBright = runCatching {
                Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            }.getOrDefault(128)
            body.addView(SeekBar(this).apply {
                max = 255
                progress = curBright.coerceIn(10, 255)
                progressTintList = ColorStateList.valueOf(Color.parseColor("#00E5FF"))
                thumbTintList = ColorStateList.valueOf(Color.parseColor("#39FF14"))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                        if (fromUser) {
                            resetAutoClose(cfg)
                            runCatching {
                                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
                                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, value.coerceIn(10, 255))
                            }
                        }
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            })
        } else {
            body.addView(TextView(this).apply {
                text = "Grant Modify System Settings in DXCBOOSTER Permissions to control brightness."
                setTextColor(Color.parseColor("#FFB020"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            })
        }

        // 6) Media Volume Slider (AudioManager — zero extra permissions)
        body.addView(sectionLabel("MEDIA VOLUME"))
        val audio = getSystemService(AudioManager::class.java)
        val maxVol = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val curVol = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 8
        body.addView(SeekBar(this).apply {
            max = maxVol
            progress = curVol
            progressTintList = ColorStateList.valueOf(Color.parseColor("#B366FF"))
            thumbTintList = ColorStateList.valueOf(Color.parseColor("#FFD600"))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) {
                        resetAutoClose(cfg)
                        runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0) }
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        // 7) Sensitivity Notes Quick Reference
        val sens = core.sensitivity.find(game?.sensitivityProfileId) ?: core.sensitivity.forGame(activePkg)
        val noteText = buildString {
            if (sens != null) {
                append("${sens.name}: GEN ${sens.general} · RD ${sens.redDot} · 2X ${sens.scope2x} · 4X ${sens.scope4x} · SNP ${sens.sniperScope}")
                if (sens.notes.isNotBlank()) append("\n${sens.notes}")
            }
            if (!game?.sensitivityNotes.isNullOrBlank()) {
                if (isNotEmpty()) append("\n")
                append(game?.sensitivityNotes)
            }
        }
        if (noteText.isNotBlank()) {
            body.addView(sectionLabel("SENSITIVITY NOTES"))
            body.addView(TextView(this).apply {
                text = noteText
                setTextColor(Color.parseColor("#E6F0FA"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setPadding(dp(9), dp(7), dp(9), dp(7))
                background = liquidGlassSubCardDrawable("#4400E5FF")
            })
        }

        scroll.addView(body)
        outer.addView(scroll)
        return outer
    }

    private fun switchMode(next: FloatingMode) {
        isClosedStandby = false
        openPicker = InlinePicker.NONE
        if (next == FloatingMode.FULL || next == FloatingMode.COMPACT) {
            lastExpandedMode = next
        }
        currentMode = next
        if (activePkg.isNotBlank() && next != FloatingMode.EDGE_HIDDEN) {
            core.gameLibrary.updateFloatingConfig(activePkg) { it.copy(mode = next) }
        }
        val game = core.gameLibrary.find(activePkg)
        attachOrRebuildOverlay(game)
        ensureTelemetryRunning()
        scheduleAutoCloseIfNeeded(game?.floating)
    }

    private fun hideToEdge(showHint: Boolean) {
        isClosedStandby = false
        openPicker = InlinePicker.NONE
        if (currentMode == FloatingMode.FULL || currentMode == FloatingMode.COMPACT) {
            lastExpandedMode = currentMode
        }
        currentMode = FloatingMode.EDGE_HIDDEN
        val game = core.gameLibrary.find(activePkg)
        attachOrRebuildOverlay(game)
        tickerJob?.cancel()
        autoCloseJob?.cancel()
        if (showHint) {
            toast("Hidden to screen edge · Tap the glowing side tab to reopen")
        }
    }

    private fun restoreFromEdge() {
        val target = if (lastExpandedMode == FloatingMode.EDGE_HIDDEN) FloatingMode.FULL else lastExpandedMode
        switchMode(target)
    }

    private fun closeToStandby(showHint: Boolean) {
        openPicker = InlinePicker.NONE
        if (currentMode == FloatingMode.FULL || currentMode == FloatingMode.COMPACT) {
            lastExpandedMode = currentMode
        }
        isClosedStandby = true
        stopTelemetryAndDetach()
        refreshNotification()
        core.logger.log(Tag.FLOAT, Status.OK, "Floating panel closed to standby (reopen via Notification 'Show Panel')")
        if (showHint) {
            toast("Panel closed · Tap 'Show Panel' in notification to reopen anytime")
        }
    }

    private fun ensureTelemetryRunning() {
        if (isClosedStandby || currentMode == FloatingMode.EDGE_HIDDEN) return
        if (tickerJob?.isActive == true) {
            applyCachedTelemetryToViews()
            return
        }
        tickerJob = scope.launch {
            while (isActive) {
                refreshStatsOnce()
                delay(2000)
            }
        }
    }

    private suspend fun refreshStatsOnce() {
        val stats = withContext(Dispatchers.IO) { readStats(this@FloatingOverlayService) }
        val now = System.currentTimeMillis()
        if (now - lastLatencyCheckAt >= 8_000L && stats.networkStatus != "Offline") {
            lastLatencyCheckAt = now
            lastLatencyMs = withContext(Dispatchers.IO) { measureTcpLatencyMs(900) }
        } else if (stats.networkStatus == "Offline") {
            lastLatencyMs = null
        }
        latestStats = stats
        core.sessionDetector.updatePeakTemp(stats.tempC)
        applyCachedTelemetryToViews()
    }

    private fun applyCachedTelemetryToViews() {
        val stats = latestStats ?: return
        val now = System.currentTimeMillis()
        val elapsedSec = ((now - sessionStartMs) / 1000L).coerceAtLeast(0L)
        val timerStr = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)

        tvTimer?.text = "Session $timerStr · ${stats.networkStatus}"
        tvCompactLine?.text = String.format(
            Locale.US,
            "%.1f°C · RAM %d%% · %s · %s",
            stats.tempC,
            stats.freePercent,
            stats.networkStatus,
            timerStr
        )
        tvRamLine?.text = String.format(
            Locale.US,
            "RAM: %.1f / %.1f GB free (%d%%)",
            stats.freeGb,
            stats.totalGb,
            stats.freePercent
        )

        hudValueViews[HudWidgetType.BATTERY_PERCENT]?.text =
            if (stats.batteryPercent >= 0) "${stats.batteryPercent}%" else "N/A"
        hudValueViews[HudWidgetType.BATTERY_TEMP]?.text =
            if (stats.tempC > 0f) "${stats.tempC}°C" else "N/A"
        hudValueViews[HudWidgetType.RAM_INFO]?.text =
            String.format(Locale.US, "%.1f GB (%d%%)", stats.freeGb, stats.freePercent)
        hudValueViews[HudWidgetType.SESSION_TIMER]?.text = timerStr
        hudValueViews[HudWidgetType.NETWORK_STATUS]?.text = stats.networkStatus
        hudValueViews[HudWidgetType.NETWORK_LATENCY]?.text =
            lastLatencyMs?.let { "$it ms" } ?: "N/A"
        hudValueViews[HudWidgetType.THERMAL_STATUS]?.text = stats.thermal
    }

    private fun scheduleAutoCloseIfNeeded(cfg: FloatingGameConfig?) {
        autoCloseJob?.cancel()
        if (cfg == null || !cfg.autoClose5s || currentMode == FloatingMode.MINI || currentMode == FloatingMode.EDGE_HIDDEN || isClosedStandby) return
        autoCloseJob = scope.launch {
            delay(5_200L)
            if (isActive && !isClosedStandby && (currentMode == FloatingMode.FULL || currentMode == FloatingMode.COMPACT)) {
                hideToEdge(showHint = false)
            }
        }
    }

    private fun resetAutoClose(cfg: FloatingGameConfig?) {
        scheduleAutoCloseIfNeeded(cfg)
    }

    private fun isRotationLocked(): Boolean = runCatching {
        Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 0
    }.getOrDefault(false)

    private fun toggleRotationLock() {
        if (!Settings.System.canWrite(this)) {
            toast("Grant Modify System Settings permission to toggle rotation lock.")
            return
        }
        runCatching {
            val locked = isRotationLocked()
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (locked) 1 else 0)
            toast(if (locked) "Auto-rotation restored" else "Rotation locked")
        }.onFailure { toast("Could not change rotation setting") }
    }

    private suspend fun takeSupportedScreenshotSuspend() {
        if (core.shizuku.state.value != ShizukuState.CONNECTED) {
            delay(250)
            toast("Screenshot shortcut requires Shizuku shell connection (use device buttons otherwise).")
            return
        }
        val outPath = "/sdcard/Pictures/DXCBOOSTER_${System.currentTimeMillis()}.png"
        val res = withContext(Dispatchers.IO) {
            core.shizuku.exec("mkdir -p /sdcard/Pictures && screencap -p '$outPath'", 10_000)
        }
        if (res.ok) {
            core.logger.log(Tag.FLOAT, Status.OK, "Screenshot saved: $outPath")
            toast("Saved screenshot to Pictures/")
        } else {
            core.logger.log(Tag.FLOAT, Status.WARN, "Screenshot failed: ${res.err}")
            toast("Screenshot unavailable on this ROM")
        }
    }

    // ---------------- Interactive Widgets, Animations & Liquid Glass Drawables ----------------

    private class ActionChipView(
        val container: LinearLayout,
        val labelView: TextView,
        val loader: ProgressBar,
        private val updateBg: (String) -> Unit
    ) {
        fun setLoading(loading: Boolean, text: String? = null) {
            if (text != null) labelView.text = text
            loader.visibility = if (loading) View.VISIBLE else View.GONE
            container.isEnabled = !loading
            container.alpha = if (loading) 0.92f else 1f
        }

        fun updateAccent(colorHex: String) {
            val parsed = Color.parseColor(colorHex)
            labelView.setTextColor(parsed)
            loader.indeterminateDrawable?.setColorFilter(parsed, PorterDuff.Mode.SRC_IN)
            updateBg(colorHex)
        }
    }

    private fun createActionChip(label: String, colorHex: String, onClick: () -> Unit): ActionChipView {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(7), dp(8), dp(5))
            background = liquidGlassButtonDrawable(cornerDp = 13f, accentHex = colorHex)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(5)
            }
            isClickable = true
            isFocusable = true
        }
        val tv = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(colorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }
        val loader = createSlimLoader(colorHex)
        box.addView(tv)
        box.addView(loader)
        attachPressAnimation(box)
        box.setOnClickListener { onClick() }
        return ActionChipView(box, tv, loader) { nextHex ->
            box.background = liquidGlassButtonDrawable(cornerDp = 13f, accentHex = nextHex)
        }
    }

    private fun createSlimLoader(colorHex: String): ProgressBar =
        ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.GONE
            indeterminateDrawable?.mutate()?.setColorFilter(Color.parseColor(colorHex), PorterDuff.Mode.SRC_IN)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(3)
            ).apply {
                topMargin = dp(4)
            }
        }

    private fun pickerOptionButton(
        label: String,
        accentHex: String,
        selected: Boolean,
        onClick: () -> Unit
    ): TextView = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(if (selected) Color.parseColor("#05080F") else Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        typeface = Typeface.DEFAULT_BOLD
        maxLines = 1
        setPadding(dp(6), dp(8), dp(6), dp(8))
        background = if (selected) {
            val fill = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor(accentHex))
                setStroke(dp(1), Color.parseColor("#CCFFFFFF"))
            }
            RippleDrawable(ColorStateList.valueOf(Color.parseColor("#55FFFFFF")), fill, null)
        } else {
            liquidGlassButtonDrawable(cornerDp = 10f, accentHex = accentHex)
        }
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(4)
        }
        attachPressAnimation(this)
        setOnClickListener { onClick() }
    }

    private fun pillButton(label: String, colorHex: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(colorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = liquidGlassButtonDrawable(cornerDp = 12f, accentHex = colorHex)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(4) }
            attachPressAnimation(this)
            setOnClickListener { onClick() }
        }

    /** Tactile spring press & bounce-back animation + subtle haptic tick for every floating button. */
    private fun attachPressAnimation(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    v.animate()
                        .scaleX(0.91f)
                        .scaleY(0.91f)
                        .alpha(0.84f)
                        .setDuration(75L)
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(180L)
                        .setInterpolator(OvershootInterpolator(2.0f))
                        .start()
                }
            }
            false
        }
    }

    private fun createSmoothTransition(): LayoutTransition = LayoutTransition().apply {
        enableTransitionType(LayoutTransition.CHANGING)
        setDuration(190L)
    }

    /** Multi-layered iOS/Liquid Glass frosted panel drawable with translucent ice gradient + specular rim. */
    private fun liquidGlassPanelDrawable(
        cornerDp: Float,
        accentHex: String,
        bodyTopHex: String = "#78101C30",
        bodyBotHex: String = "#68060B15"
    ): Drawable {
        val radius = dp(cornerDp.toInt()).toFloat()
        val frostBody = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor(bodyTopHex),
                Color.parseColor("#600B1424"),
                Color.parseColor(bodyBotHex)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setStroke(dp(1), Color.parseColor(accentHex))
        }
        val topSpecularSheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.parseColor("#3BFFFFFF"),
                Color.parseColor("#0DFFFFFF"),
                Color.TRANSPARENT
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
        }
        val innerWhiteRim = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(Color.TRANSPARENT)
            setStroke(dp(1), Color.parseColor("#44FFFFFF"))
        }
        return LayerDrawable(arrayOf(frostBody, topSpecularSheen, innerWhiteRim)).apply {
            setLayerInset(2, dp(1), dp(1), dp(1), dp(1))
        }
    }

    /** Translucent crystal sub-card for HUD tiles, inline mode pickers, and sensitivity notes. */
    private fun liquidGlassSubCardDrawable(strokeHex: String): Drawable {
        val r = dp(13).toFloat()
        val body = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#54192A42"), Color.parseColor("#4209111E"))
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
            setStroke(dp(1), Color.parseColor(strokeHex))
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#2AFFFFFF"), Color.TRANSPARENT)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
        }
        return LayerDrawable(arrayOf(body, sheen))
    }

    /** Glossy Liquid Glass clickable button with native RippleDrawable splash. */
    private fun liquidGlassButtonDrawable(cornerDp: Float, accentHex: String): Drawable {
        val r = dp(cornerDp.toInt()).toFloat()
        val accent = Color.parseColor(accentHex)
        val tintFill = Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent))
        val body = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#34FFFFFF"), tintFill)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
            setStroke(dp(1), Color.argb(175, Color.red(accent), Color.green(accent), Color.blue(accent)))
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
            setColor(Color.WHITE)
        }
        val rippleColor = ColorStateList.valueOf(Color.argb(110, Color.red(accent), Color.green(accent), Color.blue(accent)))
        return RippleDrawable(rippleColor, body, mask)
    }

    private fun attachDragAndTap(
        view: View,
        locked: Boolean,
        onTap: (() -> Unit)?,
        onLongPress: (() -> Unit)? = null
    ) {
        var initX = 0
        var initY = 0
        var downRawX = 0f
        var downRawY = 0f
        var downTime = 0L
        var moved = false
        view.setOnTouchListener { _, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = lp.x
                    initY = lp.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downTime = System.currentTimeMillis()
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!locked) {
                        val dx = (event.rawX - downRawX).toInt()
                        val dy = (event.rawY - downRawY).toInt()
                        if (abs(dx) > 6 || abs(dy) > 6) moved = true
                        lp.x = (initX + dx).coerceAtLeast(0)
                        lp.y = (initY + dy).coerceAtLeast(0)
                        runCatching { rootView?.let { wm?.updateViewLayout(it, lp) } }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved && activePkg.isNotBlank()) {
                        core.gameLibrary.updateFloatingConfig(activePkg) {
                            it.copy(lastX = lp.x, lastY = lp.y)
                        }
                    } else if (!moved) {
                        val heldMs = System.currentTimeMillis() - downTime
                        if (onLongPress != null && heldMs >= 450L) {
                            onLongPress()
                        } else {
                            onTap?.invoke()
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    /** Edge Tab drag: moves smoothly vertically along screen edge, or flips side if dragged past screen midpoint. */
    private fun attachEdgeTabDragAndTap(
        view: View,
        currentlyRightEdge: Boolean,
        locked: Boolean,
        onTap: () -> Unit
    ) {
        var initY = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false
        view.setOnTouchListener { v, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            val screenW = resources.displayMetrics.widthPixels.coerceAtLeast(1)
            val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initY = lp.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    v.animate().scaleX(0.90f).scaleY(0.94f).setDuration(75L).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!locked) {
                        val dx = (event.rawX - downRawX).toInt()
                        val dy = (event.rawY - downRawY).toInt()
                        if (abs(dx) > 8 || abs(dy) > 8) moved = true
                        lp.y = (initY + dy).coerceIn(dp(36), (screenH - dp(100)).coerceAtLeast(dp(48)))
                        runCatching { rootView?.let { wm?.updateViewLayout(it, lp) } }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(160L).setInterpolator(OvershootInterpolator(1.8f)).start()
                    if (event.action == MotionEvent.ACTION_UP) {
                        if (moved) {
                            val nextRight = event.rawX >= screenW / 2f
                            if (activePkg.isNotBlank()) {
                                core.gameLibrary.updateFloatingConfig(activePkg) {
                                    it.copy(edgeRight = nextRight, edgeY = lp.y)
                                }
                            }
                            if (nextRight != currentlyRightEdge) {
                                attachOrRebuildOverlay(core.gameLibrary.find(activePkg))
                            }
                        } else {
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onTap()
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#B8D4EA"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(8), 0, dp(3))
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun toast(msg: String) {
        runCatching { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }
    }

    /** Detaches only the visual WindowManager view (keeps telemetry alive across mode rebuilds!). */
    private fun detachOverlayViewOnly() {
        scrollView = null
        val view = rootView
        rootView = null
        if (view != null) {
            runCatching { wm?.removeViewImmediate(view) }
        }
    }

    /** Full teardown of overlay view, live ticker, and auto-close timer. */
    private fun stopTelemetryAndDetach() {
        tickerJob?.cancel()
        autoCloseJob?.cancel()
        detachOverlayViewOnly()
    }

    override fun onDestroy() {
        stopTelemetryAndDetach()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "dxc_floating"
        private const val NOTIF_ID = 2
        const val ACTION_START = "dxc.floating.START"
        const val ACTION_SHOW = "dxc.floating.SHOW"
        const val ACTION_HIDE_EDGE = "dxc.floating.HIDE_EDGE"
        const val ACTION_CLOSE_STANDBY = "dxc.floating.CLOSE_STANDBY"
        const val ACTION_STOP = "dxc.floating.STOP"
        const val EXTRA_GAME_PKG = "extra_game_pkg"
        const val EXTRA_PREVIEW = "extra_preview"

        fun startForGame(context: Context, pkg: String, preview: Boolean = false): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_GAME_PKG, pkg)
                putExtra(EXTRA_PREVIEW, preview)
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }

        fun showForGame(context: Context, pkg: String, preview: Boolean = false): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                action = ACTION_SHOW
                putExtra(EXTRA_GAME_PKG, pkg)
                putExtra(EXTRA_PREVIEW, preview)
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }

        fun hideToEdge(context: Context) {
            runCatching {
                val intent = Intent(context, FloatingOverlayService::class.java).setAction(ACTION_HIDE_EDGE)
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, FloatingOverlayService::class.java))
            }
        }
    }
}
