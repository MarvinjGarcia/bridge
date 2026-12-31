import Foundation

/// What the phone can ask this Mac to do outside of the server.
public struct Desk: Sendable {
    /// Puts a text in the clipboard.
    var copy: @Sendable (Clip) async -> Void
    /// Puts an image in the clipboard, as a PNG or a JPEG. Returns whether it could.
    var copyImage: @Sendable (Data) async -> Bool
    /// Shows a one-time code that arrived at the phone.
    var showCode: @Sendable (String) async -> Void
    /// Makes this Mac visible over Bluetooth with that identifier, or hides it if there is none.
    /// Returns the problem, if there is one.
    var announce: @Sendable (UUID?) async -> String?
    /// Opens a web page in the browser. Returns whether it could.
    var open: @Sendable (URL) async -> Bool

    public init(
        copy: @escaping @Sendable (Clip) async -> Void,
        copyImage: @escaping @Sendable (Data) async -> Bool,
        showCode: @escaping @Sendable (String) async -> Void,
        announce: @escaping @Sendable (UUID?) async -> String?,
        open: @escaping @Sendable (URL) async -> Bool
    ) {
        self.copy = copy
        self.copyImage = copyImage
        self.showCode = showCode
        self.announce = announce
        self.open = open
    }

    /// The code goes to a notification, so anything that does not look like one stays out.
    static func isCode(_ text: String) -> Bool {
        (4...12).contains(text.utf8.count) && text.utf8.allSatisfy { byte in
            switch byte {
            case UInt8(ascii: "0")...UInt8(ascii: "9"), UInt8(ascii: "A")...UInt8(ascii: "Z"): true
            default: false
            }
        }
    }
}
