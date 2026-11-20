import Foundation
import OSLog

// MARK: State — everything the screen shows

public struct ProductListState: Equatable, Encodable, Sendable {
    public struct Row: Equatable, Encodable, Sendable, Identifiable {
        public let id: String
        public let title: String
        public let price: String
    }

    public var isLoading = true
    public var rows: [Row] = []
    public var errorMessage: String?
    /// Set when loading succeeded but there is nothing to show. The View doesn't
    /// decide "empty" itself: anything visible goes in state, so the CLI sees it too.
    public var emptyMessage: String?

    /// Data the ViewModel needs but the screen doesn't show. Excluded from the JSON
    /// via CodingKeys, so the CLI sees exactly what a user sees.
    var catalog: [Product] = []
    /// A deep link that arrived before the catalog finished loading.
    var pendingProductID: String?

    enum CodingKeys: String, CodingKey { case isLoading, rows, errorMessage, emptyMessage }
}

// MARK: Action — the public surface (View + CLI)

public enum ProductListAction: Equatable, Sendable {
    case retry
    case selectProduct(id: String)
}

// MARK: Message — the internal surface (Actions + service results + navigation)

public enum ProductListMessage: ActionWrapping {
    case view(ProductListAction)
    case started
    case loaded(Result<[Product], CatalogError>)
    /// From a deep link. Not an Action: no button on this screen does it.
    case deepLinked(productID: String)
}

public enum ProductListEffect: Sendable {
    case fetchProducts
    case openProduct(Product)
}

// MARK: ViewModel

public final class ProductListViewModel: ViewModel<
    ProductListState, ProductListAction, ProductListMessage, ProductListEffect
> {
    private let catalog: any CatalogService
    private let onOpenProduct: @MainActor (Product) -> Void

    /// Services + navigation come in through the constructor.
    public init(catalog: any CatalogService, onOpenProduct: @escaping @MainActor (Product) -> Void) {
        self.catalog = catalog
        self.onOpenProduct = onOpenProduct
        super.init(state: ProductListState())
        // `.started` is a Message, not an Action: nobody outside can trigger it.
        dispatch(.started)
    }

    /// Called by navigation (AppRoot.open), never by the View.
    func open(productID: String) {
        dispatch(.deepLinked(productID: productID))
    }

    override func update(_ state: inout ProductListState, _ message: ProductListMessage) -> [ProductListEffect] {
        switch message {
        case .started, .view(.retry):
            state.isLoading = true
            state.errorMessage = nil
            state.emptyMessage = nil
            return [.fetchProducts]

        case .loaded(.success(let products)):
            state.isLoading = false
            state.catalog = products
            state.rows = products.map { .init(id: $0.id, title: $0.title, price: Money.format($0.priceCents)) }
            state.emptyMessage = products.isEmpty ? "No products yet. Check back soon." : nil
            // Finish a deep link that arrived while we were loading.
            guard let id = state.pendingProductID else { return [] }
            state.pendingProductID = nil
            return products.first { $0.id == id }.map { [.openProduct($0)] } ?? []

        case .loaded(.failure(let error)):
            state.isLoading = false
            state.errorMessage = error.message
            return []

        case .view(.selectProduct(let id)), .deepLinked(let id):
            if let product = state.catalog.first(where: { $0.id == id }) {
                return [.openProduct(product)]
            }
            // Still loading? Remember it and open it when the catalog arrives.
            if state.isLoading { state.pendingProductID = id }
            return []
        }
    }

    override func perform(_ effect: ProductListEffect) async {
        switch effect {
        case .fetchProducts:
            do {
                dispatch(.loaded(.success(try await catalog.fetchProducts())))
            } catch let error as CatalogError {
                Log.network.error("Catalog failed: \(error.message, privacy: .public)")
                dispatch(.loaded(.failure(error)))
            } catch {
                Log.network.error("Catalog failed: \(String(describing: error), privacy: .public)")
                dispatch(.loaded(.failure(CatalogError(message: error.localizedDescription))))
            }
        case .openProduct(let product):
            onOpenProduct(product)
        }
    }
}
