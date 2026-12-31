import Foundation

/// The messages of `docs/protocol.md`.
public enum Message: Equatable, Sendable {
    case pair(secret: String, name: String)
    case paired(name: String)
    case hello(version: Int, name: String)
    case battery(level: Int, charging: Bool)
    case ring
    case stopRing
    case ringState(ringing: Bool)
    case ping
    case pong
    case unpair
    case push(id: String, count: Int, bytes: Int64?)
    case pull(id: String)
    case offer(id: String, count: Int, bytes: Int64?)
    case go
    case file(name: String, size: Int64?)
    case received
    case cancel(id: String, reason: String?)
    case clip(Clip)
    case copied
    case code(String)
    /// The address of a web page to open, as it came. `WebLink` says whether it is one.
    case open(url: String)
    case opened
    case announce(id: UUID?)
    case announcing(problem: String?)
    /// Without a value there is nothing to control.
    case music(Music?)
    case press(MusicKey)
    case error(code: String)
    /// A type this version does not know. It must be ignored.
    case unknown(type: String)
}

extension Message: Codable {
    private struct Wire: Codable {
        var type: String
        var secret: String?
        var name: String?
        var version: Int?
        var level: Int?
        var charging: Bool?
        var ringing: Bool?
        var code: String?
        var id: String?
        var count: Int?
        var bytes: Int64?
        var size: Int64?
        var reason: String?
        var text: String?
        var sensitive: Bool?
        var problem: String?
        var title: String?
        var artist: String?
        var playing: Bool?
        var next: Bool?
        var previous: Bool?
        var url: String?
    }

    public init(from decoder: Decoder) throws {
        let wire = try Wire(from: decoder)

        func required<T>(_ value: T?, _ field: String) throws -> T {
            guard let value else {
                throw DecodingError.dataCorrupted(.init(
                    codingPath: decoder.codingPath,
                    debugDescription: "\(wire.type) needs \(field)"
                ))
            }
            return value
        }

        switch wire.type {
        case "pair":
            self = .pair(secret: try required(wire.secret, "secret"), name: try required(wire.name, "name"))
        case "paired":
            self = .paired(name: try required(wire.name, "name"))
        case "hello":
            self = .hello(version: try required(wire.version, "version"), name: try required(wire.name, "name"))
        case "battery":
            self = .battery(level: try required(wire.level, "level"), charging: try required(wire.charging, "charging"))
        case "ring": self = .ring
        case "stop_ring": self = .stopRing
        case "ring_state": self = .ringState(ringing: try required(wire.ringing, "ringing"))
        case "ping": self = .ping
        case "pong": self = .pong
        case "unpair": self = .unpair
        case "push":
            self = .push(id: try required(wire.id, "id"), count: try required(wire.count, "count"), bytes: wire.bytes)
        case "pull": self = .pull(id: try required(wire.id, "id"))
        case "offer":
            self = .offer(id: try required(wire.id, "id"), count: try required(wire.count, "count"), bytes: wire.bytes)
        case "go": self = .go
        case "file": self = .file(name: try required(wire.name, "name"), size: wire.size)
        case "received": self = .received
        case "cancel": self = .cancel(id: try required(wire.id, "id"), reason: wire.reason)
        case "clip":
            self = .clip(Clip(text: try required(wire.text, "text"), sensitive: wire.sensitive ?? false))
        case "copied": self = .copied
        case "code": self = .code(try required(wire.text, "text"))
        case "open": self = .open(url: try required(wire.url, "url"))
        case "opened": self = .opened
        case "announce": self = .announce(id: try wire.id.map { try required(UUID(uuidString: $0), "a valid id") })
        case "announcing": self = .announcing(problem: wire.problem)
        case "music":
            self = .music(wire.playing.map {
                Music(title: wire.title, artist: wire.artist, playing: $0,
                      canSkipNext: wire.next ?? false, canSkipPrevious: wire.previous ?? false)
            })
        case "error": self = .error(code: try required(wire.code, "code"))
        default:
            self = if let key = MusicKey(rawValue: wire.type) { .press(key) } else { .unknown(type: wire.type) }
        }
    }

    public func encode(to encoder: Encoder) throws {
        var wire = Wire(type: "")
        switch self {
        case .pair(let secret, let name):
            wire.type = "pair"
            wire.secret = secret
            wire.name = name
        case .paired(let name):
            wire.type = "paired"
            wire.name = name
        case .hello(let version, let name):
            wire.type = "hello"
            wire.version = version
            wire.name = name
        case .battery(let level, let charging):
            wire.type = "battery"
            wire.level = level
            wire.charging = charging
        case .ring: wire.type = "ring"
        case .stopRing: wire.type = "stop_ring"
        case .ringState(let ringing):
            wire.type = "ring_state"
            wire.ringing = ringing
        case .ping: wire.type = "ping"
        case .pong: wire.type = "pong"
        case .unpair: wire.type = "unpair"
        case .push(let id, let count, let bytes):
            wire.type = "push"
            wire.id = id
            wire.count = count
            wire.bytes = bytes
        case .pull(let id):
            wire.type = "pull"
            wire.id = id
        case .offer(let id, let count, let bytes):
            wire.type = "offer"
            wire.id = id
            wire.count = count
            wire.bytes = bytes
        case .go: wire.type = "go"
        case .file(let name, let size):
            wire.type = "file"
            wire.name = name
            wire.size = size
        case .received: wire.type = "received"
        case .cancel(let id, let reason):
            wire.type = "cancel"
            wire.id = id
            wire.reason = reason
        case .clip(let clip):
            wire.type = "clip"
            wire.text = clip.text
            wire.sensitive = clip.sensitive ? true : nil
        case .copied: wire.type = "copied"
        case .code(let text):
            wire.type = "code"
            wire.text = text
        case .open(let url):
            wire.type = "open"
            wire.url = url
        case .opened: wire.type = "opened"
        case .announce(let id):
            wire.type = "announce"
            wire.id = id?.uuidString
        case .announcing(let problem):
            wire.type = "announcing"
            wire.problem = problem
        case .music(let music):
            wire.type = "music"
            wire.title = music?.title
            wire.artist = music?.artist
            wire.playing = music?.playing
            wire.next = music?.canSkipNext == true ? true : nil
            wire.previous = music?.canSkipPrevious == true ? true : nil
        case .press(let key): wire.type = key.rawValue
        case .error(let code):
            wire.type = "error"
            wire.code = code
        case .unknown(let type): wire.type = type
        }
        try wire.encode(to: encoder)
    }
}
