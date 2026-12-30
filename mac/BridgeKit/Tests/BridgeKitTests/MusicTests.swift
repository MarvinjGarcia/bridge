import Foundation
import Testing
@testable import BridgeKit

@Suite struct MusicTests {
    @Test(.timeLimit(.minutes(1))) func whatPlaysOnThePhoneIsShown() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: mac.offer())
        try await link.send(.music(Music(title: " Canción ñ\u{7}\n", artist: "", playing: true, canSkipNext: true)))
        let shown = Music(title: "Canción ñ", artist: nil, playing: true, canSkipNext: true, canSkipPrevious: false)
        try await mac.wait { $0.music == shown }

        // Nothing is open to play any more.
        try await link.send(.music(nil))
        try await mac.wait { $0.music == nil }

        let long = String(repeating: "ñ", count: 5_000)
        try await link.send(.music(Music(title: long, artist: long, playing: false)))
        let cut = String(repeating: "ñ", count: 200)
        try await mac.wait { $0.music == Music(title: cut, artist: cut, playing: false) }

        // A player that is stopped and does not say what it has.
        try await link.send(.music(Music(title: " ", artist: "Someone", playing: false)))
        try await mac.wait { $0.music == nil }
        // One that plays without saying what.
        try await link.send(.music(Music(playing: true)))
        try await mac.wait { $0.music == Music(playing: true) }
    }

    @Test(.timeLimit(.minutes(1))) func theKeysReachThePhone() async throws {
        let mac = try await Mac()
        // Without a phone there is nobody to tell.
        await mac.server.press(.play)
        let link = try await FakePhone().pair(with: mac.offer())
        for key in MusicKey.allCases {
            await mac.server.press(key)
            #expect(try await link.receive() == .press(key))
        }
    }

    @Test(.timeLimit(.minutes(1))) func theMusicGoesAwayWithThePhone() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: mac.offer())
        try await link.send(.music(Music(title: "a", playing: true)))
        try await mac.wait { $0.music != nil }
        link.close()
        try await mac.wait { $0.connection == .offline }
        #expect(try await mac.wait { $0.connection == .offline }.music == nil)
    }

    @Test func theMessagesAreTheOnesOfTheProtocol() throws {
        func decode(_ json: String) throws -> Message { try JSONDecoder().decode(Message.self, from: Data(json.utf8)) }
        func encode(_ message: Message) throws -> String {
            let encoder = JSONEncoder()
            encoder.outputFormatting = .sortedKeys
            return String(decoding: try encoder.encode(message), as: UTF8.self)
        }
        #expect(try decode(#"{"type":"music"}"#) == .music(nil))
        #expect(try decode(#"{"type":"music","title":"a","artist":"b"}"#) == .music(nil))
        #expect(try decode(#"{"type":"music","title":"a","playing":true,"next":true}"#)
            == .music(Music(title: "a", playing: true, canSkipNext: true)))
        #expect(try decode(#"{"type":"pause"}"#) == .press(.pause))
        #expect(try decode(#"{"type":"rewind"}"#) == .unknown(type: "rewind"))
        #expect(try encode(.music(nil)) == #"{"type":"music"}"#)
        #expect(try encode(.music(Music(title: "a", playing: false, canSkipPrevious: true)))
            == #"{"playing":false,"previous":true,"title":"a","type":"music"}"#)
        #expect(try encode(.press(.next)) == #"{"type":"next"}"#)
    }
}
