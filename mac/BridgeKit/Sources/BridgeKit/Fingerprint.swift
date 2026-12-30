import CryptoKit
import Foundation

/// The SHA-256 of a certificate, which is how a device is recognized.
public struct Fingerprint: Hashable, Sendable, Codable {
    public let bytes: Data

    public init(certificateDER: Data) {
        bytes = Data(SHA256.hash(data: certificateDER))
    }

    /// The first 16 hex characters. It is the name the Mac advertises.
    public var shortID: String {
        bytes.prefix(8).map { String(format: "%02x", $0) }.joined()
    }
}

extension Data {
    /// Base64url without padding.
    public var base64URL: String {
        base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    public init?(base64URL text: String) {
        var base64 = text
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        base64 += String(repeating: "=", count: (4 - base64.count % 4) % 4)
        self.init(base64Encoded: base64)
    }

    /// Compares without revealing, by how long it takes, where the first difference is.
    func matches(_ other: Data) -> Bool {
        guard count == other.count else { return false }
        return zip(self, other).reduce(UInt8(0)) { $0 | ($1.0 ^ $1.1) } == 0
    }
}
