import Foundation
import Testing
import ReflexCore
import ReflexFixtures
import ReflexIntrospection

// The fat middle of the "test trophy": behaviour tests that drive the app through the
// SAME JSON contract the CLI uses. No simulator, no views. Each one runs in milliseconds.
//
// (The cross-platform version of these lives in ../test-sdk — that's what Shopify runs
//  against both iOS and Android from one file.)

@MainActor
struct JourneyTests {
    /// Tiny driver: send a command, get the decoded JSON back.
    @MainActor
    struct Driver {
        let introspector: Introspector
        let haptics: RecordingHaptics

        init(_ scenario: FixtureCatalog.Scenario = .standard) async {
            let haptics = RecordingHaptics()
            let app = AppRoot(dependencies: Dependencies(catalog: FixtureCatalog(scenario), haptics: haptics))
            self.introspector = Introspector(root: app)
            self.haptics = haptics
            await EffectTracker.shared.waitUntilIdle()
        }

        func run(_ command: String) async -> [String: Any] {
            let line = await introspector.handle(command)
            return try! JSONSerialization.jsonObject(with: Data(line.utf8)) as! [String: Any]
        }
    }

    @Test func browseAddAndCheckout() async {
        let app = await Driver()

        var screen = await app.run("ls")
        #expect(screen["screen"] as? String == "ProductList")
        #expect((screen["state"] as? [String: Any])?["rows"].map { ($0 as! [Any]).count } == 4)

        screen = await app.run(#"do selectProduct {"id":"tee"}"#)
        #expect(screen["screen"] as? String == "ProductDetail")
        #expect(screen["path"] as? [String] == ["Tabs", "ProductsStack", "ProductDetail"])

        _ = await app.run("do increment")
        screen = await app.run("do addToCart")
        #expect((screen["state"] as? [String: Any])?["confirmation"] as? String == "Added 2 × Reflex Tee to cart")
        #expect(app.haptics.successCount == 1)

        screen = await app.run(#"do selectTab {"tab":"cart"}"#)
        #expect(screen["screen"] as? String == "Cart")
        #expect((screen["state"] as? [String: Any])?["total"] as? String == "$50.00")

        screen = await app.run("do checkout")
        let state = screen["state"] as? [String: Any]
        #expect(state?["orderConfirmation"] as? String == "Order placed — $50.00")
        #expect(state?["itemCount"] as? Int == 0)
    }

    @Test func goBackIsLentByTheStackOnlyWhenThereIsSomewhereToGo() async {
        let app = await Driver()

        var names = (await app.run("ls")["actions"] as! [[String: Any]]).map { $0["name"] as! String }
        #expect(!names.contains("goBack"))
        #expect(names.contains("selectTab")) // lent by Tabs

        _ = await app.run(#"do selectProduct {"id":"mug"}"#)
        names = (await app.run("ls")["actions"] as! [[String: Any]]).map { $0["name"] as! String }
        #expect(names.contains("goBack"))

        let back = await app.run("do goBack")
        #expect(back["screen"] as? String == "ProductList")
    }

    @Test func unavailableActionsAreRefusedWithAList() async {
        let app = await Driver()
        let result = await app.run("do checkout")
        #expect(result["ok"] as? Bool == false)
        #expect((result["available"] as? [String])?.contains("selectProduct") == true)
    }

    @Test func malformedInputNeverReachesTheViewModel() async {
        let app = await Driver()
        let result = await app.run(#"do selectProduct {"identifier":"tee"}"#)
        #expect(result["ok"] as? Bool == false)
        #expect(result["expected"] as? [String: String] == ["id": "string"])
    }

    @Test func deepLinksNavigateFromAnywhere() async {
        let app = await Driver()
        _ = await app.run(#"do selectTab {"tab":"cart"}"#)

        var screen = await app.run(#"do openURL {"url":"reflexshop://product/cap"}"#)
        #expect(screen["path"] as? [String] == ["Tabs", "ProductsStack", "ProductDetail"])
        #expect((screen["state"] as? [String: Any])?["productID"] as? String == "cap")

        screen = await app.run(#"do openURL {"url":"reflexshop://cart"}"#)
        #expect(screen["screen"] as? String == "Cart")

        let rejected = await app.run(#"do openURL {"url":"https://example.com"}"#)
        #expect(rejected["ok"] as? Bool == false)
    }

    /// `input` in the JSON-command form can be any JSON value. A non-object must be answered,
    /// never crash: ignored by a plain action, rejected as invalid input by an input action.
    @Test func jsonCommandsWithNonObjectInputAreAnsweredNotCrashed() async {
        let app = await Driver()

        let plain = await app.run(#"{"cmd":"do","action":"retry","input":null}"#)
        #expect(plain["ok"] as? Bool == true)
        #expect(plain["screen"] as? String == "ProductList")

        let invalid = await app.run(#"{"cmd":"do","action":"selectProduct","input":"tee"}"#)
        #expect(invalid["ok"] as? Bool == false)
        #expect(invalid["expected"] as? [String: String] == ["id": "string"])

        let valid = await app.run(#"{"cmd":"do","action":"selectProduct","input":{"id":"tee"}}"#)
        #expect(valid["screen"] as? String == "ProductDetail")
    }

    @Test func emptyCatalogTellsTheUser() async {
        let app = await Driver(.empty)
        let state = await app.run("ls")["state"] as! [String: Any]
        #expect(state["emptyMessage"] as? String == "No products yet. Check back soon.")
    }

    @Test func networkFailureThenRetry() async {
        let app = await Driver(.flaky)

        var state = await app.run("ls")["state"] as! [String: Any]
        #expect(state["errorMessage"] as? String != nil)

        state = await app.run("do retry")["state"] as! [String: Any]
        #expect(state["errorMessage"] == nil)
        #expect((state["rows"] as? [Any])?.count == 4)
    }
}
