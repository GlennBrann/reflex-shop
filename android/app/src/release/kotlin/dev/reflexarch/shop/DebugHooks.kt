package dev.reflexarch.shop

import androidx.activity.ComponentActivity

/**
 * Release builds: does nothing. The debug socket and launch options exist only in
 * src/debug, and the release build doesn't even depend on the introspection module.
 */
@Suppress("UNUSED_PARAMETER")
internal object DebugHooks {
    fun onActivityCreated(activity: ComponentActivity, container: AppContainer, firstCreation: Boolean) = Unit
}
