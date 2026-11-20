package dev.reflexarch.shop

import androidx.activity.ComponentActivity

/** Debug builds: filled in when the debug socket is wired up (next task). */
@Suppress("UNUSED_PARAMETER")
internal object DebugHooks {
    fun onActivityCreated(activity: ComponentActivity, container: AppContainer, firstCreation: Boolean) = Unit
}
