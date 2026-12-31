#if DEBUG
import AppKit
import BridgeKit
import SwiftUI

/// Pictures of every screen with made-up data, in light and in dark, without a phone and without
/// opening anything the user would see. Only in the copy that Xcode builds:
///
///     Bridge.app/Contents/MacOS/Bridge -shots <name>
///
/// They are left in a folder of that name inside the temporary folder of the app, which is where
/// the sandbox lets it write, and the app says where that is.
///
/// With `-readme YES` it makes only the menu that the README shows. A window that is not in use
/// draws its switches and bars in grey, so for that one the app comes to the front for a moment.
@MainActor
enum Shots {
    static var folder: String? { UserDefaults.standard.string(forKey: "shots") }

    static func take(into folder: String) async {
        let folder = URL.temporaryDirectory.appending(path: folder, directoryHint: .isDirectory)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        print(folder.path)
        if UserDefaults.standard.bool(forKey: "readme") {
            NSApplication.shared.activate(ignoringOtherApps: true)
            for dark in [false, true] {
                let view = MenuView(model: BridgeModel(snapshot: forReadme), asksToRing: false, openSettings: { _ in })
                    .background(Color(white: dark ? 0.17 : 0.93))
                await save(view, "readme-menu-\(dark ? "dark" : "light")", dark, folder, inUse: true)
            }
            NSApplication.shared.terminate(nil)
            return
        }
        for dark in [false, true] {
            let tone = dark ? "dark" : "light"
            for (name, snapshot) in menus {
                let model = BridgeModel(snapshot: snapshot, notificationsDenied: name == "notices")
                // In the menu bar the Mac puts its material behind this. A picture made here has no
                // screen behind, so it gets a plain shade of about that tone, only to judge the rest.
                let view = MenuView(model: model, asksToRing: name == "asking", openSettings: { _ in })
                    .background(Color(white: dark ? 0.17 : 0.93))
                await save(view, "menu-\(name)-\(tone)", dark, folder)
            }
            let model = BridgeModel(snapshot: connected)
            for (name, tab) in [("general", SettingsTab.general), ("phone", .phone), ("about", .about)] {
                let route = SettingsRoute()
                route.tab = tab
                let view = SettingsView(model: model, loginItem: LoginItem(isOn: true), route: route)
                await save(view, "settings-\(name)-\(tone)", dark, folder, wait: tab == .about ? 2.2 : 0.4)
            }
            // The windows as the app makes them, with their bar on top.
            for (name, tab) in [("general", SettingsTab.general), ("about", .about)] {
                let route = SettingsRoute()
                route.tab = tab
                let view = SettingsView(model: model, loginItem: LoginItem(isOn: true), route: route)
                await save(AppWindows.window(view), "window-settings-\(name)-\(tone)", dark, folder, wait: tab == .about ? 2.2 : 0.6)
            }
            await save(AppWindows.window(WelcomeView(model: BridgeModel(snapshot: notPaired), close: {})), "window-welcome-\(tone)", dark, folder, wait: 2.2)
            if !dark {
                // Changing the part of the settings changes the height. The top must stay still.
                let route = SettingsRoute()
                let window = AppWindows.window(SettingsView(model: model, loginItem: LoginItem(isOn: true), route: route))
                window.setFrameOrigin(NSPoint(x: -4000, y: -4000))
                window.orderFrontRegardless()
                try? await Task.sleep(for: .seconds(0.5))
                let before = window.frame
                route.tab = .about
                try? await Task.sleep(for: .seconds(0.8))
                print("resize", before, "->", window.frame, "top", before.maxY, "->", window.frame.maxY)
                window.close()
            }
            await save(WelcomeView(model: BridgeModel(snapshot: notPaired), close: {}), "welcome-\(tone)", dark, folder, wait: 2.2)
            await save(WelcomeView(model: model, close: {}), "welcome-paired-\(tone)", dark, folder, wait: 2.6)
            for moment in stride(from: 0.0, through: 1280, by: 80) {
                let view = Joining(symbolWidth: 150, showsName: true, moment: moment)
                    .frame(width: 300, height: 170)
                await save(view, "joining-\(tone)-\(String(format: "%04d", Int(moment)))", dark, folder, wait: 0.05)
            }
            for (name, whole, moving) in [("closed", true, false), ("open", false, false), ("busy", true, true)] {
                let view = HStack(spacing: 6) {
                    Image(nsImage: MenuBarIcon.image(whole: whole, moving: moving))
                    if whole { Text(verbatim: "78%").font(.system(size: 13)) }
                }
                .padding(6)
                .foregroundStyle(dark ? .white : .black)
                .background(dark ? Color.black : Color.white)
                await save(view, "bar-\(name)-\(tone)", dark, folder, wait: 0.05)
            }
        }
        NSApplication.shared.terminate(nil)
    }

    private static var connected: BridgeSnapshot {
        var snapshot = BridgeSnapshot()
        snapshot.connection = .connected
        snapshot.phoneName = "Pixel 8"
        snapshot.battery = .init(level: 78, charging: false)
        return snapshot
    }

    /// What the README shows: a phone with music on, and a file on its way.
    private static var forReadme: BridgeSnapshot {
        var snapshot = connected
        snapshot.music = Music(title: "Name of the song", artist: "Artist", playing: true, canSkipNext: true, canSkipPrevious: true)
        snapshot.music?.cover = sampleCover
        var moving = Transfer(id: "1", direction: .outgoing, count: 1, bytes: 48_000_000, name: "Lake trip.mov")
        moving.moved = 17_500_000
        snapshot.transfers = [moving]
        return snapshot
    }

    private static var notPaired: BridgeSnapshot {
        var snapshot = BridgeSnapshot()
        snapshot.connection = .notPaired
        return snapshot
    }

    /// A cover made here, so that the pictures do not depend on a file.
    private static var sampleCover: Data? {
        let side = 256
        guard let canvas = NSBitmapImageRep(
            bitmapDataPlanes: nil, pixelsWide: side, pixelsHigh: side, bitsPerSample: 8, samplesPerPixel: 4,
            hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0
        ), let context = NSGraphicsContext(bitmapImageRep: canvas) else { return nil }
        NSGraphicsContext.saveGraphicsState()
        NSGraphicsContext.current = context
        NSGradient(colors: [.systemOrange, .systemPink, .systemIndigo])?
            .draw(in: NSRect(x: 0, y: 0, width: side, height: side), angle: 50)
        NSColor.white.withAlphaComponent(0.85).setFill()
        NSBezierPath(ovalIn: NSRect(x: 88, y: 88, width: 80, height: 80)).fill()
        NSGraphicsContext.restoreGraphicsState()
        return canvas.representation(using: .jpeg, properties: [.compressionFactor: 0.85])
    }

    private static var menus: [(String, BridgeSnapshot)] {
        var music = connected
        music.music = Music(title: "A song that is playing", artist: "The artist", playing: true, canSkipNext: true, canSkipPrevious: true)
        var cover = music
        cover.music?.cover = sampleCover
        var paused = cover
        paused.music?.playing = false
        var busy = music
        busy.ring = .ringing
        var moving = Transfer(id: "1", direction: .outgoing, count: 1, bytes: 48_000_000, name: "Holidays in the mountains.mov")
        moving.moved = 17_500_000
        let done = Transfer(id: "2", direction: .incoming, count: 3, bytes: 9_000_000, state: .done)
        busy.transfers = [moving, done]
        var offline = connected
        offline.connection = .offline
        offline.battery = nil
        var notices = connected
        notices.ring = .noAnswer
        notices.problem = .localNetworkDenied
        var starting = BridgeSnapshot()
        starting.connection = .starting
        return [
            ("connected", connected), ("asking", connected), ("music", music), ("cover", cover), ("cover-paused", paused), ("busy", busy), ("offline", offline),
            ("not-paired", notPaired), ("notices", notices), ("starting", starting),
        ]
    }

    /// A whole window, bar included. It also says what a click would land on along the top, where
    /// the bar of the window lies over what the app draws.
    private static func save(_ window: NSWindow, _ name: String, _ dark: Bool, _ folder: URL, wait: Double) async {
        window.appearance = NSAppearance(named: dark ? .darkAqua : .aqua)
        window.setFrameOrigin(NSPoint(x: -4000, y: -4000))
        window.orderFrontRegardless()
        window.setFrameOrigin(NSPoint(x: -4000, y: -4000))
        try? await Task.sleep(for: .seconds(wait))
        guard let frame = window.contentView?.superview else { return }
        frame.layoutSubtreeIfNeeded()
        if let picture = frame.bitmapImageRepForCachingDisplay(in: frame.bounds) {
            frame.cacheDisplay(in: frame.bounds, to: picture)
            try? picture.representation(using: .png, properties: [:])?.write(to: folder.appending(path: "\(name).png"))
        }
        let top = frame.bounds.height
        let hits = [0.3, 0.5, 0.7].map { part in
            frame.hitTest(NSPoint(x: frame.bounds.width * part, y: top - 24)).map { String(describing: type(of: $0)) } ?? "nothing"
        }
        print(name, window.frame, "safe", window.contentView?.safeAreaInsets.top ?? -1, hits)
        window.close()
    }

    private static func save(
        _ view: some View, _ name: String, _ dark: Bool, _ folder: URL, wait: Double = 0.4, inUse: Bool = false
    ) async {
        let hosting = NSHostingView(rootView: view.fixedSize())
        let window = Plain(contentRect: .zero, styleMask: [.borderless], backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        window.appearance = NSAppearance(named: dark ? .darkAqua : .aqua)
        window.contentView = hosting
        window.setContentSize(hosting.fittingSize)
        // Far from what the user is looking at.
        window.setFrameOrigin(NSPoint(x: -4000, y: -4000))
        window.orderFrontRegardless()
        if inUse { window.makeKeyAndOrderFront(nil) }
        try? await Task.sleep(for: .seconds(wait))
        hosting.layoutSubtreeIfNeeded()
        if let picture = hosting.bitmapImageRepForCachingDisplay(in: hosting.bounds) {
            hosting.cacheDisplay(in: hosting.bounds, to: picture)
            try? picture.representation(using: .png, properties: [:])?.write(to: folder.appending(path: "\(name).png"))
        }
        window.close()
    }
}
/// A window with no bar that can still be the one in use.
private final class Plain: NSWindow {
    override var canBecomeKey: Bool { true }
}
#endif
