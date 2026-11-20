import Foundation
import Observation
import OSLog

// MARK: - The strict ViewModel contract (Pillar 2)
//
//   Action   – the PUBLIC surface. The View and the CLI both call `send(_ action:)`.
//   Message  – the INTERNAL surface. Wraps Actions (`.view(action)`) plus results coming back
//              from services (`.loaded(...)`). Only the ViewModel dispatches Messages.
//   State    – everything the screen shows. Views read it and nothing else.
//   update   – the reducer. The ONE place state changes. It never does I/O; it returns Effects.
//   Effect   – a description of side-effecting work ("fetch products"). `perform` runs it using
//              services that were injected through the constructor, then dispatches a Message
//              with the result.
//
//   tap / CLI ──send(Action)──▶ update(state, .view(action)) ──▶ [Effect] ──perform──▶ services
//        ▲                              │                                               │
//        └──────── View re-renders ◀── state ◀── update(state, .loaded(result)) ◀──────┘
//
// Because every screen funnels through this one class, logging and performance tracing
// live HERE, once. Every screen gets them for free (see `Log.swift`).

/// Every Message enum has a `view(Action)` case. An enum case satisfies this requirement.
public protocol ActionWrapping {
    associatedtype Action
    static func view(_ action: Action) -> Self
}

@MainActor
@Observable
public class ViewModel<State, Action, Message, Effect>
where State: Equatable & Encodable,
      Message: ActionWrapping, Message.Action == Action,
      Effect: Sendable
{
    /// Read-only to the outside world. Only `dispatch` -> `update` can change it.
    public private(set) var state: State

    init(state: State) {
        self.state = state
    }

    /// "ProductListViewModel", etc. Used in logs and signposts.
    private var logName: String { String(describing: Self.self) }

    /// The only way in from the outside: Views, the CLI and tests all come through here.
    public final func send(_ action: Action) {
        let name = caseName(action)
        let payload = String(describing: action)
        if payload == name {
            Log.viewModel.info("\(self.logName, privacy: .public) ← .\(name, privacy: .public)")
        } else {
            // Which action is public; its arguments might be user data, so they're private.
            Log.viewModel.info("\(self.logName, privacy: .public) ← .\(name, privacy: .public) \(payload, privacy: .private)")
        }
        dispatch(.view(action))
    }

    /// Internal: subclasses use this to feed service results back in as Messages.
    final func dispatch(_ message: Message) {
        let name = caseName(message)
        if name != "view" {
            Log.viewModel.debug("\(self.logName, privacy: .public) ⇠ .\(name, privacy: .public)")
        }

        var next = state
        let effects = update(&next, message)
        if next != state {
            state = next
            let snapshot = next
            // Logged as the same JSON the CLI sees (hidden fields excluded). Logger only
            // evaluates this when debug logging is enabled, so it costs nothing otherwise.
            Log.viewModel.debug("\(self.logName, privacy: .public) state = \(Self.json(snapshot), privacy: .private)")
        }
        effects.forEach(run)
    }

    /// Override in each screen. Pure: mutate `state`, return the work you want done.
    func update(_ state: inout State, _ message: Message) -> [Effect] {
        fatalError("\(Self.self) must override update(_:_:)")
    }

    /// Override in each screen. Talk to services here, then `dispatch` the result.
    func perform(_ effect: Effect) async {}

    private static func json(_ state: State) -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
        guard let data = try? encoder.encode(state) else { return String(describing: state) }
        return String(decoding: data, as: UTF8.self)
    }

    private func run(_ effect: Effect) {
        let label = "\(logName).\(caseName(effect))"
        let interval = Log.signposter.beginInterval("Effect", id: Log.signposter.makeSignpostID(), "\(label, privacy: .public)")
        EffectTracker.shared.begin()
        Task { [weak self] in
            await self?.perform(effect)
            Log.signposter.endInterval("Effect", interval)
            EffectTracker.shared.end()
        }
    }
}

// Identity-based Hashable so SwiftUI's NavigationStack(path:) can hold ViewModels directly.
extension ViewModel: Hashable {
    nonisolated public static func == (lhs: ViewModel, rhs: ViewModel) -> Bool { lhs === rhs }
    nonisolated public func hash(into hasher: inout Hasher) { hasher.combine(ObjectIdentifier(self)) }
}
