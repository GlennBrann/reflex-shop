package dev.reflexarch.shop.core.screens

import dev.reflexarch.shop.core.CartLine
import dev.reflexarch.shop.core.CartStore
import dev.reflexarch.shop.core.Haptics
import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.Money
import dev.reflexarch.shop.core.Next
import dev.reflexarch.shop.core.ReflexRuntime
import dev.reflexarch.shop.core.ViewModel
import dev.reflexarch.shop.core.notice
import kotlinx.serialization.Serializable

@Serializable
data class CartState(
    val lines: List<Line> = emptyList(),
    val itemCount: Int = 0,
    val total: String = Money.format(0),
    val orderConfirmation: String? = null,
) {
    @Serializable
    data class Line(val productID: String, val title: String, val quantity: Int, val lineTotal: String)
}

sealed interface CartAction {
    data class Remove(val productID: String) : CartAction
    data object Checkout : CartAction
}

sealed interface CartMessage {
    data class View(val action: CartAction) : CartMessage

    /** Pushed to us by CartStore whenever *any* screen changes the cart. */
    data class CartChanged(val lines: List<CartLine>) : CartMessage
    data class OrderPlaced(val totalCents: Int) : CartMessage
}

sealed interface CartEffect {
    data class Remove(val productID: String) : CartEffect
    data object Checkout : CartEffect
}

class CartViewModel(
    private val cart: CartStore,
    private val haptics: Haptics,
    runtime: ReflexRuntime,
) : ViewModel<CartState, CartAction, CartMessage, CartEffect>(
    CartState(), runtime, CartState.serializer(), CartMessage::View,
) {
    init {
        cart.observe { lines -> dispatch(CartMessage.CartChanged(lines)) }
    }

    override fun update(state: CartState, message: CartMessage): Next<CartState, CartEffect> =
        when (message) {
            is CartMessage.CartChanged -> Next(
                state.copy(
                    lines = message.lines.map {
                        CartState.Line(it.product.id, it.product.title, it.quantity, Money.format(it.product.priceCents * it.quantity))
                    },
                    itemCount = message.lines.sumOf { it.quantity },
                    total = Money.format(message.lines.sumOf { it.product.priceCents * it.quantity }),
                    orderConfirmation = if (message.lines.isNotEmpty()) null else state.orderConfirmation,
                ),
            )
            is CartMessage.View -> when (val action = message.action) {
                is CartAction.Remove -> Next(state, listOf(CartEffect.Remove(action.productID)))
                // Business rule lives in the reducer, not the View.
                CartAction.Checkout -> Next(state, if (state.lines.isEmpty()) emptyList() else listOf(CartEffect.Checkout))
            }
            is CartMessage.OrderPlaced -> Next(state.copy(orderConfirmation = "Order placed — ${Money.format(message.totalCents)}"))
        }

    override suspend fun perform(effect: CartEffect) {
        when (effect) {
            is CartEffect.Remove -> cart.remove(effect.productID)
            CartEffect.Checkout -> {
                val total = cart.totalCents
                cart.clear()
                haptics.success()
                runtime.log.notice(LogCategory.Cart) { "Order placed (${Money.format(total)})" }
                dispatch(CartMessage.OrderPlaced(total))
            }
        }
    }
}
