package dxcflix.optimizer.com.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import dxcflix.optimizer.com.App
import dxcflix.optimizer.com.core.configureAppCheck
import dxcflix.optimizer.com.service.GameGuardService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        val core = (application as App).core
        setContent {
            val askNotifications = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) {
                core.permissions.refresh()
            }
            val requestNotificationsIfNeeded = {
                if (Build.VERSION.SDK_INT >= 33) {
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= 33 && !core.permissions.snapshot.value.notificationsGranted) {
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            DxcTheme {
                Root(core = core, onRequestNotifications = requestNotificationsIfNeeded)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Leaving the screen (Home button) must not open a game later by surprise.
        if (!isChangingConfigurations) (application as App).booster.cancelLaunch(userAction = false)
    }

    override fun onResume() {
        super.onResume()
        val core = (application as App).core
        core.refreshRuntimeStatus()
        val c = core.store.config.value
        if (c.autoSession || c.thermal) GameGuardService.start(this)
    }
}
