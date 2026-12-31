import Foundation
import Testing
@testable import BridgeKit

@Suite struct NotificationTests {
    private static let png = Data([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3])

    @Test(.timeLimit(.minutes(1))) func whatAnAppOfThePhoneSaysIsShown() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: mac.offer())
        var shown = mac.notifications.makeAsyncIterator()

        try await link.send(.notification(PhoneNotification(
            id: "a1", app: " Mensajes\n", title: "Ana\u{7}  López", text: " Hola\nñandú \u{1}", canReply: true
        )))
        #expect(await shown.next() == PhoneNotification(
            id: "a1", app: "Mensajes", title: "Ana López", text: "Hola\nñandú", canReply: true
        ))

        // None of these says anything, or its name is not one, so the next one shown is the last.
        try await link.send(.notification(PhoneNotification(id: "a2", app: "Mensajes", title: " ", text: "\n")))
        try await link.send(.notification(PhoneNotification(id: "a2", app: "Mensajes")))
        try await link.send(.notification(PhoneNotification(id: "", app: "Mensajes", text: "a")))
        try await link.send(.notification(PhoneNotification(id: "a b", app: "Mensajes", text: "a")))
        try await link.send(.notification(PhoneNotification(id: "../a", app: "Mensajes", text: "a")))
        try await link.send(.notification(PhoneNotification(id: String(repeating: "a", count: 65), app: "x", text: "a")))

        let long = String(repeating: "ñ", count: 5_000)
        try await link.send(.notification(PhoneNotification(id: "a3", app: long, title: long, text: long)))
        #expect(await shown.next() == PhoneNotification(
            id: "a3", app: String(repeating: "ñ", count: 64), title: String(repeating: "ñ", count: 200),
            text: String(repeating: "ñ", count: 2_000)
        ))

        // An app that does not say its name.
        try await link.send(.notification(PhoneNotification(id: "a4", app: " ", text: "a")))
        #expect(await shown.next() == PhoneNotification(id: "a4", app: "Android", text: "a"))
    }

    @Test(.timeLimit(.minutes(1))) func theIconComesWithTheNotification() async throws {
        let mac = try await Mac()
        let phone = try FakePhone()
        let offer = try await mac.offer()
        let link = try await phone.pair(with: offer)
        var shown = mac.notifications.makeAsyncIterator()

        // It travels before the first notification that names it, and only once.
        try await link.send(.icon(id: "i1", png: Self.png))
        for id in ["a1", "a2"] {
            try await link.send(.notification(PhoneNotification(id: id, app: "Chat", text: "a", iconName: "i1")))
            #expect(await shown.next() == PhoneNotification(id: id, app: "Chat", text: "a", iconName: "i1", icon: Self.png))
        }

        // What is not a PNG, is too big or has a bad name is not kept. The notification is shown anyway.
        try await link.send(.icon(id: "i2", png: Data([0xFF, 0xD8, 0xFF, 1])))
        try await link.send(.icon(id: "i3", png: Self.png + Data(count: AppIcon.limit)))
        try await link.send(.icon(id: "i 4", png: Self.png))
        for name in ["i2", "i3", "i 4", "never"] {
            try await link.send(.notification(PhoneNotification(id: "b", app: "Chat", text: name, iconName: name)))
            let expected: String? = name == "i 4" ? nil : name
            #expect(await shown.next() == PhoneNotification(id: "b", app: "Chat", text: name, iconName: expected))
        }

        // In another session the phone sends it again, so the old one is not used.
        link.close()
        try await mac.wait { $0.connection == .offline }
        let again = try await phone.connect(to: offer)
        try await phone.greet(on: again)
        try await again.send(.notification(PhoneNotification(id: "c", app: "Chat", text: "a", iconName: "i1")))
        #expect(await shown.next() == PhoneNotification(id: "c", app: "Chat", text: "a", iconName: "i1"))
    }

    @Test func onlySomeIconsAreKept() {
        var icons = AppIcons()
        for index in 0...AppIcons.limit {
            icons.keep(AppIcon(id: "i\(index)", png: Self.png)!)
        }
        // The oldest one left, and one that comes again does not push anybody out.
        #expect(icons["i0"] == nil)
        #expect(icons["i1"] != nil)
        icons.keep(AppIcon(id: "i1", png: Self.png)!)
        #expect(icons["i2"] != nil)
        #expect(icons["i\(AppIcons.limit)"] != nil)
    }

    @Test(.timeLimit(.minutes(1))) func whatLeavesThePhoneLeavesTheMac() async throws {
        let mac = try await Mac()
        let link = try await FakePhone().pair(with: mac.offer())
        var gone = mac.withdrawals.makeAsyncIterator()

        try await link.send(.notificationGone(id: "a1"))
        #expect(await gone.next() == .these(["a1"]))
        // That is not a name, so nothing is taken away for it.
        try await link.send(.notificationGone(id: "a/1"))
        try await link.send(.notificationGone(id: "a2"))
        #expect(await gone.next() == .these(["a2"]))

        // When the session starts the phone says which ones it still has.
        try await link.send(.notifications(ids: ["a1", "a 2", "a3"]))
        #expect(await gone.next() == .allBut(["a1", "a3"]))
        try await link.send(.notifications(ids: []))
        #expect(await gone.next() == .allBut([]))
        // That is not a list of notifications.
        try await link.send(.notifications(ids: Array(repeating: "a", count: 501)))

        // A phone that is forgotten takes with it what it said.
        await mac.server.unpair()
        #expect(await gone.next() == .allBut([]))
    }

    @Test(.timeLimit(.minutes(1))) func anAnswerReachesThePhone() async throws {
        var timing = BridgeServer.Timing()
        timing.replyAnswer = .milliseconds(400)
        let mac = try await Mac(timing: timing)
        // Without a phone there is nobody to tell.
        #expect(await mac.server.reply(to: "a1", with: "hola") == false)

        let link = try await FakePhone().pair(with: mac.offer())
        async let given = mac.server.reply(to: "a1", with: "  Voy para allá\n")
        #expect(try await link.receive() == .reply(id: "a1", text: "Voy para allá"))
        try await link.send(.replied(id: "a1"))
        #expect(await given)

        // The phone does not say that it gave it: the notification may be gone.
        async let lost = mac.server.reply(to: "a2", with: "hola")
        #expect(try await link.receive() == .reply(id: "a2", text: "hola"))
        try await link.send(.replied(id: "another"))
        #expect(await lost == false)

        // The answer says which conversation it was written for.
        async let marked = mac.server.reply(to: "a4", with: "hola", chat: "c0ffee")
        #expect(try await link.receive() == .reply(id: "a4", text: "hola", chat: "c0ffee"))
        try await link.send(.replied(id: "a4"))
        #expect(await marked)

        // Nothing to say, or a name that is not one.
        #expect(await mac.server.reply(to: "a1", with: " \n") == false)
        #expect(await mac.server.reply(to: "a 1", with: "hola") == false)
        let long = String(repeating: "ñ", count: 5_000)
        async let cut = mac.server.reply(to: "a3", with: long)
        #expect(try await link.receive() == .reply(id: "a3", text: String(repeating: "ñ", count: 4_000)))
        try await link.send(.replied(id: "a3"))
        #expect(await cut)
    }

    @Test func theMessagesAreTheOnesOfTheProtocol() throws {
        func decode(_ json: String) throws -> Message { try JSONDecoder().decode(Message.self, from: Data(json.utf8)) }
        func encode(_ message: Message) throws -> String {
            let encoder = JSONEncoder()
            encoder.outputFormatting = .sortedKeys
            return String(decoding: try encoder.encode(message), as: UTF8.self)
        }

        let full = PhoneNotification(id: "a1", app: "Chat", title: "Ana", text: "Hola", canReply: true, iconName: "i1")
        #expect(try decode(#"{"type":"notification","id":"a1","app":"Chat","title":"Ana","text":"Hola","reply":true,"icon":"i1"}"#) == .notification(full))
        #expect(try encode(.notification(full)) == #"{"app":"Chat","icon":"i1","id":"a1","reply":true,"text":"Hola","title":"Ana","type":"notification"}"#)
        #expect(try decode(#"{"type":"notification","id":"a1"}"#) == .notification(PhoneNotification(id: "a1", app: "")))
        #expect(try encode(.notification(PhoneNotification(id: "a1", app: "Chat", text: "a"))) == #"{"app":"Chat","id":"a1","text":"a","type":"notification"}"#)
        #expect(throws: DecodingError.self) { try decode(#"{"type":"notification","app":"Chat"}"#) }

        #expect(try decode(#"{"type":"notification_gone","id":"a1"}"#) == .notificationGone(id: "a1"))
        #expect(try encode(.notificationGone(id: "a1")) == #"{"id":"a1","type":"notification_gone"}"#)
        #expect(try decode(#"{"type":"notifications","ids":["a1","a2"]}"#) == .notifications(ids: ["a1", "a2"]))
        #expect(try encode(.notifications(ids: [])) == #"{"ids":[],"type":"notifications"}"#)

        #expect(try decode(#"{"type":"icon","id":"i1","png":"iVBORw0KGgoBAgM="}"#) == .icon(id: "i1", png: Self.png))
        #expect(try encode(.icon(id: "i1", png: Self.png)) == #"{"id":"i1","png":"iVBORw0KGgoBAgM=","type":"icon"}"#)
        // A picture that cannot be read is no reason to end the session.
        #expect(try decode(#"{"type":"icon","id":"i1","png":"not base64!"}"#) == .unknown(type: "icon"))

        #expect(try decode(#"{"type":"reply","id":"a1","text":"Hola"}"#) == .reply(id: "a1", text: "Hola"))
        #expect(try encode(.reply(id: "a1", text: "Hola")) == #"{"id":"a1","text":"Hola","type":"reply"}"#)
        // The mark of the conversation goes with the notification and comes back with the answer.
        #expect(try decode(#"{"type":"notification","id":"a1","text":"a","chat":"c0ffee"}"#)
            == .notification(PhoneNotification(id: "a1", app: "", text: "a", chat: "c0ffee")))
        #expect(try encode(.reply(id: "a1", text: "Hola", chat: "c0ffee")) == #"{"chat":"c0ffee","id":"a1","text":"Hola","type":"reply"}"#)
        #expect(try decode(#"{"type":"replied","id":"a1"}"#) == .replied(id: "a1"))
        #expect(try encode(.replied(id: "a1")) == #"{"id":"a1","type":"replied"}"#)
    }
}
