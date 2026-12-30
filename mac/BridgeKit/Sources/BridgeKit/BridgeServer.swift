import Foundation
import Network

/// Waits for the phone, decides whether to trust it and keeps the session alive.
public actor BridgeServer {
    public static let protocolVersion = 1
    public static let serviceType = "_mgbridge._tcp"
    public static let preferredPort: UInt16 = 47_823

    public struct Timing: Sendable {
        public var handshake = Duration.seconds(10)
        public var pingEvery = Duration.seconds(90)
        public var pongWithin = Duration.seconds(20)
        /// The same, when someone is looking at the menu.
        public var quickPongWithin = Duration.seconds(5)
        public var ringAnswer = Duration.seconds(5)
        public var offerLifetime = Duration.seconds(120)

        public init() {}
    }

    /// The latest state. It is meant for a single reader.
    public nonisolated let snapshots: AsyncStream<BridgeSnapshot>

    private struct Session {
        let id = UUID()
        let link: Link
        var lastHeard = SuspendingClock.now
    }

    private let name: String
    private let store: BridgeStore
    private let timing: Timing
    private let publish: AsyncStream<BridgeSnapshot>.Continuation
    private let queue = DispatchQueue(label: "bridge.network")

    private var snapshot = BridgeSnapshot() {
        didSet { if snapshot != oldValue { publish.yield(snapshot) } }
    }
    private var identity: DeviceIdentity?
    private var phone: PairedPhone?
    private var session: Session?
    private var listener: NWListener?
    private var listening: Task<Void, Never>?
    private var port: NWEndpoint.Port
    /// The port in use, once the listener is ready. Until then the system reports 0.
    private var openPort: UInt16?
    /// Connections that have not proved who they are yet.
    private var strangers = 0
    private let strangerLimit = 8

    public init(name: String, store: BridgeStore, port: UInt16 = preferredPort, timing: Timing = Timing()) {
        self.name = name
        self.store = store
        self.timing = timing
        self.port = NWEndpoint.Port(rawValue: port) ?? .any
        (snapshots, publish) = AsyncStream.makeStream(bufferingPolicy: .bufferingNewest(1))
    }

    public func start() {
        guard listening == nil else { return }
        do {
            let saved = try store.load()
            identity = saved.identity
            phone = saved.phone
        } catch {
            snapshot.problem = .cannotReadStore(error.localizedDescription)
            return
        }
        show(phone == nil ? .notPaired : .offline)
        listening = Task { await listen() }
    }

    public func stop() {
        listening?.cancel()
        listening = nil
        listener?.cancel()
        listener = nil
        session?.link.close()
    }

    // MARK: Actions

    /// Creates a new code and discards the previous one. There is none while a phone is paired or
    /// the Mac is not listening yet.
    @discardableResult
    public func offerPairing() -> PairingOffer? {
        guard phone == nil, let identity, let openPort else { return nil }
        let lifetime = timing.offerLifetime
        let offer = PairingOffer(
            name: name,
            fingerprint: identity.fingerprint,
            port: openPort,
            addresses: LocalAddresses.current(),
            expiresAt: .now + TimeInterval(lifetime.components.seconds)
        )
        snapshot.offer = offer
        Task {
            try? await Task.sleep(for: lifetime)
            if snapshot.offer == offer { snapshot.offer = nil }
        }
        return offer
    }

    public func cancelPairing() {
        snapshot.offer = nil
    }

    public func ring() async {
        guard let session else { return }
        snapshot.ring = .requested
        do {
            try await session.link.send(.ring)
            try await Task.sleep(for: timing.ringAnswer)
        } catch {
            session.link.close()
        }
        if snapshot.ring == .requested, self.session?.id == session.id {
            snapshot.ring = .noAnswer
        }
    }

    public func stopRinging() async {
        try? await session?.link.send(.stopRing)
    }

    /// Forgets the phone. If it is not connected now, it will find out the next time it tries.
    public func unpair() async {
        let link = session?.link
        forgetPhone()
        try? await link?.send(.unpair)
        link?.close()
    }

    /// Checks at once that the phone is still there. A phone that loses the Wi-Fi cannot say goodbye,
    /// so without this the Mac takes almost two minutes to notice.
    public func checkConnection(quickly: Bool) async {
        guard let session else { return }
        await probe(session, within: quickly ? timing.quickPongWithin : timing.pongWithin)
    }

    // MARK: Listening

    private func listen() async {
        while !Task.isCancelled {
            do {
                try await listenUntilFailure()
            } catch NWError.posix(.EADDRINUSE) where port != .any {
                port = .any
                continue
            } catch is CancellationError {
                return
            } catch {
                snapshot.problem = .cannotListen(error.localizedDescription)
            }
            try? await Task.sleep(for: .seconds(2))
        }
    }

    private func listenUntilFailure() async throws {
        guard let identity else { return }
        // Any certificate gets through the handshake. `authenticate` decides who stays.
        let parameters = try SecureParameters.make(identity: identity, queue: queue) { _ in true }
        parameters.allowLocalEndpointReuse = true
        let listener = try NWListener(using: parameters, on: port)
        listener.service = NWListener.Service(name: identity.fingerprint.shortID, type: Self.serviceType)
        listener.newConnectionHandler = { [weak self] connection in
            Task { await self?.accept(connection) }
        }
        let (states, publishState) = AsyncStream.makeStream(of: NWListener.State.self)
        listener.stateUpdateHandler = { publishState.yield($0) }
        listener.start(queue: queue)
        self.listener = listener
        defer {
            listener.cancel()
            if self.listener === listener {
                self.listener = nil
                openPort = nil
            }
        }

        for await state in states {
            switch state {
            case .ready:
                openPort = listener.port?.rawValue
                snapshot.problem = nil
            case .waiting(.dns(let code)) where code == DNSServiceErrorType(kDNSServiceErr_PolicyDenied):
                snapshot.problem = .localNetworkDenied
            case .failed(let error):
                throw error
            case .cancelled:
                throw CancellationError()
            default:
                break
            }
        }
        throw CancellationError()
    }

    private func accept(_ connection: NWConnection) {
        guard strangers < strangerLimit else { return connection.cancel() }
        strangers += 1
        Task { await serve(Link(connection)) }
    }

    // MARK: Session

    private func serve(_ link: Link) async {
        defer { link.close() }
        let timeout = Task {
            try await Task.sleep(for: timing.handshake)
            link.close()
        }
        let trusted = (try? await authenticate(link)) ?? false
        timeout.cancel()
        strangers -= 1
        if trusted { await converse(link) }
    }

    /// Finds out who is calling. Only a phone that shows the secret of the current code, or one that
    /// was already paired, gets through.
    private func authenticate(_ link: Link) async throws -> Bool {
        try await link.open(on: queue)
        guard let fingerprint = link.peerFingerprint else { return false }
        var message = try await link.receive(limit: Link.unverifiedLimit)

        if case .pair(let secret, let phoneName) = message {
            guard let offer = snapshot.offer, offer.accepts(secret) else {
                try await link.send(.error(code: "bad_secret"))
                return false
            }
            snapshot.offer = nil
            guard remember(PairedPhone(name: Self.tidy(phoneName), fingerprint: fingerprint)) else { return false }
            try await link.send(.paired(name: name))
            message = try await link.receive(limit: Link.unverifiedLimit)
        }

        guard case .hello(let version, let phoneName) = message else { return false }
        guard version == Self.protocolVersion else {
            try await link.send(.error(code: "bad_version"))
            return false
        }
        guard var phone, phone.fingerprint == fingerprint else {
            try await link.send(.error(code: "not_paired"))
            return false
        }
        phone.name = Self.tidy(phoneName)
        return phone == self.phone || remember(phone)
    }

    private func converse(_ link: Link) async {
        let session = Session(link: link)
        self.session?.link.close()
        self.session = session
        show(.connected)

        let heartbeat = Task {
            while !Task.isCancelled {
                try await Task.sleep(for: timing.pingEvery)
                await probe(session, within: timing.pongWithin)
            }
        }
        defer { heartbeat.cancel() }

        do {
            try await link.send(.hello(version: Self.protocolVersion, name: name))
            while self.session?.id == session.id {
                let message = try await link.receive()
                guard self.session?.id == session.id else { return }
                self.session?.lastHeard = .now
                handle(message)
            }
        } catch {
            // The phone left or said something unreadable. Either way this session is over.
        }
        guard self.session?.id == session.id else { return }
        self.session = nil
        show(.offline)
    }

    private func handle(_ message: Message) {
        switch message {
        case .battery(let level, let charging):
            snapshot.battery = .init(level: min(max(level, 0), 100), charging: charging)
        case .ringState(let ringing):
            snapshot.ring = ringing ? .ringing : .idle
        case .unpair:
            let link = session?.link
            forgetPhone()
            link?.close()
        default:
            break
        }
    }

    private func probe(_ session: Session, within limit: Duration) async {
        let asked = SuspendingClock.now
        do {
            try await session.link.send(.ping)
            // The suspending clock does not count the time the Mac is asleep.
            try await Task.sleep(for: limit, clock: .suspending)
        } catch {
            return
        }
        guard let current = self.session, current.id == session.id else { return }
        if current.lastHeard < asked { session.link.close() }
    }

    // MARK: Paired phone

    private func remember(_ phone: PairedPhone) -> Bool {
        guard let identity else { return false }
        do {
            try store.save(identity: identity, phone: phone)
        } catch {
            snapshot.problem = .cannotSave(error.localizedDescription)
            return false
        }
        self.phone = phone
        snapshot.phoneName = phone.name
        return true
    }

    private func forgetPhone() {
        guard let identity else { return }
        do {
            try store.save(identity: identity, phone: nil)
        } catch {
            snapshot.problem = .cannotSave(error.localizedDescription)
        }
        phone = nil
        session = nil
        show(.notPaired)
    }

    /// Changes the connection and drops what the previous one said, in a single step.
    private func show(_ connection: BridgeSnapshot.Connection) {
        var next = snapshot
        next.connection = connection
        next.phoneName = phone?.name
        next.battery = nil
        next.ring = .idle
        snapshot = next
    }

    /// Names come from the other device, so they are cut and cleaned before showing them.
    static func tidy(_ name: String) -> String {
        let clean = String(name.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) })
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return clean.isEmpty ? "Android" : String(clean.prefix(64))
    }
}
