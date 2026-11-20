import ReflexCore
import SwiftUI

struct CartView: View {
    let vm: CartViewModel

    var body: some View {
        content
            .navigationTitle("Cart")
            .onChange(of: vm.state.orderConfirmation) { _, message in
                if let message { AccessibilityNotification.Announcement(message).post() }
            }
    }

    @ViewBuilder
    private var content: some View {
        let state = vm.state
        if state.lines.isEmpty {
            if let confirmation = state.orderConfirmation {
                ContentUnavailableView(confirmation, systemImage: "checkmark.seal.fill",
                                       description: Text("Thanks for shopping!"))
            } else {
                ContentUnavailableView("Your cart is empty", systemImage: "cart",
                                       description: Text("Add something from the Shop tab."))
            }
        } else {
            List {
                Section {
                    ForEach(state.lines) { line in
                        CartLineRow(line: line)
                            .swipeActions {
                                Button("Remove", role: .destructive) {
                                    vm.send(.remove(productID: line.productID))
                                }
                            }
                    }
                }
                Section {
                    LabeledContent("Total", value: state.total)
                        .bold()
                    Button("Checkout") { vm.send(.checkout) }
                        .frame(maxWidth: .infinity)
                        .bold()
                }
            }
        }
    }
}

private struct CartLineRow: View {
    let line: CartState.Line

    var body: some View {
        HStack {
            Text("\(line.quantity) ×")
                .monospacedDigit()
                .foregroundStyle(.secondary)
            Text(line.title)
            Spacer()
            Text(line.lineTotal)
                .monospacedDigit()
        }
        // One VoiceOver stop per line ("2 ×, Reflex Tee, $50.00") instead of three.
        // The swipe action is still offered as a VoiceOver action.
        .accessibilityElement(children: .combine)
    }
}

#if DEBUG
#Preview("With items") {
    NavigationStack { CartView(vm: PreviewData.cart(withItems: true)) }
}

#Preview("Empty") {
    NavigationStack { CartView(vm: PreviewData.cart(withItems: false)) }
}
#endif
