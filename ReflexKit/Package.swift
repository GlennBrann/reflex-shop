// swift-tools-version: 6.0
import PackageDescription

// The Reflex layering, as SwiftPM targets:
//
//   ReflexCore           ViewModels, navigation, business logic. NO UI imports.
//   ReflexIntrospection  The JSON contract (nodes, `ls`, `do`). The app's screens never call it.
//   ReflexFixtures       Fake services used by the CLI and tests instead of real platform services.
//   reflex               The CLI. Depends on Core exactly the way the iOS app does.
//
// The iOS app (../App) depends on ReflexCore (+ ReflexIntrospection for the DEBUG-only socket).
let package = Package(
    name: "ReflexKit",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "ReflexCore", targets: ["ReflexCore"]),
        .library(name: "ReflexIntrospection", targets: ["ReflexIntrospection"]),
        .library(name: "ReflexFixtures", targets: ["ReflexFixtures"]),
        .executable(name: "reflex", targets: ["reflex"]),
    ],
    targets: [
        .target(name: "ReflexCore"),
        .target(name: "ReflexIntrospection", dependencies: ["ReflexCore"]),
        .target(name: "ReflexFixtures", dependencies: ["ReflexCore"]),
        .executableTarget(
            name: "reflex",
            dependencies: ["ReflexCore", "ReflexIntrospection", "ReflexFixtures"]
        ),
        .testTarget(
            name: "ReflexCoreTests",
            dependencies: ["ReflexCore", "ReflexIntrospection", "ReflexFixtures"]
        ),
    ]
)
