import Foundation
import Network
@testable import BridgeKit

/// A phone that runs on this Mac and talks to the server through the real network stack.
struct FakePhone {
    let identity: DeviceIdentity
    let name: String
    private let queue = DispatchQueue(label: "fake.phone")

    init(name: String = "Pixel") throws {
        self.name = name
        identity = try DeviceIdentity.generate()
    }

    func connect(to offer: PairingOffer, trusting pinned: Data? = nil) async throws -> Link {
        let expected = pinned ?? Data(base64URL: offer.field("fp"))!
        let parameters = try SecureParameters.make(identity: identity, queue: queue) { $0.bytes == expected }
        let port = NWEndpoint.Port(offer.field("p"))!
        let link = Link(NWConnection(host: "127.0.0.1", port: port, using: parameters))
        try await link.open(on: queue)
        return link
    }

    /// Pairs and leaves the session open.
    func pair(with offer: PairingOffer) async throws -> Link {
        let link = try await connect(to: offer)
        try await link.send(.pair(secret: offer.field("s"), name: name))
        guard case .paired = try await link.receive() else { throw LinkError.closed }
        try await greet(on: link)
        return link
    }

    func greet(on link: Link) async throws {
        try await link.send(.hello(version: 1, name: name))
        guard case .hello = try await link.receive() else { throw LinkError.closed }
    }
}

extension PairingOffer {
    func field(_ name: String) -> String {
        URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == name }?.value ?? ""
    }
}

/// A running server and a way to wait for its state.
final class Mac: Sendable {
    let server: BridgeServer
    let folder: URL
    private let watcher: Watcher
    /// What came from the phone.
    let clips: AsyncStream<Clip>
    let images: AsyncStream<Data>
    let codes: AsyncStream<String>
    let announcements: AsyncStream<UUID?>
    let pages: AsyncStream<URL>
    let notifications: AsyncStream<PhoneNotification>
    let withdrawals: AsyncStream<Withdrawal>

    init(folder: URL? = nil, timing: BridgeServer.Timing = .init()) async throws {
        let folder = folder ?? FileManager.default.temporaryDirectory.appending(path: "bridge-\(UUID().uuidString)")
        self.folder = folder
        let (clips, publish) = AsyncStream.makeStream(of: Clip.self)
        self.clips = clips
        let (images, publishImage) = AsyncStream.makeStream(of: Data.self)
        self.images = images
        let (codes, publishCode) = AsyncStream.makeStream(of: String.self)
        self.codes = codes
        let (announcements, publishAnnouncement) = AsyncStream.makeStream(of: UUID?.self)
        self.announcements = announcements
        let (pages, publishPage) = AsyncStream.makeStream(of: URL.self)
        self.pages = pages
        let (notifications, publishNotification) = AsyncStream.makeStream(of: PhoneNotification.self)
        self.notifications = notifications
        let (withdrawals, publishWithdrawal) = AsyncStream.makeStream(of: Withdrawal.self)
        self.withdrawals = withdrawals
        server = BridgeServer(name: "Mac + ñandú & co", store: BridgeStore(folder: folder),
                              downloads: folder.appending(path: "downloads"), port: 0, timing: timing,
                              desk: Desk(
                                  copy: { publish.yield($0) },
                                  // As a Mac that cannot draw that image would do.
                                  copyImage: {
                                      publishImage.yield($0)
                                      return $0.count != 13
                                  },
                                  showCode: { publishCode.yield($0) },
                                  announce: {
                                      publishAnnouncement.yield($0)
                                      return "bluetooth_off"
                                  },
                                  // As a Mac with no browser for that address would do.
                                  // And as a locked one would do with every other.
                                  open: {
                                      publishPage.yield($0)
                                      return switch $0.host() {
                                      case "closed.example": nil
                                      case "locked.example": .kept
                                      default: .opened
                                      }
                                  },
                                  notify: { publishNotification.yield($0) },
                                  withdraw: { publishWithdrawal.yield($0) }
                              ))
        watcher = Watcher()
        let (server, watcher) = (server, watcher)
        Task { for await snapshot in server.snapshots { await watcher.update(snapshot) } }
        await server.start()
    }

    deinit {
        let server = server
        Task { await server.stop() }
    }

    func offer() async throws -> PairingOffer {
        // The port is known only when the listener is ready.
        for _ in 0..<100 {
            if let offer = await server.offerPairing() { return offer }
            try await Task.sleep(for: .milliseconds(20))
        }
        throw LinkError.closed
    }

    @discardableResult
    func wait(until condition: @Sendable (BridgeSnapshot) -> Bool) async throws -> BridgeSnapshot {
        for _ in 0..<250 {
            let snapshot = await watcher.latest
            if condition(snapshot) { return snapshot }
            try await Task.sleep(for: .milliseconds(20))
        }
        throw TimedOut(last: await watcher.latest)
    }

    struct TimedOut: Error { let last: BridgeSnapshot }

    private actor Watcher {
        var latest = BridgeSnapshot()
        func update(_ snapshot: BridgeSnapshot) { latest = snapshot }
    }
}
