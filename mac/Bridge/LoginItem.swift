import Foundation
import Observation
import OSLog
import ServiceManagement

/// Opens the app when the user logs in. The system keeps the setting, and it is also in
/// System Settings → General → Login Items.
@MainActor
@Observable
final class LoginItem {
    private(set) var isOn: Bool
    @ObservationIgnored private let service: SMAppService?
    @ObservationIgnored private let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "bridge", category: "login")

    /// Without a service it shows a fixed state, for previews.
    init(isOn: Bool = false, service: SMAppService? = nil) {
        self.isOn = isOn
        self.service = service
    }

    static func live() -> LoginItem {
        let item = LoginItem(service: .mainApp)
        #if !DEBUG // The copy that Xcode builds must not open by itself.
        item.turnOnTheFirstTime()
        #endif
        item.refresh()
        return item
    }

    /// The user may have changed it in System Settings.
    func refresh() {
        guard let service else { return }
        let now = service.status == .enabled
        guard now != isOn else { return }
        isOn = now
        log.notice("Opens at login: \(now, privacy: .public)")
    }

    func set(_ on: Bool) {
        change(to: on)
        // After turning it off in System Settings, only the user can turn it on again, and only there.
        if on, service?.status == .requiresApproval { SMAppService.openSystemSettingsLoginItems() }
    }

    /// The app is useful only while it is open. If the user turns this off, it stays off.
    private func turnOnTheFirstTime() {
        let key = "openAtLoginWasOffered"
        guard !UserDefaults.standard.bool(forKey: key) else { return }
        UserDefaults.standard.set(true, forKey: key)
        change(to: true)
    }

    private func change(to on: Bool) {
        guard let service else { return }
        do {
            if on { try service.register() } else { try service.unregister() }
        } catch {
            log.error("Could not change the login item: \(error.localizedDescription, privacy: .public)")
        }
        refresh()
    }
}
