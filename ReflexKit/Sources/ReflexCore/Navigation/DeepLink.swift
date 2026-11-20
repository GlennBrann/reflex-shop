import Foundation

/// URLs the app understands. Parsing is pure and lives in Core, so it is unit-tested
/// on macOS and the CLI can trigger it (`do openURL {"url":"reflexshop://cart"}`).
///
///   reflexshop://product/<id>   → Shop tab, open that product
///   reflexshop://cart           → Cart tab
///
/// Try it on the simulator:  xcrun simctl openurl booted reflexshop://product/mug
public enum DeepLink: Equatable, Sendable {
    case product(id: String)
    case cart

    public static let scheme = "reflexshop"

    public init?(url: URL) {
        guard url.scheme?.lowercased() == Self.scheme else { return nil }
        let parts = [url.host()].compactMap { $0 } + url.pathComponents.filter { $0 != "/" }
        switch (parts.first, parts.dropFirst().first, parts.count) {
        case ("cart"?, nil, 1):
            self = .cart
        case ("product"?, let id?, 2) where !id.isEmpty:
            self = .product(id: id)
        default:
            return nil
        }
    }
}
