import Foundation
import Observation
import OSLog

/// A push navigator. Navigation is just *state in Core* — so the CLI can walk the
/// whole app without a single View existing.
@MainActor
@Observable
public final class ProductsStack {
    @ObservationIgnored public private(set) var root: ProductListViewModel!
    public private(set) var path: [ProductDetailViewModel] = []

    @ObservationIgnored private let cart: CartStore
    @ObservationIgnored private let haptics: any Haptics

    public init(catalog: any CatalogService, cart: CartStore, haptics: any Haptics) {
        self.cart = cart
        self.haptics = haptics
        self.root = ProductListViewModel(catalog: catalog) { [weak self] product in
            self?.push(product)
        }
    }

    public func push(_ product: Product) {
        Log.navigation.info("Push ProductDetail(\(product.id, privacy: .public))")
        path.append(ProductDetailViewModel(product: product, cart: cart, haptics: haptics))
    }

    public func goBack() {
        guard !path.isEmpty else { return }
        Log.navigation.info("Pop")
        path.removeLast()
    }

    public func popToRoot() {
        guard !path.isEmpty else { return }
        Log.navigation.info("Pop to root")
        path.removeAll()
    }

    /// For SwiftUI's swipe-back gesture, which hands us a shorter path.
    public func setPath(_ newPath: [ProductDetailViewModel]) {
        if newPath.count < path.count { Log.navigation.info("Pop (gesture)") }
        path = newPath
    }
}
