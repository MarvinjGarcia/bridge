import Foundation
import Testing
@testable import BridgeKit

@Suite struct CodeTests {
    @Test(.timeLimit(.minutes(1))) func theCodeOfThePhoneIsShown() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: mac.offer())
        // None of these looks like a code, so only the last two are shown.
        for text in ["", "123", "4829 13", "<b>1234</b>", "ab1234", "１２３４５６", String(repeating: "1", count: 13)] {
            try await link.send(.code(text))
        }
        try await link.send(.code("482913"))
        try await link.send(.code("AB12CD34"))
        var codes = mac.codes.makeAsyncIterator()
        #expect(await codes.next() == "482913")
        #expect(await codes.next() == "AB12CD34")
    }

    @Test(.timeLimit(.minutes(1))) func theMacAnnouncesItselfWhenAsked() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: mac.offer())
        var announcements = mac.announcements.makeAsyncIterator()
        let id = UUID()
        try await link.send(.announce(id: id))
        #expect(await announcements.next() == .some(id))
        #expect(try await link.receive() == .announcing(problem: "bluetooth_off"))
        try await link.send(.announce(id: nil))
        #expect(await announcements.next() == .some(nil))
        // To stop there is nothing to answer.
        try await link.send(.clip(Clip(text: "a")))
        #expect(try await link.receive() == .copied)
    }
}
