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
    /// `folder` is where it goes when it came inside one; see `Outgoing`.
    case file(name: String, size: Int64?, folder: String? = nil)
    case received
    case cancel(id: String, reason: String?)
    case clip(Clip)
    case copied
    /// An image for the clipboard of the phone, which comes for it with `pull`.
    case clipOffer(id: String, bytes: Int64)
    /// An image for the clipboard of the Mac. It opens a connection, like `push`.
    case clipPush(id: String, bytes: Int64)
    case code(String)
    /// The address of a web page to open, as it came. `WebLink` says whether it is one.
    case open(url: String)
    /// The page is open, or it waits in a notification because nobody is in front of this Mac.
    case opened(later: Bool)
    /// This Mac is going to sleep. It knocks when it wakes up.
    case sleeping
    case announce(id: UUID?)
    case announcing(problem: String?)
    /// Where the phone listens for a knock, and what the knock has to say.
    case knock(port: Int, token: String)
    /// Without a value there is nothing to control.
    case music(Music?)
    /// The cover that a `music` names.
    case art(id: String, jpeg: Data)
    case press(MusicKey)
    /// A notification of an app the user chose on the phone. The same name again replaces it.
    case notification(PhoneNotification)
    /// It is no longer on the phone.
    case notificationGone(id: String)
    /// The names of the ones that are still on the phone. Any other the Mac shows is old.
    case notifications(ids: [String])
    /// The icon that a `notification` names.
    case icon(id: String, png: Data)
    /// What the user answers from the Mac to a notification of the phone.
    case reply(id: String, text: String, chat: String? = nil)
    /// The phone gave the answer to the app.
    case replied(id: String)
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
        var folder: String?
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
        var art: String?
        var jpeg: String?
        var port: Int?
        var token: String?
        var app: String?
        var reply: Bool?
        var icon: String?
        var png: String?
        var ids: [String]?
        var later: Bool?
        var chat: String?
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
        case "file": self = .file(name: try required(wire.name, "name"), size: wire.size, folder: wire.folder)
        case "received": self = .received
        case "cancel": self = .cancel(id: try required(wire.id, "id"), reason: wire.reason)
        case "clip":
            self = .clip(Clip(text: try required(wire.text, "text"), sensitive: wire.sensitive ?? false))
        case "copied": self = .copied
        case "clip_offer":
            self = .clipOffer(id: try required(wire.id, "id"), bytes: try required(wire.bytes, "bytes"))
        case "clip_push":
            self = .clipPush(id: try required(wire.id, "id"), bytes: try required(wire.bytes, "bytes"))
        case "code": self = .code(try required(wire.text, "text"))
        case "open": self = .open(url: try required(wire.url, "url"))
        case "opened": self = .opened(later: wire.later ?? false)
        case "sleeping": self = .sleeping
        case "announce": self = .announce(id: try wire.id.map { try required(UUID(uuidString: $0), "a valid id") })
        case "announcing": self = .announcing(problem: wire.problem)
        case "knock": self = .knock(port: try required(wire.port, "port"), token: try required(wire.token, "token"))
        case "music":
            self = .music(wire.playing.map {
                Music(title: wire.title, artist: wire.artist, playing: $0,
                      canSkipNext: wire.next ?? false, canSkipPrevious: wire.previous ?? false, art: wire.art)
            })
        case "art":
            // A picture that cannot be read is no reason to end the session.
            if let id = wire.id, let jpeg = wire.jpeg.flatMap({ Data(base64Encoded: $0) }) {
                self = .art(id: id, jpeg: jpeg)
            } else {
                self = .unknown(type: wire.type)
            }
        case "notification":
            self = .notification(PhoneNotification(
                id: try required(wire.id, "id"), app: wire.app ?? "", title: wire.title, text: wire.text,
                canReply: wire.reply ?? false, iconName: wire.icon, chat: wire.chat
            ))
        case "notification_gone": self = .notificationGone(id: try required(wire.id, "id"))
        case "notifications": self = .notifications(ids: try required(wire.ids, "ids"))
        case "icon":
            // A picture that cannot be read is no reason to end the session.
            if let id = wire.id, let png = wire.png.flatMap({ Data(base64Encoded: $0) }) {
                self = .icon(id: id, png: png)
            } else {
                self = .unknown(type: wire.type)
            }
        case "reply":
            self = .reply(id: try required(wire.id, "id"), text: try required(wire.text, "text"), chat: wire.chat)
        case "replied": self = .replied(id: try required(wire.id, "id"))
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
        case .file(let name, let size, let folder):
            wire.type = "file"
            wire.name = name
            wire.size = size
            wire.folder = folder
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
        case .clipOffer(let id, let bytes):
            wire.type = "clip_offer"
            wire.id = id
            wire.bytes = bytes
        case .clipPush(let id, let bytes):
            wire.type = "clip_push"
            wire.id = id
            wire.bytes = bytes
        case .code(let text):
            wire.type = "code"
            wire.text = text
        case .open(let url):
            wire.type = "open"
            wire.url = url
        case .opened(let later):
            wire.type = "opened"
            wire.later = later ? true : nil
        case .sleeping: wire.type = "sleeping"
        case .announce(let id):
            wire.type = "announce"
            wire.id = id?.uuidString
        case .announcing(let problem):
            wire.type = "announcing"
            wire.problem = problem
        case .knock(let port, let token):
            wire.type = "knock"
            wire.port = port
            wire.token = token
        case .music(let music):
            wire.type = "music"
            wire.title = music?.title
            wire.artist = music?.artist
            wire.playing = music?.playing
            wire.next = music?.canSkipNext == true ? true : nil
            wire.previous = music?.canSkipPrevious == true ? true : nil
            wire.art = music?.art
        case .art(let id, let jpeg):
            wire.type = "art"
            wire.id = id
            wire.jpeg = jpeg.base64EncodedString()
        case .press(let key): wire.type = key.rawValue
        case .notification(let notification):
            wire.type = "notification"
            wire.id = notification.id
            wire.app = notification.app
            wire.title = notification.title
            wire.text = notification.text
            wire.reply = notification.canReply ? true : nil
            wire.icon = notification.iconName
            wire.chat = notification.chat
        case .notificationGone(let id):
            wire.type = "notification_gone"
            wire.id = id
        case .notifications(let ids):
            wire.type = "notifications"
            wire.ids = ids
        case .icon(let id, let png):
            wire.type = "icon"
            wire.id = id
            wire.png = png.base64EncodedString()
        case .reply(let id, let text, let chat):
            wire.type = "reply"
            wire.id = id
            wire.text = text
            wire.chat = chat
        case .replied(let id):
            wire.type = "replied"
            wire.id = id
        case .error(let code):
            wire.type = "error"
            wire.code = code
        case .unknown(let type): wire.type = type
        }
        try wire.encode(to: encoder)
    }
}
