import Foundation

// MARK: - ViewModel introspection (Pillar 3)
//
// Each ViewModel (and navigator) can describe itself as a node:
//
//   name     a stable identifier ("ProductDetail") tests use to check where they are
//   state    the State, encoded as JSON — every user-visible field
//   actions  one entry per Action case; each just calls `send(_:)`
//   lends    actions a container offers to whatever is focused below it (goBack, selectTab)
//   child    the next node down. Following `child` from the root finds the focused screen.
//
// Three rules:
//   1. Anything visible goes in `state`.
//   2. Anything the user can do goes in `actions`, with no conditionals.
//   3. Actions only ever go through `send(_:)`.

/// Typed JSON input for an action. In Shopify's version an `@IntrospectionInput` macro
/// generates the schema; here it's written by hand to show what the macro saves you.
public protocol IntrospectionInput: Decodable {
    static var schema: [String: String] { get }
}

@MainActor
public struct IntrospectionAction {
    public let name: String
    public let title: String
    public let inputSchema: [String: String]?
    let invoke: @MainActor (Data?) throws -> Void

    /// An action with no input.
    public static func plain(_ name: String, _ title: String, _ body: @escaping @MainActor () -> Void) -> Self {
        Self(name: name, title: title, inputSchema: nil) { _ in body() }
    }

    /// An action whose JSON payload is decoded into `I` before reaching the ViewModel.
    /// Malformed payloads are rejected here; the ViewModel never sees them.
    public static func input<I: IntrospectionInput>(
        _ name: String, _ title: String, _ type: I.Type, _ body: @escaping @MainActor (I) -> Void
    ) -> Self {
        Self(name: name, title: title, inputSchema: I.schema) { data in
            do {
                body(try JSONDecoder().decode(I.self, from: data ?? Data("{}".utf8)))
            } catch {
                throw IntrospectionError.invalidInput(action: name, schema: I.schema)
            }
        }
    }

    var json: [String: Any] {
        var out: [String: Any] = ["name": name, "title": title]
        if let inputSchema { out["input"] = inputSchema }
        return out
    }
}

@MainActor
public final class IntrospectionNode {
    public let name: String
    public let state: Any
    public let actions: [IntrospectionAction]
    public let lends: [IntrospectionAction]
    public let child: IntrospectionNode?

    public init<S: Encodable>(
        name: String,
        state: S,
        actions: [IntrospectionAction] = [],
        lends: [IntrospectionAction] = [],
        child: IntrospectionNode? = nil
    ) {
        self.name = name
        self.state = Self.encode(state)
        self.actions = actions
        self.lends = lends
        self.child = child
    }

    /// Root → … → focused node.
    var chain: [IntrospectionNode] {
        var nodes = [self]
        while let next = nodes.last?.child { nodes.append(next) }
        return nodes
    }

    private static func encode<S: Encodable>(_ value: S) -> Any {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        guard let data = try? encoder.encode(value),
              let object = try? JSONSerialization.jsonObject(with: data, options: [.fragmentsAllowed])
        else { return ["_error": "state is not encodable"] }
        return object
    }
}

@MainActor
public protocol Introspectable: AnyObject {
    func introspect() -> IntrospectionNode
}

enum IntrospectionError: Error {
    case invalidInput(action: String, schema: [String: String])
}
