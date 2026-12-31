import Foundation
import Testing
@testable import BridgeKit

@Suite struct ClipTests {
    @Test func aTextFromThePhoneIsCopied() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        let sent = [Clip(text: "one\n\"ñ\" 👋🏽"), Clip(text: "secret", sensitive: true)]
        for clip in sent { try await link.send(.clip(clip)) }

        // The answer comes when it is already in the clipboard.
        for _ in sent { #expect(try await link.receive() == .copied) }
        var clips = mac.clips.makeAsyncIterator()
        for clip in sent { #expect(await clips.next() == clip) }
    }

    @Test func aTextFromTheMacReachesThePhone() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await mac.wait { $0.connection == .connected }

        // Characters that JSON makes longer.
        let longest = Clip(text: String(repeating: "/", count: Clip.limit))
        await mac.server.share(longest)
        #expect(try await link.receive() == .clip(longest))
    }

    // MARK: Images

    private static let png = Data([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]) + Data((0..<300_000).map { UInt8(truncatingIfNeeded: $0 &* 7) })
    private static let jpeg = Data([0xFF, 0xD8, 0xFF, 0xE0, 1, 2, 3])

    @Test(.timeLimit(.minutes(1))) func anImageFromThePhoneIsCopied() async throws {
        let mac = try await Mac()
        let phone = try FakePhone()
        let offer = try await mac.offer()
        let session = try await phone.pair(with: offer)
        defer { session.close() }
        var images = mac.images.makeAsyncIterator()

        for (id, image) in [("a", Self.png), ("b", Self.jpeg)] {
            let link = try await phone.connect(to: offer)
            try await link.send(.clipPush(id: id, bytes: Int64(image.count)))
            #expect(try await link.receive() == .go)
            try await link.send(.file(name: "image", size: Int64(image.count)))
            for start in stride(from: 0, to: image.count, by: 100_000) {
                try await link.send(chunk: image[start..<min(start + 100_000, image.count)])
            }
            try await link.send(chunk: Data())
            // The answer comes when it is already in the clipboard.
            #expect(try await link.receive() == .received)
            #expect(await images.next() == image)
        }
        // It is not a transfer to keep an eye on, and the session goes on.
        #expect(try await mac.wait { _ in true }.transfers.isEmpty)
        #expect(try mac.downloads() == [])
        try await session.send(.battery(level: 40, charging: false))
        try await mac.wait { $0.battery?.level == 40 }
    }

    @Test(.timeLimit(.minutes(1))) func whatIsNotAnImageIsNotCopied() async throws {
        let mac = try await Mac()
        let phone = try FakePhone()
        let offer = try await mac.offer()
        let session = try await phone.pair(with: offer)
        defer { session.close() }

        // Too large, empty, or without a name: refused before anything travels.
        for (id, bytes) in [("a", Int64(Picture.limit) + 1), ("b", 0), ("", 10)] {
            let link = try await phone.connect(to: offer)
            try await link.send(.clipPush(id: id, bytes: bytes))
            #expect(try await link.receive() == .error(code: "refused"))
        }

        // Something else that says it is an image, one that says it is small, and one the Mac
        // cannot draw (13 bytes, for the Mac of the tests).
        let notDrawn = Data([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4, 5])
        let tooMuch = Data([0xFF, 0xD8, 0xFF]) + Data(count: Picture.limit)
        for (id, content) in [("c", Data("#!/bin/sh\nrm -rf ~".utf8)), ("d", tooMuch), ("e", notDrawn)] {
            let link = try await phone.connect(to: offer)
            try await link.send(.clipPush(id: id, bytes: 10))
            #expect(try await link.receive() == .go)
            try await link.send(.file(name: "image.png", size: 10))
            for start in stride(from: 0, to: content.count, by: 1_000_000) {
                try? await link.send(chunk: content[start..<min(start + 1_000_000, content.count)])
            }
            try? await link.send(chunk: Data())
            await #expect(throws: (any Error).self) { try await link.receive() }
        }
        var images = mac.images.makeAsyncIterator()
        #expect(await images.next() == notDrawn)
        #expect(try await mac.wait { _ in true }.connection == .connected)
        #expect(try mac.downloads() == [])
    }

    @Test(.timeLimit(.minutes(1))) func anImageFromTheMacReachesThePhone() async throws {
        let mac = try await Mac()
        let phone = try FakePhone()
        let offer = try await mac.offer()
        let session = try await phone.pair(with: offer)
        defer { session.close() }
        try await mac.wait { $0.connection == .connected }

        // What is not an image does not leave.
        await mac.server.share(image: Data("text".utf8))
        await mac.server.share(image: Data())

        Task { await mac.server.share(image: Self.png) }
        guard case .clipOffer(let first, let bytes) = try await session.receive() else {
            Issue.record("No offer")
            return
        }
        #expect(bytes == Int64(Self.png.count))
        // Another one copied before the phone came: only the last one is worth the trip.
        Task { await mac.server.share(image: Self.jpeg) }
        guard case .clipOffer(let second, _) = try await session.receive() else {
            Issue.record("No second offer")
            return
        }
        let late = try await phone.connect(to: offer)
        try await late.send(.pull(id: first))
        #expect(try await late.receive() == .error(code: "gone"))

        let link = try await phone.connect(to: offer)
        try await link.send(.pull(id: second))
        #expect(try await link.receive() == .file(name: "image.jpg", size: Int64(Self.jpeg.count)))
        var content = Data()
        while let piece = try await link.receiveChunk() { content.append(piece) }
        #expect(content == Self.jpeg)
        try await link.send(.received)
        // It does not show as a transfer either.
        #expect(try await mac.wait { _ in true }.transfers.isEmpty)
    }

    @Test func theImageMessagesAreTheOnesOfTheProtocol() throws {
        func decode(_ json: String) throws -> Message { try JSONDecoder().decode(Message.self, from: Data(json.utf8)) }
        func encode(_ message: Message) throws -> String {
            let encoder = JSONEncoder()
            encoder.outputFormatting = .sortedKeys
            return String(decoding: try encoder.encode(message), as: UTF8.self)
        }
        #expect(try decode(#"{"type":"clip_offer","id":"a","bytes":5}"#) == .clipOffer(id: "a", bytes: 5))
        #expect(try decode(#"{"type":"clip_push","id":"a","bytes":5}"#) == .clipPush(id: "a", bytes: 5))
        #expect(try encode(.clipOffer(id: "a", bytes: 5)) == #"{"bytes":5,"id":"a","type":"clip_offer"}"#)
        #expect(try encode(.clipPush(id: "a", bytes: 5)) == #"{"bytes":5,"id":"a","type":"clip_push"}"#)
        #expect(Picture.isOne(Self.png) && Picture.isOne(Self.jpeg))
        #expect(!Picture.isOne(Data()) && !Picture.isOne(Data("GIF89a".utf8)))
    }

    @Test func whatDoesNotFitIsNotSentAndTheSessionGoesOn() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await mac.wait { $0.connection == .connected }

        await mac.server.share(Clip(text: String(repeating: "a", count: Clip.limit + 1)))
        // It fits, but not after JSON turns each character into six.
        await mac.server.share(Clip(text: String(repeating: "\u{1}", count: Clip.limit)))
        await mac.server.share(Clip(text: ""))
        await mac.server.share(Clip(text: "last"))
        #expect(try await link.receive() == .clip(Clip(text: "last")))
        #expect(try await mac.wait { _ in true }.connection == .connected)
    }

    @Test func aTextThatIsTooLongIsNotCopied() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await link.send(.clip(Clip(text: String(repeating: "a", count: Clip.limit + 1))))
        try await link.send(.clip(Clip(text: "last")))

        #expect(try await link.receive() == .copied)
        var clips = mac.clips.makeAsyncIterator()
        #expect(await clips.next() == Clip(text: "last"))
    }

    @Test func aStrangerCannotWriteInTheClipboard() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().connect(to: try await mac.offer())
        try await link.send(.clip(Clip(text: "intruder")))
        #expect(try await link.receive() == .error(code: "not_paired"))
    }
}
