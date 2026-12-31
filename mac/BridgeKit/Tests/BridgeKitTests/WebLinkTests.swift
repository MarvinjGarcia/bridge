import Foundation
import Testing
@testable import BridgeKit

@Suite struct WebLinkTests {
    @Test func onlyAWholeWebAddressIsALink() {
        let pages = [
            "https://example.com", "http://example.com/a/b?c=d&e=f#g", "HTTPS://Example.com/Path",
            "  https://example.com/con%20espacio \n", "https://ñandú.example/camino/ñ?q=café",
            "https://192.168.1.20:8080/", "https://example.com/" + String(repeating: "a", count: 3_000),
        ]
        for text in pages { #expect(WebLink(text) != nil, "\(text)") }

        let others = [
            "", "example.com", "file:///etc/passwd", "javascript:alert(1)", "ftp://example.com/file",
            "x-apple.systempreferences:com.apple.preference.security", "tel:+50212345678", "mailto:a@example.com",
            "https://", "https:///only/a/path", "https://example.com/a b", "https://example.com/\u{0}",
            "look at https://example.com", "https://example.com and more", "https://one.example\nhttps://two.example",
            // Shows one name and goes to another.
            "https://bank.example@evil.example/", "https://user:secret@example.com/",
            "https://bank.example\\@evil.example/",
            "https://example.com/" + String(repeating: "a", count: WebLink.limit),
            // Reads as another address: letters turned around, what cannot be seen, a space that is not one.
            "https://example.com/\u{202E}gnp.exe", "https://exam\u{200B}ple.com/", "https://example.com/a\u{A0}b",
            "https://example.com/a\u{2003}b", "https://example.com/\u{E0001}",
        ]
        for text in others { #expect(WebLink(text) == nil, "\(text)") }

        #expect(WebLink(" https://example.com/a?b=c ")?.text == "https://example.com/a?b=c")
    }

    @Test func aLinkFromThePhoneIsOpened() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await link.send(.open(url: "https://example.com/a?b=c#d"))

        // The answer comes when the page is already open.
        #expect(try await link.receive() == .opened(later: false))
        var pages = mac.pages.makeAsyncIterator()
        #expect(await pages.next()?.absoluteString == "https://example.com/a?b=c#d")
    }

    @Test func whatIsNotAWebPageIsNotOpened() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        for text in ["file:///etc/passwd", "javascript:alert(1)", "x-man-page://ls", "https://a.example@evil.example/", ""] {
            try await link.send(.open(url: text))
        }
        try await link.send(.open(url: "https://last.example/"))

        #expect(try await link.receive() == .opened(later: false))
        var pages = mac.pages.makeAsyncIterator()
        #expect(await pages.next()?.absoluteString == "https://last.example/")
    }

    @Test func thePhoneIsNotToldThatAPageOpenedIfItDidNot() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await link.send(.open(url: "https://closed.example/"))
        try await link.send(.clip(Clip(text: "after")))

        #expect(try await link.receive() == .copied)
    }

    @Test func aLockedMacKeepsThePageAndSaysSo() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await link.send(.open(url: "https://locked.example/a"))

        #expect(try await link.receive() == .opened(later: true))
    }

    /// Any app of the phone can share an address with this one, so pages do not open in a row.
    @Test func pagesDoNotOpenOneRightAfterAnother() async throws {
        var timing = BridgeServer.Timing()
        timing.pageEvery = .milliseconds(500)
        let mac = try await Mac(timing: timing)
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await link.send(.open(url: "https://first.example/"))
        try await link.send(.open(url: "https://second.example/"))
        #expect(try await link.receive() == .opened(later: false))

        try await Task.sleep(for: .milliseconds(600))
        try await link.send(.open(url: "https://third.example/"))
        #expect(try await link.receive() == .opened(later: false))
        var pages = mac.pages.makeAsyncIterator()
        #expect(await pages.next()?.host() == "first.example")
        #expect(await pages.next()?.host() == "third.example")
    }

    @Test func aLinkFromTheMacReachesThePhone() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: try await mac.offer())
        defer { link.close() }
        try await mac.wait { $0.connection == .connected }

        await mac.server.open(try #require(WebLink("https://example.com/a?b=c#d")))
        #expect(try await link.receive() == .open(url: "https://example.com/a?b=c#d"))
    }

    @Test func aStrangerCannotOpenAnything() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().connect(to: try await mac.offer())
        try await link.send(.open(url: "https://example.com/"))
        #expect(try await link.receive() == .error(code: "not_paired"))
    }
}
