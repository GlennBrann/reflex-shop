import Foundation
import OSLog
import ReflexCore

/// Speaks the line protocol shared by the headless CLI and the in-app debug socket.
///
///   ls                          → focused screen: name, state, available actions
///   do <action> [json]          → run an action, wait for effects to settle, return fresh `ls`
///   tree                        → every node from the root down to the focused one
///   {"cmd":"do","action":"…","input":{…}}   (same commands as JSON, for programs)
///
/// Every response is exactly one line of JSON.
@MainActor
public final class Introspector {
    private let root: any Introspectable

    public init(root: any Introspectable) {
        self.root = root
    }

    public func handle(_ line: String, pretty: Bool = false) async -> String {
        let trimmed = line.trimmingCharacters(in: .whitespacesAndNewlines)
        let parts = trimmed.split(separator: " ", maxSplits: 2)
        let verb = parts.prefix(2).joined(separator: " ")
        // The command name is safe to log publicly. Its JSON input might hold user data.
        if parts.count == 3 {
            Log.introspection.info("CLI ← \(verb, privacy: .public) \(String(parts[2]), privacy: .private)")
        } else {
            Log.introspection.info("CLI ← \(verb, privacy: .public)")
        }

        let response: [String: Any]
        switch parse(trimmed) {
        case .ls: response = ls()
        case .tree: response = tree()
        case .help: response = help()
        case .do(let action, let input): response = await run(action, input: input)
        case .invalid(let message): response = ["ok": false, "error": message]
        }
        return Self.serialize(response, pretty: pretty)
    }

    // MARK: Commands

    private func ls() -> [String: Any] {
        let chain = root.introspect().chain
        let focused = chain.last!
        return [
            "ok": true,
            "screen": focused.name,
            "path": chain.map(\.name),
            "state": focused.state,
            "actions": available(in: chain).map { $0.action.json.merging(["from": $0.owner]) { a, _ in a } },
        ]
    }

    private func tree() -> [String: Any] {
        let chain = root.introspect().chain
        return [
            "ok": true,
            "nodes": chain.map { node in
                [
                    "name": node.name,
                    "state": node.state,
                    "actions": node.actions.map(\.json),
                    "lends": node.lends.map(\.json),
                ] as [String: Any]
            },
        ]
    }

    private func run(_ name: String, input: Data?) async -> [String: Any] {
        let chain = root.introspect().chain
        let options = available(in: chain)
        guard let match = options.first(where: { $0.action.name == name }) else {
            Log.introspection.notice("CLI refused '\(name, privacy: .public)': not available on \(chain.last!.name, privacy: .public)")
            return [
                "ok": false,
                "error": "Action '\(name)' is not available on \(chain.last!.name)",
                "available": options.map(\.action.name),
            ]
        }
        do {
            try match.action.invoke(input)
        } catch IntrospectionError.invalidInput(let action, let schema) {
            Log.introspection.notice("CLI rejected input for '\(action, privacy: .public)'")
            return ["ok": false, "error": "Invalid input for '\(action)'", "expected": schema]
        } catch {
            Log.introspection.error("CLI action '\(name, privacy: .public)' threw: \(String(describing: error), privacy: .public)")
            return ["ok": false, "error": "\(error)"]
        }
        let settled = await EffectTracker.shared.waitUntilIdle()
        var result = ls()
        if !settled {
            Log.introspection.error("Effects still running 5s after '\(name, privacy: .public)'")
            result["warning"] = "effects still running after timeout"
        }
        Log.introspection.info("CLI → now on \(result["screen"] as? String ?? "?", privacy: .public)")
        return result
    }

    private func help() -> [String: Any] {
        ["ok": true, "commands": ["ls", "do <action> [json]", "tree", "help"]]
    }

    /// The focused node's own actions, plus actions lent by its ancestors (nearest first).
    private func available(in chain: [IntrospectionNode]) -> [(action: IntrospectionAction, owner: String)] {
        let focused = chain.last!
        var result = focused.actions.map { (action: $0, owner: focused.name) }
        for ancestor in chain.dropLast().reversed() {
            for lent in ancestor.lends where !result.contains(where: { $0.action.name == lent.name }) {
                result.append((lent, ancestor.name))
            }
        }
        return result
    }

    // MARK: Parsing

    private enum Command {
        case ls, tree, help
        case `do`(String, Data?)
        case invalid(String)
    }

    private func parse(_ line: String) -> Command {
        if line.hasPrefix("{") { return parseJSON(line) }
        let parts = line.split(separator: " ", maxSplits: 2, omittingEmptySubsequences: true)
        switch parts.first.map(String.init) {
        case "ls": return .ls
        case "tree": return .tree
        case "help", nil: return .help
        case "do":
            guard parts.count >= 2 else { return .invalid("usage: do <action> [json]") }
            return .do(String(parts[1]), parts.count == 3 ? Data(parts[2].utf8) : nil)
        case let other?:
            return .invalid("Unknown command '\(other)'. Try: ls, do <action> [json], tree")
        }
    }

    private func parseJSON(_ line: String) -> Command {
        guard let object = try? JSONSerialization.jsonObject(with: Data(line.utf8)) as? [String: Any],
              let cmd = object["cmd"] as? String
        else { return .invalid("Malformed JSON command") }
        switch cmd {
        case "ls": return .ls
        case "tree": return .tree
        case "do":
            guard let action = object["action"] as? String else { return .invalid("'do' needs an 'action'") }
            // `input` can be ANY JSON value (null, a string, an array…), not just an object.
            // `.fragmentsAllowed` serialises all of them; without it, a non-object makes
            // JSONSerialization raise an Objective-C exception that `try?` can't catch, and the
            // CLI (or the app, via its debug socket) crashes. Decoding then decides: a plain
            // action ignores the input, an input action rejects anything but the right object.
            let input = object["input"].flatMap { try? JSONSerialization.data(withJSONObject: $0, options: [.fragmentsAllowed]) }
            return .do(action, input)
        default: return .help
        }
    }

    private static func serialize(_ object: [String: Any], pretty: Bool) -> String {
        var options: JSONSerialization.WritingOptions = [.sortedKeys, .withoutEscapingSlashes]
        if pretty { options.insert(.prettyPrinted) }
        guard let data = try? JSONSerialization.data(withJSONObject: object, options: options) else {
            return #"{"ok":false,"error":"could not encode response"}"#
        }
        return String(decoding: data, as: UTF8.self)
    }
}
