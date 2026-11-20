import Foundation
import ReflexCore
import ReflexFixtures
import ReflexIntrospection

// MARK: - The CLI (Pillar 4)
//
// Two transports, one protocol:
//
//   reflex [--catalog standard|empty|failing|flaky] [--pretty]
//       HEADLESS. Builds the real AppRoot in this process with fixture services and reads
//       commands from stdin. No simulator, no views, no UIKit.
//
//   reflex --connect [port]
//       REAL BUILD. Forwards the same commands to the DEBUG socket inside the running iOS app.
//
// Commands:  ls | do <action> [json] | tree | help
// Deliberately boring output: one JSON line per command, no colours, no spinners.
// It's built for agents and test scripts first, humans second.

let arguments = CommandLine.arguments.dropFirst()

func value(after flag: String) -> String? {
    guard let index = arguments.firstIndex(of: flag), arguments.index(after: index) < arguments.endIndex else { return nil }
    return arguments[arguments.index(after: index)]
}

if arguments.contains("--help") || arguments.contains("-h") {
    print("""
    usage:
      reflex [--catalog standard|empty|failing|flaky] [--pretty]   headless core with fixtures
      reflex --connect [port]                                      drive the running iOS app (default 9876)

    then type commands on stdin:
      ls                      what's on screen, its state, and what you can do
      do <action> [json]      e.g.  do selectProduct {"id":"tee"}
      tree                    every node from the root to the focused screen
    """)
    exit(0)
}

if arguments.contains("--connect") {
    let port = value(after: "--connect").flatMap(UInt16.init) ?? DebugServer.defaultPort
    exit(SocketClient.run(port: port))
}

let scenario = value(after: "--catalog").flatMap(FixtureCatalog.Scenario.init(rawValue:)) ?? .standard
let pretty = arguments.contains("--pretty")

let app = AppRoot(dependencies: .fixtures(scenario))
let introspector = Introspector(root: app)
await EffectTracker.shared.waitUntilIdle() // let the initial product fetch finish

while let line = readLine() {
    if line.trimmingCharacters(in: .whitespaces).isEmpty { continue }
    if line == "exit" || line == "quit" { break }
    print(await introspector.handle(line, pretty: pretty))
    fflush(stdout)
}
