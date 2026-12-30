import AppKit
import BridgeKit
import Observation

/// Connects the interface with the server.
@MainActor
@Observable
final class BridgeModel {
    private(set) var snapshot: BridgeSnapshot
    @ObservationIgnored private let server: BridgeServer?
    @ObservationIgnored private var notifier: Notifier?
    @ObservationIgnored private var menuBarDrop: MenuBarDrop?

    /// Without a server it shows a fixed state, for previews.
    init(snapshot: BridgeSnapshot = .init(), server: BridgeServer? = nil) {
        self.snapshot = snapshot
        self.server = server
    }

    static func live() -> BridgeModel {
        let folder = URL.applicationSupportDirectory.appending(path: Bundle.main.bundleIdentifier ?? "bridge")
        let server = BridgeServer(
            name: Host.current().localizedName ?? ProcessInfo.processInfo.hostName,
            store: BridgeStore(folder: folder),
            downloads: .downloadsDirectory
        )
        let model = BridgeModel(server: server)
        Task { [weak model] in
            for await snapshot in server.snapshots { model?.show(snapshot) }
        }
        model.notifier = Notifier()
        model.menuBarDrop = MenuBarDrop(
            canDrop: { [weak model] in model?.snapshot.connection == .connected },
            drop: { [weak model] in model?.send($0) }
        )
        Task { await server.start() }
        Task {
            let wakes = NSWorkspace.shared.notificationCenter.notifications(named: NSWorkspace.didWakeNotification)
            for await _ in wakes.map({ _ in () }) { await server.checkConnection(quickly: false) }
        }
        return model
    }

    private func show(_ new: BridgeSnapshot) {
        let old = snapshot
        snapshot = new
        menuBarDrop?.attach()
        notifier?.transfersChanged(from: old.transfers, to: new.transfers, phone: new.phoneName ?? "Android")
    }

    func chooseFiles() {
        let panel = NSOpenPanel()
        panel.allowsMultipleSelection = true
        panel.message = String(localized: "Choose what to send to \(snapshot.phoneName ?? "Android")")
        panel.prompt = String(localized: "Send")
        NSApplication.shared.activate()
        Task {
            if await panel.begin() == .OK { send(panel.urls) }
        }
    }

    /// Someone is looking, so what the menu says must be true.
    func menuOpened() { perform { await $0.checkConnection(quickly: true) } }
    func pair() { perform { await $0.offerPairing() } }
    func cancelPairing() { perform { await $0.cancelPairing() } }
    func ring() { perform { await $0.ring() } }
    func stopRinging() { perform { await $0.stopRinging() } }
    func unpair() { perform { await $0.unpair() } }
    func send(_ files: [URL]) { perform { await $0.send(files) } }
    func cancel(_ transfer: Transfer) { perform { await $0.cancelTransfer(transfer.id) } }
    func dismiss(_ transfer: Transfer) { perform { await $0.dismissTransfer(transfer.id) } }

    private func perform(_ action: @escaping @Sendable (BridgeServer) async -> Void) {
        guard let server else { return }
        Task { await action(server) }
    }
}

enum AppName {
    /// The visible name, which comes from `Config/App.xcconfig`.
    static var current: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String ?? ProcessInfo.processInfo.processName
    }
}
