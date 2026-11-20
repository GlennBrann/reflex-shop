import Foundation
import ReflexCore

// One extension per ViewModel / navigator. This module is the ONLY place that knows
// about introspection — delete it and the app still builds and behaves the same.

// MARK: Screens

extension ProductListViewModel: Introspectable {
    public func introspect() -> IntrospectionNode {
        IntrospectionNode(name: "ProductList", state: state, actions: [
            .input("selectProduct", "Open a product", ProductIDInput.self) { [unowned self] in
                send(.selectProduct(id: $0.id))
            },
            .plain("retry", "Retry loading") { [unowned self] in send(.retry) },
        ])
    }
}

extension ProductDetailViewModel: Introspectable {
    public func introspect() -> IntrospectionNode {
        IntrospectionNode(name: "ProductDetail", state: state, actions: [
            .plain("increment", "Increase quantity") { [unowned self] in send(.increment) },
            .plain("decrement", "Decrease quantity") { [unowned self] in send(.decrement) },
            .plain("addToCart", "Add to cart") { [unowned self] in send(.addToCart) },
        ])
    }
}

extension CartViewModel: Introspectable {
    public func introspect() -> IntrospectionNode {
        IntrospectionNode(name: "Cart", state: state, actions: [
            .input("remove", "Remove a line", CartLineInput.self) { [unowned self] in
                send(.remove(productID: $0.productID))
            },
            .plain("checkout", "Place order") { [unowned self] in send(.checkout) },
        ])
    }
}

// MARK: Navigators — they lend actions to the focused child

extension ProductsStack: Introspectable {
    public func introspect() -> IntrospectionNode {
        let focused = path.last?.introspect() ?? root.introspect()
        let lends: [IntrospectionAction] = path.isEmpty ? [] : [
            .plain("goBack", "Go back") { [unowned self] in goBack() },
        ]
        return IntrospectionNode(
            name: "ProductsStack",
            state: ["depth": path.count + 1],
            lends: lends,
            child: focused
        )
    }
}

extension AppRoot: Introspectable {
    public func introspect() -> IntrospectionNode {
        let child: IntrospectionNode = switch selectedTab {
        case .products: products.introspect()
        case .cart: cart.introspect()
        }
        return IntrospectionNode(
            name: "Tabs",
            state: ["selectedTab": selectedTab.rawValue, "cartBadge": "\(cart.state.itemCount)"],
            lends: [
                .input("selectTab", "Switch tab", TabInput.self) { [unowned self] in select($0.tab) },
                // What the OS does when the user taps a link. Lets tests cover deep links headless.
                .input("openURL", "Open a deep link", DeepLinkInput.self) { [unowned self] in open($0.link) },
            ],
            child: child
        )
    }
}

// MARK: Inputs

struct ProductIDInput: IntrospectionInput {
    let id: String
    static let schema = ["id": "string"]
}

struct CartLineInput: IntrospectionInput {
    let productID: String
    static let schema = ["productID": "string"]
}

struct TabInput: IntrospectionInput {
    let tab: AppTab
    static let schema = ["tab": AppTab.allCases.map(\.rawValue).joined(separator: " | ")]
}

/// Validates during decoding: a URL the app can't handle is rejected as bad input,
/// before anything in the app runs.
struct DeepLinkInput: IntrospectionInput {
    let link: DeepLink
    static let schema = ["url": "reflexshop://product/<id> | reflexshop://cart"]

    enum CodingKeys: CodingKey { case url }

    init(from decoder: any Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let url = try container.decode(URL.self, forKey: .url)
        guard let link = DeepLink(url: url) else {
            throw DecodingError.dataCorruptedError(forKey: .url, in: container, debugDescription: "Not a Reflex Shop link")
        }
        self.link = link
    }
}
