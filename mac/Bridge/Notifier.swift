import AppKit
import BridgeKit
import OSLog
import UserNotifications

/// Tells what happened with the files, because the menu is usually closed.
@MainActor
final class Notifier: NSObject, UNUserNotificationCenterDelegate {
    private nonisolated static let paths = "paths"
    private let center = UNUserNotificationCenter.current()
    private let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "bridge", category: "notifications")

    override init() {
        super.init()
        center.delegate = self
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
        let request = UNNotificationRequest(identifier: transfer.id, content: content, trigger: nil)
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
        let paths = response.notification.request.content.userInfo[Self.paths] as? [String] ?? []
        await Finder.reveal(paths.map { URL(filePath: $0) })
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
