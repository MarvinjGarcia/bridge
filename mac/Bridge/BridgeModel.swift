import AppKit
import BridgeKit
import Observation

/// Connects the interface with the server.
@MainActor
@Observable
final class BridgeModel {
    private(set) var snapshot: BridgeSnapshot
    @ObservationIgnored private var server: BridgeServer?
    @ObservationIgnored private var notifier: Notifier?
    @ObservationIgnored private var menuBarDrop: MenuBarDrop?
    @ObservationIgnored private var clipboard: Clipboard?
    @ObservationIgnored private let announcer = Announcer()

    /// Whether what is copied on this Mac goes to the phone.
    var sharesClipboard = UserDefaults.standard.object(forKey: "sharesClipboard") as? Bool ?? true {
        didSet {
            UserDefaults.standard.set(sharesClipboard, forKey: "sharesClipboard")
            watchClipboard()
        }
    }
    private(set) var canReadClipboard = true
    /// macOS does not let the app notify, so codes and received files go unnoticed.
    private(set) var notificationsDenied: Bool
    /// Called once, with the first thing the server knows: whether there is a phone.
    @ObservationIgnored var whenReady: ((BridgeSnapshot.Connection) -> Void)?

    /// Until it has a server it shows a fixed state, which is enough for previews.
    init(snapshot: BridgeSnapshot = .init(), notificationsDenied: Bool = false) {
        self.snapshot = snapshot
        self.notificationsDenied = notificationsDenied
    }

    static func live() -> BridgeModel {
        let folder = URL.applicationSupportDirectory.appending(path: Bundle.main.bundleIdentifier ?? "bridge")
        let model = BridgeModel()
        let server = BridgeServer(
            name: Host.current().localizedName ?? ProcessInfo.processInfo.hostName,
            store: BridgeStore(folder: folder),
            downloads: .downloadsDirectory,
            desk: Desk(
                copy: { [weak model] in await model?.clipboard?.write($0) },
                copyImage: { [weak model] image in
                    // Opening it is the proof that it is an image, and it takes a moment.
                    guard let forms = await Task.detached(operation: { Clipboard.forms(of: image) }).value else { return false }
                    return await model?.clipboard?.write(forms) ?? false
                },
                showCode: { [weak model] in await model?.notifier?.show(code: $0) },
                announce: { [weak model] in await model?.announcer.announce($0) },
                open: { [weak model] in await model?.receive(page: $0) },
                notify: { [weak model] in await model?.notifier?.show($0) },
                withdraw: { [weak model] in await model?.notifier?.withdraw($0) }
            )
        )
        model.server = server
        Task { [weak model] in
            for await snapshot in server.snapshots { model?.show(snapshot) }
        }
        model.notifier = Notifier(
            copy: { [weak model] in model?.clipboard?.write($0) },
            reply: { [weak server] id, text, chat in await server?.reply(to: id, with: text, chat: chat) ?? false }
        )
        model.checkNotifications()
        model.menuBarDrop = MenuBarDrop(
            canDrop: { [weak model] in model?.snapshot.connection == .connected },
            drop: { [weak model] in model?.send($0) },
            open: { [weak model] in model?.open($0) }
        )
        model.clipboard = Clipboard(
            onCopy: { [weak model] clip in model?.perform { await $0.share(clip) } },
            onCopyImage: { [weak model] image in model?.perform { await $0.share(image: image) } }
        )
        Task { await server.start() }
        Task {
            let wakes = NSWorkspace.shared.notificationCenter.notifications(named: NSWorkspace.didWakeNotification)
            for await _ in wakes.map({ _ in () }) {
                // The phone may have given up on this Mac while it slept.
                await server.woke()
                await server.checkConnection(quickly: false)
            }
        }
        // macOS waits for whoever listens to this before it sleeps, so the notice has time to leave.
        // It is the only thing here that holds the main thread, and it lets go after a second.
        NSWorkspace.shared.notificationCenter.addObserver(
            forName: NSWorkspace.willSleepNotification, object: nil, queue: nil
        ) { _ in
            let told = DispatchSemaphore(value: 0)
            Task.detached {
                await server.sleep()
                told.signal()
            }
            _ = told.wait(timeout: .now() + .seconds(1))
        }
        return model
    }

    private func show(_ new: BridgeSnapshot) {
        let old = snapshot
        snapshot = new
        if new.connection != .starting, let ready = whenReady {
            whenReady = nil
            ready(new.connection)
        }
        menuBarDrop?.attach()
        if new.connection != old.connection { watchClipboard() }
        notifier?.transfersChanged(from: old.transfers, to: new.transfers, phone: new.phoneName ?? "Android")
    }

    private func watchClipboard() {
        clipboard?.watch(sharesClipboard && snapshot.connection == .connected)
    }

    func chooseFiles() {
        let panel = NSOpenPanel()
        panel.allowsMultipleSelection = true
        panel.canChooseDirectories = true
        panel.message = String(localized: "Choose what to send to \(snapshot.phoneName ?? "Android")")
        panel.prompt = String(localized: "Send")
        NSApplication.shared.activate()
        Task {
            if await panel.begin() == .OK { send(panel.urls) }
        }
    }

    /// Someone is looking, so what the menu says must be true.
    func menuOpened() {
        canReadClipboard = clipboard?.isReadable ?? true
        checkNotifications()
        perform { await $0.checkConnection(quickly: true) }
    }
    /// A page that the phone sent. With the screen locked nobody asked this Mac for anything, and
    /// whoever is in front of it may not be its owner, so the page waits in a notification.
    private func receive(page: URL) async -> Opening? {
        guard Notifier.isScreenLocked else { return await Browser.open(page) ? .opened : nil }
        guard let notifier, await !notifier.isDenied else { return nil }
        notifier.show(page: page, from: snapshot.phoneName ?? "Android")
        return .kept
    }

    private func checkNotifications() {
        Task { notificationsDenied = await notifier?.isDenied ?? false }
    }

    func pair() { perform { await $0.offerPairing() } }
    func cancelPairing() { perform { await $0.cancelPairing() } }
    func ring() { perform { await $0.ring() } }
    func stopRinging() { perform { await $0.stopRinging() } }
    func press(_ key: MusicKey) { perform { await $0.press(key) } }
    func unpair() { perform { await $0.unpair() } }
    func send(_ files: [URL]) { perform { await $0.send(files) } }
    func open(_ page: WebLink) { perform { await $0.open(page) } }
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
