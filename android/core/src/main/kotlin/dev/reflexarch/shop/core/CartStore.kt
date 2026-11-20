package dev.reflexarch.shop.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Shared business state (the cart), owned by Core. Several screens read and write it.
 * Screens never poke each other: they talk to the store, and the store notifies
 * observers, which turn the notification into a Message.
 *
 * Confined to the ViewModels' thread, like the rest of the tree.
 */
class CartStore(
    private val persistence: CartPersistence?,
    private val runtime: ReflexRuntime,
) {
    var lines: List<CartLine> = persistence?.load().orEmpty()
        private set

    private val observers = mutableListOf<(List<CartLine>) -> Unit>()
    private var saveJob: Job? = null

    init {
        if (lines.isNotEmpty()) runtime.log.info(LogCategory.Cart) { "Restored ${lines.size} cart lines from last launch" }
    }

    val totalCents: Int get() = lines.sumOf { it.product.priceCents * it.quantity }
    val itemCount: Int get() = lines.sumOf { it.quantity }

    /** Calls [observer] immediately with the current lines, then on every change. */
    fun observe(observer: (List<CartLine>) -> Unit) {
        observers += observer
        observer(lines)
    }

    fun add(product: Product, quantity: Int) {
        lines = if (lines.any { it.product.id == product.id }) {
            lines.map { if (it.product.id == product.id) it.copy(quantity = it.quantity + quantity) else it }
        } else {
            lines + CartLine(product, quantity)
        }
        runtime.log.info(LogCategory.Cart) { "Added $quantity × ${product.id}, cart has $itemCount items" }
        changed()
    }

    fun remove(productID: String) {
        lines = lines.filterNot { it.product.id == productID }
        runtime.log.info(LogCategory.Cart) { "Removed $productID" }
        changed()
    }

    fun clear() {
        lines = emptyList()
        runtime.log.info(LogCategory.Cart) { "Cleared" }
        changed()
    }

    /** Tests use this to wait until the latest cart has reached storage. */
    suspend fun awaitPendingSave() {
        saveJob?.join()
    }

    private fun changed() {
        observers.forEach { it(lines) }
        persist()
    }

    /**
     * Saves run in the background, but always in order: each save waits for the one
     * before it. Otherwise two quick changes could finish out of order, and an older
     * cart would overwrite a newer one.
     */
    private fun persist() {
        val persistence = persistence ?: return
        val snapshot = lines
        val previous = saveJob
        saveJob = runtime.scope.launch {
            previous?.join()
            try {
                persistence.save(snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed save (e.g. a full disk) must never crash the app. The cart in
                // memory is still right, and the next change will try to save again.
                runtime.log.error(LogCategory.Persistence) { "Couldn't save the cart: $e" }
            }
        }
    }
}
