package dxcflix.optimizer.com

import android.app.Application
import dxcflix.optimizer.com.core.Booster
import dxcflix.optimizer.com.core.CoreEngine

class App : Application() {
    lateinit var core: CoreEngine
        private set

    val booster: Booster
        get() = core.performanceEngine

    override fun onCreate() {
        super.onCreate()
        // The Shizuku user service runs in its own process and needs none of this.
        core = CoreEngine(this)
    }
}
