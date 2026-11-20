import Foundation
import ReflexCore

/// Stand-ins for everything outside the process. Picking a scenario is how you
/// simulate edge cases: no mocking library, just a different constructor argument.
public actor FixtureCatalog: CatalogService {
    public enum Scenario: String, CaseIterable, Sendable {
        case standard   // 4 products
        case empty      // 0 products
        case failing    // always errors
        case flaky      // errors once, then succeeds (exercise "Retry")
    }

    public static let products: [Product] = [
        Product(id: "tee", title: "Reflex Tee", summary: "Soft cotton. Renders headlessly.", priceCents: 2500),
        Product(id: "mug", title: "State Mug", summary: "Holds exactly one source of truth.", priceCents: 1400),
        Product(id: "cap", title: "Action Cap", summary: "Send it.", priceCents: 2000),
        Product(id: "socks", title: "Message Socks", summary: "Internal surface only.", priceCents: 900),
    ]

    private let scenario: Scenario
    private let latency: Duration
    private var calls = 0

    public init(_ scenario: Scenario = .standard, latency: Duration = .zero) {
        self.scenario = scenario
        self.latency = latency
    }

    public func fetchProducts() async throws -> [Product] {
        calls += 1
        if latency > .zero { try await Task.sleep(for: latency) }
        switch scenario {
        case .standard: return Self.products
        case .empty: return []
        case .failing: throw CatalogError(message: "Couldn't reach the store. Check your connection.")
        case .flaky:
            if calls == 1 { throw CatalogError(message: "Couldn't reach the store. Check your connection.") }
            return Self.products
        }
    }
}

/// Records calls so tests can assert a device capability was used.
@MainActor
public final class RecordingHaptics: Haptics {
    public private(set) var successCount = 0
    public init() {}
    public func success() { successCount += 1 }
}

/// A cart "disk" that lives in memory. Seed it to simulate a cart left over from a
/// previous launch; read `savedLines` to check what would have been written.
public final class InMemoryCartPersistence: CartPersistence, @unchecked Sendable {
    // @unchecked: every access to `stored` goes through `lock`.
    private let lock = NSLock()
    private var stored: [CartStore.Line]

    public init(_ lines: [CartStore.Line] = []) {
        stored = lines
    }

    public var savedLines: [CartStore.Line] { lock.withLock { stored } }

    public func load() -> [CartStore.Line] { lock.withLock { stored } }

    public func save(_ lines: [CartStore.Line]) async { lock.withLock { stored = lines } }
}

extension Dependencies {
    @MainActor
    public static func fixtures(
        _ scenario: FixtureCatalog.Scenario = .standard,
        cart: (any CartPersistence)? = nil
    ) -> Dependencies {
        Dependencies(catalog: FixtureCatalog(scenario), haptics: RecordingHaptics(), cartPersistence: cart)
    }
}
