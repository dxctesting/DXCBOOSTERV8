package dxcflix.optimizer.com.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import dxcflix.optimizer.com.App
import dxcflix.optimizer.com.R
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.readStats
import dxcflix.optimizer.com.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Watches for target games (dual-path Shizuku + UsageStats fallback),
 * guards battery temperature, coordinates Gaming Focus DND auto-restore,
 * and activates/stops the Universal Floating Overlay strictly for enabled games.
 */
class GameGuardService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notification_channel_guard), NotificationManager.IMPORTANCE_LOW)
        )
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification("Watching"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification("Watching"))
        }
        if (job == null) job = scope.launch { monitor(manager) }
        return START_STICKY
    }

    private suspend fun monitor(manager: NotificationManager) {
        val core = (application as App).core
        val booster = core.performanceEngine
        val detector = core.sessionDetector
        var activeGamePkg: String? = null
        var away = 0
        var last = ""

        while (scope.isActive) {
            if (core.safeBackupShare.safeMode.value.safeModeActive) break
            val config = booster.store.config.value
            val hasFloatingGames = core.gameLibrary.games.value.any { it.floating.enabled || it.focus.dndEnabled }
            val hasAutoRules = core.automation.rules.value.any { it.enabled }
            if (!config.autoSession && !config.thermal && !hasFloatingGames && !hasAutoRules && detector.activeSession.value == null) break

            val stats = readStats(this)
            if (config.thermal && stats.tempC >= LIMIT_C) {
                booster.log.log(Tag.GUARD, Status.WARN, "Battery ${stats.tempC}°C: thermal override switched off")
                booster.setThermal(false)
            }
            detector.updatePeakTemp(stats.tempC)
            core.automation.evaluateLiveConditions(
                batteryPercent = stats.batteryPercent.takeIf { it >= 0 } ?: 100,
                tempC = stats.tempC,
                networkUnstable = stats.networkStatus == "Offline",
                safeModeActive = false
            )

            if (config.autoSession || hasFloatingGames || hasAutoRules) {
                val top = detector.detectForegroundPackage(booster)
                val tracked = core.gameLibrary.allTrackedPackages() + config.customApp
                val isGame = top != null && top in tracked

                if (isGame && top != null) {
                    away = 0
                    if (activeGamePkg != top) {
                        if (activeGamePkg != null) {
                            val prevPkg = activeGamePkg!!
                            FloatingOverlayService.stop(this)
                            detector.endTrackedSession("Switched game")
                            booster.endSession()
                            core.automation.onGameClosed(prevPkg, safeModeActive = false)
                        }
                        activeGamePkg = top
                        val session = detector.startTrackedSession(top)
                        if (config.autoSession) booster.startSession(top)
                        core.automation.onGameOpened(top, safeModeActive = false)
                        if (session.floatingActive) {
                            FloatingOverlayService.startForGame(this, top)
                        }
                    }
                } else if (activeGamePkg != null && top != null && top != packageName && ++away >= 3) {
                    val closedPkg = activeGamePkg!!
                    FloatingOverlayService.stop(this)
                    detector.endTrackedSession("Exited to $top")
                    booster.endSession()
                    core.automation.onGameClosed(closedPkg, safeModeActive = false)
                    activeGamePkg = null
                }
            }

            val activeEntry = activeGamePkg?.let { core.gameLibrary.find(it) }
            val label = activeEntry?.name ?: activeGamePkg
            val showFloatingActionPkg = activeEntry?.takeIf { it.floating.enabled }?.pkg
            val text = "${if (label != null) "Playing $label" else "Watching"} · ${stats.tempC}°C · ${stats.freePercent}% RAM free"
            val notifKey = "$text|${showFloatingActionPkg.orEmpty()}"
            if (notifKey != last) {
                manager.notify(1, notification(text, showFloatingActionPkg))
                last = notifKey
            }
            delay(3000)
        }

        FloatingOverlayService.stop(this)
        detector.endTrackedSession("Guard stopped")
        booster.endSession()
        job = null
        stopSelf()
    }

    private fun notification(text: String, showFloatingForPkg: String? = null): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(getString(R.string.notification_title_guard))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (!showFloatingForPkg.isNullOrBlank()) {
            val showIntent = PendingIntent.getService(
                this,
                21,
                Intent(this, FloatingOverlayService::class.java).apply {
                    action = FloatingOverlayService.ACTION_SHOW
                    putExtra(FloatingOverlayService.EXTRA_GAME_PKG, showFloatingForPkg)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(Notification.Action.Builder(null, "Show Panel", showIntent).build())
        }
        return builder.build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "guard"
        private const val LIMIT_C = 43f

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, GameGuardService::class.java))
            }
        }
    }
}
