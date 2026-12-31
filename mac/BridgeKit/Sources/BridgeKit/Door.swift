import Foundation
import Network

/// Where to knock so that the phone connects at once instead of waiting for its turn to try. The
/// phone gives it in each session; see `docs/protocol.md`.
struct Door: Codable, Equatable, Sendable {
    /// The address the last session came from.
    let host: String
    let port: UInt16
    /// What to say. The phone listens to nothing else.
    let token: Data

    init?(host: String?, port: Int, token: String) {
        guard let host, !host.isEmpty, let port = UInt16(exactly: port), port > 0,
              let token = Data(base64URL: token), (8...64).contains(token.count) else { return nil }
        self.host = host
        self.port = port
        self.token = token
    }

    /// Sends the token in a datagram. Nobody answers, so there is nothing to wait for.
    func knock(on queue: DispatchQueue) {
        guard let port = NWEndpoint.Port(rawValue: port) else { return }
        let connection = NWConnection(host: NWEndpoint.Host(host), port: port, using: .udp)
        connection.start(queue: queue)
        connection.send(content: token, completion: .contentProcessed { _ in connection.cancel() })
        // Without a network it would wait forever.
        queue.asyncAfter(deadline: .now() + 3) { connection.cancel() }
    }
}
