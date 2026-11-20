package dev.reflexarch.shop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.tooling.preview.Preview
import dev.reflexarch.shop.core.CartStore
import dev.reflexarch.shop.core.Dependencies
import dev.reflexarch.shop.core.ReflexRuntime
import dev.reflexarch.shop.core.navigation.AppRoot
import dev.reflexarch.shop.core.screens.CartViewModel
import dev.reflexarch.shop.core.screens.ProductDetailViewModel
import dev.reflexarch.shop.fixtures.FixtureCatalog
import dev.reflexarch.shop.fixtures.RecordingHaptics
import dev.reflexarch.shop.ui.CartScreen
import dev.reflexarch.shop.ui.ProductDetailScreen
import dev.reflexarch.shop.ui.ProductListScreen
import dev.reflexarch.shop.ui.RootScreen
import dev.reflexarch.shop.ui.theme.ReflexShopTheme
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

// Compose previews fed by the same fixtures as the CLI and tests, so every state you can
// preview is one you can also drive and assert on. Each state is one constructor argument
// away: no network, no mocking library. Debug builds only (src/debug).

@Composable
private fun rememberPreviewApp(
    scenario: FixtureCatalog.Scenario = FixtureCatalog.Scenario.STANDARD,
    loading: Boolean = false,
): AppRoot {
    val scope = rememberCoroutineScope()
    return remember {
        // An effectively endless delay freezes the list in its loading state.
        val catalog = FixtureCatalog(scenario, latency = if (loading) 1.hours else Duration.ZERO)
        AppRoot(Dependencies(catalog, RecordingHaptics()), scope)
    }
}

@Preview(name = "Whole app", showSystemUi = true)
@Composable
private fun WholeAppPreview() = ReflexShopTheme { RootScreen(rememberPreviewApp(), onExit = {}) }

@Preview(name = "List · loaded")
@Composable
private fun ListLoadedPreview() = ReflexShopTheme { ProductListScreen(rememberPreviewApp().products.root) }

@Preview(name = "List · loading")
@Composable
private fun ListLoadingPreview() = ReflexShopTheme { ProductListScreen(rememberPreviewApp(loading = true).products.root) }

@Preview(name = "List · network error")
@Composable
private fun ListErrorPreview() = ReflexShopTheme { ProductListScreen(rememberPreviewApp(FixtureCatalog.Scenario.FAILING).products.root) }

@Preview(name = "List · empty catalog")
@Composable
private fun ListEmptyPreview() = ReflexShopTheme { ProductListScreen(rememberPreviewApp(FixtureCatalog.Scenario.EMPTY).products.root) }

@Preview(name = "Product detail")
@Composable
private fun DetailPreview() {
    val scope = rememberCoroutineScope()
    val vm = remember {
        val runtime = ReflexRuntime(scope)
        ProductDetailViewModel(FixtureCatalog.PRODUCTS[0], CartStore(null, runtime), RecordingHaptics(), runtime)
    }
    ReflexShopTheme { ProductDetailScreen(vm, onBack = {}) }
}

@Preview(name = "Cart · with items")
@Composable
private fun CartWithItemsPreview() {
    val scope = rememberCoroutineScope()
    val vm = remember {
        val runtime = ReflexRuntime(scope)
        val store = CartStore(null, runtime)
        store.add(FixtureCatalog.PRODUCTS[0], quantity = 2)
        store.add(FixtureCatalog.PRODUCTS[1], quantity = 1)
        CartViewModel(store, RecordingHaptics(), runtime)
    }
    ReflexShopTheme { CartScreen(vm) }
}

@Preview(name = "Cart · empty")
@Composable
private fun CartEmptyPreview() {
    val scope = rememberCoroutineScope()
    val vm = remember { ReflexRuntime(scope).let { CartViewModel(CartStore(null, it), RecordingHaptics(), it) } }
    ReflexShopTheme { CartScreen(vm) }
}
