import Foundation

/// What the QR code says. It works once and for a short time.
public struct PairingOffer: Equatable, Sendable {
    public let url: URL
    public let expiresAt: Date
    let secret: Data

    init(name: String, fingerprint: Fingerprint, port: UInt16, addresses: [String], expiresAt: Date) {
        var generator = SystemRandomNumberGenerator()
        secret = Data((0..<16).map { _ in UInt8.random(in: 0...255, using: &generator) })
        self.expiresAt = expiresAt

        var parts = URLComponents()
        parts.scheme = "bridge"
        parts.host = "pair"
        parts.queryItems = [
            URLQueryItem(name: "v", value: String(BridgeServer.protocolVersion)),
            URLQueryItem(name: "n", value: name),
            URLQueryItem(name: "fp", value: fingerprint.bytes.base64URL),
            URLQueryItem(name: "s", value: secret.base64URL),
            URLQueryItem(name: "p", value: String(port)),
            URLQueryItem(name: "a", value: addresses.joined(separator: ",")),
        ]
        // URLComponents leaves "+" as it is, and many readers take it for a space.
        parts.percentEncodedQuery = parts.percentEncodedQuery?.replacingOccurrences(of: "+", with: "%2B")
        url = parts.url!
    }

    func accepts(_ candidate: String, now: Date = .now) -> Bool {
        guard now < expiresAt, let bytes = Data(base64URL: candidate) else { return false }
        return secret.matches(bytes)
    }
}

enum LocalAddresses {
    /// The IPv4 addresses of this Mac on real networks, leaving out loopback and VPN tunnels.
    static func current() -> [String] {
        var list: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&list) == 0 else { return [] }
        defer { freeifaddrs(list) }

        var found: [String] = []
        for pointer in sequence(first: list, next: { $0?.pointee.ifa_next }) {
            guard let entry = pointer?.pointee, let address = entry.ifa_addr,
                  address.pointee.sa_family == sa_family_t(AF_INET),
                  String(cString: entry.ifa_name).hasPrefix("en"),
                  entry.ifa_flags & UInt32(IFF_UP) != 0
            else { continue }
            var host = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            guard getnameinfo(
                address, socklen_t(address.pointee.sa_len),
                &host, socklen_t(host.count), nil, 0, NI_NUMERICHOST
            ) == 0 else { continue }
            found.append(String(decoding: host.prefix { $0 != 0 }.map(UInt8.init(bitPattern:)), as: UTF8.self))
        }
        return found
    }
}
