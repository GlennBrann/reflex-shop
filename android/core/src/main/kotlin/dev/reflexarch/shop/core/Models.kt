package dev.reflexarch.shop.core

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
data class Product(
    val id: String,
    val title: String,
    val summary: String,
    val priceCents: Int,
)

/** One line in the cart: a snapshot of the product when it was added, plus a quantity. */
@Serializable
data class CartLine(
    val product: Product,
    val quantity: Int,
)

object Money {
    /**
     * `2500` → `"$25.00"`. Locale-independent on purpose: CLI and test output must be
     * identical on every machine, and identical to the iOS core.
     */
    fun format(cents: Int): String = String.format(Locale.ROOT, "$%d.%02d", cents / 100, cents % 100)
}
