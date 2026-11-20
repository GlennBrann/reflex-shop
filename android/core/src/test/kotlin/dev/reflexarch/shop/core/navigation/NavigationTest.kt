package dev.reflexarch.shop.core.navigation

import dev.reflexarch.shop.core.Dependencies
import dev.reflexarch.shop.fixtures.FixtureCatalog
import dev.reflexarch.shop.fixtures.RecordingHaptics
import dev.reflexarch.shop.fixtures.fixtureDependencies
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

// Navigation is state in Core, so it's tested without any UI.
class NavigationTest {
    @Test
    fun deepLinkToProductFromCartTab() = runTest {
        val root = AppRoot(fixtureDependencies(), backgroundScope)
        root.runtime.tracker.awaitIdle()
        root.select(AppTab.CART)

        root.open(DeepLink.Product("cap"))
        root.runtime.tracker.awaitIdle()

        assertEquals(AppTab.PRODUCTS, root.selectedTab.value)
        assertEquals("cap", root.products.path.value.last().state.value.productID)
    }

    @Test
    fun deepLinkToCart() = runTest {
        val root = AppRoot(fixtureDependencies(), backgroundScope)
        root.open(DeepLink.Cart)
        assertEquals(AppTab.CART, root.selectedTab.value)
    }

    @Test
    fun deepLinkWhileCatalogIsStillLoadingOpensWhenItArrives() = runTest {
        val slowCatalog = FixtureCatalog(latency = 50.milliseconds)
        val root = AppRoot(Dependencies(slowCatalog, RecordingHaptics()), backgroundScope)

        root.open(DeepLink.Product("mug")) // before the catalog has loaded
        root.runtime.tracker.awaitIdle()

        assertEquals(listOf("mug"), root.products.path.value.map { it.state.value.productID })
    }

    @Test
    fun handleBackPopsThenSwitchesTabThenExits() = runTest {
        val root = AppRoot(fixtureDependencies(), backgroundScope)
        root.runtime.tracker.awaitIdle()
        root.open(DeepLink.Product("tee"))
        root.runtime.tracker.awaitIdle()

        assertTrue(root.handleBack()) // detail → list
        assertTrue(root.products.path.value.isEmpty())

        root.select(AppTab.CART)
        assertTrue(root.handleBack()) // cart tab → products tab
        assertEquals(AppTab.PRODUCTS, root.selectedTab.value)

        assertFalse(root.handleBack()) // product list: nothing left, let the system leave the app
    }
}
