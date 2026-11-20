package dev.reflexarch.shop.ui

import dev.reflexarch.shop.core.navigation.AppRoot
import dev.reflexarch.shop.core.navigation.AppTab
import dev.reflexarch.shop.core.navigation.DeepLink
import dev.reflexarch.shop.fixtures.fixtureDependencies
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// Android's system back, which iOS doesn't have: pop, then Cart → Shop, then leave the app.
class BackBehaviourTest {
    @Test
    fun backPopsThenSwitchesTabThenLeaves() = runTest {
        val root = AppRoot(fixtureDependencies(), backgroundScope)
        root.runtime.tracker.awaitIdle()
        root.open(DeepLink.Product("tee"))
        root.runtime.tracker.awaitIdle()
        var finished = 0

        handleSystemBack(root) { finished++ }  // detail → list
        assertTrue(root.products.path.value.isEmpty())
        assertEquals(0, finished)

        root.select(AppTab.CART)
        handleSystemBack(root) { finished++ }  // cart tab → shop tab
        assertEquals(AppTab.PRODUCTS, root.selectedTab.value)
        assertEquals(0, finished)

        handleSystemBack(root) { finished++ }  // product list → leave the app
        assertEquals(1, finished)
    }
}
