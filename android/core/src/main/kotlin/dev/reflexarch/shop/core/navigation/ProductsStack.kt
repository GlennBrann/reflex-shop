package dev.reflexarch.shop.core.navigation

import dev.reflexarch.shop.core.CartStore
import dev.reflexarch.shop.core.CatalogService
import dev.reflexarch.shop.core.Haptics
import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.Product
import dev.reflexarch.shop.core.ReflexRuntime
import dev.reflexarch.shop.core.info
import dev.reflexarch.shop.core.screens.ProductDetailViewModel
import dev.reflexarch.shop.core.screens.ProductListViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A push navigator. Navigation is just *state in Core*, so the CLI can walk the whole app
 * without a single composable existing. Compose's Navigation 3 renders [path] directly:
 * its back stack is a list the app owns.
 */
class ProductsStack(
    catalog: CatalogService,
    private val cart: CartStore,
    private val haptics: Haptics,
    private val runtime: ReflexRuntime,
) {
    private val mutablePath = MutableStateFlow<List<ProductDetailViewModel>>(emptyList())

    /** The screens pushed on top of [root], bottom to top. */
    val path: StateFlow<List<ProductDetailViewModel>> = mutablePath.asStateFlow()

    val root: ProductListViewModel = ProductListViewModel(catalog, runtime, onOpenProduct = ::push)

    fun push(product: Product) {
        runtime.log.info(LogCategory.Navigation) { "Push ProductDetail(${product.id})" }
        mutablePath.value += ProductDetailViewModel(product, cart, haptics, runtime)
    }

    fun goBack() {
        if (mutablePath.value.isEmpty()) return
        runtime.log.info(LogCategory.Navigation) { "Pop" }
        mutablePath.value = mutablePath.value.dropLast(1)
    }

    fun popToRoot() {
        if (mutablePath.value.isEmpty()) return
        runtime.log.info(LogCategory.Navigation) { "Pop to root" }
        mutablePath.value = emptyList()
    }

    /** For the UI's own back-stack edits (e.g. predictive back), which hand us a new path. */
    fun setPath(newPath: List<ProductDetailViewModel>) {
        if (newPath.size < mutablePath.value.size) runtime.log.info(LogCategory.Navigation) { "Pop (gesture)" }
        mutablePath.value = newPath
    }
}
