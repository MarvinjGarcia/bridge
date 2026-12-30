import AppKit
import BridgeKit
import OSLog
import UserNotifications

/// Tells what happened with the files and shows the codes of the phone, because the menu is usually closed.
@MainActor
final class Notifier: NSObject, UNUserNotificationCenterDelegate {
    private nonisolated static let paths = "paths"
    private nonisolated static let code = "code"
    private let center = UNUserNotificationCenter.current()
    private let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "bridge", category: "notifications")
    private let copy: (Clip) -> Void
    private var forgetting: Task<Void, Never>?

    /// `copy` puts in the clipboard the code the user chooses.
    init(copy: @escaping (Clip) -> Void) {
        self.copy = copy
        super.init()
        center.delegate = self
        let button = UNNotificationAction(identifier: Self.code, title: String(localized: "Copy"))
        center.setNotificationCategories([
            UNNotificationCategory(identifier: Self.code, actions: [button], intentIdentifiers: []),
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

    private static var isScreenLocked: Bool {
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
        let paths = info[Self.paths] as? [String] ?? []
        await Finder.reveal(paths.map { URL(filePath: $0) })
    }

    private func choose(_ code: String) {
        copy(Clip(text: code, sensitive: true))
        forgetCode()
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
