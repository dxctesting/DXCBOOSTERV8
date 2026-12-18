package dxcflix.optimizer.com

import android.app.Application
import dxcflix.optimizer.com.core.Booster
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Packages
import dxcflix.optimizer.com.core.Store
import dxcflix.optimizer.com.shell.ShizukuManager

class App : Application() {
    lateinit var booster: Booster
        private set

    override fun onCreate() {
        super.onCreate()
        // The Shizuku user service runs in its own process and needs none of this.
        booster = Booster(this, ShizukuManager(this), Store(this), Logger(this), Packages(this))
    }
}
