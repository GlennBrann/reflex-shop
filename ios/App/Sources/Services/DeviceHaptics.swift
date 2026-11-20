import ReflexCore
import UIKit

/// A device capability Core can't touch directly (it can't import UIKit).
///
/// SwiftUI also offers `.sensoryFeedback(_:trigger:)`, which works well for feedback
/// tied purely to a View. Here the *business logic* decides when a purchase succeeded,
/// so Core asks for it through the `Haptics` protocol and tests can assert it happened.
@MainActor
final class DeviceHaptics: Haptics {
    private let generator = UINotificationFeedbackGenerator()

    func success() {
        generator.notificationOccurred(.success)
    }
}
