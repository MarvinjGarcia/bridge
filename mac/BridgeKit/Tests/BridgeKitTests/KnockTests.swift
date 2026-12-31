import Foundation
import Network
import Testing
@testable import BridgeKit

/// The door of a phone that runs on this Mac: it keeps the datagrams that arrive.
final class FakeDoor: Sendable {
    let port: Int
    private let listener: NWListener
    private let heard = Heard()

    init() async throws {
        let queue = DispatchQueue(label: "fake.door")
        let listener = try NWListener(using: .udp, on: .any)
        let heard = heard
        listener.newConnectionHandler = { connection in
            connection.start(queue: queue)
            connection.receiveMessage { data, _, _, _ in
                if let data { Task { await heard.add(data) } }
                connection.cancel()
            }
        }
        let (states, publish) = AsyncStream.makeStream(of: NWListener.State.self)
        listener.stateUpdateHandler = { publish.yield($0) }
        listener.start(queue: queue)
        self.listener = listener
        for await state in states {
            if case .ready = state { break }
            if case .failed(let error) = state { throw error }
        }
        port = Int(listener.port?.rawValue ?? 0)
    }

    deinit { listener.cancel() }

    /// What has arrived, once there are that many datagrams or the time is up.
    func knocks(atLeast count: Int = 1, within limit: Duration = .seconds(3)) async -> [Data] {
        let deadline = ContinuousClock.now + limit
        while await heard.all.count < count, ContinuousClock.now < deadline {
            try? await Task.sleep(for: .milliseconds(20))
        }
        return await heard.all
    }

    private actor Heard {
        var all: [Data] = []
        func add(_ data: Data) { all.append(data) }
    }
}

@Suite struct KnockTests {
    private static let token = Data((1...16).map(UInt8.init))

    private static var quick: BridgeServer.Timing {
        var timing = BridgeServer.Timing()
        timing.knocks = [.zero, .milliseconds(100)]
        return timing
    }

    @Test func theMessageSaysWhereToKnock() throws {
        let message = try JSONDecoder().decode(Message.self, from: Data(#"{"type":"knock","port":4100,"token":"AQID"}"#.utf8))
        #expect(message == .knock(port: 4100, token: "AQID"))
        let again = try JSONDecoder().decode(Message.self, from: JSONEncoder().encode(message))
        #expect(again == message)
    }

    @Test func aDoorNeedsAPlaceAndSomethingToSay() {
        let token = Self.token.base64URL
        #expect(Door(host: "192.168.1.5", port: 4100, token: token)?.token == Self.token)
        #expect(Door(host: nil, port: 4100, token: token) == nil)
        #expect(Door(host: "192.168.1.5", port: 0, token: token) == nil)
        #expect(Door(host: "192.168.1.5", port: 70_000, token: token) == nil)
        #expect(Door(host: "192.168.1.5", port: 4100, token: "AQID") == nil)
        #expect(Door(host: "192.168.1.5", port: 4100, token: "not base64!") == nil)
    }

    @Test func theMacKnocksWhenThePhoneIsGone() async throws {
        let mac = try await Mac(timing: Self.quick)
        let door = try await FakeDoor()
        let link = try await FakePhone().pair(with: try await mac.offer())
        try await link.send(.knock(port: door.port, token: Self.token.base64URL))
        try await link.send(.battery(level: 50, charging: false))
        try await mac.wait { $0.battery != nil }

        // While the phone is there, nobody knocks.
        await mac.server.knock()
        #expect(await door.knocks(within: .milliseconds(300)).isEmpty)

        link.close()
        try await mac.wait { $0.connection == .offline }
        let knocks = await door.knocks(atLeast: 2)
        #expect(knocks.count == 2)
        #expect(knocks.allSatisfy { $0 == Self.token })
    }

    @Test func theDoorIsStillKnownAfterClosingTheApp() async throws {
        let folder = FileManager.default.temporaryDirectory.appending(path: "bridge-\(UUID().uuidString)")
        let door = try await FakeDoor()
        var timing = Self.quick
        // The first Mac must not knock, so that what arrives is from the second.
        timing.knocks = []
        let first = try await Mac(folder: folder, timing: timing)
        let link = try await FakePhone().pair(with: try await first.offer())
        try await link.send(.knock(port: door.port, token: Self.token.base64URL))
        try await link.send(.battery(level: 50, charging: false))
        try await first.wait { $0.battery != nil }
        await first.server.stop()
        link.close()

        let second = try await Mac(folder: folder, timing: Self.quick)
        try await second.wait { $0.connection == .offline }
        await second.server.knock()
        #expect(await door.knocks().first == Self.token)
    }

    @Test func aSleepingMacDoesNotKnock() async throws {
        let mac = try await Mac(timing: Self.quick)
        let door = try await FakeDoor()
        let link = try await FakePhone().pair(with: try await mac.offer())
        try await link.send(.knock(port: door.port, token: Self.token.base64URL))
        try await link.send(.battery(level: 50, charging: false))
        try await mac.wait { $0.battery != nil }

        await mac.server.sleep()
        #expect(try await link.receive() == .sleeping)
        // The phone leaves, as it does when it hears that. Knocking now would bring it back to a
        // Mac that is about to stop answering.
        link.close()
        try await mac.wait { $0.connection == .offline }
        // And so would a change in the network on the way to sleep.
        await mac.server.knock()
        #expect(await door.knocks(within: .milliseconds(400)).isEmpty)

        await mac.server.woke()
        #expect(await door.knocks().first == Self.token)
    }

    @Test func aForgottenPhoneGetsNoKnocks() async throws {
        let mac = try await Mac(timing: Self.quick)
        let door = try await FakeDoor()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await link.send(.knock(port: door.port, token: Self.token.base64URL))
        try await link.send(.battery(level: 50, charging: false))
        try await mac.wait { $0.battery != nil }

        await mac.server.unpair()
        try await mac.wait { $0.connection == .notPaired }
        await mac.server.knock()
        #expect(await door.knocks(within: .milliseconds(400)).isEmpty)
    }
}
