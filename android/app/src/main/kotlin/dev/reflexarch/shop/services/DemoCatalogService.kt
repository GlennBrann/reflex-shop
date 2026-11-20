package dev.reflexarch.shop.services

import dev.reflexarch.shop.core.CatalogService
import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.Product
import dev.reflexarch.shop.core.ReflexLog
import dev.reflexarch.shop.core.info
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Pretend network. In a real app this is your GraphQL or REST client, and only the inside
 * of [fetchProducts] changes. Core never knows the difference. The artificial latency
 * lets you see the loading state. Same products as the iOS DemoCatalogService.
 */
class DemoCatalogService(private val log: ReflexLog) : CatalogService {
    override suspend fun fetchProducts(): List<Product> {
        log.info(LogCategory.Network) { "GET /products" }
        val started = TimeSource.Monotonic.markNow()
        delay(700.milliseconds)
        log.info(LogCategory.Network) { "GET /products → 200, ${PRODUCTS.size} products in ${started.elapsedNow().inWholeMilliseconds} ms" }
        return PRODUCTS
    }

    companion object {
        val PRODUCTS = listOf(
            Product("hoodie", "Elm Hoodie", "Warm, cozy, unidirectional.", 5800),
            Product("tee", "Reflex Tee", "Soft cotton. Renders headlessly.", 2500),
            Product("mug", "State Mug", "Holds exactly one source of truth.", 1400),
            Product("notebook", "Reducer Notebook", "Pure pages. No side effects.", 1200),
            Product("cap", "Action Cap", "Send it.", 2000),
            Product("socks", "Message Socks", "Internal surface only.", 900),
        )
    }
}
