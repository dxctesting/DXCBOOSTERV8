package dxcflix.optimizer.com.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import dxcflix.optimizer.com.App
import dxcflix.optimizer.com.core.configureAppCheck
import dxcflix.optimizer.com.service.GameGuardService

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        (application as App).core.permissions.refresh()
    }

    private fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        requestNotificationsIfNeeded()
        val core = (application as App).core
        setContent {
            DxcTheme {
                Root(core = core, onRequestNotifications = ::requestNotificationsIfNeeded)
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
