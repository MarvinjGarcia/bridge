import Foundation
import Network
import os
import Security

enum LinkError: Error, Equatable {
    case closed
    case messageTooLong
}

/// An encrypted connection that carries whole messages, and pieces of files.
struct Link: Sendable {
    static let unverifiedLimit = 4_096
    /// Enough for the longest text, even if JSON needs more than one byte for some characters.
    static let limit = 1_048_576
    /// The size of the pieces to send, and the largest one to accept.
    static let chunk = 131_072
    static let chunkLimit = 1_048_576

    private let connection: NWConnection

    init(_ connection: NWConnection) {
        self.connection = connection
    }

    /// Finishes the TLS handshake. After that, a connection that fails is cancelled at once, because
    /// until then Network does not answer whoever is sending or receiving.
    func open(on queue: DispatchQueue) async throws {
        // Network can deliver two states in a row, such as ready and failed, and only the first one
        // is the answer.
        let answered = OSAllocatedUnfairLock(initialState: false)
        try await withCheckedThrowingContinuation { (done: CheckedContinuation<Void, Error>) in
            let answer: @Sendable (Result<Void, Error>) -> Void = { result in
                let isFirst = answered.withLock { answered in
                    defer { answered = true }
                    return !answered
                }
                if isFirst { done.resume(with: result) }
            }
            connection.stateUpdateHandler = { [weak connection] state in
                switch state {
                case .ready:
                    answer(.success(()))
                case .failed(let error), .waiting(let error):
                    connection?.cancel()
                    answer(.failure(error))
                case .cancelled:
                    answer(.failure(LinkError.closed))
                default:
                    break
                }
            }
            connection.start(queue: queue)
        }
    }

    /// Who is on the other side. Only meaningful once the connection is open.
    var peerFingerprint: Fingerprint? {
        guard let tls = connection.metadata(definition: NWProtocolTLS.definition) as? NWProtocolTLS.Metadata else {
            return nil
        }
        var leaf: Data?
        sec_protocol_metadata_access_peer_certificate_chain(tls.securityProtocolMetadata) { certificate in
            guard leaf == nil else { return }
            leaf = SecCertificateCopyData(sec_certificate_copy_ref(certificate).takeRetainedValue()) as Data
        }
        return leaf.map(Fingerprint.init(certificateDER:))
    }

    /// The address the other side called from, to knock on its door later.
    var peerHost: String? {
        guard case .hostPort(let host, _) = connection.currentPath?.remoteEndpoint ?? connection.endpoint else {
            return nil
        }
        switch host {
        case .ipv4(let address): return Self.plain(address)
        case .ipv6(let address): return address.asIPv4.map(Self.plain) ?? "\(address)"
        default: return nil
        }
    }

    /// Without the name of the network card, which may not be the same the next time.
    private static func plain(_ address: IPv4Address) -> String {
        String("\(address)".prefix { $0 != "%" })
    }

    func send(_ message: Message) async throws {
        let body = try JSONEncoder().encode(message)
        // The other side would hang up.
        guard body.count <= Self.limit else { throw LinkError.messageTooLong }
        try await write(body)
    }

    /// A piece of a file. An empty one is the end of the file.
    func send(chunk: Data) async throws {
        try await write(chunk)
    }

    private func write(_ body: Data) async throws {
        var frame = Data(capacity: 4 + body.count)
        withUnsafeBytes(of: UInt32(body.count).bigEndian) { frame.append(contentsOf: $0) }
        frame.append(body)
        try await withCheckedThrowingContinuation { (done: CheckedContinuation<Void, Error>) in
            connection.send(content: frame, completion: .contentProcessed { error in
                if let error { done.resume(throwing: error) } else { done.resume() }
            })
        }
    }

    func receive(limit: Int = Link.limit) async throws -> Message {
        let length = try await readLength()
        guard length > 0, length <= limit else { throw LinkError.messageTooLong }
        return try JSONDecoder().decode(Message.self, from: await read(length))
    }

    /// The next piece of a file, or nil at its end.
    func receiveChunk() async throws -> Data? {
        let length = try await readLength()
        guard length <= Link.chunkLimit else { throw LinkError.messageTooLong }
        return length == 0 ? nil : try await read(length)
    }

    func close() {
        connection.cancel()
    }

    private func readLength() async throws -> Int {
        try await read(4).reduce(0) { $0 << 8 | Int($1) }
    }

    private func read(_ count: Int) async throws -> Data {
        try await withCheckedThrowingContinuation { done in
            connection.receive(minimumIncompleteLength: count, maximumLength: count) { data, _, _, error in
                if let data, data.count == count {
                    done.resume(returning: data)
                } else {
                    done.resume(throwing: error ?? LinkError.closed)
                }
            }
        }
    }
}

enum SecureParameters {
    /// TLS 1.3 with a certificate on both sides. `verify` decides about the certificate of the other
    /// side; TLS itself proves that the other side owns the key.
    static func make(
        identity: DeviceIdentity,
        queue: DispatchQueue,
        verify: @escaping @Sendable (Fingerprint) -> Bool
    ) throws -> NWParameters {
        let tls = NWProtocolTLS.Options()
        let options = tls.securityProtocolOptions
        guard let local = sec_identity_create(try identity.secIdentity()) else {
            throw IdentityError.unusableCertificate
        }
        sec_protocol_options_set_local_identity(options, local)
        sec_protocol_options_set_min_tls_protocol_version(options, .TLSv13)
        sec_protocol_options_set_peer_authentication_required(options, true)
        // A resumed session would skip the certificate, which is the only proof of identity.
        sec_protocol_options_set_tls_resumption_enabled(options, false)
        sec_protocol_options_set_tls_tickets_enabled(options, false)
        sec_protocol_options_set_verify_block(options, { _, trust, done in
            let chain = SecTrustCopyCertificateChain(sec_trust_copy_ref(trust).takeRetainedValue()) as? [SecCertificate]
            guard let leaf = chain?.first else { return done(false) }
            done(verify(Fingerprint(certificateDER: SecCertificateCopyData(leaf) as Data)))
        }, queue)

        let tcp = NWProtocolTCP.Options()
        tcp.noDelay = true
        tcp.connectionTimeout = 10
        return NWParameters(tls: tls, tcp: tcp)
    }
}
