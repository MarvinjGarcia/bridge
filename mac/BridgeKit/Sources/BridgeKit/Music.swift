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

    public init(
        title: String? = nil, artist: String? = nil, playing: Bool,
        canSkipNext: Bool = false, canSkipPrevious: Bool = false
    ) {
        self.title = title
        self.artist = artist
        self.playing = playing
        self.canSkipNext = canSkipNext
        self.canSkipPrevious = canSkipPrevious
    }

    /// The texts come from the other device, so they are cut and cleaned before showing them.
    /// A player that is stopped and does not say what it has is of no use to anyone.
    var tidied: Music? {
        var music = self
        music.title = Self.tidy(title)
        music.artist = Self.tidy(artist)
        return music.title == nil && !playing ? nil : music
    }

    private static func tidy(_ text: String?) -> String? {
        guard let text else { return nil }
        let clean = String(text.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) })
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return clean.isEmpty ? nil : String(clean.prefix(textLimit))
    }
}

/// The keys of the player of the phone that the Mac can press.
public enum MusicKey: String, CaseIterable, Sendable {
    case play, pause, next, previous
}
