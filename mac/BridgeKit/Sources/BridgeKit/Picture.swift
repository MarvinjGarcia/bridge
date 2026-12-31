import Foundation

/// An image on its way from the clipboard of one device to the other. It travels like a file, in a
/// connection of its own, because it does not fit in a message.
public enum Picture {
    /// In bytes. A picture of the whole of the largest screen takes less than half of this.
    public static let limit = 33_554_432

    /// Whether it is a PNG or a JPEG, by how it starts. Nothing else gets to the part that draws it.
    public static func isOne(_ data: Data) -> Bool {
        data.count <= limit
            && (data.starts(with: [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]) || data.starts(with: [0xFF, 0xD8, 0xFF]))
    }

    static func name(of data: Data) -> String {
        data.starts(with: [0xFF, 0xD8, 0xFF]) ? "image.jpg" : "image.png"
    }
}
