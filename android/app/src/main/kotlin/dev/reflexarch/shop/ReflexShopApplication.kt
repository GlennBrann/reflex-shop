package dev.reflexarch.shop

import android.app.Application

/**
 * Owns the [AppContainer] for the life of the process. The Reflex tree lives here, not
 * in an Activity, so it survives rotation and dark-mode switches, and the debug socket
 * keeps driving the same tree the screens show.
 */
class ReflexShopApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
