import Foundation
import OSLog

/// Every logger in the app, in one place.
///
/// Filter in Xcode's console (or Console.app, or `make logs`) by subsystem
/// `dev.reflexarch.shop`, then narrow by category.
///
/// Levels used here:
///   .debug   chatty detail (messages, state). Shown in Xcode, not kept on device.
///   .info    the story of a session (actions, navigation, network calls).
///   .notice  noteworthy events (server started, order placed). Kept on device.
///   .error   something failed and the user may notice.
///
/// Privacy: interpolated values are REDACTED (`<private>`) in logs captured without a
/// debugger attached. Mark things you'd be happy to see in a bug report as `.public`
/// (case names, product IDs, counts) and leave anything user-entered private.
///
/// Why not `print`? The CLI's stdout is a protocol (one JSON line per command).
/// Logs that went to stdout would corrupt it. Unified logging keeps them separate.
public enum Log {
    public static let subsystem = "dev.reflexarch.shop"

    public static let viewModel = Logger(subsystem: subsystem, category: "ViewModel")
    public static let navigation = Logger(subsystem: subsystem, category: "Navigation")
    public static let cart = Logger(subsystem: subsystem, category: "Cart")
    public static let persistence = Logger(subsystem: subsystem, category: "Persistence")
    public static let network = Logger(subsystem: subsystem, category: "Network")
    public static let introspection = Logger(subsystem: subsystem, category: "Introspection")

    /// Effects show up as timed intervals in Instruments' "Points of Interest" track.
    public static let signposter = OSSignposter(subsystem: subsystem, category: .pointsOfInterest)
}

/// `.selectProduct(id: "tee")` → `"selectProduct"`.
/// Lets us log WHICH case happened publicly while keeping its payload private.
func caseName(_ value: Any) -> String {
    let mirror = Mirror(reflecting: value)
    if mirror.displayStyle == .enum, let label = mirror.children.first?.label {
        return label
    }
    return String(describing: value)
}
