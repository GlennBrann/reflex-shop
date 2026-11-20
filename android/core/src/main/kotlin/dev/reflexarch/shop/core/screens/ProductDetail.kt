package dev.reflexarch.shop.core.screens

import dev.reflexarch.shop.core.CartStore
import dev.reflexarch.shop.core.Haptics
import dev.reflexarch.shop.core.Money
import dev.reflexarch.shop.core.Next
import dev.reflexarch.shop.core.Product
import dev.reflexarch.shop.core.ReflexRuntime
import dev.reflexarch.shop.core.ViewModel
import kotlinx.serialization.Serializable

/**
 * The constructor is private (and so is `copy`), so `quantity` can only change through
 * [withQuantity], which keeps [canDecrement]/[canIncrement] in step. Enabled/disabled is
 * VISIBLE, so it belongs in state: the View reads these flags and never re-implements
 * the 1...10 rule itself.
 */
@ConsistentCopyVisibility
@Serializable
data class ProductDetailState private constructor(
    val productID: String,
    val title: String,
    val summary: String,
    val price: String,
    val quantity: Int,
    val canDecrement: Boolean,
    val canIncrement: Boolean,
    val confirmation: String? = null,
) {
    fun withQuantity(value: Int): ProductDetailState {
        val clamped = value.coerceIn(1, MAX_QUANTITY)
        return copy(quantity = clamped, canDecrement = clamped > 1, canIncrement = clamped < MAX_QUANTITY)
    }

    fun withConfirmation(text: String?): ProductDetailState = copy(confirmation = text)

    companion object {
        const val MAX_QUANTITY = 10

        fun initial(product: Product): ProductDetailState = ProductDetailState(
            productID = product.id,
            title = product.title,
            summary = product.summary,
            price = Money.format(product.priceCents),
            quantity = 1,
            canDecrement = false,
            canIncrement = true,
        )
    }
}

sealed interface ProductDetailAction {
    data object Increment : ProductDetailAction
    data object Decrement : ProductDetailAction
    data object AddToCart : ProductDetailAction
}

sealed interface ProductDetailMessage {
    data class View(val action: ProductDetailAction) : ProductDetailMessage
    data class Added(val quantity: Int) : ProductDetailMessage
}

sealed interface ProductDetailEffect {
    data class AddToCart(val quantity: Int) : ProductDetailEffect
}

class ProductDetailViewModel(
    private val product: Product,
    private val cart: CartStore,
    private val haptics: Haptics,
    runtime: ReflexRuntime,
) : ViewModel<ProductDetailState, ProductDetailAction, ProductDetailMessage, ProductDetailEffect>(
    ProductDetailState.initial(product), runtime, ProductDetailState.serializer(), ProductDetailMessage::View,
) {
    override fun update(state: ProductDetailState, message: ProductDetailMessage): Next<ProductDetailState, ProductDetailEffect> =
        when (message) {
            is ProductDetailMessage.View -> when (message.action) {
                ProductDetailAction.Increment -> Next(state.withQuantity(state.quantity + 1).withConfirmation(null))
                ProductDetailAction.Decrement -> Next(state.withQuantity(state.quantity - 1).withConfirmation(null))
                ProductDetailAction.AddToCart -> Next(state, listOf(ProductDetailEffect.AddToCart(state.quantity)))
            }
            is ProductDetailMessage.Added -> Next(
                state.withConfirmation("Added ${message.quantity} × ${state.title} to cart").withQuantity(1),
            )
        }

    override suspend fun perform(effect: ProductDetailEffect) {
        when (effect) {
            is ProductDetailEffect.AddToCart -> {
                cart.add(product, effect.quantity)
                haptics.success()
                dispatch(ProductDetailMessage.Added(effect.quantity))
            }
        }
    }
}
