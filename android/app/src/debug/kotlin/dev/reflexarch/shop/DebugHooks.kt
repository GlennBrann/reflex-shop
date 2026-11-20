package dev.reflexarch.shop

import androidx.activity.ComponentActivity
import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.error
import dev.reflexarch.shop.introspection.DebugServer
import dev.reflexarch.shop.introspection.Introspector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.IOException

/**
 * Debug builds only (src/debug). The release twin in src/release does nothing.
 *
 * 1. Launch options. `reset_state` (an intent extra) starts the app with an empty cart, so
 *    `make android-test-emulator` always begins from a known state:
 *        adb shell am start -n dev.reflexarch.shop/.MainActivity --ez reset_state true
 *    Extras only reach the Activity, and only on its first creation (not after rotation).
 *
 * 2. The debug socket. Lets `reflex --connect` drive THIS running app through the same
 *    ViewModels the screens show. It starts AFTER any reset, so a test can never connect
 *    to a half-reset app. From the Mac:  adb forward tcp:9877 tcp:9876
 */
internal object DebugHooks {
    private const val RESET_STATE = "reset_state"
    private var server: DebugServer? = null

    fun onActivityCreated(activity: ComponentActivity, container: AppContainer, firstCreation: Boolean) {
        if (firstCreation && activity.intent.getBooleanExtra(RESET_STATE, false)) {
            container.resetSavedState()
        }
        if (server == null) {
            val debugServer = DebugServer(Introspector.forApp(container.root), Dispatchers.Main.immediate, log = container.log)
            try {
                debugServer.start(CoroutineScope(SupervisorJob() + Dispatchers.IO))
                server = debugServer
            } catch (e: IOException) {
                container.log.error(LogCategory.Introspection) { "Debug server didn't start: $e" }
            }
        }
    }
}
