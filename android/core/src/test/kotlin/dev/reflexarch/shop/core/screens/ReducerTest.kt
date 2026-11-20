package dev.reflexarch.shop.core.screens

import dev.reflexarch.shop.core.CartStore
import dev.reflexarch.shop.core.ReflexRuntime
import dev.reflexarch.shop.fixtures.FixtureCatalog
import dev.reflexarch.shop.fixtures.RecordingHaptics
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// The bottom of the "test trophy": `update` is a pure function of (state, message), so
// it's trivial to test. Mirrors ios/ReflexKit/Tests/ReflexCoreTests/ReducerTests.swift.
class ReducerTest {
    private val tee = FixtureCatalog.PRODUCTS[0]

    @Test
    fun quantityIsClampedAndButtonsFollow() = runTest {
        val runtime = ReflexRuntime(backgroundScope)
        val vm = ProductDetailViewModel(tee, CartStore(null, runtime), RecordingHaptics(), runtime)
        var state = vm.state.value

        state = vm.update(state, ProductDetailMessage.View(ProductDetailAction.Decrement)).state
        assertEquals(1, state.quantity)
        assertFalse(state.canDecrement)
        assertTrue(state.canIncrement)

        repeat(20) { state = vm.update(state, ProductDetailMessage.View(ProductDetailAction.Increment)).state }
        assertEquals(ProductDetailState.MAX_QUANTITY, state.quantity)
        assertFalse(state.canIncrement)
        assertTrue(state.canDecrement)
    }

    @Test
    fun addToCartIsAnEffectNotAStateChange() = runTest {
        val runtime = ReflexRuntime(backgroundScope)
        val vm = ProductDetailViewModel(tee, CartStore(null, runtime), RecordingHaptics(), runtime)
        val state = vm.update(vm.state.value, ProductDetailMessage.View(ProductDetailAction.Increment)).state

        val next = vm.update(state, ProductDetailMessage.View(ProductDetailAction.AddToCart))

        // The reducer only *asks* for the work. Nothing touched the cart yet.
        assertEquals(listOf(ProductDetailEffect.AddToCart(quantity = 2)), next.effects)
        assertNull(next.state.confirmation)
    }

    @Test
    fun confirmationText() = runTest {
        val runtime = ReflexRuntime(backgroundScope)
        val vm = ProductDetailViewModel(tee, CartStore(null, runtime), RecordingHaptics(), runtime)

        val state = vm.update(vm.state.value, ProductDetailMessage.Added(quantity = 2)).state

        assertEquals("Added 2 × Reflex Tee to cart", state.confirmation)
        assertEquals(1, state.quantity)
    }

    @Test
    fun checkoutWithEmptyCartDoesNothing() = runTest {
        val runtime = ReflexRuntime(backgroundScope)
        val vm = CartViewModel(CartStore(null, runtime), RecordingHaptics(), runtime)
        assertTrue(vm.update(vm.state.value, CartMessage.View(CartAction.Checkout)).effects.isEmpty())
    }

    @Test
    fun deepLinkWhileLoadingOpensProductOnceLoaded() = runTest {
        val vm = ProductListViewModel(FixtureCatalog(), ReflexRuntime(backgroundScope)) {}
        var state = ProductListState() // isLoading: true, nothing loaded yet

        val early = vm.update(state, ProductListMessage.DeepLinked(productID = "mug"))
        assertTrue(early.effects.isEmpty())
        state = early.state

        val loaded = vm.update(state, ProductListMessage.Loaded(Result.success(FixtureCatalog.PRODUCTS)))
        val mug = FixtureCatalog.PRODUCTS.first { it.id == "mug" }
        assertEquals(listOf(ProductListEffect.OpenProduct(mug)), loaded.effects)
    }

    @Test
    fun emptyCatalogSaysSo() = runTest {
        val vm = ProductListViewModel(FixtureCatalog(), ReflexRuntime(backgroundScope)) {}
        val state = vm.update(ProductListState(), ProductListMessage.Loaded(Result.success(emptyList()))).state
        assertEquals("No products yet. Check back soon.", state.emptyMessage)
    }
}
