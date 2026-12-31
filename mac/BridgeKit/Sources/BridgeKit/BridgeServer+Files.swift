import Foundation

/// Files travel in connections of their own, so the session keeps answering in the meantime.
extension BridgeServer {
    private static let incomingLimit = 4
    /// The most files in a transfer, which is also what the phone accepts.
    static let countLimit = 10_000

    // MARK: Actions

    /// Offers the files to the phone, which comes for them at once. A folder goes with everything
    /// it has inside.
    public func send(_ items: [URL]) async {
        guard session != nil, let first = items.first else { return }
        // Looking inside a large folder takes a while, and the server has to go on answering.
        let files = await Task.detached { Outgoing.inside(items, atMost: Self.countLimit) }.value
        guard let session, files?.isEmpty != true else { return }
        var transfer = Transfer(
            id: UUID().uuidString.lowercased(),
            direction: .outgoing,
            count: files?.count ?? 0,
            bytes: files?.reduce(0) { $0 + $1.size },
            name: first.lastPathComponent,
            state: .waiting
        )
        guard let files else {
            transfer.state = .failed(.tooMany)
            var next = snapshot
            next.transfers.removeAll { !$0.isActive }
            next.transfers.append(transfer)
            snapshot = next
            return
        }
        outbox[transfer.id] = files
        snapshot.transfers.append(transfer)
        do {
            try await session.link.send(.offer(id: transfer.id, count: transfer.count, bytes: transfer.bytes))
            try await Task.sleep(for: timing.offerAnswer)
        } catch {
            session.link.close()
        }
        if outbox.removeValue(forKey: transfer.id) != nil { finish(transfer.id, .failed(.noAnswer)) }
    }

    public func cancelTransfer(_ id: String) async {
        guard snapshot.transfers.contains(where: { $0.id == id && $0.isActive }) else { return }
        await abandon(id, .cancelled, reason: nil)
    }

    public func cancelEverything() async {
        for transfer in snapshot.transfers where transfer.isActive { await cancelTransfer(transfer.id) }
    }

    /// Takes a finished transfer off the list.
    public func dismissTransfer(_ id: String) {
        snapshot.transfers.removeAll { $0.id == id && !$0.isActive }
    }

    /// For when there is nobody to tell.
    func cancelAllTransfers() {
        for transfer in snapshot.transfers where transfer.isActive { stop(transfer.id, .cancelled) }
    }

    // MARK: Connections

    /// The phone comes for the files of an offer.
    func deliver(_ id: String, over link: Link) async {
        guard let files = outbox.removeValue(forKey: id) else {
            try? await link.send(.error(code: "gone"))
            return
        }
        change(id) { $0.state = .moving }
        await carry(id, over: link) { report in
            try await FilePump.send(files, over: link, report: report)
        }
    }

    /// The phone brings files.
    func collect(_ id: String, count: Int, bytes: Int64?, over link: Link) async {
        let incoming = snapshot.transfers.filter { $0.direction == .incoming && $0.isActive }
        guard !id.isEmpty, id.count <= 64, (1...Self.countLimit).contains(count), bytes ?? 0 >= 0,
              incoming.count < Self.incomingLimit, !snapshot.transfers.contains(where: { $0.id == id })
        else {
            try? await link.send(.error(code: "refused"))
            return
        }
        snapshot.transfers.append(Transfer(id: id, direction: .incoming, count: count, bytes: bytes))
        guard inbox.hasRoom(for: bytes ?? 0) else {
            try? await link.send(.error(code: Transfer.Failure.noSpace.code))
            finish(id, .failed(.noSpace))
            return
        }
        let inbox = inbox
        await carry(id, over: link) { report in
            try await link.send(.go)
            try await FilePump.receive(count, into: inbox, from: link, report: report)
        }
    }

    /// The phone brings an image for the clipboard. It does not show as a transfer: copying is not
    /// something to keep an eye on.
    func collectPicture(_ id: String, bytes: Int64, over link: Link) async {
        guard !id.isEmpty, id.count <= 64, (1...Int64(Picture.limit)).contains(bytes), carriers[id] == nil,
              !takingPicture
        else {
            try? await link.send(.error(code: "refused"))
            return
        }
        takingPicture = true
        defer { takingPicture = false }
        let copy = desk.copyImage
        await carry(id, over: link) { report in
            try await link.send(.go)
            let image = try await FilePump.receiveOne(atMost: Picture.limit, from: link, report: report)
            guard Picture.isOne(image), await copy(image) else { throw Transfer.Failure.cannotSave }
            try await link.send(.received)
        }
    }

    /// The phone cancelled, or could not go on.
    func transferEnded(_ id: String, reason: String?) {
        stop(id, reason.map { .failed(.init(code: $0)) } ?? .cancelled)
    }

    private func carry(_ id: String, over link: Link, _ work: (@escaping FilePump.Report) async throws -> Void) async {
        carriers[id] = Carrier(link: link)
        let activity = ProcessInfo.processInfo.beginActivity(options: .userInitiated, reason: "Moving files")
        let watchdog = Task {
            while !Task.isCancelled {
                try await Task.sleep(for: timing.stalled / 4, clock: .suspending)
                guard let carrier = carriers[id] else { return }
                if carrier.lastMoved.duration(to: .now) > timing.stalled { return link.close() }
            }
        }
        defer {
            watchdog.cancel()
            carriers[id] = nil
            ProcessInfo.processInfo.endActivity(activity)
        }

        do {
            try await work { [weak self] in await self?.update(id, with: $0) }
            finish(id, .done)
        } catch let failure as Transfer.Failure where failure != .interrupted {
            await abandon(id, .failed(failure), reason: failure.code)
        } catch {
            // If the phone had a reason to leave, it says so in the session, which may take a moment.
            try? await Task.sleep(for: .milliseconds(500))
            finish(id, .failed(.interrupted))
        }
    }

    // MARK: State

    private func update(_ id: String, with event: FilePump.Event) {
        carriers[id]?.lastMoved = .now
        // With the network this busy an answer to a ping may be late, but the phone is there.
        session?.lastHeard = .now
        change(id) {
            switch event {
            case .started(let name): $0.name = name
            case .moved(let bytes): $0.moved += bytes
            case .saved(let file): $0.saved.append(file)
            }
        }
    }

    /// Stops a transfer and tells the phone why, first of all, so that it does not see just a cut.
    private func abandon(_ id: String, _ state: Transfer.State, reason: String?) async {
        try? await session?.link.send(.cancel(id: id, reason: reason))
        stop(id, state)
    }

    private func stop(_ id: String, _ state: Transfer.State) {
        outbox[id] = nil
        finish(id, state)
        carriers[id]?.link.close()
    }

    private func finish(_ id: String, _ state: Transfer.State) {
        guard snapshot.transfers.contains(where: { $0.id == id && $0.isActive }) else { return }
        var next = snapshot
        // Of the finished ones, only the last is worth showing.
        next.transfers.removeAll { !$0.isActive }
        if let index = next.transfers.firstIndex(where: { $0.id == id }) { next.transfers[index].state = state }
        snapshot = next
    }

    private func change(_ id: String, _ edit: (inout Transfer) -> Void) {
        guard let index = snapshot.transfers.firstIndex(where: { $0.id == id && $0.isActive }) else { return }
        edit(&snapshot.transfers[index])
    }
}
