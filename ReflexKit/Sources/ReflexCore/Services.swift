import Foundation

// MARK: - Dependency inversion (Pillar 1)
//
// Core declares what it NEEDS as protocols. Whoever builds the app root passes in
// implementations through constructors. No DI framework.
//
//   iOS app   -> DemoCatalogService (pretend network), DeviceHaptics (UIKit),
//                FileCartPersistence (JSON in Application Support)
//   CLI/tests -> FixtureCatalog, RecordingHaptics, InMemoryCartPersistence (see ReflexFixtures)
//
// Simulating an edge case (empty catalog, network failure, a cart left over from last
// launch) = passing a different fixture.

public struct CatalogError: Error, Equatable, Sendable {
    public let message: String
    public init(message: String) { self.message = message }
}

/// In a real app this would be backed by GraphQL.
public protocol CatalogService: Sendable {
    func fetchProducts() async throws -> [Product]
}

/// A device capability. Core cannot import UIKit, so it only knows this protocol.
@MainActor
public protocol Haptics: AnyObject {
    func success()
}

/// Where the cart lives between launches.
///
/// `load` is synchronous: it runs once at launch on one small file, the same trade-off
/// UserDefaults makes. `save` is async so disk I/O never blocks the main thread.
public protocol CartPersistence: Sendable {
    func load() -> [CartStore.Line]
    func save(_ lines: [CartStore.Line]) async
}

/// Everything from outside the process, bundled for convenience.
@MainActor
public struct Dependencies {
    public var catalog: any CatalogService
    public var haptics: any Haptics
    /// nil = keep the cart in memory only (CLI, tests, previews).
    public var cartPersistence: (any CartPersistence)?

    public init(
        catalog: any CatalogService,
        haptics: any Haptics,
        cartPersistence: (any CartPersistence)? = nil
    ) {
        self.catalog = catalog
        self.haptics = haptics
        self.cartPersistence = cartPersistence
    }
}
