package dev.reflexarch.shop.core.navigation

import java.net.URI
import java.net.URISyntaxException

/**
 * URLs the app understands. Parsing is pure and lives in Core, so it's unit-tested on the
 * JVM and the CLI can trigger it (`do openURL {"url":"reflexshop://cart"}`).
 *
 *   reflexshop://product/<id>   → Shop tab, open that product
 *   reflexshop://cart           → Cart tab
 *
 * Core can't use android.net.Uri, so this uses java.net.URI. The rules match the Swift
 * `DeepLink` exactly (see docs/contract.md).
 *
 * Try it on the emulator:  make android-deeplink URL=reflexshop://product/mug
 */
sealed interface DeepLink {
    data class Product(val id: String) : DeepLink

    data object Cart : DeepLink

    companion object {
        const val SCHEME = "reflexshop"

        fun parse(url: String): DeepLink? {
            val uri = try {
                URI(url)
            } catch (_: URISyntaxException) {
                return null
            }
            if (!uri.scheme.equals(SCHEME, ignoreCase = true)) return null

            val parts = listOfNotNull(uri.host ?: uri.authority) +
                (uri.path ?: "").split('/').filter { it.isNotEmpty() }

            return when {
                parts == listOf("cart") -> Cart
                parts.size == 2 && parts[0] == "product" && parts[1].isNotEmpty() -> Product(parts[1])
                else -> null
            }
        }
    }
}
