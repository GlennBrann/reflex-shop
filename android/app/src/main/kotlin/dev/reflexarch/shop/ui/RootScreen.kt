package dev.reflexarch.shop.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.reflexarch.shop.core.navigation.AppRoot
import dev.reflexarch.shop.core.navigation.AppTab

// Every composable follows ONE rule: read the ViewModel's state, call `send(...)`. No logic,
// no services, no navigation decisions. That's why Core can be driven with no UI at all.

@Composable
fun RootScreen(root: AppRoot, onExit: () -> Unit) {
    val tab by root.selectedTab.collectAsStateWithLifecycle()
    val cart by root.cart.state.collectAsStateWithLifecycle()

    // Back on the Cart tab goes to Shop (Core decides). On the product list nothing is
    // intercepted, so Android's predictive "back to home" animation still works.
    BackHandler(enabled = tab == AppTab.CART) { handleSystemBack(root, onExit) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == AppTab.PRODUCTS,
                    onClick = { root.select(AppTab.PRODUCTS) },
                    icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                    label = { Text("Shop") },
                )
                NavigationBarItem(
                    selected = tab == AppTab.CART,
                    onClick = { root.select(AppTab.CART) },
                    icon = {
                        BadgedBox(badge = { if (cart.itemCount > 0) Badge { Text("${cart.itemCount}") } }) {
                            Icon(Icons.Outlined.ShoppingCart, contentDescription = null)
                        }
                    },
                    label = { Text("Cart") },
                )
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        val content = Modifier.padding(padding)
        when (tab) {
            AppTab.PRODUCTS -> ProductsStackScreen(root.products, content)
            AppTab.CART -> CartScreen(root.cart, content)
        }
    }
}
