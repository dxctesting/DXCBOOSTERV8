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

/** Watches for target games and guards battery temperature. */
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
            startForeground(1, notification("Starting"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification("Starting"))
        }
        if (job == null) job = scope.launch { monitor(manager) }
        return START_STICKY
    }

    private suspend fun monitor(manager: NotificationManager) {
        val booster = (application as App).booster
        var inGame = false
        var away = 0
        var last = ""
        while (scope.isActive) {
            val config = booster.store.config.value
            if (!config.autoSession && !config.thermal) break
            val stats = readStats(this)
            if (config.thermal && stats.tempC >= LIMIT_C) {
                booster.log.log(Tag.GUARD, Status.WARN, "Battery ${stats.tempC}°C: thermal override switched off")
                booster.setThermal(false)
            }
            if (config.autoSession) {
                val top = booster.foregroundPackage()
                val isGame = top != null && (top in config.games || top == config.customApp)
                if (isGame) {
                    away = 0
                    if (!inGame) {
                        booster.startSession(top!!)
                        inGame = true
                    }
                } else if (inGame && top != null && ++away >= 3) {
                    booster.endSession()
                    inGame = false
                }
            }
            val text = "${if (inGame) "Boosting" else "Watching"} · ${stats.tempC}°C · ${stats.freePercent}% RAM free"
            if (text != last) {
                manager.notify(1, notification(text))
                last = text
            }
            delay(4000)
        }
        booster.endSession()
        job = null
        stopSelf()
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(getString(R.string.notification_title_guard))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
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
