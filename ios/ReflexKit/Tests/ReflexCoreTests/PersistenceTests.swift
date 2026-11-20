import Foundation
import Testing
import ReflexCore
import ReflexFixtures

// The cart survives a relaunch. "Relaunch" = build a new AppRoot on the same storage.
@MainActor
struct PersistenceTests {
    @Test func cartIsSavedAndRestoredOnNextLaunch() async {
        let disk = InMemoryCartPersistence()

        let firstLaunch = AppRoot(dependencies: .fixtures(cart: disk))
        firstLaunch.cartStore.add(FixtureCatalog.products[0], quantity: 2)
        await firstLaunch.cartStore.waitForPendingSave()
        #expect(disk.savedLines.count == 1)

        let secondLaunch = AppRoot(dependencies: .fixtures(cart: disk))
        #expect(secondLaunch.cart.state.itemCount == 2)
        #expect(secondLaunch.cart.state.total == "$50.00")
    }

    @Test func rapidChangesSaveInOrder() async throws {
        let disk = SlowFirstSave()
        let store = CartStore(persistence: disk)
        for product in FixtureCatalog.products { store.add(product, quantity: 1) }
        store.remove(productID: "tee")
        await store.waitForPendingSave()
        // Give a stale save time to land, if one were still running: that's exactly the bug
        // this guards against (an old snapshot finishing after the newest one).
        try await Task.sleep(for: .milliseconds(400))

        // The last write wins, never an older snapshot that happened to finish late.
        #expect(disk.saved.map(\.product.id) == ["mug", "cap", "socks"])
    }
}

/// The FIRST save is the slowest, so without chaining it would finish last and win.
/// (An in-memory store that saves instantly can't catch that: its saves never overlap.)
private final class SlowFirstSave: CartPersistence, @unchecked Sendable {
    // @unchecked: every access to the stored values goes through `lock`.
    private let lock = NSLock()
    private var calls = 0
    private var stored: [CartStore.Line] = []

    var saved: [CartStore.Line] { lock.withLock { stored } }

    func load() -> [CartStore.Line] { [] }

    func save(_ lines: [CartStore.Line]) async {
        let call = lock.withLock { calls += 1; return calls }
        try? await Task.sleep(for: .milliseconds(call == 1 ? 200 : 1))
        lock.withLock { stored = lines }
    }
}
