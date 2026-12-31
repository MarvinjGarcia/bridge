import AppKit
import BridgeKit
import OSLog
import UserNotifications

/// Tells what happened with the files and shows the codes and the notifications of the phone,
/// because the menu is usually closed.
@MainActor
final class Notifier: NSObject, UNUserNotificationCenterDelegate {
    private nonisolated static let paths = "paths"
    private nonisolated static let code = "code"
    /// The notifications of the phone: their category, and the key and the start of their names.
    private nonisolated static let phone = "phone"
    private nonisolated static let answerable = "phone.reply"
    private nonisolated static let title = "title"
    private nonisolated static let chat = "chat"
    private nonisolated static let page = "page"
    private let center = UNUserNotificationCenter.current()
    private let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "bridge", category: "notifications")
    private let copy: (Clip) -> Void
    private let reply: (String, String, String?) async -> Bool
    private var forgetting: Task<Void, Never>?

    /// `copy` puts in the clipboard the code the user chooses. `reply` answers a notification of the
    /// phone, by its name and the mark of its conversation, and says whether the phone took the answer.
    init(copy: @escaping (Clip) -> Void, reply: @escaping (String, String, String?) async -> Bool) {
        self.copy = copy
        self.reply = reply
        super.init()
        center.delegate = self
        let button = UNNotificationAction(identifier: Self.code, title: String(localized: "Copy"))
        let answer = UNTextInputNotificationAction(
            identifier: Self.answerable, title: String(localized: "Reply"), options: [],
            textInputButtonTitle: String(localized: "Send"), textInputPlaceholder: String(localized: "Message")
        )
        center.setNotificationCategories([
            UNNotificationCategory(identifier: Self.code, actions: [button], intentIdentifiers: []),
            UNNotificationCategory(identifier: Self.answerable, actions: [answer], intentIdentifiers: []),
        ])
    }

    /// The user turned the notifications of the app off, or did not answer when macOS asked. Then
    /// nothing is shown and nothing fails, so someone has to say it.
    var isDenied: Bool {
        get async { await center.notificationSettings().authorizationStatus == .denied }
    }

    /// Whoever asked for the code is not in front of a locked Mac, but someone else could be.
    func show(code: String) {
        guard !Self.isScreenLocked else { return }
        let content = UNMutableNotificationContent()
        content.title = String(localized: "Code \(code)")
        content.body = String(localized: "Click to copy it.")
        content.sound = .default
        content.categoryIdentifier = Self.code
        content.userInfo = [Self.code: code]
        post(content, id: Self.code)
        // Codes do not last long, and they should not stay in the list of notifications.
        forgetting?.cancel()
        forgetting = Task { [weak self] in
            do { try await Task.sleep(for: .seconds(180)) } catch { return }
            self?.forgetCode()
        }
    }

    private func forgetCode() {
        center.removeDeliveredNotifications(withIdentifiers: [Self.code])
    }

    /// Shows what an app of the phone says. With the Mac locked, macOS shows it or not as its owner
    /// chose for every other notification.
    func show(_ notification: PhoneNotification) {
        let content = UNMutableNotificationContent()
        // First who writes, when the phone says it, and under it the app.
        content.title = notification.title ?? notification.app
        if notification.title != nil { content.subtitle = notification.app }
        content.body = notification.text ?? ""
        content.sound = .default
        content.threadIdentifier = "\(Self.phone).\(notification.app)"
        if notification.canReply { content.categoryIdentifier = Self.answerable }
        content.userInfo = [Self.phone: notification.id, Self.title: content.title]
        // The answer goes back with the mark of what was on screen when it was written.
        if let chat = notification.chat { content.userInfo[Self.chat] = chat }
        if let icon = notification.icon, let picture = Self.attachment(of: icon) { content.attachments = [picture] }
        post(content, id: Self.name(of: notification.id))
    }

    /// A page that arrived while this Mac was locked. It opens when its owner asks for it.
    func show(page: URL, from phone: String) {
        let content = UNMutableNotificationContent()
        content.title = String(localized: "Link from \(phone)")
        content.body = page.absoluteString
        content.sound = .default
        content.userInfo = [Self.page: page.absoluteString]
        // One at a time: a newer page takes the place of the one before.
        post(content, id: Self.page)
    }

    func withdraw(_ which: Withdrawal) async {
        switch which {
        case .these(let ids):
            center.removeDeliveredNotifications(withIdentifiers: ids.map(Self.name))
        case .allBut(let ids):
            let kept = Set(ids.map(Self.name))
            let shown = await withCheckedContinuation { done in
                center.getDeliveredNotifications { done.resume(returning: $0.map(\.request.identifier)) }
            }
            center.removeDeliveredNotifications(
                withIdentifiers: shown.filter { $0.hasPrefix("\(Self.phone).") && !kept.contains($0) }
            )
        }
    }

    private nonisolated static func name(of id: String) -> String { "\(phone).\(id)" }

    /// macOS takes the picture from a file, and keeps the file.
    private static func attachment(of icon: Data) -> UNNotificationAttachment? {
        let folder = FileManager.default.temporaryDirectory.appending(path: "icons")
        let file = folder.appending(path: "\(UUID().uuidString).png")
        do {
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            try icon.write(to: file)
            return try UNNotificationAttachment(identifier: "icon", url: file)
        } catch {
            try? FileManager.default.removeItem(at: file)
            return nil
        }
    }

    /// Whoever answers from here believes it left. If the phone does not say so, it has to be told.
    private func answer(_ id: String, with text: String, to title: String?, chat: String?) async {
        if await reply(id, text, chat) { return }
        let content = UNMutableNotificationContent()
        content.title = if let title {
            String(localized: "Your reply to \(title) was not sent")
        } else {
            String(localized: "Your reply was not sent")
        }
        // What was written is not lost: it can be read and sent from the phone.
        content.body = text
        content.sound = .default
        post(content, id: "reply.\(id)")
    }

    static var isScreenLocked: Bool {
        (CGSessionCopyCurrentDictionary() as? [String: Any])?["CGSSessionScreenIsLocked"] as? Bool ?? false
    }

    /// Compares two states and tells what finished in between.
    func transfersChanged(from old: [Transfer], to new: [Transfer], phone: String) {
        for transfer in new where !transfer.isActive {
            guard old.first(where: { $0.id == transfer.id })?.isActive != false else { continue }
            switch (transfer.state, transfer.direction) {
            case (.done, .incoming): tell(transfer, title: String(localized: "Received from \(phone)"))
            case (.failed, .incoming): tell(transfer, title: String(localized: "Sending from \(phone) failed"))
            case (.failed, .outgoing): tell(transfer, title: String(localized: "Sending to \(phone) failed"))
            default: break
            }
        }
    }

    private func tell(_ transfer: Transfer, title: String) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = transfer.summary
        content.sound = .default
        content.userInfo = [Self.paths: transfer.saved.map(\.path)]
        post(content, id: transfer.id)
    }

    private func post(_ content: UNNotificationContent, id: String) {
        let request = UNNotificationRequest(identifier: id, content: content, trigger: nil)
        Task {
            do {
                // It asks only the first time, when there is something to tell.
                guard try await center.requestAuthorization(options: [.alert, .sound]) else { return }
                try await center.add(request)
            } catch {
                log.error("Could not notify: \(error.localizedDescription, privacy: .public)")
            }
        }
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions { [.banner, .list, .sound] }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse
    ) async {
        let info = response.notification.request.content.userInfo
        if let code = info[Self.code] as? String {
            return await choose(code)
        }
        if let id = info[Self.phone] as? String {
            // A click only puts it away: what it says is on the phone.
            guard let typed = (response as? UNTextInputNotificationResponse)?.userText else { return }
            return await answer(id, with: typed, to: info[Self.title] as? String, chat: info[Self.chat] as? String)
        }
        if let page = (info[Self.page] as? String).flatMap(WebLink.init) {
            _ = await Browser.open(page.url)
            return
        }
        let paths = info[Self.paths] as? [String] ?? []
        await Finder.reveal(paths.map { URL(filePath: $0) })
    }

    private func choose(_ code: String) {
        copy(Clip(text: code, sensitive: true))
        forgetCode()
    }
}

@MainActor
enum Browser {
    /// Opens a page in the browser, and nowhere else. Left to the system, an address that an app of
    /// this Mac claims as its own opens that app, and what the phone sends must never start a
    /// program. Returns whether it could.
    static func open(_ page: URL) async -> Bool {
        // Any address of the web tells which browser the owner of this Mac chose.
        guard let anyPage = URL(string: "https://example.com/"),
              let browser = NSWorkspace.shared.urlForApplication(toOpen: anyPage) else { return false }
        do {
            _ = try await NSWorkspace.shared.open([page], withApplicationAt: browser, configuration: .init())
            return true
        } catch {
            return false
        }
    }
}

@MainActor
enum Finder {
    /// Shows the files that are still there, or else the Downloads folder.
    static func reveal(_ files: [URL]) {
        // Inside the sandbox Downloads is a link, and Finder needs the real place.
        let present = files.map { $0.resolvingSymlinksInPath() }.filter { FileManager.default.fileExists(atPath: $0.path) }
        if present.isEmpty {
            NSWorkspace.shared.open(URL.downloadsDirectory.resolvingSymlinksInPath())
        } else {
            NSWorkspace.shared.activateFileViewerSelecting(present)
        }
    }
}

private extension Transfer {
    var summary: String {
        if hasFailed, case .failed(let failure) = state, failure == .noSpace {
            return direction == .incoming
                ? String(localized: "There is not enough space on this Mac.")
                : String(localized: "There is not enough space on the phone.")
        }
        return count == 1 ? name : String(localized: "\(count) files")
    }
}
