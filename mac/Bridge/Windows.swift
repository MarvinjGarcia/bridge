import AppKit
import Observation
import SwiftUI

enum SettingsTab: Hashable {
    case general
    case phone
    case about
}

/// Which part of the settings is in front.
@MainActor
@Observable
final class SettingsRoute {
    var tab = SettingsTab.general
    /// Counts each time the window is shown, so that what moves in it can begin again.
    var shown = 0
}

/// The windows of the app. It lives in the menu bar and has no Dock icon, so it opens them by hand
/// and comes to the front with them.
@MainActor
final class AppWindows {
    private var settings: NSWindow?
    private var welcome: NSWindow?
    private let route = SettingsRoute()

    func showSettings(_ tab: SettingsTab, model: BridgeModel, loginItem: LoginItem) {
        route.tab = tab
        route.shown += 1
        loginItem.refresh()
        if settings == nil {
            settings = Self.window(SettingsView(model: model, loginItem: loginItem, route: route))
        }
        show(settings)
    }

    /// The first time the app opens with no phone, it says what it is and how to begin.
    func welcomeTheFirstTime(model: BridgeModel) {
        let defaults = UserDefaults.standard
        guard !defaults.bool(forKey: Preference.welcomed) else { return }
        defaults.set(true, forKey: Preference.welcomed)
        showWelcome(model: model)
    }

    func showWelcome(model: BridgeModel) {
        if welcome == nil {
            welcome = Self.window(WelcomeView(model: model) { [weak self] in self?.welcome?.close() })
        }
        show(welcome)
    }

    static func window(_ content: some View) -> NSWindow {
        let hosting = NSHostingController(rootView: content)
        hosting.sizingOptions = .preferredContentSize
        // What the app draws goes up to the top edge, under the bar of the window. Without this
        // the window would also leave the height of that bar empty at the bottom.
        hosting.safeAreaRegions = []
        let window = NSWindow(contentViewController: hosting)
        window.styleMask = [.titled, .closable, .fullSizeContentView]
        window.title = AppName.current
        window.titleVisibility = .hidden
        window.titlebarAppearsTransparent = true
        window.isMovableByWindowBackground = true
        window.isReleasedWhenClosed = false
        window.center()
        return window
    }

    private func show(_ window: NSWindow?) {
        NSApplication.shared.activate()
        window?.makeKeyAndOrderFront(nil)
    }
}
