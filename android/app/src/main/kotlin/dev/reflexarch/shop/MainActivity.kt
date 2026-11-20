package dev.reflexarch.shop

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.error
import dev.reflexarch.shop.core.navigation.DeepLink
import dev.reflexarch.shop.ui.RootScreen
import dev.reflexarch.shop.ui.theme.ReflexShopTheme

class MainActivity : ComponentActivity() {
    private val container get() = (application as ReflexShopApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val firstCreation = savedInstanceState == null

        // Debug builds: apply launch options, then start the debug socket. A no-op in release.
        DebugHooks.onActivityCreated(this, container, firstCreation)

        // On rotation the intent is redelivered; only act on a deep link the first time.
        if (firstCreation) openDeepLink(intent)

        setContent {
            ReflexShopTheme {
                RootScreen(container.root, onExit = ::finish)
            }
        }
    }

    /** A deep link while the app is already open (launchMode singleTop). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openDeepLink(intent)
    }

    private fun openDeepLink(intent: Intent) {
        val url = intent.dataString ?: return
        // Parsing and routing live in Core. The Activity only hands the URL over.
        val link = DeepLink.parse(url)
        if (link == null) {
            container.log.error(LogCategory.Navigation) { "Ignored unknown URL" }
            return
        }
        container.root.open(link)
    }
}
