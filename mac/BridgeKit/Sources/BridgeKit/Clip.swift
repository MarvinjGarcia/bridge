/// A text on its way from the clipboard of one device to the other.
public struct Clip: Equatable, Sendable {
    /// In bytes. Android cannot put much more in its clipboard.
    public static let limit = 262_144

    public let text: String
    /// A password or something like it, which should not be shown nor kept.
    public let sensitive: Bool

    public init(text: String, sensitive: Bool = false) {
        self.text = text
        self.sensitive = sensitive
    }

    var fits: Bool { !text.isEmpty && text.utf8.count <= Self.limit }
}
