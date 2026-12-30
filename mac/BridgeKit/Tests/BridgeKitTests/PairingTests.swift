import Foundation
import Network
import Testing
@testable import BridgeKit

@Suite struct PairingTests {
    @Test func aPhoneThatReadsTheCodeIsPaired() async throws {
        let mac = try await Mac()
        let link = try await FakePhone(name: "Pixel 8").pair(with: try await mac.offer())
        defer { link.close() }

        let snapshot = try await mac.wait { $0.connection == .connected }
        #expect(snapshot.phoneName == "Pixel 8")
        #expect(snapshot.offer == nil)
    }

    @Test func theCodeCarriesTheNameWithoutDamage() async throws {
        let mac = try await Mac()
        #expect(try await mac.offer().field("n") == "Mac + ñandú & co")
    }

    @Test func aWrongSecretIsRefused() async throws {
        let mac = try await Mac()
        let offer = try await mac.offer()
        let link = try await FakePhone().connect(to: offer)
        try await link.send(.pair(secret: Data(count: 16).base64URL, name: "Intruder"))

        #expect(try await link.receive() == .error(code: "bad_secret"))
        await #expect(throws: (any Error).self) { try await link.receive() }
        try await mac.wait { $0.connection == .notPaired && $0.offer == offer }
    }

    @Test func aCodeWorksOnlyOnce() async throws {
        let mac = try await Mac()
        let offer = try await mac.offer()
        let first = try await FakePhone(name: "First").pair(with: offer)
        defer { first.close() }

        let second = try await FakePhone(name: "Second").connect(to: offer)
        try await second.send(.pair(secret: offer.field("s"), name: "Second"))
        #expect(try await second.receive() == .error(code: "bad_secret"))
        #expect(try await mac.wait { $0.connection == .connected }.phoneName == "First")
    }

    @Test func aCodeExpires() async throws {
        var timing = BridgeServer.Timing()
        timing.offerLifetime = .seconds(1)
        let mac = try await Mac(timing: timing)
        let offer = try await mac.offer()
        try await mac.wait { $0.offer == offer }
        try await mac.wait { $0.offer == nil }

        let link = try await FakePhone().connect(to: offer)
        try await link.send(.pair(secret: offer.field("s"), name: "Late"))
        #expect(try await link.receive() == .error(code: "bad_secret"))
    }

    @Test func aCancelledCodeStopsWorking() async throws {
        let mac = try await Mac()
        let offer = try await mac.offer()
        await mac.server.cancelPairing()

        let link = try await FakePhone().connect(to: offer)
        try await link.send(.pair(secret: offer.field("s"), name: "Late"))
        #expect(try await link.receive() == .error(code: "bad_secret"))
    }

    @Test func anUnknownPhoneCannotSayHello() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().connect(to: try await mac.offer())
        try await link.send(.hello(version: 1, name: "Intruder"))
        #expect(try await link.receive() == .error(code: "not_paired"))
    }

    @Test func aPhoneRefusesAnotherMac() async throws {
        let offer = try await Mac().offer()
        let impostor = Data(repeating: 7, count: 32)
        await #expect(throws: (any Error).self) {
            _ = try await FakePhone().connect(to: offer, trusting: impostor)
        }
    }

    @Test func aConnectionWithoutACertificateIsRefused() async throws {
        let mac = try await Mac()
        let offer = try await mac.offer()
        let tls = NWProtocolTLS.Options()
        let queue = DispatchQueue(label: "anonymous")
        sec_protocol_options_set_verify_block(tls.securityProtocolOptions, { _, _, done in done(true) }, queue)
        let link = Link(NWConnection(
            host: "127.0.0.1", port: NWEndpoint.Port(offer.field("p"))!, using: NWParameters(tls: tls)
        ))
        await #expect(throws: (any Error).self) {
            try await link.open(on: queue)
            try await link.send(.pair(secret: offer.field("s"), name: "Anonymous"))
            _ = try await link.receive()
        }
        try await mac.wait { $0.connection == .notPaired && $0.offer == offer }
    }

    @Test func aConnectionThatFailsAsSoonAsItOpensAnswersOnce() async throws {
        let mac = try await Mac()
        let offer = try await mac.offer()
        let tls = NWProtocolTLS.Options()
        sec_protocol_options_set_verify_block(
            tls.securityProtocolOptions, { _, _, done in done(true) }, DispatchQueue(label: "verify")
        )
        let link = Link(NWConnection(
            host: "127.0.0.1", port: NWEndpoint.Port(offer.field("p"))!, using: NWParameters(tls: tls)
        ))
        // While the queue is stopped, the Mac has time to accept the connection and then refuse it.
        let queue = DispatchQueue(label: "stopped")
        queue.suspend()
        let opening = Task { try await link.open(on: queue) }
        try await Task.sleep(for: .milliseconds(500))
        queue.resume()

        _ = await opening.result
        await #expect(throws: (any Error).self) { try await link.receive() }
    }

    @Test func thePairingSurvivesARestart() async throws {
        let phone = try FakePhone()
        let folder: URL
        do {
            let mac = try await Mac()
            folder = mac.folder
            try await phone.pair(with: try await mac.offer()).close()
            try await mac.wait { $0.connection == .offline }
            await mac.server.stop()
        }
        let again = try await Mac(folder: folder)
        #expect(try await again.wait { $0.connection == .offline }.phoneName == "Pixel")

        let permissions = try FileManager.default
            .attributesOfItem(atPath: folder.appending(path: "bridge.json").path)[.posixPermissions] as? Int
        #expect(permissions == 0o600)
    }

    @Test func aDamagedFileIsNotReplaced() async throws {
        let folder = FileManager.default.temporaryDirectory.appending(path: "bridge-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let file = folder.appending(path: "bridge.json")
        try Data("{".utf8).write(to: file)

        let mac = try await Mac(folder: folder)
        try await mac.wait { if case .cannotReadStore = $0.problem { true } else { false } }
        #expect(try Data(contentsOf: file) == Data("{".utf8))
    }

    @Test func namesFromThePhoneAreCleaned() {
        #expect(BridgeServer.tidy("  Pixel\u{0}\n8 ") == "Pixel8")
        #expect(BridgeServer.tidy("\n") == "Android")
        #expect(BridgeServer.tidy(String(repeating: "a", count: 500)).count == 64)
    }
}
