import Foundation

/// One or more files on their way to or from the phone.
public struct Transfer: Identifiable, Equatable, Sendable {
    public enum Direction: Equatable, Sendable {
        case incoming
        case outgoing
    }

    public enum State: Equatable, Sendable {
        /// The phone has not come for the files yet.
        case waiting
        case moving
        case done
        case cancelled
        case failed(Failure)
    }

    public enum Failure: Error, Equatable, Sendable {
        case noAnswer
        case interrupted
        case noSpace
        case cannotRead
        case cannotSave
        /// More files than a transfer takes. It never got to leave.
        case tooMany
    }

    public let id: String
    public let direction: Direction
    public let count: Int
    /// Nil when the phone does not know it.
    public let bytes: Int64?
    /// The file on its way now.
    public var name: String
    public var moved: Int64 = 0
    public var state: State
    /// Where the files that arrived are.
    public var saved: [URL] = []

    public init(id: String, direction: Direction, count: Int, bytes: Int64?, name: String = "", state: State = .moving) {
        self.id = id
        self.direction = direction
        self.count = count
        self.bytes = bytes
        self.name = name
        self.state = state
    }

    public var isActive: Bool { state == .waiting || state == .moving }

    /// From 0 to 1, or nil if there is no way to know.
    public var progress: Double? {
        guard let bytes, bytes > 0 else { return nil }
        return min(Double(moved) / Double(bytes), 1)
    }
}

extension Transfer.Failure {
    /// How the other side finds out. See `docs/protocol.md`.
    var code: String {
        switch self {
        case .noAnswer, .interrupted, .tooMany: "interrupted"
        case .noSpace: "no_space"
        case .cannotRead: "cannot_read"
        case .cannotSave: "cannot_save"
        }
    }

    init(code: String) {
        self = switch code {
        case "no_space": .noSpace
        case "cannot_read": .cannotRead
        case "cannot_save": .cannotSave
        default: .interrupted
        }
    }
}
