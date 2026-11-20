package dev.reflexarch.shop.core.navigation

import dev.reflexarch.shop.core.CartStore
import dev.reflexarch.shop.core.Dependencies
import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.ReflexRuntime
import dev.reflexarch.shop.core.info
import dev.reflexarch.shop.core.screens.CartViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AppTab {
    @SerialName("products") PRODUCTS,
    @SerialName("cart") CART,
}

/**
 * The root of the object tree: a tab navigator.
 *
 *   AppRoot (tabs)
 *   ├── products: ProductsStack (push)
 *   │     ├── root: ProductListViewModel
 *   │     └── path: [ProductDetailViewModel]
 *   └── cart: CartViewModel
 *
 * The Android app, the CLI and the tests all build this exact same tree. Only the
 * Dependencies differ. In the app it lives in the Application's container, never in an
 * Activity, so it survives rotation and the debug socket keeps driving the same tree.
 *
 * [scope] runs effects and must be confined to one thread (Dispatchers.Main in the app).
 */
class AppRoot(dependencies: Dependencies, scope: CoroutineScope) {
    val runtime = ReflexRuntime(scope, dependencies.log)

    private val mutableSelectedTab = MutableStateFlow(AppTab.PRODUCTS)
    val selectedTab: StateFlow<AppTab> = mutableSelectedTab.asStateFlow()

    val cartStore = CartStore(dependencies.cartPersistence, runtime)
    val products = ProductsStack(dependencies.catalog, cartStore, dependencies.haptics, runtime)
    val cart = CartViewModel(cartStore, dependencies.haptics, runtime)

    fun select(tab: AppTab) {
        if (tab == mutableSelectedTab.value) return
        runtime.log.info(LogCategory.Navigation) { "Tab → ${tab.name.lowercase()}" }
        mutableSelectedTab.value = tab
    }

    /**
     * Deep links are just navigation state changes. Because navigation lives in Core, a
     * URL can take you anywhere a tap can, with no UI code involved.
     */
    fun open(link: DeepLink) {
        runtime.log.info(LogCategory.Navigation) { "Deep link: $link" }
        when (link) {
            DeepLink.Cart -> select(AppTab.CART)
            is DeepLink.Product -> {
                select(AppTab.PRODUCTS)
                products.popToRoot()
                products.root.open(link.id)
            }
        }
    }

    /**
     * Android's system back, which iOS doesn't have. Returns true if it was handled:
     * pop a pushed screen first, then go from the Cart tab to the Products tab.
     * Returns false on the product list, so the system can leave the app as usual.
     */
    fun handleBack(): Boolean = when {
        selectedTab.value == AppTab.PRODUCTS && products.path.value.isNotEmpty() -> {
            products.goBack()
            true
        }
        selectedTab.value == AppTab.CART -> {
            select(AppTab.PRODUCTS)
            true
        }
        else -> false
    }
}
