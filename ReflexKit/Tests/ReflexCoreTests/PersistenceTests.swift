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

    @Test func rapidChangesSaveInOrder() async {
        let disk = InMemoryCartPersistence()
        let store = CartStore(persistence: disk)
        for product in FixtureCatalog.products { store.add(product, quantity: 1) }
        store.remove(productID: "tee")
        await store.waitForPendingSave()

        // The last write wins, never an older snapshot that happened to finish late.
        #expect(disk.savedLines.map(\.product.id) == ["mug", "cap", "socks"])
    }
}
