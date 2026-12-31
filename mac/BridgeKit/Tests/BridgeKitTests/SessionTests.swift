import Foundation
import Network
import Testing
@testable import BridgeKit

@Suite struct SessionTests {
    @Test func theBatteryReachesTheMac() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }

        try await link.send(.battery(level: 83, charging: true))
        try await mac.wait { $0.battery == .init(level: 83, charging: true) }
        try await link.send(.battery(level: 400, charging: false))
        try await mac.wait { $0.battery == .init(level: 100, charging: false) }
    }

    @Test func ringingStartsAndStops() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await mac.wait { $0.connection == .connected }

        let ring = Task { await mac.server.ring() }
        #expect(try await link.receive() == .ring)
        try await mac.wait { $0.ring == .requested }
        try await link.send(.ringState(ringing: true))
        try await mac.wait { $0.ring == .ringing }

        await mac.server.stopRinging()
        #expect(try await link.receive() == .stopRing)
        try await link.send(.ringState(ringing: false))
        try await mac.wait { $0.ring == .idle }
        ring.cancel()
    }

    @Test func aSilentPhoneIsReported() async throws {
        var timing = BridgeServer.Timing()
        timing.ringAnswer = .milliseconds(200)
        let mac = try await Mac(timing: timing)
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await mac.wait { $0.connection == .connected }

        await mac.server.ring()
        try await mac.wait { $0.ring == .noAnswer }
    }

    @Test func aPhoneThatStopsAnsweringIsDisconnected() async throws {
        var timing = BridgeServer.Timing()
        timing.pingEvery = .milliseconds(100)
        timing.pongWithin = .milliseconds(600)
        let mac = try await Mac(timing: timing)
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }

        for _ in 0..<4 {
            #expect(try await link.receive() == .ping)
            try await link.send(.pong)
        }
        try await mac.wait { $0.connection == .connected }
        try await mac.wait { $0.connection == .offline && $0.battery == nil }
    }

    @Test func lookingAtTheMenuFindsOutThatThePhoneLeft() async throws {
        var timing = BridgeServer.Timing()
        timing.quickPongWithin = .milliseconds(700)
        let mac = try await Mac(timing: timing)
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await mac.wait { $0.connection == .connected }

        async let answered: Void = mac.server.checkConnection(quickly: true)
        #expect(try await link.receive() == .ping)
        try await link.send(.pong)
        await answered
        try await mac.wait { $0.connection == .connected }

        await mac.server.checkConnection(quickly: true)
        try await mac.wait { $0.connection == .offline }
    }

    @Test func aNewSessionReplacesTheOldOne() async throws {
        let mac = try await Mac()
        let offer = try await mac.offer()
        let phone = try FakePhone()
        let old = try await phone.pair(with: offer)
        let new = try await phone.connect(to: offer)
        defer { new.close() }
        try await phone.greet(on: new)

        await #expect(throws: (any Error).self) { try await old.receive() }
        try await new.send(.battery(level: 50, charging: false))
        #expect(try await mac.wait { $0.battery?.level == 50 }.connection == .connected)
    }

    @Test func eitherSideCanUnpair() async throws {
        let mac = try await Mac()
        let phone = try FakePhone()
        let link = try await phone.pair(with: try await mac.offer())
        try await mac.wait { $0.connection == .connected }
        await mac.server.unpair()
        #expect(try await link.receive() == .unpair)
        try await mac.wait { $0.connection == .notPaired && $0.phoneName == nil }

        let again = try await phone.pair(with: try await mac.offer())
        try await again.send(.unpair)
        try await mac.wait { $0.connection == .notPaired && $0.phoneName == nil }
    }

    @Test func anUnpairedPhoneFindsOutWhenItReturns() async throws {
        let mac = try await Mac()
        let offer = try await mac.offer()
        let phone = try FakePhone()
        try await phone.pair(with: offer).close()
        try await mac.wait { $0.connection == .offline }
        await mac.server.unpair()

        let link = try await phone.connect(to: offer)
        try await link.send(.hello(version: 1, name: "Pixel"))
        #expect(try await link.receive() == .error(code: "not_paired"))
    }

    @Test func aNewerPhoneIsToldSo() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().connect(to: try await mac.offer())
        try await link.send(.hello(version: 2, name: "Future"))
        #expect(try await link.receive() == .error(code: "bad_version"))
    }

    @Test func unknownMessagesAreIgnored() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await link.send(.unknown(type: "from_the_future"))
        try await link.send(.battery(level: 10, charging: false))
        try await mac.wait { $0.battery?.level == 10 && $0.connection == .connected }
    }

    @Test func aStrangerCannotSendALongMessage() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().connect(to: try await mac.offer())
        try? await link.send(.pair(secret: String(repeating: "a", count: Link.unverifiedLimit), name: "Big"))
        await #expect(throws: (any Error).self) { try await link.receive() }
    }

    @Test func aStrangerWhoSaysNothingIsDisconnected() async throws {
        var timing = BridgeServer.Timing()
        timing.handshake = .seconds(1)
        let mac = try await Mac(timing: timing)
        let link = try await FakePhone().connect(to: try await mac.offer())
        await #expect(throws: (any Error).self) { try await link.receive() }
    }

    /// They come from another address than the phone and say nothing. Eight of them used to be
    /// enough to keep the phone out for as long as they were renewed.
    @Test func silentCallersDoNotKeepThePhoneOut() async throws {
        let mac = try await Mac()
        let offer = try await mac.offer()
        let port = try #require(NWEndpoint.Port(offer.field("p")))
        let queue = DispatchQueue(label: "silent.callers")
        let silent = (0..<12).map { _ in NWConnection(host: "::1", port: port, using: .tcp) }
        defer { silent.forEach { $0.cancel() } }
        silent.forEach { $0.start(queue: queue) }
        try await Task.sleep(for: .milliseconds(400))

        let link = try await FakePhone().pair(with: offer)
        defer { link.close() }
        try await mac.wait { $0.connection == .connected }
    }

    @Test func aMacThatGoesToSleepSaysSo() async throws {
        let mac = try await Mac()
        // With nobody to tell, it is just a night like any other.
        await mac.server.sleep()
        await mac.server.woke()

        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await mac.wait { $0.connection == .connected }
        await mac.server.sleep()
        #expect(try await link.receive() == .sleeping)
    }

    @Test func messagesKeepTheirShape() throws {
        let messages: [Message] = [
            .pair(secret: "s", name: "n"), .paired(name: "n"), .hello(version: 1, name: "n"),
            .battery(level: 1, charging: true), .ring, .stopRing, .ringState(ringing: false),
            .ping, .pong, .unpair, .error(code: "c"),
            .push(id: "i", count: 2, bytes: 5_000_000_000), .push(id: "i", count: 1, bytes: nil), .pull(id: "i"),
            .offer(id: "i", count: 1, bytes: 0), .go, .file(name: "ñ.txt", size: 3), .file(name: "a", size: nil),
            .file(name: "a", size: 1, folder: "Viaje/día 1"),
            .received, .cancel(id: "i", reason: nil), .cancel(id: "i", reason: "no_space"),
            .clip(Clip(text: "a\n\"ñ\" 👋🏽 /")), .clip(Clip(text: "a", sensitive: true)), .copied,
            .code("482913"), .announce(id: UUID()), .announce(id: nil), .announcing(problem: nil), .announcing(problem: "p"),
            .music(nil), .music(Music(playing: false)), .press(.play), .press(.pause), .press(.next), .press(.previous),
            .music(Music(title: "Canción ñ", artist: "a", playing: true, canSkipNext: true, canSkipPrevious: true)),
            .open(url: "https://example.com/"), .opened(later: false), .opened(later: true), .sleeping,
            .reply(id: "a", text: "b"), .reply(id: "a", text: "b", chat: "c"),
        ]
        for message in messages {
            #expect(try JSONDecoder().decode(Message.self, from: JSONEncoder().encode(message)) == message)
        }
        let json = String(decoding: try JSONEncoder().encode(Message.ring), as: UTF8.self)
        #expect(json == #"{"type":"ring"}"#)
        // What an older app does not know is not there unless it is needed.
        #expect(String(decoding: try JSONEncoder().encode(Message.opened(later: false)), as: UTF8.self) == #"{"type":"opened"}"#)
        #expect(String(decoding: try JSONEncoder().encode(Message.sleeping), as: UTF8.self) == #"{"type":"sleeping"}"#)
    }
}
