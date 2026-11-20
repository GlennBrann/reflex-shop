package dev.reflexarch.shop.core.screens

import dev.reflexarch.shop.core.CatalogError
import dev.reflexarch.shop.core.CatalogService
import dev.reflexarch.shop.core.LogCategory
import dev.reflexarch.shop.core.Money
import dev.reflexarch.shop.core.Next
import dev.reflexarch.shop.core.Product
import dev.reflexarch.shop.core.ReflexRuntime
import dev.reflexarch.shop.core.ViewModel
import dev.reflexarch.shop.core.error
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

// MARK: State — everything the screen shows

@Serializable
data class ProductListState(
    val isLoading: Boolean = true,
    val rows: List<Row> = emptyList(),
    val errorMessage: String? = null,
    /**
     * Set when loading succeeded but there's nothing to show. The View doesn't decide
     * "empty" itself: anything visible goes in state, so the CLI sees it too.
     */
    val emptyMessage: String? = null,
    /** Data the ViewModel needs but the screen doesn't show: never in the JSON. */
    @Transient val catalog: List<Product> = emptyList(),
    /** A deep link that arrived before the catalog finished loading. */
    @Transient val pendingProductID: String? = null,
) {
    @Serializable
    data class Row(val id: String, val title: String, val price: String)
}

// MARK: Action — the public surface (View + CLI)

sealed interface ProductListAction {
    data object Retry : ProductListAction
    data class SelectProduct(val id: String) : ProductListAction
}

// MARK: Message — the internal surface (Actions + service results + navigation)

sealed interface ProductListMessage {
    data class View(val action: ProductListAction) : ProductListMessage
    data object Started : ProductListMessage
    data class Loaded(val result: Result<List<Product>>) : ProductListMessage

    /** From a deep link. Not an Action: no button on this screen does it. */
    data class DeepLinked(val productID: String) : ProductListMessage
}

sealed interface ProductListEffect {
    data object FetchProducts : ProductListEffect
    data class OpenProduct(val product: Product) : ProductListEffect
}

// MARK: ViewModel

class ProductListViewModel(
    private val catalog: CatalogService,
    runtime: ReflexRuntime,
    private val onOpenProduct: (Product) -> Unit,
) : ViewModel<ProductListState, ProductListAction, ProductListMessage, ProductListEffect>(
    ProductListState(), runtime, ProductListState.serializer(), ProductListMessage::View,
) {
    init {
        // `Started` is a Message, not an Action: nobody outside can trigger it.
        dispatch(ProductListMessage.Started)
    }

    /** Called by navigation (AppRoot.open), never by the View. */
    internal fun open(productID: String) = dispatch(ProductListMessage.DeepLinked(productID))

    override fun update(state: ProductListState, message: ProductListMessage): Next<ProductListState, ProductListEffect> =
        when (message) {
            ProductListMessage.Started -> load(state)
            is ProductListMessage.View -> when (val action = message.action) {
                ProductListAction.Retry -> load(state)
                is ProductListAction.SelectProduct -> open(state, action.id)
            }
            is ProductListMessage.DeepLinked -> open(state, message.productID)
            is ProductListMessage.Loaded -> message.result.fold(
                onSuccess = { products -> loaded(state, products) },
                onFailure = { error ->
                    Next(state.copy(isLoading = false, errorMessage = error.message ?: "Something went wrong."))
                },
            )
        }

    private fun load(state: ProductListState) =
        Next<ProductListState, ProductListEffect>(
            state.copy(isLoading = true, errorMessage = null, emptyMessage = null),
            listOf(ProductListEffect.FetchProducts),
        )

    private fun loaded(state: ProductListState, products: List<Product>): Next<ProductListState, ProductListEffect> {
        val next = state.copy(
            isLoading = false,
            catalog = products,
            rows = products.map { ProductListState.Row(it.id, it.title, Money.format(it.priceCents)) },
            emptyMessage = if (products.isEmpty()) "No products yet. Check back soon." else null,
            pendingProductID = null,
        )
        // Finish a deep link that arrived while we were loading.
        val pending = state.pendingProductID?.let { id -> products.firstOrNull { it.id == id } }
        return Next(next, listOfNotNull(pending?.let { ProductListEffect.OpenProduct(it) }))
    }

    private fun open(state: ProductListState, id: String): Next<ProductListState, ProductListEffect> {
        state.catalog.firstOrNull { it.id == id }?.let { return Next(state, listOf(ProductListEffect.OpenProduct(it))) }
        // Still loading? Remember it and open it when the catalog arrives.
        return Next(if (state.isLoading) state.copy(pendingProductID = id) else state)
    }

    override suspend fun perform(effect: ProductListEffect) {
        when (effect) {
            ProductListEffect.FetchProducts -> {
                val result = try {
                    Result.success(catalog.fetchProducts())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: CatalogError) {
                    runtime.log.error(LogCategory.Network) { "Catalog failed: ${e.message}" }
                    Result.failure(e)
                } catch (e: Exception) {
                    runtime.log.error(LogCategory.Network) { "Catalog failed: $e" }
                    Result.failure(CatalogError(e.message ?: e.toString()))
                }
                dispatch(ProductListMessage.Loaded(result))
            }
            is ProductListEffect.OpenProduct -> onOpenProduct(effect.product)
        }
    }
}
