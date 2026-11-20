package dev.reflexarch.shop.introspection

import dev.reflexarch.shop.core.navigation.AppRoot
import dev.reflexarch.shop.core.navigation.AppTab
import dev.reflexarch.shop.core.navigation.DeepLink
import dev.reflexarch.shop.core.navigation.ProductsStack
import dev.reflexarch.shop.core.screens.CartAction
import dev.reflexarch.shop.core.screens.CartViewModel
import dev.reflexarch.shop.core.screens.ProductDetailAction
import dev.reflexarch.shop.core.screens.ProductDetailViewModel
import dev.reflexarch.shop.core.screens.ProductListAction
import dev.reflexarch.shop.core.screens.ProductListViewModel
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

// One builder per ViewModel / navigator. This module is the ONLY place that knows about
// introspection: remove it and the app still builds and behaves the same.
// Names, titles and schemas match the Swift Nodes.swift exactly (docs/contract.md).

// MARK: Screens

internal fun ProductListViewModel.node() = IntrospectionNode(
    name = "ProductList",
    state = stateJson(),
    actions = listOf(
        IntrospectionAction.input<ProductIdInput>("selectProduct", "Open a product", ProductIdInput.SCHEMA) {
            send(ProductListAction.SelectProduct(it.id))
        },
        IntrospectionAction.plain("retry", "Retry loading") { send(ProductListAction.Retry) },
    ),
)

internal fun ProductDetailViewModel.node() = IntrospectionNode(
    name = "ProductDetail",
    state = stateJson(),
    actions = listOf(
        IntrospectionAction.plain("increment", "Increase quantity") { send(ProductDetailAction.Increment) },
        IntrospectionAction.plain("decrement", "Decrease quantity") { send(ProductDetailAction.Decrement) },
        IntrospectionAction.plain("addToCart", "Add to cart") { send(ProductDetailAction.AddToCart) },
    ),
)

internal fun CartViewModel.node() = IntrospectionNode(
    name = "Cart",
    state = stateJson(),
    actions = listOf(
        IntrospectionAction.input<CartLineInput>("remove", "Remove a line", CartLineInput.SCHEMA) {
            send(CartAction.Remove(it.productID))
        },
        IntrospectionAction.plain("checkout", "Place order") { send(CartAction.Checkout) },
    ),
)

// MARK: Navigators: they lend actions to the focused child

internal fun ProductsStack.node(): IntrospectionNode {
    val path = path.value
    return IntrospectionNode(
        name = "ProductsStack",
        state = buildJsonObject { put("depth", JsonPrimitive(path.size + 1)) },
        lends = if (path.isEmpty()) emptyList() else listOf(IntrospectionAction.plain("goBack", "Go back") { goBack() }),
        child = path.lastOrNull()?.node() ?: root.node(),
    )
}

/** The whole tree, from the root. The Introspector rebuilds it for every command. */
fun AppRoot.introspect(): IntrospectionNode = IntrospectionNode(
    name = "Tabs",
    state = buildJsonObject {
        put("selectedTab", JsonPrimitive(selectedTab.value.name.lowercase()))
        // A string, not a number: it's the badge's text (matches iOS).
        put("cartBadge", JsonPrimitive(cart.state.value.itemCount.toString()))
    },
    lends = listOf(
        IntrospectionAction.input<TabInput>("selectTab", "Switch tab", TabInput.SCHEMA) { select(it.tab) },
        // What the OS does when the user taps a link. Lets tests cover deep links headless.
        IntrospectionAction.input<DeepLinkInput>("openURL", "Open a deep link", DeepLinkInput.SCHEMA) {
            open(DeepLink.parse(it.url) ?: throw InvalidInput("openURL", DeepLinkInput.SCHEMA))
        },
    ),
    child = when (selectedTab.value) {
        AppTab.PRODUCTS -> products.node()
        AppTab.CART -> cart.node()
    },
)

// MARK: Inputs. In Shopify's version a macro generates SCHEMA; here it's written out.

@Serializable
internal data class ProductIdInput(val id: String) {
    companion object {
        val SCHEMA = mapOf("id" to "string")
    }
}

@Serializable
internal data class CartLineInput(val productID: String) {
    companion object {
        val SCHEMA = mapOf("productID" to "string")
    }
}

@Serializable
internal data class TabInput(val tab: AppTab) {
    companion object {
        val SCHEMA = mapOf("tab" to AppTab.entries.joinToString(" | ") { it.name.lowercase() })
    }
}

/** Validated in the action: a URL the app can't handle is rejected as bad input. */
@Serializable
internal data class DeepLinkInput(val url: String) {
    companion object {
        val SCHEMA = mapOf("url" to "reflexshop://product/<id> | reflexshop://cart")
    }
}
