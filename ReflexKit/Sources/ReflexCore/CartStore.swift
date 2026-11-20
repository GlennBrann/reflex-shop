import Foundation
import OSLog

/// Shared business state (the cart), owned by Core. Several screens read/write it.
/// Screens never poke each other: they talk to the store, and the store notifies observers,
/// which turn the notification into a Message.
@MainActor
public final class CartStore {
    public struct Line: Equatable, Codable, Sendable {
        /// A snapshot of the product when it was added. A real app would re-fetch prices
        /// on launch rather than trusting a stored price.
        public let product: Product
        public var quantity: Int

        public init(product: Product, quantity: Int) {
            self.product = product
            self.quantity = quantity
        }
    }

    public private(set) var lines: [Line]
    private var observers: [@MainActor ([Line]) -> Void] = []

    private let persistence: (any CartPersistence)?
    private var saveTask: Task<Void, Never>?

    public init(persistence: (any CartPersistence)? = nil) {
        self.persistence = persistence
        self.lines = persistence?.load() ?? []
        if !lines.isEmpty {
            Log.cart.info("Restored \(self.lines.count, privacy: .public) cart lines from last launch")
        }
    }

    public var totalCents: Int { lines.reduce(0) { $0 + $1.product.priceCents * $1.quantity } }
    public var itemCount: Int { lines.reduce(0) { $0 + $1.quantity } }

    /// Calls `observer` immediately with the current lines, then on every change.
    public func observe(_ observer: @escaping @MainActor ([Line]) -> Void) {
        observers.append(observer)
        observer(lines)
    }

    public func add(_ product: Product, quantity: Int) {
        if let index = lines.firstIndex(where: { $0.product.id == product.id }) {
            lines[index].quantity += quantity
        } else {
            lines.append(Line(product: product, quantity: quantity))
        }
        Log.cart.info("Added \(quantity, privacy: .public) × \(product.id, privacy: .public), cart has \(self.itemCount, privacy: .public) items")
        changed()
    }

    public func remove(productID: String) {
        lines.removeAll { $0.product.id == productID }
        Log.cart.info("Removed \(productID, privacy: .public)")
        changed()
    }

    public func clear() {
        lines.removeAll()
        Log.cart.info("Cleared")
        changed()
    }

    /// Tests use this to wait until the latest cart has hit storage.
    public func waitForPendingSave() async {
        await saveTask?.value
    }

    private func changed() {
        observers.forEach { $0(lines) }
        persist()
    }

    /// Saves run in the background, but always in order: each save waits for the one
    /// before it. Otherwise two quick changes could finish out of order, and an older
    /// cart would overwrite a newer one.
    private func persist() {
        guard let persistence else { return }
        let snapshot = lines
        let previous = saveTask
        saveTask = Task {
            await previous?.value
            await persistence.save(snapshot)
        }
    }
}
