import OSLog
import ReflexCore
import SwiftUI

// Every View follows ONE rule: read `vm.state`, call `vm.send(...)`. No logic, no services,
// no navigation decisions. That's why Core can be driven without any of this code existing.

struct RootView: View {
    let root: AppRoot

    var body: some View {
        TabView(selection: Binding(get: { root.selectedTab }, set: { root.select($0) })) {
            ProductsStackView(stack: root.products)
                .tabItem { Label("Shop", systemImage: "bag") }
                .tag(AppTab.products)

            NavigationStack { CartView(vm: root.cart) }
                .tabItem { Label("Cart", systemImage: "cart") }
                .badge(root.cart.state.itemCount)
                .tag(AppTab.cart)
        }
        .onOpenURL { url in
            // Parsing and routing live in Core. The View only hands the URL over.
            guard let link = DeepLink(url: url) else {
                Log.navigation.error("Ignored unknown URL \(url.absoluteString, privacy: .private)")
                return
            }
            root.open(link)
        }
    }
}

#if DEBUG
#Preview("Whole app") {
    RootView(root: PreviewData.app())
}
#endif
