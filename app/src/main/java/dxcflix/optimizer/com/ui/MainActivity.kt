package dxcflix.optimizer.com.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import dxcflix.optimizer.com.App
import dxcflix.optimizer.com.service.GameGuardService

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        val booster = (application as App).booster
        setContent {
            MaterialTheme(darkColorScheme(primary = Neon, background = Color.Black, surface = Color(0xFF0B0F0B))) {
                Root(booster)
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
        val booster = (application as App).booster
        booster.shizuku.refresh()
        val c = booster.store.config.value
        if (c.autoSession || c.thermal) GameGuardService.start(this)
    }
}
