import Testing
@testable import ReflexCore
import ReflexFixtures

// The bottom of the "test trophy": a few small unit tests for pure pieces.
// `update` is a pure function of (state, message) → (state, effects), so it's trivial to test.

@MainActor
struct ReducerTests {
    let tee = FixtureCatalog.products[0]

    @Test func moneyFormatting() {
        #expect(Money.format(0) == "$0.00")
        #expect(Money.format(905) == "$9.05")
        #expect(Money.format(2500) == "$25.00")
    }

    @Test func quantityIsClampedAndButtonsFollow() {
        let vm = ProductDetailViewModel(product: tee, cart: CartStore(), haptics: RecordingHaptics())
        var state = vm.state

        _ = vm.update(&state, .view(.decrement))
        #expect(state.quantity == 1)
        #expect(!state.canDecrement)
        #expect(state.canIncrement)

        for _ in 0..<20 { _ = vm.update(&state, .view(.increment)) }
        #expect(state.quantity == ProductDetailState.maxQuantity)
        #expect(!state.canIncrement)
        #expect(state.canDecrement)
    }

    @Test func deepLinkWhileLoadingOpensProductOnceLoaded() {
        let vm = ProductListViewModel(catalog: FixtureCatalog(), onOpenProduct: { _ in })
        var state = ProductListState()   // isLoading: true, nothing loaded yet

        #expect(vm.update(&state, .deepLinked(productID: "mug")).isEmpty)

        let effects = vm.update(&state, .loaded(.success(FixtureCatalog.products)))
        guard case .openProduct(let product)? = effects.first else {
            Issue.record("expected the pending deep link to open"); return
        }
        #expect(product.id == "mug")
    }

    @Test func emptyCatalogSaysSo() {
        let vm = ProductListViewModel(catalog: FixtureCatalog(), onOpenProduct: { _ in })
        var state = ProductListState()
        _ = vm.update(&state, .loaded(.success([])))
        #expect(state.emptyMessage != nil)
    }

    @Test func addToCartIsAnEffectNotAStateChange() {
        let vm = ProductDetailViewModel(product: tee, cart: CartStore(), haptics: RecordingHaptics())
        var state = vm.state
        _ = vm.update(&state, .view(.increment))

        let effects = vm.update(&state, .view(.addToCart))

        // The reducer only *asks* for the work. Nothing touched the cart yet.
        guard case .addToCart(let quantity)? = effects.first else {
            Issue.record("expected an addToCart effect"); return
        }
        #expect(quantity == 2)
        #expect(state.confirmation == nil)
    }

    @Test func checkoutWithEmptyCartDoesNothing() {
        let vm = CartViewModel(cart: CartStore(), haptics: RecordingHaptics())
        var state = vm.state
        #expect(vm.update(&state, .view(.checkout)).isEmpty)
    }
}
