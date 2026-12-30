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
        case "error": self = .error(code: try required(wire.code, "code"))
        default: self = .unknown(type: wire.type)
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
        case .error(let code):
            wire.type = "error"
            wire.code = code
        case .unknown(let type): wire.type = type
        }
        try wire.encode(to: encoder)
    }
}
