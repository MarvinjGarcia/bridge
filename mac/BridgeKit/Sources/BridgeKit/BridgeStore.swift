import CryptoKit
import Foundation

public struct PairedPhone: Codable, Equatable, Sendable {
    public var name: String
    public let fingerprint: Fingerprint
}

/// Keeps the identity of this Mac and the paired phone in a file only the user can read.
///
/// It is not the keychain because, without a stable signature, macOS would ask for the login
/// password after every update. See `docs/decisions.md`.
public struct BridgeStore: Sendable {
    struct Contents: Codable {
        var privateKey: Data
        var certificate: Data
        var phone: PairedPhone?
        var door: Door?
    }

    let folder: URL
    private let file: URL

    public init(folder: URL) {
        self.folder = folder
        file = folder.appending(path: "bridge.json")
    }

    /// Reads the file, or creates it with a new identity. It throws if the file is damaged, because
    /// replacing it would silently undo the pairing.
    func load() throws -> (identity: DeviceIdentity, phone: PairedPhone?, door: Door?) {
        guard FileManager.default.fileExists(atPath: file.path) else {
            let identity = try DeviceIdentity.generate()
            try save(identity: identity, phone: nil)
            return (identity, nil, nil)
        }
        let contents = try JSONDecoder().decode(Contents.self, from: Data(contentsOf: file))
        let identity = DeviceIdentity(
            privateKey: try P256.Signing.PrivateKey(rawRepresentation: contents.privateKey),
            certificateDER: contents.certificate
        )
        return (identity, contents.phone, contents.phone == nil ? nil : contents.door)
    }

    /// The door belongs to the phone: without one there is none.
    func save(identity: DeviceIdentity, phone: PairedPhone?, door: Door? = nil) throws {
        let files = FileManager.default
        try files.createDirectory(
            at: file.deletingLastPathComponent(),
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700]
        )
        let contents = Contents(
            privateKey: identity.privateKey.rawRepresentation,
            certificate: identity.certificateDER,
            phone: phone,
            door: phone == nil ? nil : door
        )
        // The new file is born private, and replaces the old one in a single step.
        let draft = file.appendingPathExtension("new")
        try? files.removeItem(at: draft)
        guard files.createFile(
            atPath: draft.path,
            contents: try JSONEncoder().encode(contents),
            attributes: [.posixPermissions: 0o600]
        ) else {
            throw CocoaError(.fileWriteUnknown)
        }
        guard rename(draft.path, file.path) == 0 else {
            throw CocoaError(.fileWriteUnknown)
        }
    }
}
