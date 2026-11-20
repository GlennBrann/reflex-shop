import OSLog
import ReflexCore

/// Pretend network. In a real app this is your GraphQL or REST client, and the only
/// thing that changes is what's inside `fetchProducts`. Core never knows the difference.
/// The artificial latency lets you see the loading state.
struct DemoCatalogService: CatalogService {
    static let products: [Product] = [
        Product(id: "hoodie", title: "Elm Hoodie", summary: "Warm, cozy, unidirectional.", priceCents: 5800),
        Product(id: "tee", title: "Reflex Tee", summary: "Soft cotton. Renders headlessly.", priceCents: 2500),
        Product(id: "mug", title: "State Mug", summary: "Holds exactly one source of truth.", priceCents: 1400),
        Product(id: "notebook", title: "Reducer Notebook", summary: "Pure pages. No side effects.", priceCents: 1200),
        Product(id: "cap", title: "Action Cap", summary: "Send it.", priceCents: 2000),
        Product(id: "socks", title: "Message Socks", summary: "Internal surface only.", priceCents: 900),
    ]

    func fetchProducts() async throws -> [Product] {
        Log.network.info("GET /products")
        let clock = ContinuousClock()
        let start = clock.now
        try await Task.sleep(for: .milliseconds(700))
        let elapsed = Int((clock.now - start) / .milliseconds(1))
        Log.network.info("GET /products → 200, \(Self.products.count, privacy: .public) products in \(elapsed, privacy: .public) ms")
        return Self.products
    }
}
