import Foundation

/// Counts in-flight Effects so the CLI and tests can wait for the app to "settle"
/// after an action, instead of sleeping for an arbitrary amount of time.
@MainActor
public final class EffectTracker {
    public static let shared = EffectTracker()

    public private(set) var pending = 0

    func begin() { pending += 1 }
    func end() { pending -= 1 }

    /// Returns false if work was still running when the timeout expired.
    @discardableResult
    public func waitUntilIdle(timeout: Duration = .seconds(5)) async -> Bool {
        let clock = ContinuousClock()
        let deadline = clock.now + timeout
        await Task.yield()
        while pending > 0 {
            if clock.now >= deadline { return false }
            try? await Task.sleep(for: .milliseconds(2))
        }
        return true
    }
}
