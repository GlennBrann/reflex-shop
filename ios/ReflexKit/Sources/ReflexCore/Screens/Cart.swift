import Foundation

public struct CartState: Equatable, Encodable, Sendable {
    public struct Line: Equatable, Encodable, Sendable, Identifiable {
        public var id: String { productID }
        public let productID: String
        public let title: String
        public let quantity: Int
        public let lineTotal: String
    }

    public var lines: [Line] = []
    public var itemCount = 0
    public var total = Money.format(0)
    public var orderConfirmation: String?
}

public enum CartAction: Equatable, Sendable {
    case remove(productID: String)
    case checkout
}

public enum CartMessage: ActionWrapping {
    case view(CartAction)
    /// Pushed to us by CartStore whenever *any* screen changes the cart.
    case cartChanged([CartStore.Line])
    case orderPlaced(totalCents: Int)
}

public enum CartEffect: Sendable {
    case remove(productID: String)
    case checkout
}

public final class CartViewModel: ViewModel<CartState, CartAction, CartMessage, CartEffect> {
    private let cart: CartStore
    private let haptics: any Haptics

    public init(cart: CartStore, haptics: any Haptics) {
        self.cart = cart
        self.haptics = haptics
        super.init(state: CartState())
        cart.observe { [weak self] lines in
            self?.dispatch(.cartChanged(lines))
        }
    }

    override func update(_ state: inout CartState, _ message: CartMessage) -> [CartEffect] {
        switch message {
        case .cartChanged(let lines):
            state.lines = lines.map {
                .init(productID: $0.product.id,
                      title: $0.product.title,
                      quantity: $0.quantity,
                      lineTotal: Money.format($0.product.priceCents * $0.quantity))
            }
            state.itemCount = lines.reduce(0) { $0 + $1.quantity }
            state.total = Money.format(lines.reduce(0) { $0 + $1.product.priceCents * $1.quantity })
            if !lines.isEmpty { state.orderConfirmation = nil }
            return []

        case .view(.remove(let productID)):
            return [.remove(productID: productID)]

        case .view(.checkout):
            // Business rule lives in the reducer, not the View.
            guard !state.lines.isEmpty else { return [] }
            return [.checkout]

        case .orderPlaced(let totalCents):
            state.orderConfirmation = "Order placed — \(Money.format(totalCents))"
            return []
        }
    }

    override func perform(_ effect: CartEffect) async {
        switch effect {
        case .remove(let productID):
            cart.remove(productID: productID)
        case .checkout:
            let total = cart.totalCents
            cart.clear()
            haptics.success()
            dispatch(.orderPlaced(totalCents: total))
        }
    }
}
