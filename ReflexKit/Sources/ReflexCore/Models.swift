import Foundation

public struct Product: Identifiable, Equatable, Codable, Sendable {
    public let id: String
    public let title: String
    public let summary: String
    public let priceCents: Int

    public init(id: String, title: String, summary: String, priceCents: Int) {
        self.id = id
        self.title = title
        self.summary = summary
        self.priceCents = priceCents
    }
}

public enum Money {
    /// Deterministic (locale-independent) so CLI/test output is stable everywhere.
    public static func format(_ cents: Int) -> String {
        String(format: "$%d.%02d", cents / 100, cents % 100)
    }
}
