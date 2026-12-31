import Foundation

/// Moves the content of the files through a connection.
enum FilePump {
    enum Event: Sendable {
        case started(name: String)
        case moved(Int64)
        case saved(URL)
    }

    typealias Report = @Sendable (Event) async -> Void

    /// How much arrives between two looks at the room that is left.
    private static let roomEvery = 8 * 1_048_576

    static func send(_ files: [Outgoing], over link: Link, report: @escaping Report) async throws {
        var meter = Meter(report: report)
        for file in files {
            if let content = file.content {
                try await link.send(.file(name: file.url.lastPathComponent, size: file.size))
                for start in stride(from: 0, to: content.count, by: Link.chunk) {
                    try await link.send(chunk: content[start..<min(start + Link.chunk, content.count)])
                    await meter.add(min(Link.chunk, content.count - start))
                }
                try await link.send(chunk: Data())
                continue
            }
            let input = try reading { try FileHandle(forReadingFrom: file.url) }
            defer { try? input.close() }
            let size = try reading {
                let end = try input.seekToEnd()
                try input.seek(toOffset: 0)
                return Int64(end)
            }
            // macOS may keep accents as separate characters, which looks wrong on other systems.
            let name = file.url.lastPathComponent.precomposedStringWithCanonicalMapping
            await report(.started(name: name))
            try await link.send(.file(name: name, size: size, folder: file.folder))
            while let data = try reading({ try input.read(upToCount: Link.chunk) }), !data.isEmpty {
                try await link.send(chunk: data)
                await meter.add(data.count)
            }
            try await link.send(chunk: Data())
        }
        await meter.flush()
        guard try await link.receive() == .received else { throw Transfer.Failure.interrupted }
    }

    static func receive(_ count: Int, into inbox: Inbox, from link: Link, report: @escaping Report) async throws {
        var meter = Meter(report: report)
        var unchecked = 0
        for _ in 0..<count {
            // The phone has no way to send a folder, so here every file goes to the same place.
            guard case .file(let name, _, _) = try await link.receive() else { throw Transfer.Failure.interrupted }
            await report(.started(name: Inbox.safeName(name)))
            let (draft, output) = try saving { try inbox.newDraft() }
            do {
                while let data = try await link.receiveChunk() {
                    try saving { try output.write(contentsOf: data) }
                    await meter.add(data.count)
                    // The size the phone announced is only its word, so the room is looked at again
                    // on the way. Otherwise a file with no end would fill the disk.
                    unchecked += data.count
                    if unchecked >= roomEvery {
                        unchecked = 0
                        guard inbox.hasRoom(for: 0) else { throw Transfer.Failure.noSpace }
                    }
                }
                let place = try saving {
                    try output.close()
                    return try inbox.keep(draft, as: name)
                }
                await report(.saved(place))
            } catch {
                try? output.close()
                try? FileManager.default.removeItem(at: draft)
                throw error
            }
        }
        await meter.flush()
        try await link.send(.received)
    }

    /// One file that stays in memory, for the clipboard. More than the limit ends it.
    static func receiveOne(atMost limit: Int, from link: Link, report: @escaping Report) async throws -> Data {
        guard case .file = try await link.receive() else { throw Transfer.Failure.interrupted }
        var content = Data()
        while let data = try await link.receiveChunk() {
            guard content.count + data.count <= limit else { throw Transfer.Failure.interrupted }
            content.append(data)
            await report(.moved(Int64(data.count)))
        }
        return content
    }

    private static func reading<T>(_ work: () throws -> T) throws -> T {
        do { return try work() } catch { throw Transfer.Failure.cannotRead }
    }

    private static func saving<T>(_ work: () throws -> T) throws -> T {
        do {
            return try work()
        } catch let error as NSError {
            let reason = (error.userInfo[NSUnderlyingErrorKey] as? NSError) ?? error
            let full = (error as? CocoaError)?.code == .fileWriteOutOfSpace
                || (reason.domain == NSPOSIXErrorDomain && reason.code == Int(ENOSPC))
            throw full ? Transfer.Failure.noSpace : .cannotSave
        }
    }

    /// Adds up what moved and tells it ten times per second at most.
    private struct Meter {
        let report: Report
        var pending: Int64 = 0
        var last: ContinuousClock.Instant?

        mutating func add(_ bytes: Int) async {
            pending += Int64(bytes)
            if let last, last.duration(to: .now) < .milliseconds(100) { return }
            await flush()
        }

        mutating func flush() async {
            await report(.moved(pending))
            pending = 0
            last = .now
        }
    }
}
