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
