package dev.reflexarch.shop

import android.content.Context
import dev.reflexarch.shop.core.Dependencies
import dev.reflexarch.shop.core.navigation.AppRoot
import dev.reflexarch.shop.services.DemoCatalogService
import dev.reflexarch.shop.services.DeviceHaptics
import dev.reflexarch.shop.services.FileCartPersistence
import dev.reflexarch.shop.services.LogcatReflexLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The composition root: the ONE place real implementations are chosen and wired
 * together. Everything below it receives its dependencies through constructors. This is
 * the manual dependency injection Google recommends for apps this size (no Hilt).
 */
class AppContainer(context: Context) {
    /** All ViewModel state lives on the main thread, like Swift's @MainActor. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Payloads (action arguments, state) are logged only in debug builds. */
    val log = LogcatReflexLog(includePayloads = BuildConfig.DEBUG)

    val cartPersistence = FileCartPersistence(context.filesDir, log)

    val root = AppRoot(
        Dependencies(
            catalog = DemoCatalogService(log),
            haptics = DeviceHaptics(context),
            cartPersistence = cartPersistence,
            log = log,
        ),
        scope,
    )

    /** Debug launch option `reset_state`: start with an empty cart (see DebugHooks). */
    fun resetSavedState() {
        cartPersistence.deleteSavedCart()
        root.cartStore.clear()
    }
}
