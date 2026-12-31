import Foundation
import Testing
@testable import BridgeKit

@Suite struct FileTests {
    private static let photo = Data((0..<3_000_000).map { UInt8(truncatingIfNeeded: $0 &* 31 >> 3) })

    // MARK: From the phone

    @Test func filesFromThePhoneArriveWhole() async throws {
        let (mac, phone, offer, session) = try await paired()
        defer { session.close() }

        let link = try await phone.connect(to: offer)
        try await link.send(.push(id: "a", count: 3, bytes: Int64(Self.photo.count) + 5))
        #expect(try await link.receive() == .go)
        try await phone.write("foto ñ.jpg", Self.photo, on: link)
        try await phone.write("empty.txt", Data(), on: link)
        try await phone.write("foto ñ.jpg", Data("other".utf8), on: link)
        #expect(try await link.receive() == .received)

        let done = try await mac.wait { $0.transfers.first?.state == .done }.transfers[0]
        #expect(done.saved.map(\.lastPathComponent) == ["foto ñ.jpg", "empty.txt", "foto ñ 2.jpg"])
        #expect(try done.saved.map { try Data(contentsOf: $0) } == [Self.photo, Data(), Data("other".utf8)])
        #expect(done.moved == Int64(Self.photo.count) + 5 && done.progress == 1)
        #expect(try mac.leftovers() == [])
    }

    @Test func aFileCutHalfwayLeavesNothing() async throws {
        let (mac, phone, offer, session) = try await paired()
        defer { session.close() }

        let link = try await phone.connect(to: offer)
        try await link.send(.push(id: "a", count: 1, bytes: 100))
        #expect(try await link.receive() == .go)
        try await link.send(.file(name: "half.bin", size: 100))
        try await link.send(chunk: Data(count: 50))
        try await mac.wait { $0.transfers.first?.name == "half.bin" }
        link.close()

        try await mac.wait { $0.transfers.first?.state == .failed(.interrupted) }
        #expect(try mac.downloads() == [])
        #expect(try mac.leftovers() == [])
        #expect(try await mac.wait { _ in true }.connection == .connected)
    }

    @Test func thePhoneCanCancelAndSayWhy() async throws {
        let (mac, phone, offer, session) = try await paired()
        defer { session.close() }

        for (id, reason, state) in [
            ("a", nil, Transfer.State.cancelled), ("b", "cannot_read", .failed(.cannotRead)),
        ] {
            let link = try await phone.connect(to: offer)
            try await link.send(.push(id: id, count: 1, bytes: nil))
            #expect(try await link.receive() == .go)
            try await session.send(.cancel(id: id, reason: reason))
            try await mac.wait { $0.transfers.last?.id == id && $0.transfers.last?.state == state }
            await #expect(throws: (any Error).self) { try await link.receive() }
        }
        #expect(try mac.downloads() == [])
    }

    @Test func aStalledTransferEnds() async throws {
        var timing = BridgeServer.Timing()
        timing.stalled = .seconds(1)
        let (mac, phone, offer, session) = try await paired(timing: timing)
        defer { session.close() }

        let link = try await phone.connect(to: offer)
        try await link.send(.push(id: "a", count: 1, bytes: 100))
        #expect(try await link.receive() == .go)
        try await mac.wait { $0.transfers.first?.state == .failed(.interrupted) }
        await #expect(throws: (any Error).self) { try await link.receive() }
    }

    @Test func whatDoesNotFitIsRefusedAtOnce() async throws {
        let (mac, phone, offer, session) = try await paired()
        defer { session.close() }

        let link = try await phone.connect(to: offer)
        try await link.send(.push(id: "a", count: 1, bytes: .max / 2))
        #expect(try await link.receive() == .error(code: "no_space"))
        try await mac.wait { $0.transfers.first?.state == .failed(.noSpace) }
    }

    @Test func nonsenseIsRefused() async throws {
        let (mac, phone, offer, session) = try await paired()
        defer { session.close() }
        for message in [
            Message.push(id: "", count: 1, bytes: nil), .push(id: "a", count: 0, bytes: nil),
            .push(id: "a", count: 1, bytes: -1), .push(id: "a", count: .max, bytes: nil),
            .push(id: String(repeating: "a", count: 65), count: 1, bytes: nil),
        ] {
            let link = try await phone.connect(to: offer)
            try await link.send(message)
            #expect(try await link.receive() == .error(code: "refused"))
        }
        #expect(try await mac.wait { _ in true }.transfers.isEmpty)
    }

    @Test func aPieceThatIsTooLongEndsTheTransfer() async throws {
        let (mac, phone, offer, session) = try await paired()
        defer { session.close() }
        let link = try await phone.connect(to: offer)
        try await link.send(.push(id: "a", count: 1, bytes: nil))
        #expect(try await link.receive() == .go)
        try await link.send(.file(name: "big", size: nil))
        try? await link.send(chunk: Data(count: Link.chunkLimit + 1))
        try await mac.wait { $0.transfers.first?.state == .failed(.interrupted) }
        #expect(try mac.leftovers() == [])
    }

    // MARK: From the Mac

    @Test func filesFromTheMacArriveWhole() async throws {
        let (mac, phone, offer, session) = try await paired()
        defer { session.close() }
        // The accent goes as a separate character, as some programs write it.
        let files = [try mac.file("cancio\u{301}n.mp3", Self.photo), try mac.file("empty.txt", Data())]

        let sending = Task { await mac.server.send(files) }
        defer { sending.cancel() }
        guard case .offer(let id, 2, let bytes) = try await session.receive() else { throw LinkError.closed }
        #expect(bytes == Int64(Self.photo.count))
        try await mac.wait { $0.transfers.first?.state == .waiting }

        let link = try await phone.connect(to: offer)
        try await link.send(.pull(id: id))
        let (first, second) = (try await phone.read(from: link), try await phone.read(from: link))
        #expect(first.name.unicodeScalars.elementsEqual("canción.mp3".unicodeScalars) && first.content == Self.photo)
        #expect(second.name == "empty.txt" && second.content.isEmpty)
        try await mac.wait { $0.transfers.first?.state == .moving }
        try await link.send(.received)
        try await mac.wait { $0.transfers.first?.state == .done && $0.transfers.first?.progress == 1 }
    }

    @Test func aFolderTravelsWithEverythingInside() async throws {
        let (mac, phone, offer, session) = try await paired()
        defer { session.close() }
        // The accent goes as a separate character, as the Finder writes it.
        let trip = mac.folder.appending(path: "Viaje a Leo\u{301}n")
        let files = FileManager.default
        try files.createDirectory(at: trip.appending(path: "día 1/fotos"), withIntermediateDirectories: true)
        try files.createDirectory(at: trip.appending(path: "empty"), withIntermediateDirectories: true)
        try Data("a".utf8).write(to: trip.appending(path: "notes.txt"))
        try Self.photo.write(to: trip.appending(path: "día 1/fotos/one.jpg"))
        try Data("secret".utf8).write(to: trip.appending(path: ".hidden"))
        try files.createSymbolicLink(at: trip.appending(path: "link.txt"), withDestinationURL: mac.folder.appending(path: "bridge.json"))
        let loose = try mac.file("loose.txt", Data("b".utf8))

        let sending = Task { await mac.server.send([trip, loose]) }
        defer { sending.cancel() }
        guard case .offer(let id, 3, let bytes) = try await session.receive() else { throw LinkError.closed }
        #expect(bytes == Int64(Self.photo.count) + 2)
        #expect(try await mac.wait { !$0.transfers.isEmpty }.transfers.first?.name == trip.lastPathComponent)

        let link = try await phone.connect(to: offer)
        try await link.send(.pull(id: id))
        // Where each one goes. The loose file goes nowhere in particular.
        var arrived: [String: String] = [:]
        for _ in 0..<3 {
            let file = try await phone.readInFolder(from: link)
            arrived[file.name] = file.folder ?? "-"
        }
        try await link.send(.received)
        #expect(arrived == ["notes.txt": "Viaje a León", "one.jpg": "Viaje a León/día 1/fotos", "loose.txt": "-"])
        #expect(arrived["notes.txt"]?.unicodeScalars.count == "Viaje a León".unicodeScalars.count)
        try await mac.wait { $0.transfers.first?.state == .done }
    }

    @Test func aFolderWithTooManyFilesDoesNotLeave() throws {
        let folder = FileManager.default.temporaryDirectory.appending(path: "bridge-\(UUID().uuidString)/many")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        for name in ["a", "b", "c"] { try Data().write(to: folder.appending(path: name)) }
        #expect(Outgoing.inside([folder], atMost: 3)?.count == 3)
        #expect(Outgoing.inside([folder], atMost: 2) == nil)
        #expect(Outgoing.inside([folder.appending(path: "a"), folder.appending(path: "b")], atMost: 1) == nil)
        #expect(Outgoing.inside([], atMost: 1) == [])
    }

    @Test func anOfferNobodyAnswersExpires() async throws {
        var timing = BridgeServer.Timing()
        timing.offerAnswer = .milliseconds(200)
        let (mac, phone, offer, session) = try await paired(timing: timing)
        defer { session.close() }

        await mac.server.send([try mac.file("a.txt", Data("a".utf8))])
        guard case .offer(let id, 1, 1) = try await session.receive() else { throw LinkError.closed }
        try await mac.wait { $0.transfers.first?.state == .failed(.noAnswer) }

        let late = try await phone.connect(to: offer)
        try await late.send(.pull(id: id))
        #expect(try await late.receive() == .error(code: "gone"))
    }

    @Test func theMacCanCancel() async throws {
        let (mac, phone, offer, session) = try await paired()
        defer { session.close() }
        let file = try mac.file("big.bin", Data(count: 60_000_000))
        let sending = Task { await mac.server.send([file]) }
        defer { sending.cancel() }
        guard case .offer(let id, _, _) = try await session.receive() else { throw LinkError.closed }
        let link = try await phone.connect(to: offer)
        try await link.send(.pull(id: id))
        _ = try await link.receive()
        try await mac.wait { ($0.transfers.first?.moved ?? 0) > 0 }

        await mac.server.cancelTransfer(id)
        #expect(try await session.receive() == .cancel(id: id, reason: nil))
        try await mac.wait { $0.transfers.first?.state == .cancelled }
        await #expect(throws: (any Error).self) { while try await link.receiveChunk() != nil {} }

        await mac.server.dismissTransfer(id)
        try await mac.wait { $0.transfers.isEmpty }
    }

    @Test func aFileThatCannotBeReadIsReported() async throws {
        let (mac, phone, offer, session) = try await paired()
        defer { session.close() }
        let sending = Task { await mac.server.send([mac.folder.appending(path: "missing.txt")]) }
        defer { sending.cancel() }
        guard case .offer(let id, _, _) = try await session.receive() else { throw LinkError.closed }
        let link = try await phone.connect(to: offer)
        try await link.send(.pull(id: id))
        #expect(try await session.receive() == .cancel(id: id, reason: "cannot_read"))
        try await mac.wait { $0.transfers.first?.state == .failed(.cannotRead) }
    }

    // MARK: Who can

    @Test func anotherPhoneCannotSendNorTake() async throws {
        let (mac, _, offer, session) = try await paired()
        defer { session.close() }
        let sending = Task { await mac.server.send([try mac.file("secret.txt", Data("a".utf8))]) }
        defer { sending.cancel() }
        guard case .offer(let id, _, _) = try await session.receive() else { throw LinkError.closed }

        let intruder = try FakePhone(name: "Intruder")
        for message in [Message.pull(id: id), .push(id: "x", count: 1, bytes: 1)] {
            let link = try await intruder.connect(to: offer)
            try await link.send(message)
            #expect(try await link.receive() == .error(code: "not_paired"))
        }
        #expect(try await mac.wait { _ in true }.transfers.map(\.state) == [.waiting])
    }

    @Test func unpairingStopsWhatIsMoving() async throws {
        let (mac, phone, offer, session) = try await paired()
        let link = try await phone.connect(to: offer)
        try await link.send(.push(id: "a", count: 1, bytes: 100))
        #expect(try await link.receive() == .go)
        try await session.send(.unpair)
        try await mac.wait { $0.connection == .notPaired && $0.transfers.first?.state == .cancelled }
        await #expect(throws: (any Error).self) { try await link.receive() }
    }

    @Test func theAppForgetsWhatWasHalfway() async throws {
        let (mac, _, _, session) = try await paired()
        session.close()
        let drafts = mac.folder.appending(path: "incoming")
        try FileManager.default.createDirectory(at: drafts, withIntermediateDirectories: true)
        try Data("half".utf8).write(to: drafts.appending(path: "draft"))
        let again = try await Mac(folder: mac.folder)
        try await again.wait { $0.connection == .offline }
        #expect(try again.leftovers() == [])
    }

    @Test(arguments: [
        ("photo.jpg", "photo.jpg"), ("../../.ssh/config", "_.._.ssh_config"), ("/etc/passwd", "_etc_passwd"),
        (".bashrc", "bashrc"), ("..", "File"), ("", "File"), ("  a.txt ", "a.txt"), ("a:b\\c\n.txt", "a_b_c_.txt"),
        ("evil\u{202E}gpj.exe", "evil_gpj.exe"), ("sin extensión", "sin extensión"),
    ])
    func namesAreHarmless(name: String, expected: String) {
        #expect(Inbox.safeName(name) == expected)
    }

    @Test func aLongNameKeepsItsExtension() {
        let name = Inbox.safeName(String(repeating: "ñ", count: 300) + ".jpeg")
        #expect(name.utf8.count <= 240 && name.hasSuffix("ñ.jpeg"))
        #expect(Inbox.safeName("a." + String(repeating: "x", count: 300)).utf8.count <= 240)
    }

    private func paired(
        timing: BridgeServer.Timing = .init()
    ) async throws -> (mac: Mac, phone: FakePhone, offer: PairingOffer, session: Link) {
        let mac = try await Mac(timing: timing)
        let phone = try FakePhone()
        let offer = try await mac.offer()
        let session = try await phone.pair(with: offer)
        try await mac.wait { $0.connection == .connected }
        return (mac, phone, offer, session)
    }
}

private extension FakePhone {
    func write(_ name: String, _ content: Data, on link: Link) async throws {
        try await link.send(.file(name: name, size: Int64(content.count)))
        for start in stride(from: 0, to: content.count, by: 100_000) {
            try await link.send(chunk: content[start..<min(start + 100_000, content.count)])
        }
        try await link.send(chunk: Data())
    }

    func read(from link: Link) async throws -> (name: String, content: Data) {
        let file = try await readInFolder(from: link)
        return (file.name, file.content)
    }

    func readInFolder(from link: Link) async throws -> (name: String, folder: String?, content: Data) {
        guard case .file(let name, _, let folder) = try await link.receive() else { throw LinkError.closed }
        var content = Data()
        while let chunk = try await link.receiveChunk() { content += chunk }
        return (name, folder, content)
    }
}

extension Mac {
    func file(_ name: String, _ content: Data) throws -> URL {
        let place = folder.appending(path: name)
        try content.write(to: place)
        return place
    }

    func downloads() throws -> [String] { try list("downloads") }
    func leftovers() throws -> [String] { try list("incoming") }

    private func list(_ name: String) throws -> [String] {
        let path = folder.appending(path: name).path
        return FileManager.default.fileExists(atPath: path) ? try FileManager.default.contentsOfDirectory(atPath: path) : []
    }
}
