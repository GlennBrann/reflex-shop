#if DEBUG
import ReflexCore
import ReflexFixtures

/// Fixture-backed models for SwiftUI previews.
///
/// The same fixtures power the CLI and tests, so every screen state you can preview
/// is also one you can drive and assert on. Only compiled in Debug builds.
@MainActor
enum PreviewData {
    static func app(_ scenario: FixtureCatalog.Scenario = .standard, loading: Bool = false) -> AppRoot {
        // An effectively endless delay freezes the list in its loading state.
        let catalog = FixtureCatalog(scenario, latency: loading ? .seconds(3600) : .zero)
        return AppRoot(dependencies: Dependencies(catalog: catalog, haptics: RecordingHaptics()))
    }

    static func detail() -> ProductDetailViewModel {
        ProductDetailViewModel(product: FixtureCatalog.products[0], cart: CartStore(), haptics: RecordingHaptics())
    }

    static func cart(withItems: Bool) -> CartViewModel {
        let store = CartStore()
        if withItems {
            store.add(FixtureCatalog.products[0], quantity: 2)
            store.add(FixtureCatalog.products[1], quantity: 1)
        }
        return CartViewModel(cart: store, haptics: RecordingHaptics())
    }
}
#endif
