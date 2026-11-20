package dev.reflexarch.shop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import dev.reflexarch.shop.core.navigation.ProductsStack
import dev.reflexarch.shop.core.screens.ProductDetailViewModel

/** The key for the bottom of the stack. Everything above it is a ProductDetailViewModel. */
private data object ProductListKey

/**
 * Navigation 3's back stack is a list the app owns, so it can render Core's navigation
 * state directly: the product list, then `stack.path`. Back (button, gesture, predictive
 * back) calls `stack.goBack()`, so Core stays the single source of truth.
 */
@Composable
fun ProductsStackScreen(stack: ProductsStack, modifier: Modifier = Modifier) {
    val path by stack.path.collectAsStateWithLifecycle()
    Box(modifier) {
        NavDisplay(
            backStack = listOf<Any>(ProductListKey) + path,
            onBack = { stack.goBack() },
            entryProvider = { key ->
                when (key) {
                    is ProductDetailViewModel -> NavEntry(key) { ProductDetailScreen(key, onBack = stack::goBack) }
                    else -> NavEntry(key) { ProductListScreen(stack.root) }
                }
            },
        )
    }
}
