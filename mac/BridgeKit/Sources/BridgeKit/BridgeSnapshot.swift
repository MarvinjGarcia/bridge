import Foundation

/// Everything the interface needs to know, in one value.
public struct BridgeSnapshot: Equatable, Sendable {
    public enum Connection: Equatable, Sendable {
        case starting
        case notPaired
        case offline
        case connected
    }

    public enum Ring: Equatable, Sendable {
        case idle
        case requested
        case ringing
        case noAnswer
    }

    public enum Problem: Equatable, Sendable {
        /// The user has not let the app use the local network.
        case localNetworkDenied
        case cannotListen(String)
        case cannotReadStore(String)
        case cannotSave(String)
    }

    public struct Battery: Equatable, Sendable {
        public let level: Int
        public let charging: Bool

        public init(level: Int, charging: Bool) {
            self.level = level
            self.charging = charging
        }
    }

    public var connection = Connection.starting
    public var phoneName: String?
    public var battery: Battery?
    public var ring = Ring.idle
    /// What is playing on the phone, if it tells.
    public var music: Music?
    public var offer: PairingOffer?
    public var problem: Problem?
    /// The ones in progress and the last one that finished.
    public var transfers: [Transfer] = []

    public init() {}
}
