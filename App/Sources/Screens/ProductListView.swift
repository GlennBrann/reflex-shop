import ReflexCore
import SwiftUI

struct ProductListView: View {
    let vm: ProductListViewModel

    var body: some View {
        content
            .navigationTitle("Reflex Shop")
    }

    @ViewBuilder
    private var content: some View {
        let state = vm.state
        if state.isLoading {
            ProgressView("Loading products…")
        } else if let error = state.errorMessage {
            ContentUnavailableView {
                Label("Something went wrong", systemImage: "wifi.exclamationmark")
            } description: {
                Text(error)
            } actions: {
                Button("Retry") { vm.send(.retry) }
                    .buttonStyle(.borderedProminent)
            }
        } else if let empty = state.emptyMessage {
            ContentUnavailableView("Nothing here", systemImage: "shippingbox", description: Text(empty))
        } else {
            List(state.rows) { row in
                Button { vm.send(.selectProduct(id: row.id)) } label: {
                    ProductRow(row: row)
                }
                .accessibilityHint("Shows product details")
            }
        }
    }
}

private struct ProductRow: View {
    let row: ProductListState.Row

    var body: some View {
        HStack {
            Text(row.title)
                .foregroundStyle(.primary)
            Spacer()
            Text(row.price)
                .foregroundStyle(.secondary)
                .monospacedDigit()
            Image(systemName: "chevron.right")
                .font(.caption)
                .foregroundStyle(.tertiary)
                .accessibilityHidden(true)   // decoration, not information
        }
        .contentShape(.rect)
    }
}

// Previews get their data from fixtures, exactly like the CLI and tests.
// Every state is one constructor argument away: no network, no mocking library.
#if DEBUG
#Preview("Loaded") {
    ProductsStackView(stack: PreviewData.app().products)
}

#Preview("Loading") {
    ProductsStackView(stack: PreviewData.app(loading: true).products)
}

#Preview("Network error") {
    ProductsStackView(stack: PreviewData.app(.failing).products)
}

#Preview("Empty catalog") {
    ProductsStackView(stack: PreviewData.app(.empty).products)
}
#endif
