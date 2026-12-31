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

    @Test(.timeLimit(.minutes(1))) func theCoverComesWithTheMusic() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: mac.offer())
        let jpeg = Data([0xFF, 0xD8, 0xFF, 0xE0, 1, 2, 3])
        // It travels before the music that names it.
        try await link.send(.art(id: "a1", jpeg: jpeg))
        try await link.send(.music(Music(title: "a", playing: true, art: "a1")))
        try await mac.wait { $0.music == Music(title: "a", playing: true, art: "a1", cover: jpeg) }

        // The same song, paused: the cover does not travel again.
        try await link.send(.music(Music(title: "a", playing: false, art: "a1")))
        try await mac.wait { $0.music == Music(title: "a", playing: false, art: "a1", cover: jpeg) }

        // Another song, of which the cover is late, and one without a cover.
        try await link.send(.music(Music(title: "b", playing: true, art: "b2")))
        try await mac.wait { $0.music == Music(title: "b", playing: true, art: "b2") }
        let other = Data([0xFF, 0xD8, 0xFF, 0xE1, 9])
        try await link.send(.art(id: "b2", jpeg: other))
        try await mac.wait { $0.music?.cover == other }
        try await link.send(.music(Music(title: "c", playing: true)))
        try await mac.wait { $0.music == Music(title: "c", playing: true) }

        // What the phone says is the picture is not put there by the phone itself.
        try await link.send(.music(Music(title: "d", playing: true, art: "zz", cover: jpeg)))
        try await mac.wait { $0.music == Music(title: "d", playing: true, art: "zz") }
    }

    @Test(.timeLimit(.minutes(1))) func whatIsNotACoverIsNotShown() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: mac.offer())
        let jpeg = Data([0xFF, 0xD8, 0xFF, 0xE0, 1])
        #expect(Cover(id: "a", jpeg: jpeg) != nil)
        #expect(Cover(id: "", jpeg: jpeg) == nil)
        #expect(Cover(id: String(repeating: "a", count: 65), jpeg: jpeg) == nil)
        #expect(Cover(id: "a", jpeg: Data("<svg onload=alert(1)>".utf8)) == nil)
        #expect(Cover(id: "a", jpeg: Data([0x89, 0x50, 0x4E, 0x47])) == nil)
        #expect(Cover(id: "a", jpeg: Data()) == nil)
        #expect(Cover(id: "a", jpeg: jpeg + Data(count: Cover.limit)) == nil)

        try await link.send(.art(id: "png", jpeg: Data([0x89, 0x50, 0x4E, 0x47])))
        try await link.send(.music(Music(title: "a", playing: true, art: "png")))
        try await mac.wait { $0.music == Music(title: "a", playing: true, art: "png") }
        // And the session goes on.
        try await link.send(.battery(level: 40, charging: false))
        try await mac.wait { $0.battery?.level == 40 }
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
        #expect(try decode(#"{"type":"music","playing":true,"art":"a1"}"#) == .music(Music(playing: true, art: "a1")))
        #expect(try decode(#"{"type":"art","id":"a1","jpeg":"/9j/"}"#) == .art(id: "a1", jpeg: Data([0xFF, 0xD8, 0xFF])))
        #expect(try decode(#"{"type":"art","id":"a1","jpeg":"not base64!"}"#) == .unknown(type: "art"))
        #expect(try decode(#"{"type":"art","id":"a1"}"#) == .unknown(type: "art"))
        #expect(try encode(.art(id: "a1", jpeg: Data([0xFF, 0xD8, 0xFF]))) == #"{"id":"a1","jpeg":"\/9j\/","type":"art"}"#)
        #expect(try encode(.music(Music(playing: true, art: "a1"))) == #"{"art":"a1","playing":true,"type":"music"}"#)
    }
}
