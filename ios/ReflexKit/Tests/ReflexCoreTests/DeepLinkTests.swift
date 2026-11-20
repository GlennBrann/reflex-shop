import Foundation
import Testing
import ReflexCore

// Parsing is a pure function, so a table of examples covers it.
struct DeepLinkTests {
    @Test(arguments: [
        ("reflexshop://product/tee", DeepLink.product(id: "tee")),
        ("reflexshop://cart", DeepLink.cart),
        ("REFLEXSHOP://cart", DeepLink.cart),
    ])
    func parsesKnownLinks(url: String, expected: DeepLink) {
        #expect(DeepLink(url: URL(string: url)!) == expected)
    }

    @Test(arguments: [
        "https://example.com/product/tee",   // wrong scheme
        "reflexshop://product",              // missing id
        "reflexshop://product/tee/extra",    // too many parts
        "reflexshop://cart/extra",
        "reflexshop://settings",             // unknown route
    ])
    func rejectsEverythingElse(url: String) {
        #expect(DeepLink(url: URL(string: url)!) == nil)
    }
}
