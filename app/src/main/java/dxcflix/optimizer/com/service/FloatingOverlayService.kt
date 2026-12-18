package dxcflix.optimizer.com.service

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
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import dxcflix.optimizer.com.App
import dxcflix.optimizer.com.R
import dxcflix.optimizer.com.core.CoreEngine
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
 * Crash-proof Universal Floating System (MINI / COMPACT / FULL).
 * Uses lightweight native Liquid Glass styled Views inside WindowManager so gameplay stays smooth
 * and OEM Compose-in-WindowManager lifecycle crashes cannot occur.
 *
 * Strictly gated: activates ONLY for a game whose floating panel is explicitly enabled
 * and ONLY when SYSTEM_ALERT_WINDOW is granted.
 */
class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wm: WindowManager? = null
    private var rootView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var tickerJob: Job? = null
    private var autoCloseJob: Job? = null

    private var activePkg: String = ""
    private var activePreview: Boolean = false
    private var currentMode: FloatingMode = FloatingMode.FULL
    private var lastExpandedMode: FloatingMode = FloatingMode.FULL
    private var isClosedStandby: Boolean = false
    private var sessionStartMs: Long = System.currentTimeMillis()
    private var lastLatencyMs: Int? = null
    private var lastLatencyCheckAt: Long = 0L

    // Live UI references updated on telemetry tick
    private var tvTimer: TextView? = null
    private var tvCompactLine: TextView? = null
    private var tvRamLine: TextView? = null
    private var hudValueViews: MutableMap<HudWidgetType, TextView> = mutableMapOf()

    private val core: CoreEngine get() = (application as App).core

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isClosedStandby = false
                detachOverlay()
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
                    val restoreTarget = if (lastExpandedMode == FloatingMode.EDGE_HIDDEN) FloatingMode.FULL else lastExpandedMode
                    currentMode = restoreTarget
                    ensureForegroundNotification(game?.name ?: "Game Session")
                    attachOrRebuildOverlay(game)
                    startTelemetryTicker()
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
        val savedMode = game?.floating?.mode ?: FloatingMode.FULL
        currentMode = if (savedMode == FloatingMode.EDGE_HIDDEN) FloatingMode.FULL else savedMode
        if (currentMode == FloatingMode.FULL || currentMode == FloatingMode.COMPACT) {
            lastExpandedMode = currentMode
        }
        sessionStartMs = core.sessionDetector.activeSession.value?.startedAtMs ?: System.currentTimeMillis()

        ensureForegroundNotification(game?.name ?: "Game Session")
        attachOrRebuildOverlay(game)
        startTelemetryTicker()
        scheduleAutoCloseIfNeeded(game?.floating)
        return START_NOT_STICKY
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
        detachOverlay()
        val windowManager = getSystemService(WindowManager::class.java) ?: return
        wm = windowManager

        val cfg = game?.floating ?: FloatingGameConfig(enabled = true, mode = currentMode)
        val isEdge = currentMode == FloatingMode.EDGE_HIDDEN
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (isEdge) {
                gravity = Gravity.TOP or if (cfg.edgeRight) Gravity.END else Gravity.START
                x = 0
                y = cfg.edgeY.coerceAtLeast(dp(48))
            } else {
                gravity = Gravity.TOP or Gravity.START
                x = cfg.lastX.coerceAtLeast(0)
                y = cfg.lastY.coerceAtLeast(0)
            }
        }
        layoutParams = params

        val built = when (currentMode) {
            FloatingMode.MINI -> buildMiniBubble(cfg)
            FloatingMode.COMPACT -> buildCompactBar(game, cfg)
            FloatingMode.FULL -> buildFullPanel(game, cfg)
            FloatingMode.EDGE_HIDDEN -> buildEdgeTab(cfg)
        }
        built.alpha = if (isEdge) cfg.alpha.coerceIn(0.45f, 0.85f) else cfg.alpha.coerceIn(0.35f, 1f)
        rootView = built

        runCatching {
            windowManager.addView(built, params)
            refreshNotification()
            core.logger.log(Tag.FLOAT, Status.OK, "Floating overlay active (${currentMode.label}) for ${game?.name ?: activePkg}")
        }.onFailure { e ->
            core.logger.log(Tag.FLOAT, Status.ERR, "Failed to attach overlay: ${e.message}")
            rootView = null
            stopSelf()
        }
    }

    /** Sleek translucent pull-tab docked flush on the left or right screen edge; 1 tap restores panel. */
    private fun buildEdgeTab(cfg: FloatingGameConfig): View {
        val rightEdge = cfg.edgeRight
        val tabW = dp(26)
        val tabH = dp(68)
        val outerR = dp(14).toFloat()
        val radii = if (rightEdge) {
            floatArrayOf(outerR, outerR, 0f, 0f, 0f, 0f, outerR, outerR)
        } else {
            floatArrayOf(0f, 0f, outerR, outerR, outerR, outerR, 0f, 0f)
        }
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = radii
            setColor(Color.parseColor("#B8070B12"))
            setStroke(dp(1), Color.parseColor("#00E5FF"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = bg
            layoutParams = LinearLayout.LayoutParams(tabW, tabH)
            minimumWidth = tabW
            minimumHeight = tabH
            contentDescription = "Show DXCBOOSTER Floating Panel"
        }

        // Neon lime vertical grip bar
        container.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(3), dp(18)).apply { bottomMargin = dp(3) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(2).toFloat()
                setColor(Color.parseColor("#39FF14"))
            }
        })

        // Crisp chevron pointing inward
        container.addView(TextView(this).apply {
            text = if (rightEdge) "❮" else "❯"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })

        attachEdgeTabDragAndTap(container, rightEdge, cfg.positionLocked) {
            restoreFromEdge()
        }
        return container
    }

    private fun buildMiniBubble(cfg: FloatingGameConfig): View {
        val sizePx = dp((52f * cfg.scale).toInt().coerceIn(42, 74))
        return TextView(this).apply {
            text = "DXC"
            setTextColor(Color.parseColor("#39FF14"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * cfg.scale.coerceIn(0.85f, 1.25f))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = glassDrawable(cornerDp = 28f, strokeHex = "#00E5FF", fillHex = "#E0070B12")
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
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = glassDrawable(cornerDp = 22f, strokeHex = "#00E5FF", fillHex = "#E4080D15")
        }

        val info = TextView(this).apply {
            text = "DXC · --°C · RAM --% · 00:00"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * cfg.scale.coerceIn(0.85f, 1.2f))
            typeface = Typeface.MONOSPACE
        }
        tvCompactLine = info
        container.addView(info)

        container.addView(pillButton("RAM", "#39FF14") {
            resetAutoClose(cfg)
            scope.launch {
                core.performanceEngine.cleanNow()
                toast("RAM Optimizer triggered")
            }
        })
        container.addView(pillButton("FULL", "#FFD600") { switchMode(FloatingMode.FULL) })
        container.addView(pillButton("HIDE", "#00E5FF") { hideToEdge(showHint = true) })
        container.addView(pillButton("✕", "#FF3B30") { closeToStandby(showHint = true) })

        attachDragAndTap(container, cfg.positionLocked, onTap = null)
        return container
    }

    private fun buildFullPanel(game: SmartGameEntry?, cfg: FloatingGameConfig): View {
        hudValueViews.clear()
        val widthPx = dp((306f * cfg.scale).toInt().coerceIn(255, 368))
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
            background = glassDrawable(cornerDp = 22f, strokeHex = "#B366FF", fillHex = "#E8070B12")
            layoutParams = LinearLayout.LayoutParams(widthPx, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        // 1) Draggable header bar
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
            text = "Session 00:00 · Drag bar to move"
            setTextColor(Color.parseColor("#9AA7B2"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.MONOSPACE
        }
        tvTimer = timerTv
        titleCol.addView(timerTv)
        header.addView(titleCol)

        header.addView(pillButton(if (cfg.positionLocked) "🔒" else "🔓", "#00E5FF") {
            resetAutoClose(cfg)
            core.gameLibrary.updateFloatingConfig(activePkg) { it.copy(positionLocked = !it.positionLocked) }
            attachOrRebuildOverlay(core.gameLibrary.find(activePkg))
        })
        header.addView(pillButton("CMP", "#FFD600") { switchMode(FloatingMode.COMPACT) })
        header.addView(pillButton("MIN", "#39FF14") { switchMode(FloatingMode.MINI) })
        header.addView(pillButton("HIDE", "#00E5FF") { hideToEdge(showHint = true) })
        header.addView(pillButton("✕", "#FF3B30") { closeToStandby(showHint = true) })
        attachDragAndTap(header, cfg.positionLocked, onTap = null)
        outer.addView(header)

        // Scrollable controls body (capped height so it never overflows small screens)
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(widthPx - dp(24), dp(300))
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }

        // 2) Live HUD Widgets from assigned Custom HUD Layout
        val layout = core.hudLayouts.find(game?.hudLayoutId ?: "layout_ff_clean")
        val visibleWidgets = layout.widgets.filter { it.visible }
        body.addView(sectionLabel("HUD · ${layout.name.uppercase(Locale.US)}"))
        val hudGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        visibleWidgets.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            }
            pair.forEach { w ->
                val chip = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                    background = glassDrawable(12f, "#33FFFFFF", "#AA101722")
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(4)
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
        body.addView(hudGrid)

        // 3) Quick Actions Row 1: RAM Clean, Gaming Focus, Rotation Lock, Screenshot
        body.addView(sectionLabel("QUICK CONTROLS"))
        val ramTv = TextView(this).apply {
            text = "RAM: checking..."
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
        row1.addView(actionChip("Clean RAM", "#39FF14") {
            resetAutoClose(cfg)
            scope.launch {
                core.performanceEngine.cleanNow()
                toast("RAM clean executed")
            }
        })
        val focusOn = core.gamingFocus.active.value
        row1.addView(actionChip(if (focusOn) "Focus: ON" else "Focus: OFF", if (focusOn) "#FFD600" else "#9AA7B2") {
            resetAutoClose(cfg)
            val res = if (core.gamingFocus.active.value) {
                core.gamingFocus.restorePreviousSettings("Overlay toggle")
            } else {
                core.gamingFocus.enableDnd(activePkg, game?.name ?: "Game", game?.focus?.suppressNotifications ?: false)
            }
            toast(res.message)
            attachOrRebuildOverlay(core.gameLibrary.find(activePkg))
        })
        body.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(5) }
        }
        val rotLocked = isRotationLocked()
        row2.addView(actionChip(if (rotLocked) "Rot: Locked" else "Rot: Auto", "#00E5FF") {
            resetAutoClose(cfg)
            toggleRotationLock()
            attachOrRebuildOverlay(core.gameLibrary.find(activePkg))
        })
        row2.addView(actionChip("Screenshot", "#FF2E88") {
            resetAutoClose(cfg)
            takeSupportedScreenshot()
        })
        body.addView(row2)

        // 4) Profile & Touch Preset Shortcuts
        val currentModePerf = game?.performanceMode ?: core.store.config.value.performanceMode
        val currentTouch = game?.touchPreset ?: core.store.config.value.tier
        val row3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(5) }
        }
        row3.addView(actionChip("Perf: ${currentModePerf.name}", "#FF7A00") {
            resetAutoClose(cfg)
            val next = PerformanceMode.entries[(currentModePerf.ordinal + 1) % PerformanceMode.entries.size]
            game?.let { core.gameLibrary.upsert(it.copy(performanceMode = next)) }
            scope.launch { core.performanceEngine.setPerformanceMode(next) }
            toast("Performance profile: ${next.name}")
            attachOrRebuildOverlay(core.gameLibrary.find(activePkg))
        })
        row3.addView(actionChip("Touch: ${currentTouch.name}", "#B366FF") {
            resetAutoClose(cfg)
            val next = Tier.entries[(currentTouch.ordinal + 1) % Tier.entries.size]
            game?.let { core.gameLibrary.upsert(it.copy(touchPreset = next)) }
            scope.launch { core.performanceEngine.setTier(next) }
            toast("Touch preset: ${next.name}")
            attachOrRebuildOverlay(core.gameLibrary.find(activePkg))
        })
        body.addView(row3)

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
                setTextColor(Color.parseColor("#E0E8F0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setPadding(dp(8), dp(6), dp(8), dp(6))
                background = glassDrawable(10f, "#3300E5FF", "#88091018")
            })
        }

        scroll.addView(body)
        outer.addView(scroll)
        return outer
    }

    private fun switchMode(next: FloatingMode) {
        isClosedStandby = false
        if (next == FloatingMode.FULL || next == FloatingMode.COMPACT) {
            lastExpandedMode = next
        }
        currentMode = next
        if (activePkg.isNotBlank() && next != FloatingMode.EDGE_HIDDEN) {
            core.gameLibrary.updateFloatingConfig(activePkg) { it.copy(mode = next) }
        }
        val game = core.gameLibrary.find(activePkg)
        attachOrRebuildOverlay(game)
        if (tickerJob?.isActive != true) startTelemetryTicker()
        scheduleAutoCloseIfNeeded(game?.floating)
    }

    private fun hideToEdge(showHint: Boolean) {
        isClosedStandby = false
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
        if (currentMode == FloatingMode.FULL || currentMode == FloatingMode.COMPACT) {
            lastExpandedMode = currentMode
        }
        isClosedStandby = true
        detachOverlay()
        refreshNotification()
        core.logger.log(Tag.FLOAT, Status.OK, "Floating panel closed to standby (reopen via Notification 'Show Panel')")
        if (showHint) {
            toast("Panel closed · Tap 'Show Panel' in notification to reopen anytime")
        }
    }

    private fun startTelemetryTicker() {
        tickerJob?.cancel()
        if (isClosedStandby || currentMode == FloatingMode.EDGE_HIDDEN) return
        tickerJob = scope.launch {
            while (isActive) {
                val stats = withContext(Dispatchers.IO) { readStats(this@FloatingOverlayService) }
                val now = System.currentTimeMillis()
                if (now - lastLatencyCheckAt >= 8_000L && stats.networkStatus != "Offline") {
                    lastLatencyCheckAt = now
                    lastLatencyMs = withContext(Dispatchers.IO) { measureTcpLatencyMs(900) }
                } else if (stats.networkStatus == "Offline") {
                    lastLatencyMs = null
                }
                core.sessionDetector.updatePeakTemp(stats.tempC)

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
                    lastLatencyMs?.let { "${it} ms" } ?: "N/A"
                hudValueViews[HudWidgetType.THERMAL_STATUS]?.text = stats.thermal

                delay(2000)
            }
        }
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

    private fun takeSupportedScreenshot() {
        if (core.shizuku.state.value != ShizukuState.CONNECTED) {
            toast("Screenshot shortcut requires Shizuku shell connection (use device buttons otherwise).")
            return
        }
        scope.launch {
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
        view.setOnTouchListener { _, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            val screenW = resources.displayMetrics.widthPixels.coerceAtLeast(1)
            val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initY = lp.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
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
                MotionEvent.ACTION_UP -> {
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
                        onTap()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#9AA7B2"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(8), 0, dp(3))
    }

    private fun pillButton(label: String, colorHex: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(colorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = glassDrawable(12f, colorHex, "#22FFFFFF")
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(4) }
            setOnClickListener { onClick() }
        }

    private fun actionChip(label: String, colorHex: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(colorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = glassDrawable(12f, colorHex, "#26FFFFFF")
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(5)
            }
            setOnClickListener { onClick() }
        }

    private fun glassDrawable(cornerDp: Float, strokeHex: String, fillHex: String): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(cornerDp.toInt()).toFloat()
            setColor(Color.parseColor(fillHex))
            setStroke(dp(1), Color.parseColor(strokeHex))
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun toast(msg: String) {
        runCatching { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }
    }

    private fun detachOverlay() {
        tickerJob?.cancel()
        autoCloseJob?.cancel()
        val view = rootView
        rootView = null
        if (view != null) {
            runCatching { wm?.removeViewImmediate(view) }
        }
    }

    override fun onDestroy() {
        detachOverlay()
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
