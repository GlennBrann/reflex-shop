import Foundation

public struct ProductDetailState: Equatable, Encodable, Sendable {
    public static let maxQuantity = 10

    public let productID: String
    public let title: String
    public let summary: String
    public let price: String
    public private(set) var quantity = 1
    /// Whether − and + are enabled. Enabled/disabled is VISIBLE, so it belongs in state.
    /// The View reads these flags and never re-implements the 1...10 rule itself.
    public private(set) var canDecrement = false
    public private(set) var canIncrement = true
    public var confirmation: String?

    init(product: Product) {
        productID = product.id
        title = product.title
        summary = product.summary
        price = Money.format(product.priceCents)
        setQuantity(1)
    }

    /// The only way to change `quantity` (its setter is private), so the flags can't drift.
    mutating func setQuantity(_ value: Int) {
        quantity = min(max(value, 1), Self.maxQuantity)
        canDecrement = quantity > 1
        canIncrement = quantity < Self.maxQuantity
    }
}

public enum ProductDetailAction: Equatable, Sendable {
    case increment
    case decrement
    case addToCart
}

public enum ProductDetailMessage: ActionWrapping {
    case view(ProductDetailAction)
    case added(quantity: Int)
}

public enum ProductDetailEffect: Sendable {
    case addToCart(quantity: Int)
}

public final class ProductDetailViewModel: ViewModel<
    ProductDetailState, ProductDetailAction, ProductDetailMessage, ProductDetailEffect
> {
    private let product: Product
    private let cart: CartStore
    private let haptics: any Haptics

    public init(product: Product, cart: CartStore, haptics: any Haptics) {
        self.product = product
        self.cart = cart
        self.haptics = haptics
        super.init(state: ProductDetailState(product: product))
    }

    override func update(_ state: inout ProductDetailState, _ message: ProductDetailMessage) -> [ProductDetailEffect] {
        switch message {
        case .view(.increment):
            state.setQuantity(state.quantity + 1)
            state.confirmation = nil
            return []

        case .view(.decrement):
            state.setQuantity(state.quantity - 1)
            state.confirmation = nil
            return []

        case .view(.addToCart):
            return [.addToCart(quantity: state.quantity)]

        case .added(let quantity):
            state.confirmation = "Added \(quantity) × \(state.title) to cart"
            state.setQuantity(1)
            return []
        }
    }

    override func perform(_ effect: ProductDetailEffect) async {
        switch effect {
        case .addToCart(let quantity):
            cart.add(product, quantity: quantity)
            haptics.success()
            dispatch(.added(quantity: quantity))
        }
    }
}
