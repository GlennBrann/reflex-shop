import Foundation
import Observation
import OSLog

/// Named `AppTab`, not `Tab`, so it never shadows SwiftUI's own `Tab` type.
public enum AppTab: String, CaseIterable, Codable, Sendable {
    case products
    case cart
}

/// The root of the object tree: a tab navigator.
///
///   AppRoot (tabs)
///   ├── products: ProductsStack (push)
///   │     ├── root: ProductListViewModel
///   │     └── path: [ProductDetailViewModel]
///   └── cart: CartViewModel
///
/// The iOS app, the CLI and the tests all build this exact same tree.
/// Only the Dependencies differ.
@MainActor
@Observable
public final class AppRoot {
    public private(set) var selectedTab: AppTab = .products

    @ObservationIgnored public let cartStore: CartStore
    @ObservationIgnored public let products: ProductsStack
    @ObservationIgnored public let cart: CartViewModel

    public init(dependencies: Dependencies) {
        let cartStore = CartStore(persistence: dependencies.cartPersistence)
        self.cartStore = cartStore
        self.products = ProductsStack(catalog: dependencies.catalog, cart: cartStore, haptics: dependencies.haptics)
        self.cart = CartViewModel(cart: cartStore, haptics: dependencies.haptics)
    }

    public func select(_ tab: AppTab) {
        guard tab != selectedTab else { return }
        Log.navigation.info("Tab → \(tab.rawValue, privacy: .public)")
        selectedTab = tab
    }

    /// Deep links are just navigation state changes. Because navigation lives in Core,
    /// a URL can take you anywhere a tap can, with no view code involved.
    public func open(_ link: DeepLink) {
        Log.navigation.info("Deep link: \(String(describing: link), privacy: .public)")
        switch link {
        case .cart:
            select(.cart)
        case .product(let id):
            select(.products)
            products.popToRoot()
            products.root.open(productID: id)
        }
    }
}
