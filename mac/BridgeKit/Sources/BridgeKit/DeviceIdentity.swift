import CryptoKit
import Foundation
import Security

/// A key and the self-signed certificate that carries it.
public struct DeviceIdentity: Sendable {
    let privateKey: P256.Signing.PrivateKey
    let certificateDER: Data

    public var fingerprint: Fingerprint { Fingerprint(certificateDER: certificateDER) }

    public static func generate() throws -> DeviceIdentity {
        let key = P256.Signing.PrivateKey()
        return DeviceIdentity(privateKey: key, certificateDER: try SelfSignedCertificate.make(for: key))
    }

    func secIdentity() throws -> SecIdentity {
        let attributes: [CFString: Any] = [
            kSecAttrKeyType: kSecAttrKeyTypeECSECPrimeRandom,
            kSecAttrKeyClass: kSecAttrKeyClassPrivate,
        ]
        var error: Unmanaged<CFError>?
        guard let key = SecKeyCreateWithData(
            privateKey.x963Representation as CFData,
            attributes as CFDictionary,
            &error
        ) else {
            throw IdentityError.unusableKey
        }
        guard let certificate = SecCertificateCreateWithData(nil, certificateDER as CFData),
              let identity = SecIdentityCreate(nil, certificate, key)
        else {
            throw IdentityError.unusableCertificate
        }
        return identity
    }
}

enum IdentityError: Error {
    case unusableKey
    case unusableCertificate
}

/// Builds the smallest valid X.509 certificate for a P-256 key.
///
/// Devices are recognized by the fingerprint of the whole certificate, so its name and dates are
/// fixed and nobody checks them.
enum SelfSignedCertificate {
    static func make(for key: P256.Signing.PrivateKey) throws -> Data {
        let ecdsaWithSHA256 = DER.sequence(DER.objectIdentifier([0x2A, 0x86, 0x48, 0xCE, 0x3D, 0x04, 0x03, 0x02]))
        let commonName = DER.sequence(DER.objectIdentifier([0x55, 0x04, 0x03]), DER.utf8String("Bridge"))
        let name = DER.sequence(DER.set(commonName))
        let validity = DER.sequence(DER.utcTime("250101000000Z"), DER.utcTime("491231235959Z"))

        var serial = Data((0..<16).map { _ in UInt8.random(in: 0...255) })
        serial[0] = (serial[0] & 0x7F) | 0x40

        let body = DER.sequence(
            DER.explicit(0, DER.integer(Data([2]))),
            DER.integer(serial),
            ecdsaWithSHA256,
            name,
            validity,
            name,
            key.publicKey.derRepresentation
        )
        let signature = try key.signature(for: body).derRepresentation
        return DER.sequence(body, ecdsaWithSHA256, DER.bitString(signature))
    }
}

private enum DER {
    static func sequence(_ parts: Data...) -> Data { element(0x30, parts.reduce(Data(), +)) }
    static func set(_ part: Data) -> Data { element(0x31, part) }
    static func explicit(_ tag: UInt8, _ part: Data) -> Data { element(0xA0 | tag, part) }
    static func integer(_ bytes: Data) -> Data { element(0x02, bytes) }
    static func objectIdentifier(_ bytes: [UInt8]) -> Data { element(0x06, Data(bytes)) }
    static func utf8String(_ text: String) -> Data { element(0x0C, Data(text.utf8)) }
    static func utcTime(_ text: String) -> Data { element(0x17, Data(text.utf8)) }
    static func bitString(_ bytes: Data) -> Data { element(0x03, Data([0]) + bytes) }

    private static func element(_ tag: UInt8, _ content: Data) -> Data {
        var length = Data()
        if content.count < 0x80 {
            length.append(UInt8(content.count))
        } else {
            var bytes: [UInt8] = []
            var rest = content.count
            while rest > 0 {
                bytes.insert(UInt8(rest & 0xFF), at: 0)
                rest >>= 8
            }
            length.append(0x80 | UInt8(bytes.count))
            length.append(contentsOf: bytes)
        }
        return Data([tag]) + length + content
    }
}
