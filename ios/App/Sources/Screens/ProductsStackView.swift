import ReflexCore
import SwiftUI

struct ProductsStackView: View {
    let stack: ProductsStack

    var body: some View {
        // Navigation state lives in Core. SwiftUI just renders `stack.path`.
        NavigationStack(path: Binding(get: { stack.path }, set: { stack.setPath($0) })) {
            ProductListView(vm: stack.root)
                .navigationDestination(for: ProductDetailViewModel.self) { ProductDetailView(vm: $0) }
        }
    }
}
