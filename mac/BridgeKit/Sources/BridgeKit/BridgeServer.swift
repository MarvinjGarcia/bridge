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
        /// How long the phone has to come for the files. It may be asleep.
        public var offerAnswer = Duration.seconds(20)
        /// How long the phone has to say that it gave an answer to its app.
        public var replyAnswer = Duration.seconds(8)
        /// The least time between two pages that the phone opens here. Nobody shares that fast, and
        /// without it an app of the phone could fill the browser.
        public var pageEvery = Duration.seconds(3)
        /// How long a transfer can go without moving.
        public var stalled = Duration.seconds(30)
        /// How long to wait before each knock on the door of the phone. A Mac that has just woken up
        /// may take a few seconds to be on the network again.
        public var knocks: [Duration] = [.zero, .seconds(1), .seconds(2), .seconds(4), .seconds(8), .seconds(15)]

        public init() {}
    }

    /// The latest state. It is meant for a single reader.
    public nonisolated let snapshots: AsyncStream<BridgeSnapshot>

    struct Session {
        let id = UUID()
        let link: Link
        var lastHeard = SuspendingClock.now
    }

    /// The connection of a transfer.
    struct Carrier {
        let link: Link
        var lastMoved = SuspendingClock.now
    }

    private enum Caller {
        case stranger
        case session
        case push(id: String, count: Int, bytes: Int64?)
        case pull(id: String)
        case picture(id: String, bytes: Int64)
    }

    private let name: String
    private let store: BridgeStore
    let timing: Timing
    let inbox: Inbox
    private let publish: AsyncStream<BridgeSnapshot>.Continuation
    let desk: Desk
    private let queue = DispatchQueue(label: "bridge.network")

    var snapshot = BridgeSnapshot() {
        didSet { if snapshot != oldValue { publish.yield(snapshot) } }
    }
    private var identity: DeviceIdentity?
    private var phone: PairedPhone?
    /// Where to knock when the phone is not connected.
    private var door: Door?
    private var knocking: Task<Void, Never>?
    /// Between the notice that this Mac goes to sleep and the one that it woke up.
    private var asleep = false
    /// When the phone last opened a page here.
    private var lastPage: ContinuousClock.Instant?
    /// The last cover the phone sent in this session.
    private var cover: Cover?
    /// The icons of the apps that notified in this session.
    private var icons = AppIcons()
    /// The answers the phone has not said it gave to their apps.
    private var unanswered: Set<String> = []
    private var paths: NWPathMonitor?
    var session: Session?
    /// The files of the offers that the phone has not come for yet.
    var outbox: [String: [Outgoing]] = [:]
    /// The offer of the last image copied here, if the phone has not come for it.
    var pictureOffer: String?
    /// An image of the phone is on its way to the clipboard. Each one is whole in memory, so they
    /// come one at a time.
    var takingPicture = false
    var carriers: [String: Carrier] = [:]
    private var listener: NWListener?
    private var listening: Task<Void, Never>?
    private var port: NWEndpoint.Port
    /// The port in use, once the listener is ready. Until then the system reports 0.
    private var openPort: UInt16?
    /// Connections that have not proved who they are yet, the one that has waited longest first.
    private var strangers: [Stranger] = []
    private let strangerLimit = 24
    /// How many of them can come from the same address. The phone opens a few at once.
    private let strangerLimitEach = 6

    private struct Stranger {
        let id = UUID()
        let from: String
        let link: Link
    }

    public init(
        name: String,
        store: BridgeStore,
        downloads: URL,
        port: UInt16 = preferredPort,
        timing: Timing = Timing(),
        desk: Desk
    ) {
        self.name = name
        self.store = store
        inbox = Inbox(folder: downloads, drafts: store.folder.appending(path: "incoming"))
        self.timing = timing
        self.desk = desk
        self.port = NWEndpoint.Port(rawValue: port) ?? .any
        (snapshots, publish) = AsyncStream.makeStream(bufferingPolicy: .bufferingNewest(1))
    }

    public func start() {
        guard listening == nil else { return }
        do {
            let saved = try store.load()
            identity = saved.identity
            phone = saved.phone
            door = saved.door
        } catch {
            snapshot.problem = .cannotReadStore(error.localizedDescription)
            return
        }
        inbox.clean()
        show(phone == nil ? .notPaired : .offline)
        listening = Task { await listen() }
        // It tells the network of now at once, and then each time it changes.
        let paths = NWPathMonitor()
        paths.pathUpdateHandler = { [weak self] path in
            if path.status == .satisfied { Task { await self?.knock() } }
        }
        paths.start(queue: queue)
        self.paths = paths
    }

    public func stop() {
        paths?.cancel()
        paths = nil
        knocking?.cancel()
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

    /// Puts a text in the clipboard of the phone, if it is connected.
    public func share(_ clip: Clip) async {
        guard clip.fits else { return }
        try? await session?.link.send(.clip(clip))
    }

    /// Puts an image, a PNG or a JPEG, in the clipboard of the phone, if it is connected. The phone
    /// comes for it as it does for a file, and only the last one copied is worth the trip.
    public func share(image: Data) async {
        guard let session, Picture.isOne(image) else { return }
        if let old = pictureOffer { outbox[old] = nil }
        let id = UUID().uuidString.lowercased()
        pictureOffer = id
        outbox[id] = [Outgoing(picture: image)]
        do {
            try await session.link.send(.clipOffer(id: id, bytes: Int64(image.count)))
            try await Task.sleep(for: timing.offerAnswer)
        } catch {
            session.link.close()
        }
        outbox[id] = nil
        if pictureOffer == id { pictureOffer = nil }
    }

    /// Asks the phone to open a web page, if it is connected. The phone shows it as a notification.
    public func open(_ page: WebLink) async {
        try? await session?.link.send(.open(url: page.text))
    }

    /// Presses a key of the player of the phone, if it is connected.
    public func press(_ key: MusicKey) async {
        try? await session?.link.send(.press(key))
    }

    /// Answers a notification of the phone with a text. Returns whether the phone said that it gave
    /// it to the app. Without that, whoever wrote it has to know that it may not have left.
    public func reply(to id: String, with text: String, chat: String? = nil) async -> Bool {
        guard let session, PhoneNotification.isName(id), let text = PhoneNotification.reply(text) else { return false }
        unanswered.insert(id)
        defer { unanswered.remove(id) }
        do {
            try await session.link.send(.reply(id: id, text: text, chat: chat))
            let limit = ContinuousClock.now + timing.replyAnswer
            while unanswered.contains(id), ContinuousClock.now < limit {
                try await Task.sleep(for: .milliseconds(40))
            }
        } catch {
            return false
        }
        return !unanswered.contains(id)
    }

    /// Forgets the phone. If it is not connected now, it will find out the next time it tries.
    public func unpair() async {
        let link = session?.link
        forgetPhone()
        try? await link?.send(.unpair)
        link?.close()
    }

    /// Tells the phone that this Mac is there again, so that it connects now instead of when its turn
    /// to try comes, which with the screen off may be minutes away. It does nothing if the phone is
    /// connected, or if it has never said where to knock.
    public func knock() {
        knocking?.cancel()
        guard listening != nil, phone != nil, session == nil, !asleep, let door else { return }
        knocking = Task {
            for pause in timing.knocks {
                guard (try? await Task.sleep(for: pause)) != nil, session == nil, door == self.door else { return }
                door.knock(on: queue)
            }
        }
    }

    /// This Mac is about to sleep. The phone is told, so that it stops looking for a Mac that will
    /// not answer: it would spend its battery on that. From here on only `woke` knocks again.
    public func sleep() async {
        knocking?.cancel()
        asleep = true
        try? await session?.link.send(.sleeping)
    }

    /// This Mac is awake again, and the phone may have given up on it while it slept.
    public func woke() {
        asleep = false
        knock()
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

    /// One address cannot take every place. And when all are taken, whoever has waited longest
    /// leaves: a caller that says nothing loses its place to one that may be the phone.
    private func accept(_ connection: NWConnection) {
        let from = Self.origin(of: connection)
        guard strangers.count(where: { $0.from == from }) < strangerLimitEach else { return connection.cancel() }
        if strangers.count >= strangerLimit { strangers.removeFirst().link.close() }
        let stranger = Stranger(from: from, link: Link(connection))
        strangers.append(stranger)
        Task { await serve(stranger) }
    }

    /// The address without the port, which changes with each connection.
    private static func origin(of connection: NWConnection) -> String {
        guard case .hostPort(let host, _) = connection.endpoint else { return "" }
        return "\(host)"
    }

    // MARK: Session

    private func serve(_ stranger: Stranger) async {
        let link = stranger.link
        defer { link.close() }
        let timeout = Task {
            try await Task.sleep(for: timing.handshake)
            link.close()
        }
        let caller = (try? await authenticate(link)) ?? .stranger
        timeout.cancel()
        strangers.removeAll { $0.id == stranger.id }
        switch caller {
        case .stranger: break
        case .session: await converse(link)
        case .push(let id, let count, let bytes): await collect(id, count: count, bytes: bytes, over: link)
        case .pull(let id): await deliver(id, over: link)
        case .picture(let id, let bytes): await collectPicture(id, bytes: bytes, over: link)
        }
    }

    /// Finds out who is calling. Only a phone that shows the secret of the current code, or one that
    /// was already paired, gets through.
    private func authenticate(_ link: Link) async throws -> Caller {
        try await link.open(on: queue)
        guard let fingerprint = link.peerFingerprint else { return .stranger }
        var message = try await link.receive(limit: Link.unverifiedLimit)

        if case .pair(let secret, let phoneName) = message {
            guard let offer = snapshot.offer, offer.accepts(secret) else {
                try await link.send(.error(code: "bad_secret"))
                return .stranger
            }
            snapshot.offer = nil
            guard remember(PairedPhone(name: Self.tidy(phoneName), fingerprint: fingerprint)) else { return .stranger }
            try await link.send(.paired(name: name))
            message = try await link.receive(limit: Link.unverifiedLimit)
        }

        if case .hello(let version, _) = message, version != Self.protocolVersion {
            try await link.send(.error(code: "bad_version"))
            return .stranger
        }
        guard var phone, phone.fingerprint == fingerprint else {
            try await link.send(.error(code: "not_paired"))
            return .stranger
        }
        switch message {
        case .hello(_, let phoneName):
            phone.name = Self.tidy(phoneName)
            return phone == self.phone || remember(phone) ? .session : .stranger
        case .push(let id, let count, let bytes): return .push(id: id, count: count, bytes: bytes)
        case .pull(let id): return .pull(id: id)
        case .clipPush(let id, let bytes): return .picture(id: id, bytes: bytes)
        default: return .stranger
        }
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
            while true {
                let message = try await link.receive()
                // Whoever replaces or forgets a session closes its connection after saying goodbye.
                // Leaving before that would close it in the middle of the goodbye.
                guard self.session?.id == session.id else { continue }
                self.session?.lastHeard = .now
                await handle(message, from: link)
            }
        } catch {
            // The phone left or said something unreadable. Either way this session is over.
        }
        guard self.session?.id == session.id else { return }
        self.session = nil
        show(.offline)
        // If it was this Mac that went away for a while, the phone may still be there.
        knock()
    }

    /// A page that the phone sent. The phone is told only what really happened, so it can say so.
    private func open(_ page: WebLink, for link: Link) async {
        if let lastPage, lastPage.duration(to: .now) < timing.pageEvery { return }
        lastPage = .now
        switch await desk.open(page.url) {
        case .opened: try? await link.send(.opened(later: false))
        case .kept: try? await link.send(.opened(later: true))
        case nil: break
        }
    }

    private func handle(_ message: Message, from link: Link) async {
        switch message {
        case .battery(let level, let charging):
            snapshot.battery = .init(level: min(max(level, 0), 100), charging: charging)
        case .ringState(let ringing):
            snapshot.ring = ringing ? .ringing : .idle
        case .unpair:
            let link = session?.link
            forgetPhone()
            link?.close()
        case .cancel(let id, let reason):
            transferEnded(id, reason: reason)
        case .clip(let clip) where clip.fits:
            await desk.copy(clip)
            try? await link.send(.copied)
        case .code(let code) where Desk.isCode(code):
            await desk.showCode(code)
        case .open(let text):
            if let page = WebLink(text) { await open(page, for: link) }
        case .music(let music):
            var music = music?.tidied
            if let cover, cover.id == music?.art { music?.cover = cover.jpeg }
            snapshot.music = music
        case .art(let id, let jpeg):
            guard let cover = Cover(id: id, jpeg: jpeg) else { break }
            self.cover = cover
            // It comes before the music that names it, but if not, it is still in time.
            if snapshot.music?.art == id { snapshot.music?.cover = jpeg }
        case .notification(let notification):
            guard var notification = notification.tidied else { break }
            notification.icon = notification.iconName.flatMap { icons[$0] }
            await desk.notify(notification)
        case .icon(let id, let png):
            if let icon = AppIcon(id: id, png: png) { icons.keep(icon) }
        case .notificationGone(let id) where PhoneNotification.isName(id):
            await desk.withdraw(.these([id]))
        case .notifications(let ids) where ids.count <= Withdrawal.limit:
            await desk.withdraw(.allBut(ids.filter(PhoneNotification.isName)))
        case .replied(let id):
            unanswered.remove(id)
        case .knock(let port, let token):
            if let door = Door(host: link.peerHost, port: port, token: token) { remember(door) }
        case .announce(let id):
            // The user may have to answer a question from macOS, and the session goes on meanwhile.
            Task {
                let problem = await desk.announce(id)
                if id != nil { try? await link.send(.announcing(problem: problem)) }
            }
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
        // The door of another phone is of no use for this one.
        let door = phone.fingerprint == self.phone?.fingerprint ? door : nil
        do {
            try store.save(identity: identity, phone: phone, door: door)
        } catch {
            snapshot.problem = .cannotSave(error.localizedDescription)
            return false
        }
        self.phone = phone
        self.door = door
        snapshot.phoneName = phone.name
        return true
    }

    /// If it cannot be saved it works anyway, until the app closes.
    private func remember(_ door: Door) {
        guard door != self.door, let identity, let phone else { return }
        self.door = door
        try? store.save(identity: identity, phone: phone, door: door)
    }

    private func forgetPhone() {
        guard let identity else { return }
        cancelAllTransfers()
        knocking?.cancel()
        door = nil
        do {
            try store.save(identity: identity, phone: nil)
        } catch {
            snapshot.problem = .cannotSave(error.localizedDescription)
        }
        phone = nil
        session = nil
        show(.notPaired)
        // What a phone that is no longer of this Mac said has no reason to stay on the screen.
        Task { [desk] in await desk.withdraw(.allBut([])) }
    }

    /// Changes the connection and drops what the previous one said, in a single step.
    private func show(_ connection: BridgeSnapshot.Connection) {
        var next = snapshot
        next.connection = connection
        next.phoneName = phone?.name
        next.battery = nil
        next.ring = .idle
        next.music = nil
        cover = nil
        icons = AppIcons()
        snapshot = next
    }

    /// Names come from the other device, so they are cut and cleaned before showing them.
    static func tidy(_ name: String) -> String {
        let clean = String(name.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) })
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return clean.isEmpty ? "Android" : String(clean.prefix(64))
    }
}
