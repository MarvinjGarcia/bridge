import Foundation

/// What is playing on the phone.
public struct Music: Equatable, Sendable {
    /// In characters. What is longer does not fit in the menu anyway.
    static let textLimit = 200

    public var title: String?
    public var artist: String?
    public var playing: Bool
    /// Whether the app that plays it can go to the next one and to the previous one.
    public var canSkipNext: Bool
    public var canSkipPrevious: Bool
    /// The name of its cover, which travels apart and only once. See `Cover`.
    public var art: String?
    /// The cover as a JPEG, once the one with that name has arrived.
    public var cover: Data?

    public init(
        title: String? = nil, artist: String? = nil, playing: Bool,
        canSkipNext: Bool = false, canSkipPrevious: Bool = false, art: String? = nil, cover: Data? = nil
    ) {
        self.title = title
        self.artist = artist
        self.playing = playing
        self.canSkipNext = canSkipNext
        self.canSkipPrevious = canSkipPrevious
        self.art = art
        self.cover = cover
    }

    /// The texts come from the other device, so they are cut and cleaned before showing them.
    /// A player that is stopped and does not say what it has is of no use to anyone.
    var tidied: Music? {
        var music = self
        music.title = Self.tidy(title)
        music.artist = Self.tidy(artist)
        music.art = art.flatMap { Cover.isName($0) ? $0 : nil }
        // The picture is put by the server, from the cover that came with that name.
        music.cover = nil
        return music.title == nil && !playing ? nil : music
    }

    private static func tidy(_ text: String?) -> String? {
        guard let text else { return nil }
        let clean = String(text.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) })
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return clean.isEmpty ? nil : String(clean.prefix(textLimit))
    }
}

/// The cover of what is playing: a small JPEG and the name the phone gave it, which changes when the
/// picture does.
struct Cover: Equatable, Sendable {
    /// In bytes. A cover of the size the menu shows takes a tenth of this.
    static let limit = 262_144

    let id: String
    let jpeg: Data

    /// Nothing that is not a JPEG gets to the part that draws it.
    init?(id: String, jpeg: Data) {
        guard Self.isName(id), jpeg.count <= Self.limit, jpeg.starts(with: [0xFF, 0xD8, 0xFF]) else { return nil }
        self.id = id
        self.jpeg = jpeg
    }

    static func isName(_ id: String) -> Bool { (1...64).contains(id.utf8.count) }
}

/// The keys of the player of the phone that the Mac can press.
public enum MusicKey: String, CaseIterable, Sendable {
    case play, pause, next, previous
}
