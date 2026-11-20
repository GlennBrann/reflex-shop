import OSLog
import ReflexCore
import SwiftUI
#if DEBUG
import ReflexIntrospection
#endif

/// The "Mobile" layer: SwiftUI views + real platform services. It depends on Core;
/// Core never depends on it.
///
/// This is the composition root: the ONE place real implementations are chosen and
/// wired together. Everything below it receives its dependencies through constructors.
@main
struct ReflexShopApp: App {
    @State private var root: AppRoot
    #if DEBUG
    @State private var debugServer: DebugServer
    #endif

    init() {
        let root = AppRoot(dependencies: Dependencies(
            catalog: DemoCatalogService(),
            haptics: DeviceHaptics(),
            cartPersistence: FileCartPersistence()
        ))
        _root = State(initialValue: root)

        #if DEBUG
        // Lets `reflex --connect` drive THIS running app through the same ViewModels the
        // screens are bound to. Compiled out of release builds.
        let server = DebugServer(introspector: Introspector(root: root))
        do {
            try server.start()
        } catch {
            Log.introspection.error("Debug server didn't start: \(error.localizedDescription, privacy: .public)")
        }
        _debugServer = State(initialValue: server)
        #endif
    }

    var body: some Scene {
        WindowGroup {
            RootView(root: root)
        }
    }
}
