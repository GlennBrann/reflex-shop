import Foundation
import OSLog
import ReflexCore

/// Saves the cart as JSON in Application Support, so it survives relaunches.
///
/// It's an `actor`, so saves run off the main thread and never overlap each other.
/// Writes are `.atomic`: the file is written aside and swapped in, so a crash
/// mid-write can't leave a half-written cart.
///
/// Why not SwiftData? It would work, but its `@Model` types would pull a persistence
/// framework into Core. A protocol keeps Core plain, and swapping storage later means
/// writing one new type that conforms to `CartPersistence`.
actor FileCartPersistence: CartPersistence {
    private let url: URL

    init(filename: String = "cart.json") {
        url = URL.applicationSupportDirectory.appending(path: filename)
    }

    nonisolated func load() -> [CartStore.Line] {
        do {
            let data = try Data(contentsOf: url)
            return try JSONDecoder().decode([CartStore.Line].self, from: data)
        } catch CocoaError.fileReadNoSuchFile {
            return []   // first launch: nothing saved yet
        } catch {
            // A corrupt or outdated file shouldn't stop the app. Start with an empty cart.
            Log.persistence.error("Couldn't read saved cart: \(error.localizedDescription, privacy: .public)")
            return []
        }
    }

    /// Deletes the saved cart. Used by the Debug-only `--reset-state` launch argument.
    nonisolated func deleteSavedCart() {
        do {
            try FileManager.default.removeItem(at: url)
            Log.persistence.notice("Deleted saved cart (--reset-state)")
        } catch CocoaError.fileNoSuchFile {
            // Nothing saved yet. Already clean.
        } catch {
            Log.persistence.error("Couldn't delete saved cart: \(error.localizedDescription, privacy: .public)")
        }
    }

    func save(_ lines: [CartStore.Line]) async {
        do {
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try JSONEncoder().encode(lines).write(to: url, options: .atomic)
            Log.persistence.debug("Saved cart (\(lines.count, privacy: .public) lines)")
        } catch {
            Log.persistence.error("Couldn't save cart: \(error.localizedDescription, privacy: .public)")
        }
    }
}
