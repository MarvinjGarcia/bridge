import BridgeKit
import SwiftUI

struct MenuBarLabel: View {
    let snapshot: BridgeSnapshot
    @AppStorage(Preference.batteryInMenuBar) private var showsBattery = true

    var body: some View {
        Image(nsImage: MenuBarIcon.image(
            whole: snapshot.connection == .connected,
            moving: snapshot.transfers.contains(where: \.isActive)
        ))
        .accessibilityLabel(AppName.current)
        if showsBattery, let battery = snapshot.battery {
            Text(verbatim: "\(battery.level)%")
        }
    }
}

/// The names under which the app keeps what the user chose.
enum Preference {
    static let batteryInMenuBar = "showsBatteryInMenuBar"
    static let welcomed = "wasWelcomed"
}

/// What opens from the menu bar: how the bridge is, the two things done most, and what is on its
/// way. The rest lives in the window of settings.
///
/// It paints nothing behind itself. What is behind is the material that the Mac gives to what
/// hangs from the menu bar, and the pieces are only a shade of it.
struct MenuView: View {
    let model: BridgeModel
    /// The menu opens already asking whether to ring. Only the pictures of the app use it.
    var asksToRing = false
    let openSettings: (SettingsTab) -> Void

    @State private var window: NSWindow?
    @State private var watched = false

    private var snapshot: BridgeSnapshot { model.snapshot }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let problem = snapshot.problem {
                ProblemView(problem: problem)
            }
            switch snapshot.connection {
            case .starting:
                Header(connected: false, searching: false, watched: watched) {
                    ProgressView().controlSize(.small).frame(maxWidth: .infinity)
                }
            case .notPaired:
                if let offer = snapshot.offer {
                    PairingCodeView(offer: offer, cancel: model.cancelPairing).card(padding: 14)
                } else {
                    NotPairedView(watched: watched, pair: model.pair)
                }
            case .offline, .connected:
                PhoneView(
                    snapshot: snapshot, watched: watched, ring: model.ring, stop: model.stopRinging,
                    send: model.chooseFiles, press: model.press, asking: asksToRing
                )
            }
            ForEach(snapshot.transfers) { transfer in
                TransferView(
                    transfer: transfer,
                    cancel: { model.cancel(transfer) },
                    dismiss: { model.dismiss(transfer) },
                    reveal: { Finder.reveal(transfer.saved) }
                )
            }
            if snapshot.phoneName != nil {
                ClipboardToggle(isOn: Bindable(model).sharesClipboard, isAllowed: model.canReadClipboard)
                    .padding(.horizontal, 4)
                if model.notificationsDenied {
                    Notice(
                        symbol: "bell.slash.fill",
                        text: Text("Notifications are off, so you will not see codes, received files or what the apps of the phone say. Turn them on in System Settings → Notifications → \(AppName.current).")
                    )
                }
            }
            Divider()
            HStack {
                Button { openSettings(.general) } label: {
                    Label("Settings…", systemImage: "gearshape")
                }
                .keyboardShortcut(",")
                Spacer()
                Button("Quit \(AppName.current)") { NSApplication.shared.terminate(nil) }
                    .keyboardShortcut("q")
            }
            .buttonStyle(QuietStyle())
            .padding(.horizontal, -2)
        }
        .padding(12)
        .frame(width: 300)
        .tint(Palette.control)
        .background(WindowReader { window = $0 })
        .animation(.bridgeCalm, value: snapshot.connection)
        .animation(.bridgeCalm, value: snapshot.music == nil)
        .animation(.bridgeCalm, value: snapshot.transfers.count)
        .onReceive(NotificationCenter.default.publisher(for: NSWindow.didBecomeKeyNotification)) { note in
            guard note.object as? NSWindow === window else { return }
            watched = true
            model.menuOpened()
        }
        .onReceive(NotificationCenter.default.publisher(for: NSWindow.didResignKeyNotification)) { note in
            if note.object as? NSWindow === window { watched = false }
        }
    }
}

/// The top of the menu: the symbol, alive, and under it what it is saying.
private struct Header<Content: View>: View {
    let connected: Bool
    let searching: Bool
    var stream: Traffic?
    var ringing = false
    let watched: Bool
    @ViewBuilder let content: Content

    private static var symbolWidth: CGFloat { 104 }
    private static var top: CGFloat { 12 }

    var body: some View {
        content
            .padding(.top, Self.top + Self.symbolWidth * Mark.height / Mark.width + 10)
            .padding(.horizontal, 4)
            .padding(.bottom, 2)
            .frame(maxWidth: .infinity)
            .background {
                LivingBridge(
                    connected: connected, searching: searching, stream: stream, ringing: ringing,
                    watched: watched, symbolWidth: Self.symbolWidth, top: Self.top
                )
            }
    }
}

private struct NotPairedView: View {
    let watched: Bool
    let pair: () -> Void

    var body: some View {
        Header(connected: false, searching: false, watched: watched) {
            VStack(spacing: 4) {
                Text("No phone paired").font(.headline)
                Text("Open the app on your Android phone and scan the code that appears here.")
                    .font(.callout)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        Button(action: pair) {
            Text("Show pairing code").frame(maxWidth: .infinity)
        }
        .buttonStyle(.borderedProminent)
        .controlSize(.large)
    }
}

private struct PhoneView: View {
    let snapshot: BridgeSnapshot
    let watched: Bool
    let ring: () -> Void
    let stop: () -> Void
    let send: () -> Void
    let press: (MusicKey) -> Void

    /// The key to ring was pressed, and the menu is asking whether it was meant.
    @State private var asking: Bool

    init(
        snapshot: BridgeSnapshot, watched: Bool, ring: @escaping () -> Void, stop: @escaping () -> Void,
        send: @escaping () -> Void, press: @escaping (MusicKey) -> Void, asking: Bool
    ) {
        self.snapshot = snapshot
        self.watched = watched
        self.ring = ring
        self.stop = stop
        self.send = send
        self.press = press
        _asking = State(initialValue: asking)
    }

    private var connected: Bool { snapshot.connection == .connected }
    private var canRing: Bool { snapshot.ring == .idle || snapshot.ring == .noAnswer }

    /// Which way the file that is moving goes.
    private var stream: Traffic? {
        guard let moving = snapshot.transfers.first(where: { $0.state == .moving }) else { return nil }
        return moving.direction == .incoming ? .toMac : .toPhone
    }

    var body: some View {
        Header(
            connected: connected, searching: !connected, stream: stream,
            ringing: snapshot.ring == .ringing, watched: watched
        ) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: snapshot.phoneName ?? "")
                        .font(.headline)
                        .lineLimit(1)
                    Text(connected ? "Connected" : "Not connected")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
                if let battery = snapshot.battery {
                    BatteryView(level: battery.level, charging: battery.charging)
                }
            }
        }
        // A question left without an answer is not there the next time the menu opens.
        .onChange(of: watched) { if !watched { asking = false } }
        .onChange(of: connected) { asking = false }
        if connected {
            if let music = snapshot.music {
                MusicView(music: music, watched: watched, press: press)
                    .transition(.opacity)
            }
            // The question takes the place of the two keys, and no more room than they do, so the
            // menu does not change its size under the pointer.
            ZStack {
                HStack(spacing: 8) {
                    ringKey
                    BigKey(title: "Send files…", note: "Or drop them on the icon", action: send) {
                        Image(systemName: "arrow.up.doc")
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .opacity(asking && canRing ? 0 : 1)
                .disabled(asking && canRing)
                .accessibilityHidden(asking && canRing)
                if asking, canRing {
                    RingQuestion(name: snapshot.phoneName ?? "", cancel: { asking = false }) {
                        asking = false
                        ring()
                    }
                    .transition(.opacity)
                }
            }
            .animation(.bridgeQuick, value: asking)
            if snapshot.ring == .noAnswer, !asking {
                Text("The phone did not answer. Try again.")
                    .font(.callout)
                    .foregroundStyle(Palette.danger)
                    .padding(.horizontal, 4)
            }
        } else {
            Text("It connects by itself when both devices are on the same Wi-Fi network.")
                .font(.callout)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 4)
        }
    }

    @ViewBuilder private var ringKey: some View {
        switch snapshot.ring {
        case .ringing:
            BigKey(title: "Stop ringing", note: "It is ringing now", tone: .danger, action: stop) {
                Image(systemName: "bell.and.waves.left.and.right.fill")
                    .symbolEffect(.variableColor.iterative, options: .repeating, isActive: watched)
            }
        case .requested:
            BigKey(title: "Ring phone", note: "Waiting for the phone…", action: {}) {
                Image(systemName: "bell")
            }
            .disabled(true)
        case .idle, .noAnswer:
            BigKey(title: "Ring phone", note: "To find it", action: { asking = true }) {
                Image(systemName: "bell")
            }
        }
    }
}

/// The phone rings out loud wherever it is, and that cannot be taken back, so the menu asks first.
private struct RingQuestion: View {
    let name: String
    let cancel: () -> Void
    let ring: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Ring \(name)?")
                .font(.system(size: 13, weight: .semibold))
                .lineLimit(1)
            Text("It rings even when it is on silent.")
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 8)
            HStack(spacing: 8) {
                Button(action: cancel) {
                    Text("Cancel").frame(maxWidth: .infinity)
                }
                .keyboardShortcut(.cancelAction)
                Button(action: ring) {
                    Text("Ring").frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .keyboardShortcut(.defaultAction)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .padding(10)
        .background(Palette.card, in: .rect(cornerRadius: 12, style: .continuous))
        .accessibilityElement(children: .contain)
    }
}

/// One of the two things done most: a drawing, what it does and a word more.
private struct BigKey<Art: View>: View {
    let title: LocalizedStringKey
    let note: LocalizedStringKey
    var tone = KeyStyle.Tone.plain
    let action: () -> Void
    @ViewBuilder let art: Art

    var body: some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 0) {
                art
                    .font(.system(size: 16, weight: .medium))
                    .frame(height: 20)
                    .accessibilityHidden(true)
                Text(title)
                    .font(.system(size: 13, weight: .semibold))
                    .padding(.top, 8)
                Text(note)
                    .font(.subheadline)
                    .opacity(0.7)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .padding(10)
        }
        .buttonStyle(KeyStyle(tone: tone))
    }
}

/// What is playing on the phone, with the keys to control it.
private struct MusicView: View {
    let music: Music
    let watched: Bool
    let press: (MusicKey) -> Void

    var body: some View {
        let cover = music.cover.flatMap(Covers.picture)
        HStack(spacing: 2) {
            if let cover {
                // The cover says what plays better than the bars, and dims while it does not.
                Image(nsImage: cover)
                    .resizable()
                    .aspectRatio(contentMode: .fill)
                    .frame(width: 32, height: 32)
                    .clipShape(.rect(cornerRadius: 7, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 7, style: .continuous).strokeBorder(.primary.opacity(0.12), lineWidth: 0.5))
                    .opacity(music.playing ? 1 : 0.55)
                    .padding(.trailing, 8)
                    .accessibilityHidden(true)
            } else {
                Bars(moving: music.playing && watched)
                    .frame(width: 18, height: 16)
                    .padding(.trailing, 8)
            }
            VStack(alignment: .leading, spacing: 1) {
                if let title = music.title {
                    Text(verbatim: title).fontWeight(.medium).lineLimit(1).help(Text(verbatim: title))
                } else {
                    Text("Playing on the phone").fontWeight(.medium).lineLimit(1)
                }
                if let artist = music.artist {
                    Text(verbatim: artist).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            .font(.callout)
            .accessibilityElement(children: .combine)
            Spacer(minLength: 6)
            key(.previous, symbol: "backward.fill", label: "Previous").disabled(!music.canSkipPrevious)
            if music.playing {
                key(.pause, symbol: "pause.fill", label: "Pause")
            } else {
                key(.play, symbol: "play.fill", label: "Play")
            }
            key(.next, symbol: "forward.fill", label: "Next").disabled(!music.canSkipNext)
        }
        .padding(.leading, cover == nil ? 12 : 8)
        .padding(.trailing, 6)
        // One point less with the cover, which is taller than the two lines, so the card stays as it is.
        .padding(.vertical, cover == nil ? 8 : 7)
        .background(Palette.card, in: .rect(cornerRadius: 12, style: .continuous))
    }

    private func key(_ key: MusicKey, symbol: String, label: LocalizedStringKey) -> some View {
        Button {
            press(key)
        } label: {
            Image(systemName: symbol).font(.system(size: 12))
        }
        .buttonStyle(IconKeyStyle())
        .help(label)
        .accessibilityLabel(label)
    }
}

/// The picture of a cover. There is one at a time, and the menu is drawn again for many other
/// reasons, so the last one is kept.
@MainActor
private enum Covers {
    private static var last: (jpeg: Data, picture: NSImage?)?

    static func picture(_ jpeg: Data) -> NSImage? {
        if let last, last.jpeg == jpeg { return last.picture }
        let picture = NSImage(data: jpeg).flatMap { $0.isValid && $0.size.width > 0 ? $0 : nil }
        last = (jpeg, picture)
        return picture
    }
}

/// Three bars that dance while the music plays, and wait, low, while it does not.
private struct Bars: View {
    let moving: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        TimelineView(.animation(paused: !moving || reduceMotion)) { clock in
            // The drawing uses the moment the clock gives, or it would not be made again.
            let time = clock.date.timeIntervalSinceReferenceDate
            Canvas { context, size in
                let width = size.width / 5
                for bar in 0..<3 {
                    let wave = (sin(time * (5.2 + Double(bar) * 1.3) + Double(bar) * 1.9) + 1) / 2
                    let height = size.height * (moving && !reduceMotion ? 0.3 + 0.7 * wave : [0.45, 0.8, 0.6][bar])
                    let rect = CGRect(x: CGFloat(bar) * width * 2, y: size.height - height, width: width, height: height)
                    context.fill(Path(roundedRect: rect, cornerRadius: width / 2), with: .color(Palette.accent))
                }
            }
        }
        .accessibilityHidden(true)
    }
}

struct ClipboardToggle: View {
    @Binding var isOn: Bool
    let isAllowed: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Toggle(isOn: $isOn) {
                Text("Paste on the phone what I copy here").frame(maxWidth: .infinity, alignment: .leading)
            }
            .toggleStyle(.switch)
            .controlSize(.small)
            .help("Only text. What a password manager copies is not sent.")
            if isOn && !isAllowed {
                Text("macOS does not let the app read what you copy. Allow it in System Settings → Privacy & Security.")
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .font(.callout)
    }
}

private struct ProblemView: View {
    let problem: BridgeSnapshot.Problem

    var body: some View {
        Notice(symbol: "exclamationmark.triangle.fill", text: Text(message), detail: detail)
    }

    private var message: LocalizedStringKey {
        switch problem {
        case .localNetworkDenied:
            "Allow access to the local network in System Settings → Privacy & Security → Local Network."
        case .cannotListen: "This Mac cannot accept connections."
        case .cannotReadStore: "The pairing data is damaged."
        case .cannotSave: "The pairing could not be saved."
        }
    }

    private var detail: String? {
        switch problem {
        case .localNetworkDenied: nil
        case .cannotListen(let reason), .cannotReadStore(let reason), .cannotSave(let reason): reason
        }
    }
}
