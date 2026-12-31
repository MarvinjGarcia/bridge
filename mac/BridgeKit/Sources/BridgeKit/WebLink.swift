import Foundation

/// The address of a web page on its way to be opened on the other device.
public struct WebLink: Equatable, Sendable {
    /// In bytes. An address that works in a browser is much shorter.
    public static let limit = 4_096

    public let url: URL

    /// Nothing, unless the text is a whole `http` or `https` address and nothing else. This is the
    /// only thing either device opens because the other one says so, and it must never be a file, a
    /// program or an address that hides where it goes behind a name and a password.
    public init?(_ text: String) {
        let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, text.utf8.count <= Self.limit,
              !text.unicodeScalars.contains(where: Self.misleads),
              let parts = URLComponents(string: text),
              let scheme = parts.scheme?.lowercased(), scheme == "http" || scheme == "https",
              let host = parts.host, !host.isEmpty,
              parts.user == nil, parts.password == nil,
              let url = parts.url
        else { return nil }
        self.url = url
    }

    /// The address is shown before it opens. What cannot be seen, turns the letters around or looks
    /// like a space would make it read as another one.
    private static func misleads(_ character: Unicode.Scalar) -> Bool {
        switch character.properties.generalCategory {
        case .control, .format, .lineSeparator, .paragraphSeparator, .spaceSeparator: true
        default: character.properties.isWhitespace
        }
    }

    /// As it travels.
    public var text: String { url.absoluteString }
}
