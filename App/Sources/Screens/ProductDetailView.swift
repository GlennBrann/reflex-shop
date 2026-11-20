import ReflexCore
import SwiftUI

struct ProductDetailView: View {
    let vm: ProductDetailViewModel

    var body: some View {
        let state = vm.state
        Form {
            Section {
                Text(state.summary)
                LabeledContent("Price", value: state.price)
            }

            Section {
                // A system Stepper gives VoiceOver "adjustable" behaviour for free.
                // Passing nil disables a direction; WHETHER to disable comes from state.
                Stepper(
                    label: { LabeledContent("Quantity", value: "\(state.quantity)") },
                    onIncrement: state.canIncrement ? { vm.send(.increment) } : nil,
                    onDecrement: state.canDecrement ? { vm.send(.decrement) } : nil
                )

                Button("Add to cart") { vm.send(.addToCart) }
                    .frame(maxWidth: .infinity)
                    .bold()
            }

            if let confirmation = state.confirmation {
                Section {
                    Label(confirmation, systemImage: "checkmark.circle.fill")
                        .foregroundStyle(.green)
                }
            }
        }
        .navigationTitle(state.title)
        .onChange(of: state.confirmation) { _, message in
            // Sighted users see the green row appear; VoiceOver users hear it.
            if let message { AccessibilityNotification.Announcement(message).post() }
        }
    }
}

#if DEBUG
#Preview {
    NavigationStack {
        ProductDetailView(vm: PreviewData.detail())
    }
}
#endif
